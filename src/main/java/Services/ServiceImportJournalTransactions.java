package Services;

import Entities.Transaction;
import Utils.BvmtDictionary;
import Utils.MyDatabase;
import org.apache.poi.ss.usermodel.*;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.sql.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Importe un journal de transactions (bulletin "Avis d'Opere en Bourse")
 * depuis un fichier Excel (.xls / .xlsx).
 *
 * Structure attendue du fichier — un ou plusieurs blocs, chacun precede
 * d'une ligne de texte du type :
 *   "...en bourse du DD/MM/YYYY les Operations de [vente|achat]..."
 * suivie d'une ligne d'en-tetes (Titre, Quantite, Cours, ...) puis des
 * lignes de donnees.
 *
 * IMPORTANT — decalage de colonnes constate dans le fichier fourni :
 * les en-tetes "Quantite" et "Cours" sont affiches une colonne plus loin
 * que les valeurs reelles. Les DONNEES elles-memes sont a :
 *   col 0 = Titre, col 1 = Quantite, col 2 = Cours
 * (les colonnes 3+ — C.Couru, Brut, CTB, TVA, RUS, Courtage, Net — sont
 * ignorees, le montant total est recalcule par l'app comme
 * Quantite x Cours, pas repris du bulletin brut/net du courtier).
 */
public class ServiceImportJournalTransactions {

    Connection cnx;
    private final ServiceTransaction serviceTransaction = new ServiceTransaction();

    private static final Pattern BLOC_HEADER_PATTERN = Pattern.compile(
            "en bourse du\\s+(\\d{2}/\\d{2}/\\d{4}).*Op[ée]rations\\s+d[e']\\s*(achat|vente)",
            Pattern.CASE_INSENSITIVE);
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public ServiceImportJournalTransactions() {
        cnx = MyDatabase.getInstance().getCnx();
    }

    // ── Resultat de l'import ─────────────────────────────────────────────

    public static class ImportResult {
        public final int total;
        public final int importes;
        public final int titresNonReconnus;
        public final int actionsNonImportees;
        public final int erreurs;
        public final List<String> details;

        public ImportResult(int total, int importes, int titresNonReconnus,
                            int actionsNonImportees, int erreurs, List<String> details) {
            this.total                = total;
            this.importes             = importes;
            this.titresNonReconnus    = titresNonReconnus;
            this.actionsNonImportees  = actionsNonImportees;
            this.erreurs              = erreurs;
            this.details              = details;
        }

        @Override
        public String toString() {
            return String.format(
                    "Import termine : %d traitees, %d importees, " +
                            "%d titres non reconnus, %d actions non importees, %d erreurs",
                    total, importes, titresNonReconnus, actionsNonImportees, erreurs);
        }
    }

    // ── Structure interne — une ligne a executer ────────────────────────

    private static class LigneJournal {
        final LocalDate date;
        final boolean   isAchat;
        final String    titre;
        final int       quantite;
        final double    cours;
        final int       ligneExcel; // pour le message d'erreur

        LigneJournal(LocalDate date, boolean isAchat, String titre,
                     int quantite, double cours, int ligneExcel) {
            this.date       = date;
            this.isAchat    = isAchat;
            this.titre      = titre;
            this.quantite   = quantite;
            this.cours      = cours;
            this.ligneExcel = ligneExcel;
        }
    }

    // ── Point d'entree principal ─────────────────────────────────────────

    public ImportResult importerJournal(File fichier, int utilisateurId) throws IOException, SQLException {
        List<LigneJournal> lignes = extraireLignes(fichier);

        // Tri par date reelle croissante — l'ordre d'apparition dans le
        // fichier n'est pas garanti chronologique (ex: un bloc vente 2020
        // peut se trouver avant OU apres un bloc achat 2025 selon le
        // fichier). Le moteur de portefeuille (PMA, quantite) doit rejouer
        // les operations dans l'ordre reel du temps pour rester coherent.
        lignes.sort(Comparator.comparing(l -> l.date));

        return executerLignes(lignes, utilisateurId);
    }

    // ── Extraction depuis le fichier Excel ───────────────────────────────

    private List<LigneJournal> extraireLignes(File fichier) throws IOException {
        try {
            return extraireDepuisWorkbook(fichier);
        } catch (Exception e1) {
            System.out.println("[ImportJournal] Echec lecture Excel moderne (" + e1.getMessage()
                    + ") - tentative BIFF ancien (Excel 2.x/3.x/4.x)...");
            try {
                return extraireDepuisBiffAncien(fichier);
            } catch (Exception e2) {
                System.out.println("[ImportJournal] Echec lecture BIFF ancien (" + e2.getMessage()
                        + ") - tentative CSV/texte...");
                return extraireDepuisTexte(fichier);
            }
        }
    }

