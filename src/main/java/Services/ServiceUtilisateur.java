package Services;



import Entities.Utilisateur;
import Utils.MyDatabase;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class ServiceUtilisateur implements IService<Utilisateur> {

    Connection cnx;

    public ServiceUtilisateur() {
        cnx = MyDatabase.getInstance().getCnx();
    }

    // ─────────────────────────────────────────
    // ADD
    // ─────────────────────────────────────────
    @Override
    public long add(Utilisateur utilisateur) throws SQLException {
        String req = "INSERT INTO utilisateur (nom_utilisateur, mot_de_passe_hash, nom, prenom, role, actif) " +
                "VALUES (?, ?, ?, ?, ?, ?)";
        PreparedStatement pst = cnx.prepareStatement(req, Statement.RETURN_GENERATED_KEYS);

        pst.setString(1, utilisateur.getNomUtilisateur());
        pst.setString(2, utilisateur.getMotDePasseHash());
        pst.setString(3, utilisateur.getNom());
        pst.setString(4, utilisateur.getPrenom());
        pst.setString(5, utilisateur.getRole());
        pst.setBoolean(6, utilisateur.isActif());

        pst.executeUpdate();

        ResultSet rs = pst.getGeneratedKeys();
        if (rs.next()) {
            long id = rs.getLong(1);
            utilisateur.setId((int) id);
            System.out.println("Utilisateur ajouté avec ID: " + id);
            return id;
        }
        return -1;
    }

    // ─────────────────────────────────────────
    // UPDATE
    // ─────────────────────────────────────────
    @Override
    public void update(Utilisateur utilisateur) throws SQLException {
        String req = "UPDATE utilisateur SET nom_utilisateur=?, mot_de_passe_hash=?, " +
                "nom=?, prenom=?, role=?, actif=? WHERE id=?";
        PreparedStatement pst = cnx.prepareStatement(req);

        pst.setString(1, utilisateur.getNomUtilisateur());
        pst.setString(2, utilisateur.getMotDePasseHash());
        pst.setString(3, utilisateur.getNom());
        pst.setString(4, utilisateur.getPrenom());
        pst.setString(5, utilisateur.getRole());
        pst.setBoolean(6, utilisateur.isActif());
        pst.setInt(7, utilisateur.getId());

        pst.executeUpdate();
        System.out.println("Utilisateur modifié.");
    }

    // ─────────────────────────────────────────
    // DELETE
    // ─────────────────────────────────────────
    @Override
    public void delete(Utilisateur utilisateur) throws SQLException {
        String req = "DELETE FROM utilisateur WHERE id=?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, utilisateur.getId());
        pst.executeUpdate();
        System.out.println("Utilisateur supprimé.");
    }

    // ─────────────────────────────────────────
    // GET ALL
    // ─────────────────────────────────────────
    @Override
    public List<Utilisateur> getAll() throws SQLException {
        List<Utilisateur> liste = new ArrayList<>();
        String req = "SELECT * FROM utilisateur";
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

    /**
     * Find a user by their login username.
     * Used for the login screen.
     */
    public Utilisateur getByNomUtilisateur(String nomUtilisateur) throws SQLException {
        String req = "SELECT * FROM utilisateur WHERE nom_utilisateur=?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setString(1, nomUtilisateur);
        ResultSet rs = pst.executeQuery();
        if (rs.next()) {
            return mapRow(rs);
        }
        return null;
    }

    /**
     * Authenticate a user — returns the Utilisateur object if credentials match,
     * null otherwise. The password must already be hashed before calling this.
     */
    public Utilisateur authenticate(String nomUtilisateur, String motDePasseHash) throws SQLException {
        String req = "SELECT * FROM utilisateur WHERE nom_utilisateur=? AND mot_de_passe_hash=? AND actif=1";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setString(1, nomUtilisateur);
        pst.setString(2, motDePasseHash);
        ResultSet rs = pst.executeQuery();
        if (rs.next()) {
            Utilisateur u = mapRow(rs);
            updateDerniereConnexion(u.getId());
            return u;
        }
        return null;
    }

    /**
     * Update the last login timestamp.
     */
    public void updateDerniereConnexion(int id) throws SQLException {
        String req = "UPDATE utilisateur SET derniere_connexion=NOW() WHERE id=?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, id);
        pst.executeUpdate();
    }

    /**
     * Get only active users.
     */
    public List<Utilisateur> getActifs() throws SQLException {
        List<Utilisateur> liste = new ArrayList<>();
        String req = "SELECT * FROM utilisateur WHERE actif=1 ORDER BY nom, prenom";
        Statement st = cnx.createStatement();
        ResultSet rs = st.executeQuery(req);
        while (rs.next()) {
            liste.add(mapRow(rs));
        }
        return liste;
    }

    // ─────────────────────────────────────────
    // PRIVATE HELPER
    // ─────────────────────────────────────────

    private Utilisateur mapRow(ResultSet rs) throws SQLException {
        Timestamp tsConnexion = rs.getTimestamp("derniere_connexion");
        Timestamp tsCreation  = rs.getTimestamp("date_creation");

        return new Utilisateur(
                rs.getInt("id"),
                rs.getString("nom_utilisateur"),
                rs.getString("mot_de_passe_hash"),
                rs.getString("nom"),
                rs.getString("prenom"),
                rs.getString("role"),
                rs.getBoolean("actif"),
                tsConnexion != null ? tsConnexion.toLocalDateTime() : null,
                tsCreation  != null ? tsCreation.toLocalDateTime()  : null
        );
    }
}