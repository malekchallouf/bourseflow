package Services;

import Entities.Portefeuille;
import Utils.MyDatabase;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Year;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * Export CSV complet du portefeuille et des transactions.
 * Inclut toutes les colonnes calculées (P/L, Valorisation, Provisions, etc.)
 * Nom de fichier unique : date + heure pour éviter les doublons.
 */
public class ServiceExportCSV {

    Connection cnx;
    private final ServicePortefeuille   servicePortefeuille   = new ServicePortefeuille();
    private final ServiceTransaction    serviceTransaction    = new ServiceTransaction();
    private final ServicePrixMarche     servicePrixMarche     = new ServicePrixMarche();
    private final ServiceDividende      serviceDividende      = new ServiceDividende();
    private final ServicePmaHistorique  servicePmaHistorique  = new ServicePmaHistorique();
    private final ServiceCoursHistorique serviceCoursHistorique = new ServiceCoursHistorique();

    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DT_FMT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

    // Nom de fichier unique : date + heure (évite les doublons si export multiple le même jour)
    private static final DateTimeFormatter FILE_DT_FMT =
            DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    public ServiceExportCSV() {
        cnx = MyDatabase.getInstance().getCnx();
    }

    // ── Nom de fichier unique ─────────────────────────────────────────────

    public static String genererNomFichier(String prefix, String extension) {
        return prefix + "_" + LocalDateTime.now().format(FILE_DT_FMT) + extension;
    }

    // ── Export portefeuille avec colonnes calculées ───────────────────────

