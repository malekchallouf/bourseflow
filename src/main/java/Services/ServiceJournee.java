package Services;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Bilan de la journée pour la vue « Aujourd'hui » :
 *   - P/L depuis la dernière clôture, décomposé titre par titre (flux neutralisés) ;
 *   - Tunindex du jour vs clôture de référence ;
 *   - journal des opérations du jour, positions modifiées ;
 *   - titres sans cours live, dividendes détachés aujourd'hui.
 *
 * Requêtes JDBC directes : ce service ne dépend que des tables, pas des autres services.
 */
public class ServiceJournee {

    // ══════════════════════════════════════════════
    // Résultats
    // ══════════════════════════════════════════════

    public record Operation(int id, int actionId, String symbole, boolean achat, int quantite,
                            double prix, double montant, double pmaAvant, Double gain,
                            LocalDateTime horodatage) {}

    public record PositionActuelle(int actionId, String symbole, int quantite, double pma,
                                   double cours, boolean coursEnRepli) {}

    /** Contribution d'un titre au P/L depuis la clôture de référence. */
    public record Mouvement(String symbole, double contribution, Double variationPct) {}

    public record PositionModifiee(String symbole, int qteAvant, int qteApres,
                                   double pmaAvant, double pmaApres) {}

    public record Dividende(String symbole, double montantParAction, int quantite) {}

    public enum TypeEvenement { DETACHEMENT, REGLEMENT }

    /** Événement sur titre à venir dans l'horizon (aujourd'hui exclu pour les détachements). */
    public record Evenement(TypeEvenement type, String symbole, LocalDate date,
                            double montantParAction, int quantite) {
        public double montantTotal() { return montantParAction * quantite; }
    }

    /** Horizon de surveillance des événements, en jours calendaires. */
    public static final int HORIZON_EVENEMENTS = 7;

    public record Bilan(
            LocalDate dateRef,              // dernière clôture avant aujourd'hui (null si aucune)
            double valeurRef,
            double valeurActuelle,
            double plJour,
            double plJourPct,
            Double indiceRef,
            Double indiceLive,
            List<Operation> operations,
            int nbAchats, int nbVentes,
            double montantAchats, double montantVentes,
            double pvRealiseeJour,
            List<Mouvement> mouvements,     // triés du plus positif au plus négatif
            List<PositionModifiee> positionsModifiees,
            List<String> titresEnRepli,
            List<Dividende> dividendesDuJour,
            List<Evenement> evenements) {   // triés par date

        public boolean aReference() { return dateRef != null && valeurRef > 0; }
        public double  fluxNet()    { return montantAchats - montantVentes; }

        public Double variationIndicePct() {
            if (indiceRef == null || indiceLive == null || indiceRef <= 0) return null;
            return (indiceLive / indiceRef - 1) * 100;
        }
    }

    private record Snapshot(double cours, int quantite) {}

    private final Connection cnx = MyDatabase.getInstance().getCnx();

    // ══════════════════════════════════════════════
    // Point d'entrée
    // ══════════════════════════════════════════════