    /**
     * Lit un flux BIFF brut (Excel 2.x/3.x/4.x, sans conteneur OLE2) — format
     * legacy que certains systemes bancaires/courtage anciens generent encore
     * (constate sur les exports Amen Invest). WorkbookFactory ne le reconnait
     * pas (ni OLE2, ni ZIP), donc on passe par OldExcelExtractor qui sait lire
     * ce format de bas niveau.
     */
    /**
     * Lit un flux BIFF brut (Excel 2.x/3.x/4.x, sans conteneur OLE2). Pour ce
     * format ancien, OldExcelExtractor ne preserve PAS la structure
     * ligne/colonne (constate : quasiment aucune tabulation dans le texte
     * extrait) — chaque cellule finit sur sa propre ligne, dans l'ordre
     * sequentiel du fichier, sans separateur entre les colonnes d'une meme
     * ligne logique.
     *
     * On reconstruit donc les lignes de donnees par un scan structurel :
     * une cellule TEXTE immediatement suivie de 2 cellules NUMERIQUES est
     * traitee comme (Titre, Quantite, Cours) — peu importe combien de
     * cellules numeriques suivent ensuite (C.Couru, Brut, CTB...), elles
     * sont ignorees automatiquement car elles ne matchent pas ce motif.
     */
    private List<LigneJournal> extraireDepuisBiffAncien(File fichier) throws IOException {
        String texte;
        try (org.apache.poi.hssf.extractor.OldExcelExtractor extractor =
                     new org.apache.poi.hssf.extractor.OldExcelExtractor(fichier)) {
            texte = extractor.getText();
        }
        return parserLignesDepuisCellulesSequentielles(texte);
    }

    private static final Set<String> MOTS_ENTETE_A_IGNORER = Set.of(
            "TITRE", "QUANTITÉ", "QUANTITE", "COURS", "C. COURU", "C.COURU",
            "BRUT", "CTB", "TVA", "RUS", "COURTAGE", "NET"
    );

    private List<LigneJournal> parserLignesDepuisCellulesSequentielles(String texte) {
        List<LigneJournal> lignes = new ArrayList<>();
        String[] cellules = texte.split("\r?\n");

        LocalDate blocDate = null;
        Boolean   blocIsAchat = null;

        for (int i = 0; i < cellules.length; i++) {
            String cellule = normaliserEspaces(cellules[i]);
            if (cellule == null || cellule.isBlank()) continue;

            // Detection d'un en-tete de bloc — la phrase entiere tient sur
            // une seule cellule/ligne, matchable directement.
            Matcher m = BLOC_HEADER_PATTERN.matcher(cellule);
            if (m.find()) {
                blocDate    = LocalDate.parse(m.group(1), DATE_FMT);
                blocIsAchat = m.group(2).equalsIgnoreCase("achat");
                continue;
            }

            if (blocDate == null || blocIsAchat == null) continue;
            if (MOTS_ENTETE_A_IGNORER.contains(cellule.toUpperCase())) continue;

            // Motif : cellule texte (non numerique) suivie de 2 cellules
            // numeriques → (Titre, Quantite, Cours)
            if (estNumerique(cellule)) continue; // pas un titre candidat
            if (i + 2 >= cellules.length) continue;

            String candidatQte    = normaliserEspaces(cellules[i + 1]);
            String candidatCours  = normaliserEspaces(cellules[i + 2]);
            Double quantite = parseNumeric(candidatQte);
            Double cours     = parseNumeric(candidatCours);

            if (quantite == null || cours == null) continue;

            lignes.add(new LigneJournal(blocDate, blocIsAchat, cellule,
                    quantite.intValue(), cours, i + 1));

            // On saute les 2 cellules qu'on vient de consommer — les
            // cellules numeriques suivantes (C.Couru, Brut, CTB...) seront
            // ignorees naturellement au prochain tour (elles echouent au
            // test "!estNumerique").
            i += 2;
        }

        return lignes;
    }

    private boolean estNumerique(String s) {
        return parseNumeric(s) != null;
    }

