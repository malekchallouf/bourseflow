package Services;

import Entities.Action;
import Entities.Portefeuille;
import Utils.MyDatabase;
import Utils.BvmtDictionary;
import Utils.IsinDictionary;

import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Import CSV du portefeuille depuis le fichier exporté par la banque.
 *
 * En-tête attendu (flexible sur l'ordre et la casse) :
 *   TITRES DE PLACEMENT | QTÉ | CMP | MONTANT INVESTI | QP % |
 *   COURS MARCHÉ | VALORISATION | BUDGET | RESULTAT LATENT | LATENT % |
 *   PROVISIONS 2025 | PROVISIONS NETTES | RESULTAT CONCRÉTISÉ |
 *   DIVIDENDE | RESULTAT COMPTABLE
 *
 * Colonnes utilisées pour l'import :
 *   - TITRES DE PLACEMENT → nom de l'action (recherche par nom en BDD)
 *   - QTÉ                 → quantite
 *   - CMP                 → prix_moyen_achat (PMA)
 *   - MONTANT INVESTI     → valeur_totale_investie
 *   - PROVISIONS 2025     → provision_n_moins_1 (ou l'année détectée dans le header)
 *
 * Colonnes ignorées (calculées automatiquement par l'app) :
 *   QP%, COURS MARCHÉ, VALORISATION, BUDGET, RÉSULTAT LATENT,
 *   LATENT%, PROVISIONS NETTES, RÉSULTAT CONCRÉTISÉ, DIVIDENDE,
 *   RÉSULTAT COMPTABLE
 */
public class ServiceImportCSV {

    Connection cnx;

    public ServiceImportCSV() {
        cnx = MyDatabase.getInstance().getCnx();
    }

    // ── Résultat de l'import ─────────────────────────────────────────────

    public static class ImportResult {
        public int total;
        public int importes;
        public int misAJour;
        public int ignoresInconnus;
        public List<String> details = new ArrayList<>();
        public List<String> erreurs = new ArrayList<>();

        @Override
        public String toString() {
            return String.format(
                    "Import terminé : %d lignes | %d créées | %d mises à jour | %d inconnues",
                    total, importes, misAJour, ignoresInconnus);
        }
    }

    // ── Ligne parsée depuis le CSV ────────────────────────────────────────

    public static class LignePortefeuille {
        public String titre;
        public int    quantite;
        public double pma;
        public double montantInvesti;
        public double provision;
        public int    ligneNum;
    }

    // ── Point d'entrée principal ──────────────────────────────────────────

    /**
     * Importe le CSV du portefeuille bancaire.
     * Crée les actions manquantes et met à jour ou crée les positions.
     *
     * @param csvFile       fichier CSV exporté par la banque
     * @param modeCreation  true = crée les actions inconnues, false = ignore
     */
    public ImportResult importerPortefeuille(File csvFile,
                                             boolean modeCreation) throws IOException, SQLException {
        ImportResult result = new ImportResult();
        List<LignePortefeuille> lignes = parserCSV(csvFile);
        result.total = lignes.size();

        for (LignePortefeuille ligne : lignes) {
            try {
                Integer actionId = trouverActionIdParNom(ligne.titre);

                if (actionId == null) {
                    if (modeCreation) {
                        actionId = creerAction(ligne.titre);
                        result.details.add("Créé action : " + ligne.titre);
                    } else {
                        result.ignoresInconnus++;
                        result.details.add("Inconnu ignoré : " + ligne.titre
                                + " (ajouter manuellement ou activer la création auto)");
                        continue;
                    }
                }

                // Vérifier si une position existe déjà
                Portefeuille existant = getPortefeuilleByActionId(actionId);

                if (existant == null) {
                    // Créer la position
                    creerPosition(actionId, ligne.quantite, ligne.pma,
                            ligne.montantInvesti, ligne.provision);
                    result.importes++;
                    result.details.add("✓ Créé : " + ligne.titre
                            + " | Qté=" + ligne.quantite
                            + " | PMA=" + String.format("%.4f", ligne.pma)
                            + " | Prov=" + String.format("%.2f", ligne.provision));
                } else {
                    // Mettre à jour la position existante
                    majPosition(existant.getId(), ligne.quantite, ligne.pma,
                            ligne.montantInvesti, ligne.provision);
                    result.misAJour++;
                    result.details.add("↻ MAJ : " + ligne.titre
                            + " | Qté=" + ligne.quantite
                            + " | PMA=" + String.format("%.4f", ligne.pma));
                }

            } catch (Exception e) {
                result.erreurs.add("Ligne " + ligne.ligneNum + " (" + ligne.titre
                        + ") → " + e.getMessage());
            }
        }

        return result;
    }

    // ── Parser CSV ────────────────────────────────────────────────────────

    /**
     * Parse le CSV avec détection automatique du séparateur et de l'encodage.
     * Reconnaît les en-têtes de façon flexible (insensible à la casse,
     * aux espaces, aux accents).
     */
    private List<LignePortefeuille> parserCSV(File file) throws IOException {
        List<LignePortefeuille> lignes = new ArrayList<>();

        // Détecter l'encodage
        Charset charset = detecterEncodage(file);

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), charset))) {

            String headerLine = reader.readLine();
            if (headerLine == null) return lignes;

            // Détecter le séparateur
            char sep = headerLine.contains(";") ? ';' : ',';

            // Parser les colonnes du header
            String[] headers = splitCSV(headerLine, sep);
            int colTitre    = -1;
            int colQte      = -1;
            int colPma      = -1;
            int colMontant  = -1;
            int colProvision= -1;

            for (int i = 0; i < headers.length; i++) {
                String h = normaliserHeader(headers[i]);
                if (h.contains("TITRE") || h.contains("PLACEMENT") || h.contains("VALEUR"))
                    colTitre    = i;
                else if ((h.equals("QTE") || h.equals("QT") || h.contains("QUANT")) && colQte < 0)
                    colQte      = i;
                else if (h.contains("CMP") || h.contains("PMA") || h.contains("MOYEN"))
                    colPma      = i;
                else if (h.contains("MONTANT") && h.contains("INVESTI"))
                    colMontant  = i;
                else if (h.contains("PROVISION") && !h.contains("NETTE") && !h.contains("NET"))
                    colProvision= i;
            }

            if (colTitre < 0 || colQte < 0 || colPma < 0) {
                throw new IOException("En-tête CSV non reconnu. Colonnes trouvées : "
                        + String.join(", ", headers));
            }

            // Parser les lignes de données
            String line;
            int numLigne = 2;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    numLigne++;
                    continue;
                }

                String[] cells = splitCSV(line, sep);
                if (cells.length < Math.max(colTitre, Math.max(colQte, colPma)) + 1) {
                    numLigne++;
                    continue;
                }

                String titre = cells[colTitre].trim().replaceAll("\"", "");
                if (titre.isEmpty()) {
                    numLigne++;
                    continue;
                }

                try {
                    LignePortefeuille l = new LignePortefeuille();
                    l.ligneNum      = numLigne;
                    l.titre         = titre;
                    l.quantite      = (int) parseNombre(cells[colQte]);
                    l.pma           = parseNombre(cells[colPma]);
                    l.montantInvesti= colMontant >= 0 && colMontant < cells.length
                            ? parseNombre(cells[colMontant])
                            : l.quantite * l.pma;
                    l.provision     = colProvision >= 0 && colProvision < cells.length
                            ? parseNombre(cells[colProvision])
                            : 0.0;

                    if (l.quantite > 0 && l.pma > 0) {
                        lignes.add(l);
                    }
                } catch (NumberFormatException e) {
                    // Ligne de total ou de séparateur — ignorer
                }
                numLigne++;
            }
        }

        return lignes;
    }

    // ── Helpers de parsing ────────────────────────────────────────────────

    private String normaliserHeader(String h) {
        return h.trim()
                .toUpperCase()
                .replaceAll("\"", "")
                .replaceAll("[éèêë]", "E")
                .replaceAll("[àâ]", "A")
                .replaceAll("[îï]", "I")
                .replaceAll("[ôö]", "O")
                .replaceAll("[ùûü]", "U")
                .replaceAll("[ç]", "C")
                .replaceAll("[^A-Z0-9]", "");
    }

    private double parseNombre(String s) {
        if (s == null) return 0.0;
        // Nettoyage : guillemets, espaces, séparateurs de milliers
        s = s.trim()
                .replaceAll("\"", "")
                .replaceAll("\u00a0", "")   // espace insécable
                .replaceAll("\\s", "");

        // Format français : 1 234,56 → 1234.56
        if (s.matches(".*\\d,\\d.*") && !s.matches(".*\\d\\.\\d.*")) {
            s = s.replaceAll("\\.", "").replace(',', '.');
        } else {
            // Format anglais : 1,234.56 → 1234.56
            s = s.replaceAll(",", "");
        }
        return s.isEmpty() ? 0.0 : Double.parseDouble(s);
    }

    private String[] splitCSV(String line, char sep) {
        List<String> parts = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean inQuote = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                inQuote = !inQuote;
            } else if (c == sep && !inQuote) {
                parts.add(sb.toString());
                sb.setLength(0);
            } else {
                sb.append(c);
            }
        }
        parts.add(sb.toString());
        return parts.toArray(new String[0]);
    }

    private Charset detecterEncodage(File file) {
        // Tenter UTF-8-BOM, UTF-8, Latin-1
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] bom = new byte[3];
            if (fis.read(bom) >= 3 && bom[0] == (byte) 0xEF
                    && bom[1] == (byte) 0xBB && bom[2] == (byte) 0xBF) {
                return StandardCharsets.UTF_8;
            }
        } catch (IOException ignored) {}
        return Charset.forName("windows-1252"); // courant dans les exports Excel FR
    }

    // ── Opérations BDD ────────────────────────────────────────────────────

    /**
     * Retrouve le titre BVMT officiel à partir du nom lu dans le CSV
     * (« ATTIJARI BANK », « ASSU MAGHREBIA VIE », « Arab Tunisian Bank »…).
     * Ordre : mnémonique, nom ilboursa, nom BVMT, ISIN par nom normalisé,
     * puis recherche approchée (seulement pour les noms d'au moins 5 lettres,
     * pour éviter les faux rapprochements sur des noms courts).
     */
    private BvmtDictionary.TitreBVMT resoudreTitre(String nom) {
        if (nom == null || nom.isBlank()) return null;
        String n = nom.trim();

        BvmtDictionary.TitreBVMT t = BvmtDictionary.getByMnemo(n);
        if (t == null) t = BvmtDictionary.getByNomIlboursa(n);
        if (t == null) {
            for (BvmtDictionary.TitreBVMT x : BvmtDictionary.getAllTitres()) {
                if (x.nomBvmt.equalsIgnoreCase(n)) { t = x; break; }
            }
        }
        if (t == null) {
            String isin = IsinDictionary.getIsin(n);
            if (isin != null) t = BvmtDictionary.getByIsin(isin);
        }
        if (t == null && IsinDictionary.normalize(n).length() >= 5) {
            t = BvmtDictionary.getByNomApprox(n);
        }
        return t;
    }

    private Integer trouverActionIdParNom(String nom) throws SQLException {
        // 1. Par le titre officiel : ISIN puis mnémonique (évite les doublons
        //    « ATTIJARI B » / TJARI quand le CSV utilise le nom complet)
        BvmtDictionary.TitreBVMT titre = resoudreTitre(nom);
        if (titre != null) {
            try (PreparedStatement pst = cnx.prepareStatement(
                    "SELECT id FROM action WHERE isin = ? OR UPPER(symbole) = UPPER(?) LIMIT 1")) {
                pst.setString(1, titre.isin);
                pst.setString(2, titre.mnemo);
                try (ResultSet rs = pst.executeQuery()) {
                    if (rs.next()) return rs.getInt("id");
                }
            }
            // Titre reconnu mais absent de la base : il sera créé. Surtout pas de
            // recherche approchée ici (« BT » trouverait « SFBT » avec LIKE '%BT%').
            return null;
        }

        // 2. Titre inconnu du dictionnaire : ancienne recherche par nom (exact, puis approché), puis par symbole
        String[] requetes = {
                "SELECT id FROM action WHERE LOWER(nom) = LOWER(?)",
                "SELECT id FROM action WHERE LOWER(nom) LIKE LOWER(?)",
                "SELECT id FROM action WHERE LOWER(symbole) = LOWER(?)"
        };
        String[] params = { nom.trim(), "%" + nom.trim() + "%", nom.trim() };
        for (int i = 0; i < requetes.length; i++) {
            try (PreparedStatement pst = cnx.prepareStatement(requetes[i])) {
                pst.setString(1, params[i]);
                try (ResultSet rs = pst.executeQuery()) {
                    if (rs.next()) return rs.getInt("id");
                }
            }
        }
        return null;
    }

    /**
     * Crée le titre absent de la base. S'il est reconnu dans le dictionnaire
     * BVMT, toutes ses informations sont reprises (mnémonique, ISIN, secteur,
     * compartiment, groupe, mode, nombre de titres, flottant, nominal, nom
     * ilboursa). Sinon, création minimale comme avant.
     */
    private int creerAction(String nom) throws SQLException {
        BvmtDictionary.TitreBVMT t = resoudreTitre(nom);

        if (t != null) {
            String req = "INSERT INTO action (symbole, nom, secteur, marche, devise, actif, nom_ilboursa, isin, "
                    + "nombre_titres, flottant, compartiment, groupe, mode_cotation, nominal) "
                    + "VALUES (?, ?, ?, 'BVMT', 'TND', 1, ?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement pst = cnx.prepareStatement(req, Statement.RETURN_GENERATED_KEYS)) {
                pst.setString(1, t.mnemo);
                pst.setString(2, t.nomBvmt);
                pst.setString(3, t.secteurBvmt);
                pst.setString(4, t.nomIlboursa);
                pst.setString(5, t.isin);
                if (t.nombreTitres > 0) pst.setLong(6, t.nombreTitres); else pst.setNull(6, Types.BIGINT);
                pst.setString(7, t.flottant == null || t.flottant.isBlank() ? null : t.flottant);
                pst.setString(8, t.compartiment);
                pst.setString(9, t.groupe);
                pst.setString(10, t.mode);
                pst.setString(11, t.nominal);
                pst.executeUpdate();
                try (ResultSet rs = pst.getGeneratedKeys()) {
                    if (rs.next()) return rs.getInt(1);
                }
            }
            throw new SQLException("Impossible de créer l'action : " + nom);
        }

        // Titre inconnu du dictionnaire : création minimale (comme avant)
        String req = "INSERT INTO action (symbole, nom, marche, devise, actif) VALUES (?, ?, 'BVMT', 'TND', 1)";
        try (PreparedStatement pst = cnx.prepareStatement(req, Statement.RETURN_GENERATED_KEYS)) {
            pst.setString(1, nom.length() > 10 ? nom.substring(0, 10).toUpperCase() : nom.toUpperCase());
            pst.setString(2, nom);
            pst.executeUpdate();
            try (ResultSet rs = pst.getGeneratedKeys()) {
                if (rs.next()) return rs.getInt(1);
            }
        }
        throw new SQLException("Impossible de créer l'action : " + nom);
    }

    private Portefeuille getPortefeuilleByActionId(int actionId) throws SQLException {
        PreparedStatement pst = cnx.prepareStatement(
                "SELECT * FROM portefeuille WHERE action_id = ?");
        pst.setInt(1, actionId);
        ResultSet rs = pst.executeQuery();
        if (rs.next()) {
            Portefeuille p = new Portefeuille(
                    rs.getInt("id"), rs.getInt("action_id"),
                    rs.getInt("quantite"), rs.getDouble("prix_moyen_achat"),
                    rs.getDouble("valeur_totale_investie"),
                    rs.getTimestamp("derniere_maj").toLocalDateTime());
            p.setProvisionAnneePrecedente(rs.getDouble("provision_n_moins_1"));
            return p;
        }
        return null;
    }

    private void creerPosition(int actionId, int quantite, double pma,
                               double montantInvesti, double provision) throws SQLException {
        String req = "INSERT INTO portefeuille " +
                "(action_id, quantite, prix_moyen_achat, valeur_totale_investie, provision_n_moins_1) " +
                "VALUES (?, ?, ?, ?, ?)";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, actionId);
        pst.setInt(2, quantite);
        pst.setDouble(3, pma);
        pst.setDouble(4, montantInvesti);
        pst.setDouble(5, provision);
        pst.executeUpdate();
    }

    private void majPosition(int positionId, int quantite, double pma,
                             double montantInvesti, double provision) throws SQLException {
        String req = "UPDATE portefeuille SET quantite=?, prix_moyen_achat=?, " +
                "valeur_totale_investie=?, provision_n_moins_1=? WHERE id=?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, quantite);
        pst.setDouble(2, pma);
        pst.setDouble(3, montantInvesti);
        pst.setDouble(4, provision);
        pst.setInt(5, positionId);
        pst.executeUpdate();
    }
}