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
import java.util.Locale;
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

    /**
     * Phrase d'en-tête d'un bloc : « …en bourse du 25/06/2026 les Opérations de vente… ».
     * Tolérante aux accents mal décodés (« Op?rations », « OpÃ©rations ») et aux
     * apostrophes typographiques (« d’achat »), fréquents dans les exports texte.
     */
    private static final Pattern BLOC_HEADER_PATTERN = Pattern.compile(
            "en\\s+bourse\\s+du\\s+(\\d{2}/\\d{2}/\\d{4}).*?Op\\S{0,3}rations\\s+d\\S{0,2}\\s*(achat|vente)",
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
        // 1. Lecteur BIFF 2/3/4 maison : il récupère AUSSI les nombres.
        //    OldExcelExtractor (POI) ne lit pas les enregistrements numériques
        //    du format Excel 2.x (INTEGER 0x0002 / NUMBER 0x0003) : il ne
        //    restait que les textes, donc aucune ligne « Titre, Quantité, Cours ».
        TreeMap<Integer, TreeMap<Integer, Object>> grille = lireGrilleBiffAncien(fichier);
        if (!grille.isEmpty()) {
            List<LigneJournal> lignes = parserGrille(grille);
            System.out.println("[ImportJournal] Lecture BIFF ancien : " + grille.size()
                    + " ligne(s) Excel, " + lignes.size() + " opération(s) trouvée(s).");
            return lignes;
        }
        // 2. Ancien chemin, conservé en secours
        String texte;
        try (org.apache.poi.hssf.extractor.OldExcelExtractor extractor =
                     new org.apache.poi.hssf.extractor.OldExcelExtractor(fichier)) {
            texte = extractor.getText();
        }
        return parserLignesDepuisCellulesSequentielles(texte);
    }

    /**
     * Lit les cellules d'un fichier Excel 2.x / 3.x / 4.x (flux BIFF brut, sans
     * conteneur OLE2) : texte, nombres (INTEGER, NUMBER, RK) et résultats de
     * formules. Renvoie ligne → (colonne → valeur), première feuille seulement.
     */
    private TreeMap<Integer, TreeMap<Integer, Object>> lireGrilleBiffAncien(File fichier) throws IOException {
        byte[] b = java.nio.file.Files.readAllBytes(fichier.toPath());
        TreeMap<Integer, TreeMap<Integer, Object>> grille = new TreeMap<>();
        if (b.length < 4) return grille;
        int premier = u16(b, 0);
        if (premier != 0x0009 && premier != 0x0209 && premier != 0x0409) return grille; // pas un BIFF 2/3/4

        java.nio.charset.Charset cs = java.nio.charset.Charset.forName("windows-1252");
        int pos = 0;
        boolean dansFeuille = false;
        while (pos + 4 <= b.length) {
            int sid = u16(b, pos), len = u16(b, pos + 2), d = pos + 4;
            if (d + len > b.length) break;
            try {
                switch (sid) {
                    case 0x0009, 0x0209, 0x0409 -> dansFeuille = true;                       // BOF
                    case 0x000A -> { if (dansFeuille && !grille.isEmpty()) return grille; }   // EOF
                    case 0x0042 -> cs = charsetDepuisCodePage(u16(b, d), cs);                // CODEPAGE
                    case 0x0002 -> mettre(grille, b, d, (double) u16(b, d + 7));             // INTEGER (BIFF2)
                    case 0x0003, 0x0006 -> mettre(grille, b, d, java.nio.ByteBuffer.wrap(b, d + 7, 8)
                            .order(java.nio.ByteOrder.LITTLE_ENDIAN).getDouble());          // NUMBER / FORMULA (BIFF2)
                    case 0x0004 -> {                                                          // LABEL (BIFF2)
                        int n = b[d + 7] & 0xFF;
                        mettre(grille, b, d, new String(b, d + 8, Math.min(n, len - 8), cs));
                    }
                    case 0x0203 -> mettre(grille, b, d, java.nio.ByteBuffer.wrap(b, d + 6, 8)
                            .order(java.nio.ByteOrder.LITTLE_ENDIAN).getDouble());          // NUMBER (BIFF3/4)
                    case 0x0206, 0x0406 -> {                                                  // FORMULA (BIFF3/4)
                        if (u16(b, d + 12) != 0xFFFF) mettre(grille, b, d, java.nio.ByteBuffer.wrap(b, d + 6, 8)
                                .order(java.nio.ByteOrder.LITTLE_ENDIAN).getDouble());
                    }
                    case 0x0204 -> {                                                          // LABEL (BIFF3/4)
                        int n = u16(b, d + 6);
                        mettre(grille, b, d, new String(b, d + 8, Math.min(n, len - 8), cs));
                    }
                    case 0x027E -> mettre(grille, b, d, rk(java.nio.ByteBuffer.wrap(b, d + 6, 4)
                            .order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt()));            // RK (BIFF3/4)
                    default -> { }
                }
            } catch (RuntimeException ignored) {
                // enregistrement tronqué ou inattendu : on passe au suivant
            }
            pos = d + len;
        }
        return grille;
    }

    private static int u16(byte[] b, int i) {
        return (b[i] & 0xFF) | ((b[i + 1] & 0xFF) << 8);
    }

    private static void mettre(TreeMap<Integer, TreeMap<Integer, Object>> g, byte[] b, int d, Object v) {
        g.computeIfAbsent(u16(b, d), k -> new TreeMap<>()).put(u16(b, d + 2), v);
    }

    private static double rk(int rk) {
        double v = (rk & 0x02) != 0
                ? (double) (rk >> 2)
                : Double.longBitsToDouble(((long) (rk & 0xFFFFFFFC)) << 32);
        return (rk & 0x01) != 0 ? v / 100.0 : v;
    }

    private static java.nio.charset.Charset charsetDepuisCodePage(int cp, java.nio.charset.Charset defaut) {
        try {
            return switch (cp) {
                case 1200 -> java.nio.charset.StandardCharsets.UTF_16LE;
                case 437 -> java.nio.charset.Charset.forName("IBM437");
                case 850 -> java.nio.charset.Charset.forName("IBM850");
                case 32768, 10000 -> java.nio.charset.Charset.forName("x-MacRoman");
                default -> (cp >= 874 && cp <= 1258) ? java.nio.charset.Charset.forName("windows-" + cp) : defaut;
            };
        } catch (Exception e) {
            return defaut;
        }
    }

    /** Même logique que la lecture d'un classeur : en-tête de bloc, puis lignes Titre / Quantité / Cours. */
    private List<LigneJournal> parserGrille(TreeMap<Integer, TreeMap<Integer, Object>> grille) {
        List<LigneJournal> lignes = new ArrayList<>();
        LocalDate blocDate = null;
        Boolean   blocIsAchat = null;

        for (Map.Entry<Integer, TreeMap<Integer, Object>> e : grille.entrySet()) {
            TreeMap<Integer, Object> cells = e.getValue();
            StringBuilder sb = new StringBuilder();
            for (Object v : cells.values()) sb.append(v).append(' ');
            String texteLigne = normaliserEspaces(sb.toString());

            Matcher m = BLOC_HEADER_PATTERN.matcher(texteLigne);
            if (m.find()) {
                blocDate    = LocalDate.parse(m.group(1), DATE_FMT);
                blocIsAchat = m.group(2).equalsIgnoreCase("achat");
                continue;
            }
            if (blocDate == null || blocIsAchat == null) continue;

            Object c0 = cells.get(0);
            if (!(c0 instanceof String)) continue;
            String titre = normaliserEspaces((String) c0);
            if (titre == null || titre.isBlank() || MOTS_ENTETE_A_IGNORER.contains(titre.toUpperCase())) continue;

            Double quantite = enNombre(cells.get(1));
            Double cours    = enNombre(cells.get(2));
            if (quantite == null || cours == null) {
                System.out.println("[ImportJournal] Ligne " + (e.getKey() + 1)
                        + " ignorée (quantité ou cours illisible) : " + texteLigne);
                continue;
            }
            lignes.add(new LigneJournal(blocDate, blocIsAchat, titre, quantite.intValue(), cours, e.getKey() + 1));
        }
        return lignes;
    }

    private Double enNombre(Object v) {
        if (v instanceof Double dv) return dv;
        return v == null ? null : parseNumeric(v.toString());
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
     * Fallback quand le fichier n'est pas un vrai classeur Excel. Les logiciels
     * de back-office des intermédiaires exportent souvent un fichier TEXTE ou
     * HTML avec l'extension .xls (Excel l'ouvre sans rien dire, mais POI le
     * refuse : « unsupported file type: UNKNOWN »). On détecte l'encodage
     * (UTF-16 avec ou sans BOM, UTF-8, Windows-1252) puis le format.
     */
    private List<LigneJournal> extraireDepuisTexte(File fichier) throws IOException {
        byte[] octets = java.nio.file.Files.readAllBytes(fichier.toPath());
        String contenu = decoder(octets);
        String debut = contenu.stripLeading().toLowerCase(Locale.ROOT);

        List<LigneJournal> lignes;
        String format;
        if (debut.startsWith("<") && (contenu.toLowerCase(Locale.ROOT).contains("<table")
                || contenu.toLowerCase(Locale.ROOT).contains("<tr"))) {
            format = "HTML";
            lignes = extraireDepuisHtml(contenu);
        } else {
            String sep = detecterSeparateur(contenu);
            format = "texte (séparateur " + ("\t".equals(sep) ? "tabulation" : "« " + sep + " »") + ")";
            lignes = parserLignesDepuisTexte(contenu, sep);
        }
        System.out.println("[ImportJournal] Lecture comme fichier " + format + " : "
                + lignes.size() + " ligne(s) trouvée(s).");
        return lignes;
    }

    /** UTF-16 (BOM ou octets nuls), UTF-8 (BOM ou valide), sinon Windows-1252. */
    private String decoder(byte[] b) {
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE)
            return new String(b, 2, b.length - 2, java.nio.charset.StandardCharsets.UTF_16LE);
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF)
            return new String(b, 2, b.length - 2, java.nio.charset.StandardCharsets.UTF_16BE);
        if (b.length >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF)
            return new String(b, 3, b.length - 3, java.nio.charset.StandardCharsets.UTF_8);
        // UTF-16 sans BOM : beaucoup d'octets nuls une position sur deux
        int nulsPairs = 0, nulsImpairs = 0, n = Math.min(b.length, 400);
        for (int i = 0; i < n; i++) if (b[i] == 0) { if (i % 2 == 0) nulsPairs++; else nulsImpairs++; }
        if (nulsImpairs > n / 4) return new String(b, java.nio.charset.StandardCharsets.UTF_16LE);
        if (nulsPairs > n / 4)   return new String(b, java.nio.charset.StandardCharsets.UTF_16BE);
        try {
            return java.nio.charset.StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(b)).toString();
        } catch (java.nio.charset.CharacterCodingException e) {
            return new String(b, java.nio.charset.Charset.forName("windows-1252"));
        }
    }

    /** Tabulation, point-virgule ou virgule : celui qui revient le plus souvent. */
    private String detecterSeparateur(String contenu) {
        long tab = contenu.chars().filter(c -> c == '\t').count();
        long pv  = contenu.chars().filter(c -> c == ';').count();
        long v   = contenu.chars().filter(c -> c == ',').count();
        if (tab >= pv && tab >= v && tab > 0) return "\t";
        if (pv >= v && pv > 0) return ";";
        return ",";
    }

    private List<LigneJournal> extraireDepuisCsv(String contenu) {
        return parserLignesDepuisTexte(contenu, detecterSeparateur(contenu));
    }

    private List<LigneJournal> parserLignesDepuisTexte(String contenu, String separateur) {
        List<LigneJournal> lignes = new ArrayList<>();
        String[] lignesTexte = contenu.split("\r?\n|\r");

        LocalDate blocDate = null;
        Boolean   blocIsAchat = null;

        for (int i = 0; i < lignesTexte.length; i++) {
            String brute = lignesTexte[i];
            String ligne = normaliserEspaces(brute.replace(separateur, " "));

            Matcher m = BLOC_HEADER_PATTERN.matcher(ligne);
            if (m.find()) {
                blocDate    = LocalDate.parse(m.group(1), DATE_FMT);
                blocIsAchat = m.group(2).equalsIgnoreCase("achat");
                continue;
            }
            if (blocDate == null || blocIsAchat == null) continue;

            // Colonnes non vides, dans l'ordre : Titre, Quantité, Cours
            List<String> cols = new ArrayList<>();
            for (String c : brute.split(java.util.regex.Pattern.quote(separateur), -1)) {
                String t = normaliserEspaces(c.replace("\"", ""));
                if (t != null && !t.isBlank()) cols.add(t);
            }
            if (cols.size() < 3) continue;
            String titre = cols.get(0);
            if (MOTS_ENTETE_A_IGNORER.contains(titre.toUpperCase()) || parseNumeric(titre) != null) continue;

            Double quantite = parseNumeric(cols.get(1));
            Double cours    = parseNumeric(cols.get(2));
            if (quantite == null || cours == null) {
                System.out.println("[ImportJournal] Ligne " + (i + 1) + " ignorée (quantité ou cours illisible) : " + brute.trim());
                continue;
            }
            lignes.add(new LigneJournal(blocDate, blocIsAchat, titre, quantite.intValue(), cours, i + 1));
        }
        return lignes;
    }

    /**
     * HTML : on parcourt toutes les lignes de tableau (et les paragraphes) dans
     * l'ordre du document, pour gérer plusieurs blocs (vente puis achat…) avec
     * leur propre date.
     */
    private List<LigneJournal> extraireDepuisHtml(String contenu) {
        List<LigneJournal> lignes = new ArrayList<>();
        org.jsoup.nodes.Document doc = org.jsoup.Jsoup.parse(contenu);

        LocalDate blocDate = null;
        Boolean   blocIsAchat = null;
        int numero = 0;

        for (org.jsoup.nodes.Element el : doc.select("tr, p, div:not(:has(tr, p, div))")) {
            numero++;
            String texte = normaliserEspaces(el.text());
            if (texte == null || texte.isBlank()) continue;

            Matcher m = BLOC_HEADER_PATTERN.matcher(texte);
            if (m.find()) {
                blocDate    = LocalDate.parse(m.group(1), DATE_FMT);
                blocIsAchat = m.group(2).equalsIgnoreCase("achat");
                continue;
            }
            if (!"tr".equals(el.tagName()) || blocDate == null || blocIsAchat == null) continue;

            List<String> cols = new ArrayList<>();
            for (org.jsoup.nodes.Element td : el.select("td, th")) {
                String t = normaliserEspaces(td.text());
                if (t != null && !t.isBlank()) cols.add(t);
            }
            if (cols.size() < 3) continue;
            String titre = cols.get(0);
            if (MOTS_ENTETE_A_IGNORER.contains(titre.toUpperCase()) || parseNumeric(titre) != null) continue;

            Double quantite = parseNumeric(cols.get(1));
            Double cours    = parseNumeric(cols.get(2));
            if (quantite == null || cours == null) {
                System.out.println("[ImportJournal] Ligne HTML ignorée (quantité ou cours illisible) : " + texte);
                continue;
            }
            lignes.add(new LigneJournal(blocDate, blocIsAchat, titre, quantite.intValue(), cours, numero));
        }
        return lignes;
    }

    /**
     * Nombres au format français ou anglais : « 10 000 », « 10.000,500 »,
     * « 4,320 », « 4.32 », espaces insécables compris.
     */
    private Double parseNumeric(String raw) {
        if (raw == null) return null;
        String s = raw.replace('\u00A0', ' ').replace('\u202F', ' ').replace(" ", "").trim();
        if (s.isEmpty() || !s.matches("-?[0-9.,]+")) return null;
        int virgule = s.lastIndexOf(','), point = s.lastIndexOf('.');
        if (virgule >= 0 && point >= 0) {
            // le dernier des deux est le séparateur décimal
            s = virgule > point ? s.replace(".", "").replace(',', '.') : s.replace(",", "");
        } else if (virgule >= 0) {
            s = s.replace(',', '.');
        }
        try {
            return Double.parseDouble(s);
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