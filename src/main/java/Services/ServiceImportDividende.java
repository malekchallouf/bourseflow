package Services;

import Entities.Dividende;
import Utils.MyDatabase;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.File;
import java.io.IOException;
import java.sql.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Service d'import automatique des bulletins de dividende Tunisie Clearing (PDF).
 *
 * Logique d'extraction :
 *  1. Extraire le texte brut du PDF via Apache PDFBox
 *  2. Détecter les lignes contenant un code ISIN (TN + 10 alphanum)
 *  3. Extraire le montant dividende (X,XXX DT) et les 4 dates de la ligne :
 *     [0] Date AGO, [1] Date de détachement (ExDate),
 *     [2] Date d'enregistrement (Record Date), [3] Date de Règlement
 *  4. Faire le JOIN avec la table `action` via le code ISIN
 *  5. Insérer dans la table `dividende` (idempotent — vérifie les doublons)
 *
 * L'ISIN est utilisé comme clé de correspondance au lieu du nom car les
 * noms diffèrent entre ilboursa.com et le bulletin Tunisie Clearing.
 *
 * Dépendance Maven à ajouter dans pom.xml :
 *   <dependency>
 *     <groupId>org.apache.pdfbox</groupId>
 *     <artifactId>pdfbox</artifactId>
 *     <version>3.0.2</version>
 *   </dependency>
 */
public class ServiceImportDividende {

    Connection cnx;
    private final ServiceDividende serviceDividende = new ServiceDividende();

    // Patterns d'extraction
    private static final Pattern ISIN_PATTERN =
            Pattern.compile("\\b(TN[A-Z0-9]{10})\\b");
    private static final Pattern MONTANT_PATTERN =
            Pattern.compile("([\\d]+[,\\.][\\d]+)\\s*DT");
    private static final Pattern DATE_PATTERN =
            Pattern.compile("(\\d{2}/\\d{2}/\\d{4})");
    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    // Mettre à true temporairement pour voir le détail des dates extraites
    // par ligne dans la console — utile pour valider un nouveau format de bulletin.
    private static final boolean DEBUG = false;

    public ServiceImportDividende() {
        cnx = MyDatabase.getInstance().getCnx();
    }

    // ── Résultat de l'import ─────────────────────────────────────────────

    public static class ImportResult {
        public final int total;
        public final int importes;
        public final int ignoresIsinInconnu;
        public final int ignoresDoublon;
        public final List<String> details;

        public ImportResult(int total, int importes, int ignoresIsinInconnu,
                            int ignoresDoublon, List<String> details) {
            this.total              = total;
            this.importes           = importes;
            this.ignoresIsinInconnu = ignoresIsinInconnu;
            this.ignoresDoublon     = ignoresDoublon;
            this.details            = details;
        }

        @Override
        public String toString() {
            return String.format(
                    "Import terminé : %d traités, %d importés, " +
                            "%d ISIN inconnus, %d doublons ignorés",
                    total, importes, ignoresIsinInconnu, ignoresDoublon);
        }
    }

    // ── Point d'entrée principal ─────────────────────────────────────────

    /**
     * Importe les dividendes depuis un fichier PDF Tunisie Clearing.
     *
     * @param pdfFile   le fichier PDF du bulletin (ex: bulletin_26062026.pdf)
     * @param annee     l'année de l'exercice (ex: 2025 pour le bulletin 2026)
     *                  — utilisée comme note sur le bulletin
     * @return          résumé de l'import
     */
    public ImportResult importerBulletin(File pdfFile, int annee) throws IOException, SQLException {
        List<LigneBulletin> lignes = extraireLignes(pdfFile);
        return insererEnBase(lignes, annee);
    }

    // ── Extraction depuis le PDF ─────────────────────────────────────────

    /**
     * Extrait le texte du PDF et parse chaque ligne contenant un ISIN.
     */
    private List<LigneBulletin> extraireLignes(File pdfFile) throws IOException {
        List<LigneBulletin> lignes = new ArrayList<>();
        try (PDDocument doc = org.apache.pdfbox.Loader.loadPDF(pdfFile)) {
            PDFTextStripper stripper = new PDFTextStripper();
            String fullText = stripper.getText(doc);

            // Traiter le texte ligne par ligne
            String[] lines = fullText.split("\n");

            // Buffer pour accumuler les lignes d'une même entrée (cellules fractionnées)
            StringBuilder buffer = new StringBuilder();
            String currentIsin = null;

            for (String line : lines) {
                line = line.trim();

                // Détecter si la ligne contient un ISIN
                Matcher isinMatcher = ISIN_PATTERN.matcher(line);
                if (isinMatcher.find()) {
                    // Si on avait une entrée en cours, la traiter d'abord
                    if (currentIsin != null && buffer.length() > 0) {
                        LigneBulletin l = parseLigne(currentIsin, buffer.toString());
                        if (l != null) lignes.add(l);
                    }
                    // Commencer une nouvelle entrée
                    currentIsin = isinMatcher.group(1);
                    buffer = new StringBuilder(line);
                } else if (currentIsin != null) {
                    // Continuer à accumuler le contenu de l'entrée courante
                    // jusqu'à ce qu'on rencontre une nouvelle ligne "données"
                    buffer.append(" ").append(line);

                    // Une entrée complète du calendrier des dividendes a
                    // 4 dates (AGO, Détachement, Enregistrement, Règlement)
                    // ET un montant. On ferme le buffer dès que les deux
                    // sont réunis pour ne pas aspirer les lignes suivantes.
                    Matcher m = MONTANT_PATTERN.matcher(buffer);
                    List<String> dates = findDates(buffer.toString());
                    if (m.find() && dates.size() >= 4) {
                        LigneBulletin l = parseLigne(currentIsin, buffer.toString());
                        if (l != null) lignes.add(l);
                        currentIsin = null;
                        buffer = new StringBuilder();
                    }
                }
            }

            // Ne pas oublier la dernière entrée
            if (currentIsin != null && buffer.length() > 0) {
                LigneBulletin l = parseLigne(currentIsin, buffer.toString());
                if (l != null) lignes.add(l);
            }
        }

        return lignes;
    }