    /**
     * Exporte toutes les positions avec TOUTES les colonnes calculées :
     * P/L, Valorisation, Solde comptable, Provision N-1, Provision nette,
     * Résultat concrétisé, Dividendes reçus, Résultat comptable.
     *
     * Le cours marché est récupéré live depuis ilboursa au moment de l'export.
     */
    public void exporterPortefeuille(File fichier) throws IOException, SQLException {
        List<Portefeuille> positions = servicePortefeuille.getPositionsOuvertes();

        // Récupérer les cours live une seule fois pour tout l'export
        Map<String, Double> coursMap = servicePrixMarche.getTousLesCours();

        int anneePrecedente = Year.now().getValue() - 1;

        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(fichier), StandardCharsets.UTF_8))) {

            // BOM UTF-8 pour compatibilité Excel
            writer.write("\uFEFF");

            // En-tête — même format que le tableau portefeuille
            writer.write(String.join(";",
                    "TITRES DE PLACEMENT",
                    "ISIN",
                    "QTE",
                    "CMP",
                    "SOLDE COMPTABLE",
                    "COURS MARCHE",
                    "VALORISATION",
                    "P/L",
                    "P/L %",
                    "PROVISION " + anneePrecedente,
                    "PROVISION NETTE",
                    "RESULTAT CONCRETISE",
                    "DIVIDENDE",
                    "RESULTAT COMPTABLE"
            ));
            writer.newLine();

            for (Portefeuille p : positions) {
                String nom  = p.getAction() != null ? p.getAction().getNom() : "?";
                String isin = p.getAction() != null && p.getAction().getIsin() != null
                        ? p.getAction().getIsin() : "";

                double pma       = p.getPrixMoyenAchat();
                int    qte       = p.getQuantite();
                double solde     = pma * qte;

                // Cours marché — live si disponible, sinon PMA
                double cours     = resoudreCours(p, coursMap);

                // Colonnes calculées
                double valorisation = cours * qte;
                double pl           = (cours - pma) * qte;
                double plPct        = pma == 0 ? 0 : (pl / (pma * qte)) * 100;

                // Provision N-1
                double provisionN1  = p.getProvisionAnneePrecedente();

                // Si provision N-1 = 0 → tenter de la calculer depuis historique
                if (provisionN1 == 0.0) {
                    Double pmaFige  = servicePmaHistorique.getPmaAnnee(p.getActionId(), anneePrecedente);
                    Integer qteFige = servicePmaHistorique.getQuantiteAnnee(p.getActionId(), anneePrecedente);
                    Double coursClot = serviceCoursHistorique.getCoursADate(
                            p.getActionId(), LocalDate.of(anneePrecedente, 12, 31));
                    if (pmaFige != null && qteFige != null && coursClot != null) {
                        provisionN1 = (coursClot - pmaFige) * qteFige;
                    }
                }

                // Provision nette
                double provisionNette;
                if (pl >= 0) {
                    provisionNette = -provisionN1;
                } else {
                    provisionNette = pl - provisionN1;
                }

                // Résultat concrétisé
                double concretise = serviceTransaction.getGainRealiseParAction(p.getActionId());

                // Dividendes reçus
                double dividende  = serviceDividende.getDividendeRecuParAction(p.getActionId());

                // Résultat comptable
                double resultatComptable = provisionNette + dividende + concretise;

                writer.write(String.join(";",
                        escape(nom),
                        isin,
                        String.valueOf(qte),
                        fmt4(pma),
                        fmt2(solde),
                        fmt3(cours),
                        fmt2(valorisation),
                        fmt2(pl),
                        fmt2(plPct) + "%",
                        fmt2(provisionN1),
                        fmt2(provisionNette),
                        fmt2(concretise),
                        fmt2(dividende),
                        fmt2(resultatComptable)
                ));
                writer.newLine();
            }

            // Ligne totaux
            writer.write(String.join(";",
                    "TOTAL", "", "", "", "", "", "", "", "", "", "", "", "", ""
            ));
            writer.newLine();
        }
    }

    // ── Export transactions ────────────────────────────────────────────────

    public void exporterTransactions(File fichier,
                                     LocalDate debut, LocalDate fin) throws IOException, SQLException {
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(fichier), StandardCharsets.UTF_8))) {

            writer.write("\uFEFF");
            writer.write(String.join(";",
                    "DATE", "SYMBOLE", "NOM", "ISIN", "TYPE",
                    "QUANTITE", "PRIX_UNITAIRE", "MONTANT_TOTAL", "GAIN_REALISE"));
            writer.newLine();

            String req = "SELECT t.*, a.symbole, a.nom, a.isin FROM transaction t " +
                    "JOIN action a ON t.action_id = a.id " +
                    "WHERE DATE(t.date_transaction) BETWEEN ? AND ? " +
                    "ORDER BY t.date_transaction";
            PreparedStatement pst = cnx.prepareStatement(req);
            pst.setDate(1, Date.valueOf(debut));
            pst.setDate(2, Date.valueOf(fin));
            ResultSet rs = pst.executeQuery();

            while (rs.next()) {
                writer.write(String.join(";",
                        rs.getTimestamp("date_transaction").toLocalDateTime().format(DT_FMT),
                        escape(rs.getString("symbole")),
                        escape(rs.getString("nom")),
                        rs.getString("isin") != null ? rs.getString("isin") : "",
                        rs.getString("type"),
                        String.valueOf(rs.getInt("quantite")),
                        fmt4(rs.getDouble("prix_unitaire")),
                        fmt2(rs.getDouble("montant_total")),
                        fmt2(rs.getDouble("gain_realise"))
                ));
                writer.newLine();
            }
        }
    }

    // ── Export complet (backup) ───────────────────────────────────────────

    public void exporterComplet(File dossier) throws IOException, SQLException {
        dossier.mkdirs();

        String ts = LocalDateTime.now().format(FILE_DT_FMT);

        File fPortefeuille = new File(dossier, "portefeuille_"  + ts + ".csv");
        File fTransactions = new File(dossier, "transactions_"  + ts + ".csv");
        File fDividendes   = new File(dossier, "dividendes_"    + ts + ".csv");

        exporterPortefeuille(fPortefeuille);
        exporterTransactions(fTransactions,
                LocalDate.of(2020, 1, 1), LocalDate.now());
        exporterDividendes(fDividendes);
    }

    private void exporterDividendes(File fichier) throws IOException, SQLException {
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(fichier), StandardCharsets.UTF_8))) {

            writer.write("\uFEFF");
            writer.write(String.join(";",
                    "SYMBOLE", "NOM", "ISIN",
                    "DATE_DETACHEMENT", "MONTANT_PAR_ACTION", "NOTE"));
            writer.newLine();

            String req = "SELECT d.*, a.symbole, a.nom, a.isin FROM dividende d " +
                    "JOIN action a ON d.action_id = a.id ORDER BY d.date_detachement DESC";
            Statement st = cnx.createStatement();
            ResultSet rs = st.executeQuery(req);

            while (rs.next()) {
                writer.write(String.join(";",
                        escape(rs.getString("symbole")),
                        escape(rs.getString("nom")),
                        rs.getString("isin") != null ? rs.getString("isin") : "",
                        rs.getDate("date_detachement").toLocalDate().format(DATE_FMT),
                        fmt4(rs.getDouble("montant_par_action")),
                        escape(rs.getString("note") != null ? rs.getString("note") : "")
                ));
                writer.newLine();
            }
        }
    }

    // ── Résolution du cours marché ────────────────────────────────────────

    private double resoudreCours(Portefeuille p, Map<String, Double> coursMap) {
        if (p.getAction() == null) return p.getPrixMoyenAchat();

        // Mode manuel prioritaire
        if (p.getAction().isModeManuel() && p.getAction().getCoursManuel() != null) {
            return p.getAction().getCoursManuel();
        }

        // Cours live ilboursa
        String nomIlboursa = p.getAction().getNomIlboursa();
        if (nomIlboursa != null && !nomIlboursa.isBlank()) {
            Double c = coursMap.get(nomIlboursa.trim().toUpperCase());
            if (c != null) return c;
        }
        String nom = p.getAction().getNom();
        if (nom != null) {
            Double c = coursMap.get(nom.trim().toUpperCase());
            if (c != null) return c;
        }

        // Fallback PMA
        return p.getPrixMoyenAchat();
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    private String fmt2(double v) { return String.format("%.2f", v).replace('.', ','); }
    private String fmt3(double v) { return String.format("%.3f", v).replace('.', ','); }
    private String fmt4(double v) { return String.format("%.4f", v).replace('.', ','); }

    private String escape(String s) {
        if (s == null) return "";
        if (s.contains(";") || s.contains("\"") || s.contains("\n")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}