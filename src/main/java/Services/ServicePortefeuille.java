package Services;

import Entities.Action;
import Entities.Portefeuille;
import Utils.MyDatabase;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class ServicePortefeuille implements IService<Portefeuille> {

    Connection cnx;

    public ServicePortefeuille() {
        cnx = MyDatabase.getInstance().getCnx();
    }

    @Override
    public long add(Portefeuille portefeuille) throws SQLException {
        String req = "INSERT INTO portefeuille (action_id, quantite, prix_moyen_achat, valeur_totale_investie) " +
                "VALUES (?, ?, ?, ?)";
        PreparedStatement pst = cnx.prepareStatement(req, Statement.RETURN_GENERATED_KEYS);

        pst.setInt(1, portefeuille.getActionId());
        pst.setInt(2, portefeuille.getQuantite());
        pst.setDouble(3, portefeuille.getPrixMoyenAchat());
        pst.setDouble(4, portefeuille.getValeurTotaleInvestie());

        pst.executeUpdate();

        ResultSet rs = pst.getGeneratedKeys();
        if (rs.next()) {
            long id = rs.getLong(1);
            portefeuille.setId((int) id);
            System.out.println("Portefeuille ajoute avec ID: " + id);
            return id;
        }
        return -1;
    }

    @Override
    public void update(Portefeuille portefeuille) throws SQLException {
        String req = "UPDATE portefeuille SET quantite=?, prix_moyen_achat=?, valeur_totale_investie=? " +
                "WHERE id=?";
        PreparedStatement pst = cnx.prepareStatement(req);

        pst.setInt(1, portefeuille.getQuantite());
        pst.setDouble(2, portefeuille.getPrixMoyenAchat());
        pst.setDouble(3, portefeuille.getValeurTotaleInvestie());
        pst.setInt(4, portefeuille.getId());

        pst.executeUpdate();
        System.out.println("Portefeuille mis a jour.");
    }

    @Override
    public void delete(Portefeuille portefeuille) throws SQLException {
        String req = "DELETE FROM portefeuille WHERE id=?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, portefeuille.getId());
        pst.executeUpdate();
        System.out.println("Portefeuille supprime.");
    }

    @Override
    public List<Portefeuille> getAll() throws SQLException {
        List<Portefeuille> liste = new ArrayList<>();
        String req = "SELECT p.*, " +
                "a.symbole, a.nom, a.secteur, a.marche, a.devise, a.actif, " +
                "a.isin, a.nom_ilboursa, a.cours_manuel, a.mode_manuel " +
                "FROM portefeuille p " +
                "JOIN action a ON p.action_id = a.id " +
                "ORDER BY a.nom";
        Statement st = cnx.createStatement();
        ResultSet rs = st.executeQuery(req);
        while (rs.next()) {
            liste.add(mapRow(rs));
        }
        return liste;
    }

    public Portefeuille getByActionId(int actionId) throws SQLException {
        String req = "SELECT p.*, " +
                "a.symbole, a.nom, a.secteur, a.marche, a.devise, a.actif, " +
                "a.isin, a.nom_ilboursa, a.cours_manuel, a.mode_manuel " +
                "FROM portefeuille p " +
                "JOIN action a ON p.action_id = a.id " +
                "WHERE p.action_id=?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, actionId);
        ResultSet rs = pst.executeQuery();
        if (rs.next()) {
            return mapRow(rs);
        }
        return null;
    }

    public List<Portefeuille> getPositionsOuvertes() throws SQLException {
        List<Portefeuille> liste = new ArrayList<>();
        String req = "SELECT p.*, " +
                "a.symbole, a.nom, a.secteur, a.marche, a.devise, a.actif, " +
                "a.isin, a.nom_ilboursa, a.cours_manuel, a.mode_manuel " +
                "FROM portefeuille p " +
                "JOIN action a ON p.action_id = a.id " +
                "WHERE p.quantite > 0 " +
                "ORDER BY a.nom";
        Statement st = cnx.createStatement();
        ResultSet rs = st.executeQuery(req);
        while (rs.next()) {
            liste.add(mapRow(rs));
        }
        return liste;
    }

    public void appliquerAchat(int actionId, int quantiteAchetee, double prixUnitaire) throws SQLException {
        Portefeuille position = getByActionId(actionId);

        if (position == null) {
            Portefeuille nouveau = new Portefeuille(actionId, quantiteAchetee, prixUnitaire,
                    quantiteAchetee * prixUnitaire);
            add(nouveau);
        } else {
            position.appliquerAchat(quantiteAchetee, prixUnitaire);
            update(position);
        }
    }

    public double appliquerVente(int actionId, int quantiteVendue, double prixVente) throws SQLException {
        Portefeuille position = getByActionId(actionId);

        if (position == null || position.getQuantite() < quantiteVendue) {
            throw new IllegalArgumentException(
                    "Quantite insuffisante en portefeuille pour cette vente.");
        }

        double gain = position.appliquerVente(quantiteVendue, prixVente);
        update(position);
        return gain;
    }

    /**
     * Met a jour la provision N-1 (annee precedente) d'une position.
     * Champ saisi manuellement — voir colProvision dans PortefeuilleController.
     */
    public void setProvisionAnneePrecedente(int positionId, double provision) throws SQLException {
        String req = "UPDATE portefeuille SET provision_n_moins_1 = ? WHERE id = ?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setDouble(1, provision);
        pst.setInt(2, positionId);
        pst.executeUpdate();
    }

    public int countByActionId(int actionId) throws SQLException {
        PreparedStatement pst = cnx.prepareStatement(
                "SELECT COUNT(*) FROM portefeuille WHERE action_id = ?");
        pst.setInt(1, actionId);
        ResultSet rs = pst.executeQuery();
        return rs.next() ? rs.getInt(1) : 0;
    }
    public void deleteByActionId(int actionId) throws SQLException {
        PreparedStatement pst = cnx.prepareStatement(
                "DELETE FROM portefeuille WHERE action_id = ?");
        pst.setInt(1, actionId);
        pst.executeUpdate();
    }
    private Portefeuille mapRow(ResultSet rs) throws SQLException {
        Portefeuille p = new Portefeuille(
                rs.getInt("id"),
                rs.getInt("action_id"),
                rs.getInt("quantite"),
                rs.getDouble("prix_moyen_achat"),
                rs.getDouble("valeur_totale_investie"),
                rs.getTimestamp("derniere_maj").toLocalDateTime()
        );

        // Provision N-1 — champ saisi manuellement, persiste sur portefeuille
        p.setProvisionAnneePrecedente(rs.getDouble("provision_n_moins_1"));

        // Attache l'Action jointe — inclut isin + nom_ilboursa + cours_manuel
        // + mode_manuel pour resoudre le cours marche et afficher l'ISIN
        // sans requete supplementaire.
        Action a = new Action(
                rs.getInt("action_id"),
                rs.getString("symbole"),
                rs.getString("nom"),
                rs.getString("secteur"),
                rs.getString("marche"),
                rs.getString("devise"),
                rs.getBoolean("actif")
        );
        a.setIsin(rs.getString("isin"));
        a.setNomIlboursa(rs.getString("nom_ilboursa"));
        a.setCoursManuel(rs.getObject("cours_manuel") != null ? rs.getDouble("cours_manuel") : null);
        a.setModeManuel(rs.getBoolean("mode_manuel"));

        p.setAction(a);
        return p;
    }
}