package Services;

import Services.ServicePerformance.SerieComparaison;
import Utils.MyDatabase;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rapport de performance entre deux dates clôturées (vue « Période ») :
 *   - TWR vs Tunindex (via ServicePerformance, même calcul que la Vue globale) ;
 *   - gain en TND corrigé des flux, plus-value réalisée, dividendes détachés ;
 *   - contribution de chaque titre, entrées / sorties du portefeuille ;
 *   - liste des opérations (pour l'export).
 *
 * La période est ]début ; fin] : la clôture de début sert de point de départ,
 * les opérations et dividendes comptés sont ceux postérieurs à ce jour.
 */
public class ServicePeriode {

    // ══════════════════════════════════════════════
    // Résultats
    // ══════════════════════════════════════════════

    public record Contribution(String symbole, double valeurDebut, double valeurFin,
                               double flux, double dividendes) {
        /** Gain du titre sur la période, flux neutralisés, dividendes inclus. */
        public double gain() { return valeurFin - valeurDebut - flux + dividendes; }
    }

    public record Operation(LocalDateTime horodatage, String symbole, boolean achat, int quantite,
                            double prix, double montant, Double gain) {}

    public record DividendePercu(String symbole, LocalDate dateDetachement, double montantParAction,
                                 int quantite) {
        public double total() { return montantParAction * quantite; }
    }

    public record Rapport(LocalDate debut, LocalDate fin,
                          SerieComparaison serie,
                          double valeurDebut, double valeurFin,
                          double montantAchats, double montantVentes,
                          int nbAchats, int nbVentes,
                          double pvRealisee,
                          List<DividendePercu> dividendes,
                          List<Contribution> contributions,   // triées du meilleur au pire
                          List<String> entrees, List<String> sorties,
                          List<Operation> operations) {

        public double fluxNet()          { return montantAchats - montantVentes; }
        public double totalDividendes()  { return dividendes.stream().mapToDouble(DividendePercu::total).sum(); }
        /** Gain de marché du portefeuille, flux neutralisés (hors dividendes). */
        public double gainMarche()       { return valeurFin - valeurDebut - fluxNet(); }
        public double resultatTotal()    { return gainMarche() + totalDividendes(); }
    }

    private record Ligne(String symbole, double cours, int quantite) {
        double valeur() { return cours * quantite; }
    }

    private final Connection cnx = MyDatabase.getInstance().getCnx();
    private final ServicePerformance servicePerformance = new ServicePerformance();

    // ══════════════════════════════════════════════
    // Dates disponibles
    // ══════════════════════════════════════════════

    /** Dates clôturées, de la plus ancienne à la plus récente (dates 0000-00-00 exclues). */
    public List<LocalDate> datesCloturees() throws SQLException {
        List<LocalDate> dates = new ArrayList<>();
        String sql = "SELECT DISTINCT date_cours FROM cours_historique "
                + "WHERE date_cours > '1000-01-01' AND quantite > 0 ORDER BY date_cours";
        try (PreparedStatement pst = cnx.prepareStatement(sql);
             ResultSet rs = pst.executeQuery()) {
            while (rs.next()) dates.add(rs.getDate(1).toLocalDate());
        }
        return dates;
    }

    // ══════════════════════════════════════════════
    // Rapport
    // ══════════════════════════════════════════════

    public Rapport rapport(LocalDate debut, LocalDate fin) throws SQLException {
        if (!debut.isBefore(fin)) throw new IllegalArgumentException("La date de début doit précéder la date de fin.");

        SerieComparaison serie = servicePerformance.calculerSerieComparaison(debut, fin);

        Map<Integer, Ligne> snapDebut = snapshot(debut);
        Map<Integer, Ligne> snapFin   = snapshot(fin);
        List<Operation> operations    = operations(debut, fin);
        Map<Integer, Double> flux     = fluxParTitre(debut, fin);
        Map<Integer, String> symboles = symbolesTraites(debut, fin);
        List<DividendePercu> dividendes = new ArrayList<>();
        Map<Integer, Double> divParTitre = dividendes(debut, fin, dividendes);

        // ── Contributions par titre ─────────────────
        Set<Integer> ids = new HashSet<>(snapDebut.keySet());
        ids.addAll(snapFin.keySet());
        ids.addAll(flux.keySet());
        List<Contribution> contributions = new ArrayList<>();
        List<String> entrees = new ArrayList<>(), sorties = new ArrayList<>();
        for (int id : ids) {
            Ligne d = snapDebut.get(id), f = snapFin.get(id);
            String symbole = f != null ? f.symbole() : d != null ? d.symbole() : symboles.getOrDefault(id, "?");
            contributions.add(new Contribution(symbole,
                    d != null ? d.valeur() : 0, f != null ? f.valeur() : 0,
                    flux.getOrDefault(id, 0.0), divParTitre.getOrDefault(id, 0.0)));
            if (d == null && f != null) entrees.add(symbole);
            if (d != null && f == null) sorties.add(symbole);
        }
        contributions.sort(Comparator.comparingDouble(Contribution::gain).reversed());
        entrees.sort(null);
        sorties.sort(null);

        // ── Synthèse des opérations ─────────────────
        int nbAchats = 0, nbVentes = 0;
        double achats = 0, ventes = 0, pv = 0;
        for (Operation o : operations) {
            if (o.achat()) { nbAchats++; achats += o.montant(); }
            else           { nbVentes++; ventes += o.montant(); if (o.gain() != null) pv += o.gain(); }
        }

        double valeurDebut = snapDebut.values().stream().mapToDouble(Ligne::valeur).sum();
        double valeurFin   = snapFin.values().stream().mapToDouble(Ligne::valeur).sum();

        return new Rapport(debut, fin, serie, valeurDebut, valeurFin, achats, ventes, nbAchats, nbVentes,
                pv, dividendes, contributions, entrees, sorties, operations);
    }

