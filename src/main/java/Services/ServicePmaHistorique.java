package Services;

import Entities.PmaHistorique;
import Entities.Portefeuille;
import Utils.MyDatabase;

import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Gere le snapshot annuel du PMA (Prix Moyen d'Achat) et de la quantite
 * de chaque position, capture au 31/12 de chaque annee.
 *
 * Logique :
 *  - Un snapshot par (action, annee) — jamais de doublon (UNIQUE en base)
 *  - Capture automatique declenchee au demarrage de l'app si on est
 *    le 1er janvier ou apres, et que le snapshot de l'annee precedente
 *    n'existe pas encore
 *  - Permet aussi une saisie manuelle pour rattraper les annees passees
 *    (ex: 2025, deja terminee avant la mise en place de ce mecanisme)
 */
public class ServicePmaHistorique {

    Connection cnx;
    private final ServicePortefeuille servicePortefeuille = new ServicePortefeuille();

    public ServicePmaHistorique() {
        cnx = MyDatabase.getInstance().getCnx();
    }

    /**
     * Capture le snapshot PMA de l'annee precedente pour toutes les
     * positions ouvertes, UNIQUEMENT si ce snapshot n'existe pas deja.
     * Idempotente — sans risque si relancee plusieurs fois.
     *
     * @return nombre de snapshots crees
     */
    public int capturerSnapshotAnneePrecedente() {
        int anneePrecedente = LocalDate.now().getYear() - 1;

        if (snapshotAnneeExisteDeja(anneePrecedente)) {
            System.out.println("[ServicePmaHistorique] Snapshot " + anneePrecedente
                    + " deja present - capture ignoree.");
            return 0;
        }

        int count = 0;
        try {
            List<Portefeuille> positions = servicePortefeuille.getPositionsOuvertes();
            LocalDate dateSnapshot = LocalDate.of(anneePrecedente, 12, 31);

            for (Portefeuille p : positions) {
                boolean ok = enregistrer(p.getActionId(), anneePrecedente,
                        p.getPrixMoyenAchat(), p.getQuantite(), dateSnapshot);
                if (ok) count++;
            }
            System.out.println("[ServicePmaHistorique] " + count
                    + " snapshot(s) PMA cree(s) pour l'annee " + anneePrecedente);

        } catch (SQLException e) {
            e.printStackTrace();
        }

        return count;
    }

    private boolean snapshotAnneeExisteDeja(int annee) {
        String req = "SELECT COUNT(*) AS n FROM pma_historique WHERE annee = ?";
        try {
            PreparedStatement pst = cnx.prepareStatement(req);
            pst.setInt(1, annee);
            ResultSet rs = pst.executeQuery();
            if (rs.next()) return rs.getInt("n") > 0;
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return false;
    }

    /**
     * Enregistre un snapshot PMA pour une action a une annee donnee.
     * Idempotent — utilise ON DUPLICATE KEY UPDATE.
     * Peut etre appelee manuellement pour rattraper une annee passee.
     */
    public boolean enregistrer(int actionId, int annee, double pma,
                               int quantite, LocalDate dateSnapshot) {
        String req = "INSERT INTO pma_historique (action_id, annee, pma, quantite, date_snapshot) " +
                "VALUES (?, ?, ?, ?, ?) " +
                "ON DUPLICATE KEY UPDATE pma = VALUES(pma), quantite = VALUES(quantite), " +
                "date_snapshot = VALUES(date_snapshot)";
        try {
            PreparedStatement pst = cnx.prepareStatement(req);
            pst.setInt(1, actionId);
            pst.setInt(2, annee);
            pst.setDouble(3, pma);
            pst.setInt(4, quantite);
            pst.setDate(5, Date.valueOf(dateSnapshot));
            pst.executeUpdate();
            return true;
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    /** Retourne le PMA fige pour une action a une annee donnee, ou null. */
    public Double getPmaAnnee(int actionId, int annee) throws SQLException {
        String req = "SELECT pma FROM pma_historique WHERE action_id = ? AND annee = ?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, actionId);
        pst.setInt(2, annee);
        ResultSet rs = pst.executeQuery();
        if (rs.next()) {
            return rs.getDouble("pma");
        }
        return null;
    }

    /** Retourne la quantite figee pour une action a une annee donnee, ou null. */
    public Integer getQuantiteAnnee(int actionId, int annee) throws SQLException {
        String req = "SELECT quantite FROM pma_historique WHERE action_id = ? AND annee = ?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, actionId);
        pst.setInt(2, annee);
        ResultSet rs = pst.executeQuery();
        if (rs.next()) {
            return rs.getInt("quantite");
        }
        return null;
    }

    /** Retourne le snapshot complet (PMA + quantite) pour une action a une annee. */
    public PmaHistorique getSnapshot(int actionId, int annee) throws SQLException {
        String req = "SELECT * FROM pma_historique WHERE action_id = ? AND annee = ?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, actionId);
        pst.setInt(2, annee);
        ResultSet rs = pst.executeQuery();
        if (rs.next()) {
            return mapRow(rs);
        }
        return null;
    }

    public List<PmaHistorique> getHistoriqueComplet(int actionId) throws SQLException {
        List<PmaHistorique> liste = new ArrayList<>();
        String req = "SELECT * FROM pma_historique WHERE action_id = ? ORDER BY annee ASC";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, actionId);
        ResultSet rs = pst.executeQuery();
        while (rs.next()) {
            liste.add(mapRow(rs));
        }
        return liste;
    }

    private PmaHistorique mapRow(ResultSet rs) throws SQLException {
        return new PmaHistorique(
                rs.getInt("id"),
                rs.getInt("action_id"),
                rs.getInt("annee"),
                rs.getDouble("pma"),
                rs.getInt("quantite"),
                rs.getDate("date_snapshot").toLocalDate(),
                rs.getTimestamp("created_at").toLocalDateTime()
        );
    }
}