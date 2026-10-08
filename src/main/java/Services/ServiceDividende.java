package Services;

import Entities.Dividende;
import Utils.MyDatabase;

import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Gere les bulletins de dividende (saisie manuelle ou import PDF) et calcule
 * le montant effectivement recu pour chaque position.
 *
 * Le calcul se base sur la quantite detenue la VEILLE de la date de
 * detachement (regle standard BVMT : il faut detenir le titre avant qu'il
 * ne cote ex-dividende — l'acheter le jour meme du detachement ne donne
 * pas droit au dividende).
 *
 * La quantite provient du snapshot quotidien cours_historique (colonne
 * quantite), capture chaque jour ouvre par ServiceCoursHistorique — source
 * fiable, plutot que reconstruite a posteriori depuis l'historique des
 * transactions (qui pouvait etre incoherent en cas de corrections
 * manuelles, trous, etc.).
 */
public class ServiceDividende {

    Connection cnx;
    private final ServiceCoursHistorique serviceCoursHistorique = new ServiceCoursHistorique();

    public ServiceDividende() {
        cnx = MyDatabase.getInstance().getCnx();
    }

    public long add(Dividende d) throws SQLException {
        String req = "INSERT INTO dividende (action_id, date_detachement, date_reglement, montant_par_action, note) " +
                "VALUES (?, ?, ?, ?, ?)";
        PreparedStatement pst = cnx.prepareStatement(req, Statement.RETURN_GENERATED_KEYS);
        pst.setInt(1, d.getActionId());
        pst.setDate(2, Date.valueOf(d.getDateDetachement()));
        pst.setDate(3, d.getDateReglement() != null ? Date.valueOf(d.getDateReglement()) : null);
        pst.setDouble(4, d.getMontantParAction());
        pst.setString(5, d.getNote());
        pst.executeUpdate();

        ResultSet rs = pst.getGeneratedKeys();
        if (rs.next()) {
            long id = rs.getLong(1);
            d.setId((int) id);
            return id;
        }
        return -1;
    }

    public void update(Dividende d) throws SQLException {
        String req = "UPDATE dividende SET date_detachement=?, date_reglement=?, montant_par_action=?, note=? WHERE id=?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setDate(1, Date.valueOf(d.getDateDetachement()));
        pst.setDate(2, d.getDateReglement() != null ? Date.valueOf(d.getDateReglement()) : null);
        pst.setDouble(3, d.getMontantParAction());
        pst.setString(4, d.getNote());
        pst.setInt(5, d.getId());
        pst.executeUpdate();
    }

    public void delete(int id) throws SQLException {
        String req = "DELETE FROM dividende WHERE id=?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, id);
        pst.executeUpdate();
    }

    public List<Dividende> getAll() throws SQLException {
        List<Dividende> liste = new ArrayList<>();
        String req = "SELECT * FROM dividende ORDER BY date_detachement DESC";
        Statement st = cnx.createStatement();
        ResultSet rs = st.executeQuery(req);
        while (rs.next()) {
            liste.add(mapRow(rs));
        }
        return liste;
    }

    /** Tous les bulletins de dividende pour une action donnee. */
    public List<Dividende> getByActionId(int actionId) throws SQLException {
        List<Dividende> liste = new ArrayList<>();
        String req = "SELECT * FROM dividende WHERE action_id = ? ORDER BY date_detachement DESC";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, actionId);
        ResultSet rs = pst.executeQuery();
        while (rs.next()) {
            liste.add(mapRow(rs));
        }
        return liste;
    }

    /**
     * Calcule le montant total de dividende effectivement recu pour une
     * action, en sommant tous les bulletins, chacun multiplie par la
     * quantite detenue la veille de la date de detachement (snapshot
     * cours_historique.quantite).
     *
     * Si aucun snapshot n'existe avant cette date (ex: dividende dont la
     * date de detachement est anterieure a la mise en place de la capture
     * quotidienne), la ligne est comptee pour 0 — voir le backfill evoque
     * precedemment si des dividendes passes doivent etre corriges.
     */
    public double getDividendeRecuParAction(int actionId) throws SQLException {
        List<Dividende> bulletins = getByActionId(actionId);
        double total = 0;

        for (Dividende d : bulletins) {
            LocalDate dateEligibilite = d.getDateDetachement().minusDays(1);
            Integer qte = serviceCoursHistorique.getQuantiteADate(actionId, dateEligibilite);
            if (qte != null) {
                total += qte * d.getMontantParAction();
            }
        }

        return total;
    }

    /**
     * Detail ligne par ligne du calcul — utile pour affichage ou debug.
     */
    public List<DividendeDetail> getDetailDividendeParAction(int actionId) throws SQLException {
        List<Dividende> bulletins = getByActionId(actionId);
        List<DividendeDetail> details = new ArrayList<>();

        for (Dividende d : bulletins) {
            LocalDate dateEligibilite = d.getDateDetachement().minusDays(1);
            Integer qte = serviceCoursHistorique.getQuantiteADate(actionId, dateEligibilite);
            int qteFinal = qte != null ? qte : 0;
            double montantRecu = qteFinal * d.getMontantParAction();
            details.add(new DividendeDetail(d, qteFinal, montantRecu));
        }

        return details;
    }

    public record DividendeDetail(Dividende bulletin, int quantiteDetenue, double montantRecu) {}

    private Dividende mapRow(ResultSet rs) throws SQLException {
        Date dReglement = rs.getDate("date_reglement");
        return new Dividende(
                rs.getInt("id"),
                rs.getInt("action_id"),
                rs.getDate("date_detachement").toLocalDate(),
                dReglement != null ? dReglement.toLocalDate() : null,
                rs.getDouble("montant_par_action"),
                rs.getString("note"),
                rs.getTimestamp("created_at").toLocalDateTime()
        );
    }

    public int countByActionId(int actionId) throws SQLException {
        PreparedStatement pst = cnx.prepareStatement(
                "SELECT COUNT(*) FROM dividende WHERE action_id = ?");
        pst.setInt(1, actionId);
        ResultSet rs = pst.executeQuery();
        return rs.next() ? rs.getInt(1) : 0;
    }

    public void deleteByActionId(int actionId) throws SQLException {
        PreparedStatement pst = cnx.prepareStatement(
                "DELETE FROM dividende WHERE action_id = ?");
        pst.setInt(1, actionId);
        pst.executeUpdate();
    }
}