    private List<LigneJournal> extraireDepuisWorkbook(File fichier) throws IOException {
        List<LigneJournal> lignes = new ArrayList<>();
        try (FileInputStream fis = new FileInputStream(fichier);
             Workbook wb = WorkbookFactory.create(fis)) {

            Sheet sheet = wb.getSheetAt(0);
            LocalDate blocDate = null;
            Boolean   blocIsAchat = null;

            for (Row row : sheet) {
                String texteC0 = getCellText(row, 0);
                String texteLignePleine = getTexteLigneComplete(row);

                Matcher m = BLOC_HEADER_PATTERN.matcher(texteLignePleine);
                if (m.find()) {
                    blocDate    = LocalDate.parse(m.group(1), DATE_FMT);
                    blocIsAchat = m.group(2).equalsIgnoreCase("achat");
                    continue;
                }

                if ("Titre".equals(texteC0)) continue;
                if (blocDate == null || blocIsAchat == null) continue;
                if (texteC0 == null || texteC0.isBlank()) continue;

                Double quantite = getCellNumeric(row, 1);
                Double cours    = getCellNumeric(row, 2);
                if (quantite == null || cours == null) continue;

                lignes.add(new LigneJournal(blocDate, blocIsAchat, texteC0,
                        quantite.intValue(), cours, row.getRowNum() + 1));
            }
        }
        return lignes;
    }

    /**
     * Fallback quand le fichier n'est pas un vrai classeur Excel (souvent
     * un CSV ou export HTML sauvegarde avec l'extension .xls par erreur —
     * cas frequent apres une re-sauvegarde via WPS/LibreOffice).
     */
    private List<LigneJournal> extraireDepuisTexte(File fichier) throws IOException {
        String contenu = new String(java.nio.file.Files.readAllBytes(fichier.toPath()),
                java.nio.charset.StandardCharsets.UTF_8);

        if (contenu.trim().toLowerCase().startsWith("<html")
                || contenu.toLowerCase().contains("<table")) {
            return extraireDepuisHtml(contenu);
        }
        return extraireDepuisCsv(contenu);
    }

    private List<LigneJournal> extraireDepuisCsv(String contenu) {
        String separateur = contenu.contains(";") ? ";" : ",";
        return parserLignesDepuisTexte(contenu, separateur);
    }

    private List<LigneJournal> parserLignesDepuisTexte(String contenu, String separateur) {
        List<LigneJournal> lignes = new ArrayList<>();
        String[] lignesTexte = contenu.split("\r?\n");

        LocalDate blocDate = null;
        Boolean   blocIsAchat = null;

        for (int i = 0; i < lignesTexte.length; i++) {
            String ligne = normaliserEspaces(lignesTexte[i]);

            Matcher m = BLOC_HEADER_PATTERN.matcher(ligne);
            if (m.find()) {
                blocDate    = LocalDate.parse(m.group(1), DATE_FMT);
                blocIsAchat = m.group(2).equalsIgnoreCase("achat");
                continue;
            }

            String[] cols = ligne.split(java.util.regex.Pattern.quote(separateur), -1);
            if (cols.length < 3) continue;
            if ("Titre".equalsIgnoreCase(cols[0].trim())) continue;
            if (blocDate == null || blocIsAchat == null) continue;

            String titre = normaliserEspaces(cols[0].trim());
            if (titre == null || titre.isBlank()) continue;

            Double quantite = parseNumeric(cols[1]);
            Double cours    = parseNumeric(cols[2]);
            if (quantite == null || cours == null) continue;

            lignes.add(new LigneJournal(blocDate, blocIsAchat, titre,
                    quantite.intValue(), cours, i + 1));
        }
        return lignes;
    }

    private List<LigneJournal> extraireDepuisHtml(String contenu) {
        List<LigneJournal> lignes = new ArrayList<>();
        org.jsoup.nodes.Document doc = org.jsoup.Jsoup.parse(contenu);

        String textePage = normaliserEspaces(doc.text());
        LocalDate blocDate = null;
        Boolean   blocIsAchat = null;
        Matcher m = BLOC_HEADER_PATTERN.matcher(textePage);
        if (m.find()) {
            blocDate    = LocalDate.parse(m.group(1), DATE_FMT);
            blocIsAchat = m.group(2).equalsIgnoreCase("achat");
        }
        if (blocDate == null || blocIsAchat == null) return lignes;

        for (org.jsoup.nodes.Element table : doc.select("table")) {
            for (org.jsoup.nodes.Element row : table.select("tr")) {
                org.jsoup.select.Elements cells = row.select("td");
                if (cells.size() < 3) continue;

                String titre = normaliserEspaces(cells.get(0).text().trim());
                if (titre == null || titre.isBlank() || "Titre".equalsIgnoreCase(titre)) continue;

                Double quantite = parseNumeric(cells.get(1).text());
                Double cours    = parseNumeric(cells.get(2).text());
                if (quantite == null || cours == null) continue;

                lignes.add(new LigneJournal(blocDate, blocIsAchat, titre,
                        quantite.intValue(), cours, 0));
            }
        }
        return lignes;
    }