    public Bilan bilan(LocalDate jour, Map<String, Double> coursMap) throws SQLException {
        LocalDate dateRef = derniereClotureAvant(jour);

        Map<Integer, PositionActuelle> positions = positionsActuelles(coursMap);
        Map<Integer, Snapshot> snapshotsRef = dateRef != null ? snapshotsADate(dateRef) : Map.of();
        Map<Integer, String> symbolesRef     = dateRef != null ? symbolesSnapshot(dateRef) : Map.of();
        Map<Integer, Double> fluxParTitre    = dateRef != null ? fluxParTitreDepuis(dateRef) : Map.of();

        // ── Valeurs ─────────────────────────────────
        double valeurActuelle = positions.values().stream()
                .mapToDouble(p -> p.quantite() * p.cours()).sum();
        double valeurRef = snapshotsRef.values().stream()
                .mapToDouble(s -> s.quantite() * s.cours()).sum();

        // ── Contributions titre par titre ───────────
        List<Mouvement> mouvements = new ArrayList<>();
        double plJour = 0;
        if (dateRef != null && valeurRef > 0) {
            Set<Integer> ids = new HashSet<>(positions.keySet());
            ids.addAll(snapshotsRef.keySet());
            for (int id : ids) {
                PositionActuelle p = positions.get(id);
                Snapshot s = snapshotsRef.get(id);
                double valMaintenant = p != null ? p.quantite() * p.cours() : 0;
                double valRef        = s != null ? s.quantite() * s.cours() : 0;
                double flux          = fluxParTitre.getOrDefault(id, 0.0);
                double contribution  = valMaintenant - valRef - flux;

                // titre ni détenu ni traité depuis la clôture : rien à montrer
                if (valMaintenant == 0 && valRef == 0 && flux == 0) continue;

                Double variation = (p != null && s != null && s.cours() > 0)
                        ? (p.cours() / s.cours() - 1) * 100 : null;
                String symbole = p != null ? p.symbole() : symbolesRef.getOrDefault(id, "?");
                mouvements.add(new Mouvement(symbole, contribution, variation));
                plJour += contribution;
            }
            mouvements.sort(Comparator.comparingDouble(Mouvement::contribution).reversed());
        }

        // ── Opérations du jour ──────────────────────
        List<Operation> operations = operationsDuJour(jour);
        int nbAchats = 0, nbVentes = 0;
        double montantAchats = 0, montantVentes = 0, pvJour = 0;
        for (Operation o : operations) {
            if (o.achat()) { nbAchats++; montantAchats += o.montant(); }
            else           { nbVentes++; montantVentes += o.montant(); if (o.gain() != null) pvJour += o.gain(); }
        }

        // ── Positions modifiées : état avant la 1re opération du jour → état actuel
        Map<Integer, List<Operation>> parTitre = new LinkedHashMap<>();
        for (Operation o : operations) parTitre.computeIfAbsent(o.actionId(), k -> new ArrayList<>()).add(o);
        List<PositionModifiee> modifiees = new ArrayList<>();
        for (Map.Entry<Integer, List<Operation>> e : parTitre.entrySet()) {
            List<Operation> ops = e.getValue();
            int net = ops.stream().mapToInt(o -> o.achat() ? o.quantite() : -o.quantite()).sum();
            PositionActuelle p = positions.get(e.getKey());
            int qteApres = p != null ? p.quantite() : 0;
            double pmaApres = p != null ? p.pma() : 0;
            modifiees.add(new PositionModifiee(ops.get(0).symbole(), qteApres - net, qteApres,
                    ops.get(0).pmaAvant(), pmaApres));
        }

        // ── Titres détenus sans cours live ──────────
        List<String> enRepli = positions.values().stream()
                .filter(p -> p.quantite() > 0 && p.coursEnRepli())
                .map(PositionActuelle::symbole).sorted().toList();

        Double indiceRef = dateRef != null ? indiceADate(dateRef) : null;
        double plPct = valeurRef > 0 ? plJour / valeurRef * 100 : 0;

        return new Bilan(dateRef, valeurRef, valeurActuelle, plJour, plPct,
                indiceRef, indiceLive(coursMap), operations,
                nbAchats, nbVentes, montantAchats, montantVentes, pvJour,
                mouvements, modifiees, enRepli, dividendesDetachesLe(jour),
                evenementsAVenir(jour, HORIZON_EVENEMENTS));
    }

    // ══════════════════════════════════════════════
    // Requêtes
    // ══════════════════════════════════════════════

    /** Dernière date clôturée strictement avant `jour` (ignore les dates 0000-00-00). */
    public LocalDate derniereClotureAvant(LocalDate jour) throws SQLException {
        String sql = "SELECT MAX(date_cours) FROM cours_historique WHERE date_cours < ? AND date_cours > '1000-01-01'";
        try (PreparedStatement pst = cnx.prepareStatement(sql)) {
            pst.setDate(1, java.sql.Date.valueOf(jour));
            try (ResultSet rs = pst.executeQuery()) {
                if (rs.next() && rs.getDate(1) != null) return rs.getDate(1).toLocalDate();
            }
        }
        return null;
    }

    private Map<Integer, Snapshot> snapshotsADate(LocalDate d) throws SQLException {
        Map<Integer, Snapshot> map = new HashMap<>();
        String sql = "SELECT action_id, cours, quantite FROM cours_historique WHERE date_cours = ? AND quantite > 0";
        try (PreparedStatement pst = cnx.prepareStatement(sql)) {
            pst.setDate(1, java.sql.Date.valueOf(d));
            try (ResultSet rs = pst.executeQuery()) {
                while (rs.next()) {
                    map.put(rs.getInt("action_id"), new Snapshot(rs.getDouble("cours"), rs.getInt("quantite")));
                }
            }
        }
        return map;
    }

    private Map<Integer, String> symbolesSnapshot(LocalDate d) throws SQLException {
        Map<Integer, String> map = new HashMap<>();
        String sql = "SELECT c.action_id, a.symbole FROM cours_historique c JOIN action a ON a.id = c.action_id "
                + "WHERE c.date_cours = ?";
        try (PreparedStatement pst = cnx.prepareStatement(sql)) {
            pst.setDate(1, java.sql.Date.valueOf(d));
            try (ResultSet rs = pst.executeQuery()) {
                while (rs.next()) map.put(rs.getInt(1), rs.getString(2));
            }
        }
        return map;
    }

