package Services;

import Entities.Action;
import Entities.CoursHistorique;
import Entities.Portefeuille;
import Utils.MyDatabase;

import java.sql.*;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Gère l'historique quotidien des positions : cours du marché, quantité
 * détenue et PMA, capturés à chaque clôture de journée.
 *
 * Logique :
 *  - Un snapshot par (action, jour) — contrainte UNIQUE en base
 *  - Les weekends et jours fériés BVMT sont ignorés
 *  - La capture est déclenchée explicitement par le bouton
 *    "Clôture de la journée" (plus au démarrage de l'app)
 *  - Idempotent PAR ACTION via ON DUPLICATE KEY UPDATE : recliquer sur
 *    la clôture le même jour rafraîchit les valeurs sans créer de doublon
 *
 * Le PMA est capturé chaque jour (en plus du snapshot annuel de
 * pma_historique) pour permettre de reconstituer intégralement le
 * portefeuille à n'importe quelle date clôturée, avec le P/L latent tel
 * qu'il était ce jour-là.
 */
public class ServiceCoursHistorique {

    Connection cnx;
    private final ServiceAction       serviceAction       = new ServiceAction();
    private final ServicePrixMarche   servicePrixMarche   = new ServicePrixMarche();
    private final ServicePortefeuille servicePortefeuille = new ServicePortefeuille();

    public ServiceCoursHistorique() {
        cnx = MyDatabase.getInstance().getCnx();
    }

    // ══════════════════════════════════════════════
    // Jours fériés BVMT — à mettre à jour chaque année
    // ══════════════════════════════════════════════

    private static final Set<LocalDate> JOURS_FERIES = Set.of(
            LocalDate.of(2026, 1, 1),
            LocalDate.of(2026, 1, 14),
            LocalDate.of(2026, 3, 20),
            LocalDate.of(2026, 4, 9),
            LocalDate.of(2026, 5, 1),
            LocalDate.of(2026, 7, 25),
            LocalDate.of(2026, 8, 13),
            LocalDate.of(2026, 10, 15),
            LocalDate.of(2026, 11, 7)
            // Aïd el-Fitr, Aïd el-Adha, Mouled : dates lunaires variables,
            // à ajouter manuellement selon l'annonce officielle BVMT
    );

    /** Vérifie si une date est un jour ouvré BVMT (ni weekend, ni férié). */
    public boolean estJourOuvre(LocalDate date) {
        DayOfWeek jour = date.getDayOfWeek();
        if (jour == DayOfWeek.SATURDAY || jour == DayOfWeek.SUNDAY) return false;
        return !JOURS_FERIES.contains(date);
    }

    // ══════════════════════════════════════════════
    // Clôture de journée
    // ══════════════════════════════════════════════

    /**
     * Capture le cours, la quantité et le PMA de chaque action active
     * pour la date du jour.
     *
     * @return nombre de lignes créées ou mises à jour
     */
    public int capturerSnapshotDuJour() {
        return capturerSnapshotPourDate(LocalDate.now());
    }

    /**
     * Variante avec date explicite — permet de rattraper un jour ouvré
     * manqué sans attendre la prochaine clôture.
     */
    public int capturerSnapshotPourDate(LocalDate date) {
        System.out.println("[ServiceCoursHistorique] >>> Clôture pour " + date);

        if (!estJourOuvre(date)) {
            System.out.println("[ServiceCoursHistorique] " + date
                    + " n'est pas un jour ouvré BVMT — clôture ignorée.");
            return 0;
        }

        int count = 0;
        try {
            List<Action> actions = serviceAction.getActives();
            Map<String, Double> coursMap = servicePrixMarche.getTousLesCours();
            System.out.println("[ServiceCoursHistorique] " + actions.size()
                    + " actions actives, " + coursMap.size() + " cours récupérés");

            for (Action a : actions) {
                // Quantité et PMA sont TOUJOURS capturés, même si le cours
                // du jour est introuvable — ce sont eux qui doivent rester
                // continus jour après jour.
                Portefeuille position = resoudrePosition(a);
                int    quantite = position != null ? position.getQuantite()       : 0;
                double pma      = position != null ? position.getPrixMoyenAchat() : 0.0;

                double cours = resoudreCours(a, coursMap);
                CoursHistorique.Source source;

                if (cours >= 0) {
                    source = (a.isModeManuel() && a.getCoursManuel() != null)
                            ? CoursHistorique.Source.MANUEL
                            : CoursHistorique.Source.ILBOURSA;
                } else {
                    // Cours live indisponible : repli sur le dernier cours
                    // connu pour ne pas créer de trou dans la courbe.
                    Double dernierConnu = getCoursADate(a.getId(), date.minusDays(1));
                    cours = dernierConnu != null ? dernierConnu : 0.0;
                    source = CoursHistorique.Source.ILBOURSA;
                    System.out.println("[ServiceCoursHistorique]   ⚠ " + a.getNom()
                            + " — cours indisponible, repli = " + cours);
                }

                if (enregistrer(a.getId(), date, cours, quantite, pma, source)) count++;
            }
            System.out.println("[ServiceCoursHistorique] <<< " + count
                    + " ligne(s) enregistrée(s) pour " + date);

        } catch (SQLException e) {
            System.err.println("[ServiceCoursHistorique] ERREUR SQL pendant la clôture :");
            e.printStackTrace();
        }

        return count;
    }

    /** Une journée est clôturée dès qu'un snapshot existe pour cette date. */
    public boolean journeeEstCloturee(LocalDate date) {
        String req = "SELECT COUNT(*) AS n FROM cours_historique WHERE date_cours = ?";
        try {
            PreparedStatement pst = cnx.prepareStatement(req);
            pst.setDate(1, Date.valueOf(date));
            ResultSet rs = pst.executeQuery();
            if (rs.next()) return rs.getInt("n") > 0;
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return false;
    }

    /**
     * Annule la clôture d'une journée en supprimant tous ses snapshots.
     *
     * Attention : supprime aussi les snapshots des actions qui ne sont
     * plus en portefeuille. Si la journée est reclôturée après une vente,
     * ces positions n'auront plus de point pour ce jour-là.
     *
     * @return nombre de lignes supprimées
     */
    public int annulerCloture(LocalDate date) {
        String req = "DELETE FROM cours_historique WHERE date_cours = ?";
        try {
            PreparedStatement pst = cnx.prepareStatement(req);
            pst.setDate(1, Date.valueOf(date));
            return pst.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
            return 0;
        }
    }

    // ══════════════════════════════════════════════
    // Écriture
    // ══════════════════════════════════════════════

    /**
     * Enregistre un snapshot (cours + quantité + PMA) pour une action à
     * une date donnée. Idempotent — ON DUPLICATE KEY UPDATE.
     */
    public boolean enregistrer(int actionId, LocalDate date, double cours,
                               int quantite, double pma, CoursHistorique.Source source) {
        String req = "INSERT INTO cours_historique " +
                "(action_id, date_cours, cours, quantite, pma, source) " +
                "VALUES (?, ?, ?, ?, ?, ?) " +
                "ON DUPLICATE KEY UPDATE cours = VALUES(cours), quantite = VALUES(quantite), " +
                "pma = VALUES(pma), source = VALUES(source)";
        try {
            PreparedStatement pst = cnx.prepareStatement(req);
            pst.setInt(1, actionId);
            pst.setDate(2, Date.valueOf(date));
            pst.setDouble(3, cours);
            pst.setInt(4, quantite);
            pst.setDouble(5, pma);
            pst.setString(6, source.name());
            pst.executeUpdate();
            return true;
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    // ══════════════════════════════════════════════
    // Portefeuille historique
    // ══════════════════════════════════════════════

    /**
     * Reconstitue le portefeuille tel qu'il était à une date clôturée —
     * uniquement les positions détenues ce jour-là (quantité > 0), avec
     * l'action jointe pour l'affichage.
     *
     * Chaque ligne porte cours, quantité et PMA figés, ce qui permet de
     * recalculer valorisation, solde comptable et P/L latent historiques
     * via les méthodes dérivées de CoursHistorique.
     */
    public List<CoursHistorique> getPortefeuilleADate(LocalDate date) throws SQLException {
        List<CoursHistorique> liste = new ArrayList<>();
        String req = "SELECT ch.*, a.symbole, a.nom AS action_nom, a.secteur, " +
                "a.marche, a.devise, a.actif, a.isin " +
                "FROM cours_historique ch " +
                "JOIN action a ON ch.action_id = a.id " +
                "WHERE ch.date_cours = ? AND ch.quantite > 0 " +
                "ORDER BY (ch.cours * ch.quantite) DESC";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setDate(1, Date.valueOf(date));
        ResultSet rs = pst.executeQuery();
        while (rs.next()) {
            CoursHistorique ch = mapRow(rs);
            Action a = new Action(
                    rs.getInt("action_id"),
                    rs.getString("symbole"),
                    rs.getString("action_nom"),
                    rs.getString("secteur"),
                    rs.getString("marche"),
                    rs.getString("devise"),
                    rs.getBoolean("actif")
            );
            a.setIsin(rs.getString("isin"));
            ch.setAction(a);
            liste.add(ch);
        }
        return liste;
    }

    /** Dates clôturées disponibles, la plus récente en premier. */
    public List<LocalDate> getDatesCloturees() throws SQLException {
        List<LocalDate> dates = new ArrayList<>();
        String req = "SELECT DISTINCT date_cours FROM cours_historique ORDER BY date_cours DESC";
        Statement st = cnx.createStatement();
        ResultSet rs = st.executeQuery(req);
        while (rs.next()) {
            dates.add(rs.getDate("date_cours").toLocalDate());
        }
        return dates;
    }

    // ══════════════════════════════════════════════
    // Lecture — graphiques et calculs
    // ══════════════════════════════════════════════

    public List<CoursHistorique> getHistorique(int actionId) throws SQLException {
        List<CoursHistorique> liste = new ArrayList<>();
        String req = "SELECT * FROM cours_historique WHERE action_id = ? ORDER BY date_cours ASC";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, actionId);
        ResultSet rs = pst.executeQuery();
        while (rs.next()) liste.add(mapRow(rs));
        return liste;
    }

    public List<CoursHistorique> getHistoriqueDepuis(int actionId, LocalDate depuis) throws SQLException {
        List<CoursHistorique> liste = new ArrayList<>();
        String req = "SELECT * FROM cours_historique " +
                "WHERE action_id = ? AND date_cours >= ? ORDER BY date_cours ASC";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, actionId);
        pst.setDate(2, Date.valueOf(depuis));
        ResultSet rs = pst.executeQuery();
        while (rs.next()) liste.add(mapRow(rs));
        return liste;
    }

    /**
     * Cours d'une action à une date précise, ou le dernier cours connu
     * avant cette date si elle n'a pas de snapshot (weekend, férié).
     */
    public Double getCoursADate(int actionId, LocalDate date) throws SQLException {
        return getChampADate(actionId, date, "cours");
    }

    /** Quantité détenue à une date, selon le même principe de repli. */
    public Integer getQuantiteADate(int actionId, LocalDate date) throws SQLException {
        Double v = getChampADate(actionId, date, "quantite");
        return v != null ? v.intValue() : null;
    }

    /** PMA figé à une date, selon le même principe de repli. */
    public Double getPmaADate(int actionId, LocalDate date) throws SQLException {
        return getChampADate(actionId, date, "pma");
    }

    /**
     * Lecture d'un champ numérique du snapshot le plus proche (à cette
     * date ou avant). Le nom de colonne vient exclusivement d'appels
     * internes, jamais d'une saisie utilisateur.
     */
    private Double getChampADate(int actionId, LocalDate date, String colonne) throws SQLException {
        String req = "SELECT " + colonne + " AS valeur FROM cours_historique " +
                "WHERE action_id = ? AND date_cours <= ? " +
                "ORDER BY date_cours DESC LIMIT 1";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, actionId);
        pst.setDate(2, Date.valueOf(date));
        ResultSet rs = pst.executeQuery();
        if (rs.next()) return rs.getDouble("valeur");
        return null;
    }

    /**
     * Valeur totale du portefeuille à une date passée, calculée
     * directement depuis les snapshots de cette date.
     *
     * Contrairement à l'ancienne version qui partait des positions
     * ACTUELLES, celle-ci utilise les quantités réellement détenues ce
     * jour-là — ce qui corrige les sauts aberrants de la courbe
     * d'évolution et du calcul de TWR quand des positions ont été
     * ouvertes ou soldées depuis.
     *
     * Retourne 0 si la date n'a pas été clôturée.
     */
    public double getValeurPortefeuilleADate(LocalDate date) throws SQLException {
        String req = "SELECT COALESCE(SUM(cours * quantite), 0) AS total " +
                "FROM cours_historique WHERE date_cours = ?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setDate(1, Date.valueOf(date));
        ResultSet rs = pst.executeQuery();
        if (rs.next()) return rs.getDouble("total");
        return 0.0;
    }

    /**
     * Surcharge conservée pour compatibilité avec les appels existants —
     * le paramètre servicePortefeuille n'est plus utilisé depuis que le
     * calcul se fait sur les snapshots.
     */
    @Deprecated
    public double getValeurPortefeuilleADate(LocalDate date,
                                             ServicePortefeuille ignore) throws SQLException {
        return getValeurPortefeuilleADate(date);
    }

    /** Solde comptable (quantité × PMA) du portefeuille à une date. */
    public double getSoldeComptableADate(LocalDate date) throws SQLException {
        String req = "SELECT COALESCE(SUM(pma * quantite), 0) AS total " +
                "FROM cours_historique WHERE date_cours = ?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setDate(1, Date.valueOf(date));
        ResultSet rs = pst.executeQuery();
        if (rs.next()) return rs.getDouble("total");
        return 0.0;
    }

    // ══════════════════════════════════════════════
    // Helpers privés
    // ══════════════════════════════════════════════

    private double resoudreCours(Action a, Map<String, Double> coursMap) {
        if (a.isModeManuel() && a.getCoursManuel() != null) {
            return a.getCoursManuel();
        }
        if (a.getNomIlboursa() != null && !a.getNomIlboursa().isBlank()) {
            Double c = coursMap.get(a.getNomIlboursa().trim().toUpperCase());
            if (c != null) return c;
        }
        if (a.getNom() != null) {
            Double c = coursMap.get(a.getNom().trim().toUpperCase());
            if (c != null) return c;
        }
        return -1.0;
    }

    private Portefeuille resoudrePosition(Action a) {
        try {
            return servicePortefeuille.getByActionId(a.getId());
        } catch (SQLException e) {
            e.printStackTrace();
            return null;
        }
    }

    private CoursHistorique mapRow(ResultSet rs) throws SQLException {
        return new CoursHistorique(
                rs.getInt("id"),
                rs.getInt("action_id"),
                rs.getDate("date_cours").toLocalDate(),
                rs.getDouble("cours"),
                rs.getInt("quantite"),
                rs.getDouble("pma"),
                CoursHistorique.Source.valueOf(rs.getString("source")),
                rs.getTimestamp("created_at").toLocalDateTime()
        );
    }
}