    private Double parseNumeric(String raw) {
        if (raw == null) return null;
        try {
            return Double.parseDouble(raw.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String normaliserEspaces(String texte) {
        if (texte == null) return null;
        return texte
                .replace('\u00A0', ' ')
                .replace('\u2007', ' ')
                .replace('\u202F', ' ')
                .replaceAll("\\s+", " ")
                .trim();
    }
    private String getTexteLigneComplete(Row row) {
        StringBuilder sb = new StringBuilder();
        for (Cell c : row) {
            String v = getCellText(row, c.getColumnIndex());
            if (v != null) sb.append(v).append(" ");
        }
        return normaliserEspaces(sb.toString());
    }

    private String getCellText(Row row, int colIndex) {
        if (row == null) return null;
        Cell cell = row.getCell(colIndex);
        if (cell == null) return null;
        String texte = switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue().trim();
            case NUMERIC -> String.valueOf(cell.getNumericCellValue());
            default -> null;
        };
        return normaliserEspaces(texte);
    }

    private Double getCellNumeric(Row row, int colIndex) {
        if (row == null) return null;
        Cell cell = row.getCell(colIndex);
        if (cell == null) return null;
        try {
            if (cell.getCellType() == CellType.NUMERIC) {
                return cell.getNumericCellValue();
            }
            if (cell.getCellType() == CellType.STRING) {
                return Double.parseDouble(cell.getStringCellValue().trim().replace(',', '.'));
            }
        } catch (Exception ignored) {}
        return null;
    }

    // ── Execution des transactions ───────────────────────────────────────

    private ImportResult executerLignes(List<LigneJournal> lignes, int utilisateurId) {
        int importes = 0;
        int titresNonReconnus = 0;
        int actionsNonImportees = 0;
        int erreurs = 0;
        List<String> details = new ArrayList<>();

        for (LigneJournal l : lignes) {
            String titreNettoye = l.titre.replace(".", "").trim().toUpperCase();

            BvmtDictionary.TitreBVMT titre = BvmtDictionary.getByNomApprox(titreNettoye);
            if (titre == null) {
                titresNonReconnus++;
                details.add("Ligne " + l.ligneExcel + " — Titre non reconnu : \"" + l.titre + "\"");
                continue;
            }

            Integer actionId = getActionIdByIsin(titre.isin);
            if (actionId == null) {
                actionsNonImportees++;
                details.add("Ligne " + l.ligneExcel + " — " + titre.mnemo
                        + " (" + titre.nomBvmt + ") pas encore importe dans la base — importez-le d'abord.");
                continue;
            }

            try {
                LocalDateTime dateHeure = l.date.atStartOfDay();
                if (l.isAchat) {
                    serviceTransaction.executerAchat(actionId, utilisateurId, l.quantite, l.cours,
                            "Import journal — " + l.date, dateHeure);
                } else {
                    serviceTransaction.executerVente(actionId, utilisateurId, l.quantite, l.cours,
                            "Import journal — " + l.date, dateHeure);
                }
                importes++;
                details.add("Ligne " + l.ligneExcel + " — " + (l.isAchat ? "Achat" : "Vente")
                        + " " + titre.mnemo + " x" + l.quantite + " @ " + l.cours + " le " + l.date);
            } catch (IllegalArgumentException e) {
                erreurs++;
                details.add("Ligne " + l.ligneExcel + " — " + titre.mnemo + " : " + e.getMessage());
            } catch (SQLException e) {
                erreurs++;
                details.add("Ligne " + l.ligneExcel + " — Erreur SQL : " + e.getMessage());
            }
        }

        return new ImportResult(lignes.size(), importes, titresNonReconnus,
                actionsNonImportees, erreurs, details);
    }

    private Integer getActionIdByIsin(String isin) {
        String req = "SELECT id FROM action WHERE isin = ?";
        try {
            PreparedStatement pst = cnx.prepareStatement(req);
            pst.setString(1, isin);
            ResultSet rs = pst.executeQuery();
            if (rs.next()) return rs.getInt("id");
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return null;
    }

}