    private LigneBulletin parseLigne(String isin, String text) {
        // Montant
        Matcher m = MONTANT_PATTERN.matcher(text);
        if (!m.find()) return null;
        double montant;
        try {
            montant = Double.parseDouble(m.group(1).replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }

        // Dates — ordre standard du calendrier des dividendes Tunisie Clearing :
        //   [0] Date AGO
        //   [1] Date de détachement (ExDate)
        //   [2] Date d'enregistrement (Record Date)
        //   [3] Date de Règlement
        List<String> dates = findDates(text);

        if (DEBUG) {
            System.out.println("[DEBUG] ISIN=" + isin + " dates=" + dates + " montant=" + montant);
        }

        if (dates.size() < 2) return null;

        LocalDate dateDetachement;
        try {
            dateDetachement = LocalDate.parse(dates.get(1), DATE_FMT);
        } catch (Exception e) {
            return null;
        }

        LocalDate dateReglement = null;
        if (dates.size() >= 4) {
            try {
                dateReglement = LocalDate.parse(dates.get(3), DATE_FMT);
            } catch (Exception ignored) {
                // On garde null plutôt que de faire échouer toute la ligne —
                // le montant et la date de détachement restent exploitables.
            }
        }

        return new LigneBulletin(isin, montant, dateDetachement, dateReglement);
    }

    private List<String> findDates(String text) {
        List<String> dates = new ArrayList<>();
        Matcher m = DATE_PATTERN.matcher(text);
        while (m.find()) {
            dates.add(m.group(1));
        }
        return dates;
    }

    // ── Insertion en base ─────────────────────────────────────────────────

    private ImportResult insererEnBase(List<LigneBulletin> lignes, int annee) throws SQLException {
        int importes = 0;
        int ignoresIsinInconnu = 0;
        int ignoresDoublon = 0;
        List<String> details = new ArrayList<>();

        for (LigneBulletin ligne : lignes) {
            // Chercher l'action correspondante par ISIN
            Integer actionId = getActionIdByIsin(ligne.isin);

            if (actionId == null) {
                ignoresIsinInconnu++;
                details.add("ISIN inconnu : " + ligne.isin
                        + " → " + ligne.dateDetachement + " → " + ligne.montant + " DT");
                continue;
            }

            // Insérer le bulletin (idempotent)
            String note = "Exercice " + annee + " — Import auto Tunisie Clearing";
            Dividende d = new Dividende(actionId, ligne.dateDetachement, ligne.dateReglement,
                    ligne.montant, note);

            try {
                // Vérifier si ce bulletin existe déjà
                if (dividendeExisteDeja(actionId, ligne.dateDetachement)) {
                    ignoresDoublon++;
                    details.add("Doublon ignoré : " + ligne.isin
                            + " → " + ligne.dateDetachement);
                    continue;
                }
                serviceDividende.add(d);
                importes++;
                details.add("Importé : " + ligne.isin
                        + " → détach. " + ligne.dateDetachement
                        + " → règlt " + (ligne.dateReglement != null ? ligne.dateReglement : "?")
                        + " → " + ligne.montant + " DT");
            } catch (SQLException e) {
                details.add("Erreur SQL : " + ligne.isin + " → " + e.getMessage());
            }
        }

        return new ImportResult(lignes.size(), importes, ignoresIsinInconnu,
                ignoresDoublon, details);
    }

    private Integer getActionIdByIsin(String isin) throws SQLException {
        String req = "SELECT id FROM action WHERE isin = ?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setString(1, isin);
        ResultSet rs = pst.executeQuery();
        if (rs.next()) {
            return rs.getInt("id");
        }
        return null;
    }

    private boolean dividendeExisteDeja(int actionId, LocalDate dateDetachement) throws SQLException {
        String req = "SELECT COUNT(*) FROM dividende WHERE action_id = ? AND date_detachement = ?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, actionId);
        pst.setDate(2, Date.valueOf(dateDetachement));
        ResultSet rs = pst.executeQuery();
        return rs.next() && rs.getInt(1) > 0;
    }

    // ── Classe interne — ligne extraite du PDF ───────────────────────────

    private static class LigneBulletin {
        final String isin;
        final double montant;
        final LocalDate dateDetachement;
        final LocalDate dateReglement; // peut être null si non trouvée dans le texte

        LigneBulletin(String isin, double montant, LocalDate dateDetachement, LocalDate dateReglement) {
            this.isin            = isin;
            this.montant         = montant;
            this.dateDetachement = dateDetachement;
            this.dateReglement   = dateReglement;
        }
    }
}