    /** Achats − ventes par titre, pour toutes les opérations postérieures au jour `dateRef`. */
    private Map<Integer, Double> fluxParTitreDepuis(LocalDate dateRef) throws SQLException {
        Map<Integer, Double> map = new HashMap<>();
        String sql = "SELECT action_id, SUM(CASE WHEN type = 'ACHAT' THEN montant_total ELSE -montant_total END) "
                + "FROM `transaction` WHERE date_transaction >= ? GROUP BY action_id";
        try (PreparedStatement pst = cnx.prepareStatement(sql)) {
            pst.setTimestamp(1, Timestamp.valueOf(dateRef.plusDays(1).atStartOfDay()));
            try (ResultSet rs = pst.executeQuery()) {
                while (rs.next()) map.put(rs.getInt(1), rs.getDouble(2));
            }
        }
        return map;
    }

    public List<Operation> operationsDuJour(LocalDate jour) throws SQLException {
        List<Operation> liste = new ArrayList<>();
        String sql = "SELECT t.id, t.action_id, a.symbole, t.type, t.quantite, t.prix_unitaire, t.montant_total, "
                + "t.prix_moyen_avant, t.gain_realise, t.date_transaction "
                + "FROM `transaction` t JOIN action a ON a.id = t.action_id "
                + "WHERE t.date_transaction >= ? AND t.date_transaction < ? "
                + "ORDER BY t.date_transaction, t.id";
        try (PreparedStatement pst = cnx.prepareStatement(sql)) {
            pst.setTimestamp(1, Timestamp.valueOf(jour.atStartOfDay()));
            pst.setTimestamp(2, Timestamp.valueOf(jour.plusDays(1).atStartOfDay()));
            try (ResultSet rs = pst.executeQuery()) {
                while (rs.next()) {
                    double gain = rs.getDouble("gain_realise");
                    Double gainOuNull = rs.wasNull() ? null : gain;
                    liste.add(new Operation(
                            rs.getInt("id"), rs.getInt("action_id"), rs.getString("symbole"),
                            "ACHAT".equalsIgnoreCase(rs.getString("type")),
                            rs.getInt("quantite"), rs.getDouble("prix_unitaire"), rs.getDouble("montant_total"),
                            rs.getDouble("prix_moyen_avant"), gainOuNull,
                            rs.getTimestamp("date_transaction").toLocalDateTime()));
                }
            }
        }
        return liste;
    }

    /**
     * Positions du portefeuille (y compris à quantité 0, pour les titres vendus
     * en totalité aujourd'hui) avec leur cours live résolu comme dans le reste
     * de l'application : cours manuel, puis nom ilboursa, puis nom, puis PMA.
     */
    private Map<Integer, PositionActuelle> positionsActuelles(Map<String, Double> coursMap) throws SQLException {
        Map<Integer, PositionActuelle> map = new HashMap<>();
        String sql = "SELECT p.action_id, p.quantite, p.prix_moyen_achat, a.symbole, a.nom, a.nom_ilboursa, "
                + "a.mode_manuel, a.cours_manuel "
                + "FROM portefeuille p JOIN action a ON a.id = p.action_id";
        try (PreparedStatement pst = cnx.prepareStatement(sql);
             ResultSet rs = pst.executeQuery()) {
            while (rs.next()) {
                double pma = rs.getDouble("prix_moyen_achat");
                double coursManuel = rs.getDouble("cours_manuel");
                boolean aCoursManuel = !rs.wasNull();

                Double cours = null;
                if (rs.getBoolean("mode_manuel") && aCoursManuel) cours = coursManuel;
                if (cours == null) cours = chercher(coursMap, rs.getString("nom_ilboursa"));
                if (cours == null) cours = chercher(coursMap, rs.getString("nom"));
                boolean repli = cours == null;
                if (repli) cours = pma;

                int id = rs.getInt("action_id");
                map.put(id, new PositionActuelle(id, rs.getString("symbole"), rs.getInt("quantite"),
                        pma, cours, repli));
            }
        }
        return map;
    }

    private static Double chercher(Map<String, Double> coursMap, String nom) {
        if (nom == null || nom.isBlank()) return null;
        return coursMap.get(nom.trim().toUpperCase());
    }