    // ══════════════════════════════════════════════
    // Requêtes
    // ══════════════════════════════════════════════

    private Map<Integer, Ligne> snapshot(LocalDate d) throws SQLException {
        Map<Integer, Ligne> map = new HashMap<>();
        String sql = "SELECT c.action_id, a.symbole, c.cours, c.quantite FROM cours_historique c "
                + "JOIN action a ON a.id = c.action_id WHERE c.date_cours = ? AND c.quantite > 0";
        try (PreparedStatement pst = cnx.prepareStatement(sql)) {
            pst.setDate(1, java.sql.Date.valueOf(d));
            try (ResultSet rs = pst.executeQuery()) {
                while (rs.next()) {
                    map.put(rs.getInt(1), new Ligne(rs.getString(2), rs.getDouble(3), rs.getInt(4)));
                }
            }
        }
        return map;
    }

    /** Bornes ]début ; fin] exprimées en horodatages : [début+1 00:00 ; fin+1 00:00[. */
    private static Timestamp apres(LocalDate d) { return Timestamp.valueOf(d.plusDays(1).atStartOfDay()); }

    private List<Operation> operations(LocalDate debut, LocalDate fin) throws SQLException {
        List<Operation> liste = new ArrayList<>();
        String sql = "SELECT t.date_transaction, a.symbole, t.type, t.quantite, t.prix_unitaire, "
                + "t.montant_total, t.gain_realise FROM `transaction` t JOIN action a ON a.id = t.action_id "
                + "WHERE t.date_transaction >= ? AND t.date_transaction < ? ORDER BY t.date_transaction, t.id";
        try (PreparedStatement pst = cnx.prepareStatement(sql)) {
            pst.setTimestamp(1, apres(debut));
            pst.setTimestamp(2, apres(fin));
            try (ResultSet rs = pst.executeQuery()) {
                while (rs.next()) {
                    double gain = rs.getDouble(7);
                    Double gainOuNull = rs.wasNull() ? null : gain;
                    liste.add(new Operation(rs.getTimestamp(1).toLocalDateTime(), rs.getString(2),
                            "ACHAT".equalsIgnoreCase(rs.getString(3)), rs.getInt(4),
                            rs.getDouble(5), rs.getDouble(6), gainOuNull));
                }
            }
        }
        return liste;
    }

    private Map<Integer, Double> fluxParTitre(LocalDate debut, LocalDate fin) throws SQLException {
        Map<Integer, Double> map = new HashMap<>();
        String sql = "SELECT action_id, SUM(CASE WHEN type = 'ACHAT' THEN montant_total ELSE -montant_total END) "
                + "FROM `transaction` WHERE date_transaction >= ? AND date_transaction < ? GROUP BY action_id";
        try (PreparedStatement pst = cnx.prepareStatement(sql)) {
            pst.setTimestamp(1, apres(debut));
            pst.setTimestamp(2, apres(fin));
            try (ResultSet rs = pst.executeQuery()) {
                while (rs.next()) map.put(rs.getInt(1), rs.getDouble(2));
            }
        }
        return map;
    }

    private Map<Integer, String> symbolesTraites(LocalDate debut, LocalDate fin) throws SQLException {
        Map<Integer, String> map = new HashMap<>();
        String sql = "SELECT DISTINCT t.action_id, a.symbole FROM `transaction` t JOIN action a ON a.id = t.action_id "
                + "WHERE t.date_transaction >= ? AND t.date_transaction < ?";
        try (PreparedStatement pst = cnx.prepareStatement(sql)) {
            pst.setTimestamp(1, apres(debut));
            pst.setTimestamp(2, apres(fin));
            try (ResultSet rs = pst.executeQuery()) {
                while (rs.next()) map.put(rs.getInt(1), rs.getString(2));
            }
        }
        return map;
    }

    /**
     * Dividendes détachés dans ]début ; fin], pour la quantité détenue à la
     * dernière clôture précédant le détachement. Remplit `liste` et renvoie le
     * total par titre.
     */
    private Map<Integer, Double> dividendes(LocalDate debut, LocalDate fin, List<DividendePercu> liste) throws SQLException {
        Map<Integer, Double> parTitre = new HashMap<>();
        String sql = "SELECT dv.action_id, a.symbole, dv.date_detachement, dv.montant_par_action, "
                + "  (SELECT c.quantite FROM cours_historique c WHERE c.action_id = dv.action_id "
                + "     AND c.date_cours < dv.date_detachement AND c.date_cours > '1000-01-01' "
                + "   ORDER BY c.date_cours DESC LIMIT 1) AS quantite "
                + "FROM dividende dv JOIN action a ON a.id = dv.action_id "
                + "WHERE dv.date_detachement > ? AND dv.date_detachement <= ?";
        try (PreparedStatement pst = cnx.prepareStatement(sql)) {
            pst.setDate(1, java.sql.Date.valueOf(debut));
            pst.setDate(2, java.sql.Date.valueOf(fin));
            try (ResultSet rs = pst.executeQuery()) {
                while (rs.next()) {
                    int quantite = rs.getInt("quantite");
                    if (quantite <= 0) continue;
                    DividendePercu dp = new DividendePercu(rs.getString("symbole"),
                            rs.getDate("date_detachement").toLocalDate(), rs.getDouble("montant_par_action"), quantite);
                    liste.add(dp);
                    parTitre.merge(rs.getInt("action_id"), dp.total(), Double::sum);
                }
            }
        }
        return parTitre;
    }
}
