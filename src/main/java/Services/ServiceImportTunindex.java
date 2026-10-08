package Services;

import Utils.MyDatabase;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.File;
import java.io.IOException;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Importe nombre_titres et flottant depuis le PDF composition TUNINDEX.
 *
 * Source : https://www.bvmt.com.tn/sites/default/files/indices/sectoriels/composition_tunindex.pdf
 * Match  : par ISIN (clé stable et unique)
 * Mode   : UPDATE action SET nombre_titres=?, flottant=? WHERE isin=?
 *
 * Idempotent — importer le même PDF plusieurs fois ne crée pas de doublons.
 */
public class ServiceImportTunindex {

    Connection cnx;

    public ServiceImportTunindex() {
        cnx = MyDatabase.getInstance().getCnx();
    }

    // ── Résultat ──────────────────────────────────────────────────────────

    public static class ImportResult {
        public int total      = 0;
        public int misAJour   = 0;
        public int nonTrouves = 0;
        public List<String> details = new ArrayList<>();

        @Override
        public String toString() {
            return String.format(
                    "Import TUNINDEX : %d lignes | %d mises à jour | %d non trouvés",
                    total, misAJour, nonTrouves);
        }
    }

    // ── Point d'entrée ────────────────────────────────────────────────────

    public ImportResult importerDepuisPdf(File pdfFile) throws IOException, SQLException {
        List<String[]> lignes = parserPdf(pdfFile);
        return mettreAJour(lignes);
    }

    // ── Parser PDF ────────────────────────────────────────────────────────

    /**
     * Extrait les données du PDF en cherchant les patterns :
     * ISIN (TN...) suivi du nombre de titres et du flottant (XX%)
     *
     * Format du PDF :
     * N° | CODE ISIN | MNEMO | NOM | NOMBRE_TITRES | FLOTTANT | CAPPING
     */
    private List<String[]> parserPdf(File file) throws IOException {
        List<String[]> lignes = new ArrayList<>();

        try (PDDocument doc = Loader.loadPDF(file)) {
            PDFTextStripper stripper = new PDFTextStripper();
            String fullText = stripper.getText(doc);

            // Pattern : ISIN + tout jusqu'au nombre de titres + flottant
            // Exemple : "TN0001000108 MNP MONOPRIX 25 345 736 20%"
            Pattern pattern = Pattern.compile(
                    "(TN[A-Z0-9]{10})" +          // ISIN
                            "[^\\n]*?" +                    // NOM (on skip)
                            "([\\d][\\d\\s]{3,15}[\\d])" + // NOMBRE_TITRES avec espaces
                            "\\s+" +
                            "(\\d{1,3}%)"                   // FLOTTANT
            );

            Matcher m = pattern.matcher(fullText.replaceAll("\r", ""));
            while (m.find()) {
                String isin    = m.group(1);
                String nbStr   = m.group(2).replaceAll("\\s", "");
                String flottant= m.group(3);
                lignes.add(new String[]{isin, nbStr, flottant});
            }
        }

        System.out.println("[ServiceImportTunindex] "
                + lignes.size() + " lignes parsées depuis " + file.getName());
        return lignes;
    }

    // ── Mise à jour BDD ───────────────────────────────────────────────────

    private ImportResult mettreAJour(List<String[]> lignes) throws SQLException {
        ImportResult result = new ImportResult();
        result.total = lignes.size();

        String req = "UPDATE action SET nombre_titres = ?, flottant = ? WHERE isin = ?";
        PreparedStatement pst = cnx.prepareStatement(req);

        for (String[] l : lignes) {
            String isin     = l[0];
            String nbStr    = l[1];
            String flottant = l[2];

            long nb = 0;
            try { nb = Long.parseLong(nbStr); } catch (NumberFormatException ignored) {}

            pst.setLong(1, nb);
            pst.setString(2, flottant);
            pst.setString(3, isin);

            int rows = pst.executeUpdate();
            if (rows > 0) {
                result.misAJour++;
                result.details.add("✓ " + isin
                        + " → " + String.format("%,d", nb)
                        + " titres | " + flottant);
            } else {
                result.nonTrouves++;
                result.details.add("✗ " + isin + " → non trouvé en base");
            }
        }

        System.out.println("[ServiceImportTunindex] " + result);
        return result;
    }
}