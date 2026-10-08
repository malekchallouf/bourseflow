package Services;

import Entities.Action;
import Utils.MyDatabase;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class ServiceAction implements IService<Action> {

    Connection cnx;

    public ServiceAction() {
        cnx = MyDatabase.getInstance().getCnx();
    }

    // ─────────────────────────────────────────
    // ADD
    // ─────────────────────────────────────────
    @Override
    public long add(Action action) throws SQLException {
        String req = "INSERT INTO action (symbole, nom, secteur, marche, devise, actif, " +
                "nom_ilboursa, isin, cours_manuel, mode_manuel, " +
                "nombre_titres, flottant, compartiment, groupe, mode_cotation, nominal, depositaire) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        PreparedStatement pst = cnx.prepareStatement(req, Statement.RETURN_GENERATED_KEYS);

        pst.setString(1,  action.getSymbole());
        pst.setString(2,  action.getNom());
        pst.setString(3,  action.getSecteur());
        pst.setString(4,  action.getMarche() != null ? action.getMarche() : "BVMT");
        pst.setString(5,  action.getDevise() != null ? action.getDevise() : "TND");
        pst.setBoolean(6, action.isActif());
        pst.setString(7,  action.getNomIlboursa());
        pst.setString(8,  action.getIsin());

        if (action.getCoursManuel() != null)
            pst.setDouble(9, action.getCoursManuel());
        else
            pst.setNull(9, java.sql.Types.DOUBLE);

        pst.setBoolean(10, action.isModeManuel());

        if (action.getNombreTitres() != null)
            pst.setLong(11, action.getNombreTitres());
        else
            pst.setNull(11, java.sql.Types.BIGINT);

        pst.setString(12, action.getFlottant());
        pst.setString(13, action.getCompartiment());
        pst.setString(14, action.getGroupe());
        pst.setString(15, action.getModeCotation());
        pst.setString(16, action.getNominal());
        pst.setString(17, action.getDepositaire());

        pst.executeUpdate();

        ResultSet rs = pst.getGeneratedKeys();
        if (rs.next()) {
            long id = rs.getLong(1);
            action.setId((int) id);
            System.out.println("[ServiceAction] Action ajoutée avec ID: " + id);
            return id;
        }
        return -1;
    }

    // ─────────────────────────────────────────
    // UPDATE
    // ─────────────────────────────────────────
    @Override
    public void update(Action action) throws SQLException {
        String req = "UPDATE action SET symbole=?, nom=?, secteur=?, marche=?, devise=?, actif=?, " +
                "nom_ilboursa=?, isin=?, cours_manuel=?, mode_manuel=?, " +
                "nombre_titres=?, flottant=?, compartiment=?, groupe=?, " +
                "mode_cotation=?, nominal=?, depositaire=? WHERE id=?";
        PreparedStatement pst = cnx.prepareStatement(req);

        pst.setString(1,  action.getSymbole());
        pst.setString(2,  action.getNom());
        pst.setString(3,  action.getSecteur());
        pst.setString(4,  action.getMarche() != null ? action.getMarche() : "BVMT");
        pst.setString(5,  action.getDevise() != null ? action.getDevise() : "TND");
        pst.setBoolean(6, action.isActif());
        pst.setString(7,  action.getNomIlboursa());
        pst.setString(8,  action.getIsin());

        if (action.getCoursManuel() != null)
            pst.setDouble(9, action.getCoursManuel());
        else
            pst.setNull(9, java.sql.Types.DOUBLE);

        pst.setBoolean(10, action.isModeManuel());

        if (action.getNombreTitres() != null)
            pst.setLong(11, action.getNombreTitres());
        else
            pst.setNull(11, java.sql.Types.BIGINT);

        pst.setString(12, action.getFlottant());
        pst.setString(13, action.getCompartiment());
        pst.setString(14, action.getGroupe());
        pst.setString(15, action.getModeCotation());
        pst.setString(16, action.getNominal());
        pst.setString(17, action.getDepositaire());
        pst.setInt(18,    action.getId());

        pst.executeUpdate();
        System.out.println("[ServiceAction] Action modifiée : " + action.getSymbole());
    }

    // ─────────────────────────────────────────
    // DELETE
    // ─────────────────────────────────────────
    @Override
    public void delete(Action action) throws SQLException {
        String req = "DELETE FROM action WHERE id=?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, action.getId());
        pst.executeUpdate();
        System.out.println("Action supprimée.");
    }

    // ─────────────────────────────────────────
    // GET ALL
    // ─────────────────────────────────────────
    @Override
    public List<Action> getAll() throws SQLException {
        List<Action> liste = new ArrayList<>();
        String req = "SELECT * FROM action ORDER BY nom";
        Statement st = cnx.createStatement();
        ResultSet rs = st.executeQuery(req);
        while (rs.next()) {
            liste.add(mapRow(rs));

        }
        return liste;
    }

    // ─────────────────────────────────────────
    // EXTRA METHODS
    // ─────────────────────────────────────────

    public List<Action> getActives() throws SQLException {
        List<Action> liste = new ArrayList<>();
        String req = "SELECT * FROM action WHERE actif=1 ORDER BY nom";
        Statement st = cnx.createStatement();
        ResultSet rs = st.executeQuery(req);
        while (rs.next()) {
            liste.add(mapRow(rs));
        }
        return liste;
    }

    public Action getBySymbole(String symbole) throws SQLException {
        String req = "SELECT * FROM action WHERE symbole=?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setString(1, symbole);
        ResultSet rs = pst.executeQuery();
        if (rs.next()) return mapRow(rs);
        return null;
    }

    public Action getById(int id) throws SQLException {
        String req = "SELECT * FROM action WHERE id=?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, id);
        ResultSet rs = pst.executeQuery();
        if (rs.next()) return mapRow(rs);
        return null;
    }

    public List<Action> search(String keyword) throws SQLException {
        List<Action> liste = new ArrayList<>();
        String req = "SELECT * FROM action WHERE nom LIKE ? OR symbole LIKE ? ORDER BY nom";
        PreparedStatement pst = cnx.prepareStatement(req);
        String pattern = "%" + keyword + "%";
        pst.setString(1, pattern);
        pst.setString(2, pattern);
        ResultSet rs = pst.executeQuery();
        while (rs.next()) {
            liste.add(mapRow(rs));
        }
        return liste;
    }

    /**
     * Vérifie si une action a des transactions ou une position en portefeuille.
     * Si oui, elle ne peut pas être supprimée définitivement (contrainte FK).
     */
    public boolean hasHistorique(int actionId) throws SQLException {
        String req = "SELECT " +
                "(SELECT COUNT(*) FROM transaction WHERE action_id = ?) + " +
                "(SELECT COUNT(*) FROM portefeuille WHERE action_id = ?) AS total";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, actionId);
        pst.setInt(2, actionId);
        ResultSet rs = pst.executeQuery();
        if (rs.next()) {
            return rs.getInt("total") > 0;
        }
        return false;
    }

    /**
     * Désactive une action au lieu de la supprimer (soft delete).
     * Préserve l'historique des transactions et la position portefeuille.
     */
    public void desactiver(Action action) throws SQLException {
        String req = "UPDATE action SET actif = false WHERE id = ?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, action.getId());
        pst.executeUpdate();
        action.setActif(false);
    }

    // ─────────────────────────────────────────
    // PRIVATE HELPER
    // ─────────────────────────────────────────

    private Action mapRow(ResultSet rs) throws SQLException {
        Action a = new Action(
                rs.getInt("id"),
                rs.getString("symbole"),
                rs.getString("nom"),
                rs.getString("secteur"),
                rs.getString("marche"),
                rs.getString("devise"),
                rs.getBoolean("actif"),
                rs.getString("nom_ilboursa"),
                rs.getString("isin"),
                rs.getObject("cours_manuel") != null ? rs.getDouble("cours_manuel") : null,
                rs.getBoolean("mode_manuel"),
                rs.getString("compartiment"),
                rs.getString("groupe"),
                rs.getString("mode_cotation"),
                rs.getString("nominal"),
                rs.getObject("nombre_titres") != null ? rs.getLong("nombre_titres") : null,
                rs.getString("flottant"),
                rs.getString("depositaire")
        );
        a.setNomIlboursa(rs.getString("nom_ilboursa"));
        a.setIsin(rs.getString("isin"));
        a.setCoursManuel(rs.getObject("cours_manuel") != null ? rs.getDouble("cours_manuel") : null);
        a.setModeManuel(rs.getBoolean("mode_manuel"));
        return a;
    }

    public void setCoursManuel(int actionId, double cours, boolean modeManuel) throws SQLException {
        String req = "UPDATE action SET cours_manuel = ?, mode_manuel = ? WHERE id = ?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setDouble(1, cours);
        pst.setBoolean(2, modeManuel);
        pst.setInt(3, actionId);
        pst.executeUpdate();
    }

    public void desactiverModeManuel(int actionId) throws SQLException {
        String req = "UPDATE action SET mode_manuel = FALSE WHERE id = ?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, actionId);
        pst.executeUpdate();
    }
}