    private Double indiceADate(LocalDate d) throws SQLException {
        try (PreparedStatement pst = cnx.prepareStatement("SELECT valeur FROM indice_historique WHERE date_cours = ?")) {
            pst.setDate(1, java.sql.Date.valueOf(d));
            try (ResultSet rs = pst.executeQuery()) {
                if (rs.next()) return rs.getDouble(1);
            }
        }
        return null;
    }

    /** Tunindex dans la map ilboursa (clé « TUNINDEX », en excluant le Tunindex20). */
    private static Double indiceLive(Map<String, Double> coursMap) {
        Double v = coursMap.get("TUNINDEX");
        if (v != null) return v;
        for (Map.Entry<String, Double> e : coursMap.entrySet()) {
            String k = e.getKey().toUpperCase().replace(" ", "");
            if (k.startsWith("TUNINDEX") && !k.contains("20")) return e.getValue();
        }
        return null;
    }

    /**
     * Détachements dans ]jour ; jour+horizon] et mises en paiement dans
     * [jour ; jour+horizon] pour les titres concernés.
     *
     * Quantité retenue : pour un détachement à venir, la quantité détenue
     * aujourd'hui ; pour un paiement dont le détachement est passé, la
     * quantité de la dernière clôture avant le détachement (le droit au
     * dividende est acquis même si les titres ont été vendus depuis).
     */
    public List<Evenement> evenementsAVenir(LocalDate jour, int horizon) throws SQLException {
        List<Evenement> liste = new ArrayList<>();
        LocalDate limite = jour.plusDays(horizon);
        String sql = "SELECT a.symbole, dv.date_detachement, dv.date_reglement, dv.montant_par_action, "
                + "  CASE WHEN dv.date_detachement > ? THEN COALESCE(p.quantite, 0) "
                + "       ELSE COALESCE((SELECT c.quantite FROM cours_historique c "
                + "                      WHERE c.action_id = dv.action_id AND c.date_cours < dv.date_detachement "
                + "                        AND c.date_cours > '1000-01-01' "
                + "                      ORDER BY c.date_cours DESC LIMIT 1), COALESCE(p.quantite, 0)) "
                + "  END AS quantite "
                + "FROM dividende dv JOIN action a ON a.id = dv.action_id "
                + "LEFT JOIN portefeuille p ON p.action_id = dv.action_id "
                + "WHERE (dv.date_detachement > ? AND dv.date_detachement <= ?) "
                + "   OR (dv.date_reglement >= ? AND dv.date_reglement <= ?)";
        try (PreparedStatement pst = cnx.prepareStatement(sql)) {
            java.sql.Date j = java.sql.Date.valueOf(jour), l = java.sql.Date.valueOf(limite);
            pst.setDate(1, j);
            pst.setDate(2, j);
            pst.setDate(3, l);
            pst.setDate(4, j);
            pst.setDate(5, l);
            try (ResultSet rs = pst.executeQuery()) {
                while (rs.next()) {
                    int quantite = rs.getInt("quantite");
                    if (quantite <= 0) continue;               // titre non détenu : pas concerné
                    String symbole = rs.getString("symbole");
                    double montant = rs.getDouble("montant_par_action");
                    LocalDate det = rs.getDate("date_detachement").toLocalDate();
                    java.sql.Date reg = rs.getDate("date_reglement");

                    if (det.isAfter(jour) && !det.isAfter(limite)) {
                        liste.add(new Evenement(TypeEvenement.DETACHEMENT, symbole, det, montant, quantite));
                    }
                    if (reg != null) {
                        LocalDate r = reg.toLocalDate();
                        if (!r.isBefore(jour) && !r.isAfter(limite)) {
                            liste.add(new Evenement(TypeEvenement.REGLEMENT, symbole, r, montant, quantite));
                        }
                    }
                }
            }
        }
        liste.sort(Comparator.comparing(Evenement::date));
        return liste;
    }

    private List<Dividende> dividendesDetachesLe(LocalDate d) throws SQLException {
        List<Dividende> liste = new ArrayList<>();
        String sql = "SELECT a.symbole, dv.montant_par_action, p.quantite "
                + "FROM dividende dv JOIN action a ON a.id = dv.action_id "
                + "JOIN portefeuille p ON p.action_id = dv.action_id AND p.quantite > 0 "
                + "WHERE dv.date_detachement = ?";
        try (PreparedStatement pst = cnx.prepareStatement(sql)) {
            pst.setDate(1, java.sql.Date.valueOf(d));
            try (ResultSet rs = pst.executeQuery()) {
                while (rs.next()) liste.add(new Dividende(rs.getString(1), rs.getDouble(2), rs.getInt(3)));
            }
        }
        return liste;
    }
}
