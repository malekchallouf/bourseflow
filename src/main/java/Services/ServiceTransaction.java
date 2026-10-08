package Services;

import Entities.Action;
import Entities.Transaction;
import Entities.Utilisateur;
import Utils.MyDatabase;

import java.sql.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class ServiceTransaction implements IService<Transaction> {

    Connection cnx;
    ServicePortefeuille servicePortefeuille;

    public ServiceTransaction() {
        cnx = MyDatabase.getInstance().getCnx();
        servicePortefeuille = new ServicePortefeuille();
    }

    // ─────────────────────────────────────────
    // ADD
    // ─────────────────────────────────────────
    @Override
    public long add(Transaction transaction) throws SQLException {
        String req = "INSERT INTO transaction " +
                "(action_id, utilisateur_id, type, quantite, prix_unitaire, " +
                "montant_total, prix_moyen_avant, gain_realise, note, date_transaction) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        PreparedStatement pst = cnx.prepareStatement(req, Statement.RETURN_GENERATED_KEYS);

        pst.setInt(1, transaction.getActionId());
        pst.setInt(2, transaction.getUtilisateurId());
        pst.setString(3, transaction.getType().name());
        pst.setInt(4, transaction.getQuantite());
        pst.setDouble(5, transaction.getPrixUnitaire());
        pst.setDouble(6, transaction.getMontantTotal());
        pst.setDouble(7, transaction.getPrixMoyenAvant());

        if (transaction.getGainRealise() != null) {
            pst.setDouble(8, transaction.getGainRealise());
        } else {
            pst.setNull(8, Types.DOUBLE);
        }

        pst.setString(9, transaction.getNote());

        // La date est toujours explicitement fournie par l'objet Transaction
        // (les constructeurs la fixent a LocalDateTime.now() par defaut) —
        // ceci permet a l'import historique de fixer une date reelle via
        // setDateTransaction() avant l'appel a add().
        LocalDateTime date = transaction.getDateTransaction() != null
                ? transaction.getDateTransaction() : LocalDateTime.now();
        pst.setTimestamp(10, Timestamp.valueOf(date));

        pst.executeUpdate();

        ResultSet rs = pst.getGeneratedKeys();
        if (rs.next()) {
            long id = rs.getLong(1);
            transaction.setId((int) id);
            System.out.println("Transaction ajoutée avec ID: " + id);
            return id;
        }
        return -1;
    }

    // ─────────────────────────────────────────
    // UPDATE (rarely used — transactions are immutable)
    // ─────────────────────────────────────────
    @Override
    public void update(Transaction transaction) throws SQLException {
        String req = "UPDATE transaction SET note=? WHERE id=?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setString(1, transaction.getNote());
        pst.setInt(2, transaction.getId());
        pst.executeUpdate();
        System.out.println("Transaction mise à jour.");
    }

    // ─────────────────────────────────────────
    // DELETE
    // ─────────────────────────────────────────
    @Override
    public void delete(Transaction transaction) throws SQLException {
        String req = "DELETE FROM transaction WHERE id=?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, transaction.getId());
        pst.executeUpdate();
        System.out.println("Transaction supprimée.");
    }

    // ─────────────────────────────────────────
    // GET ALL
    // ─────────────────────────────────────────
    @Override
    public List<Transaction> getAll() throws SQLException {
        List<Transaction> liste = new ArrayList<>();
        String req = "SELECT t.*, " +
                "a.symbole, a.nom AS action_nom, a.secteur, a.marche, a.devise, a.actif, " +
                "u.nom_utilisateur, u.nom AS user_nom, u.prenom, u.role " +
                "FROM transaction t " +
                "JOIN action a ON t.action_id = a.id " +
                "JOIN utilisateur u ON t.utilisateur_id = u.id " +
                "ORDER BY t.date_transaction DESC";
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
    public List<Transaction> getByActionId2(int actionId) throws SQLException {
        List<Transaction> liste = new ArrayList<>();
        String req = "SELECT t.*, a.nom as action_nom, a.symbole as action_symbole " +
                "FROM transaction t " +
                "JOIN action a ON t.action_id = a.id " +
                "WHERE t.action_id = ? " +
                "ORDER BY t.date_transaction DESC";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, actionId);
        ResultSet rs = pst.executeQuery();
        while (rs.next()) {
            liste.add(mapRow(rs));
        }
        return liste;
    }

    public List<Transaction> getByActionId(int actionId) throws SQLException {
        List<Transaction> liste = new ArrayList<>();
        String req = "SELECT t.id, t.action_id, t.utilisateur_id, t.type, t.quantite, " +
                "t.prix_unitaire, t.montant_total, t.prix_moyen_avant, t.gain_realise, " +
                "t.note, t.date_transaction, " +
                "a.symbole AS action_symbole, a.nom AS action_nom, " +
                "a.secteur AS action_secteur, a.marche AS action_marche, " +
                "a.devise AS action_devise, a.actif AS action_actif " +
                "FROM transaction t " +
                "LEFT JOIN action a ON t.action_id = a.id " +
                "WHERE t.action_id = ? " +
                "ORDER BY t.date_transaction DESC";
        try {
            PreparedStatement pst = cnx.prepareStatement(req);
            pst.setInt(1, actionId);
            ResultSet rs = pst.executeQuery();
            int count = 0;
            while (rs.next()) {
                count++;
                liste.add(mapRowSansUser(rs));
            }
            System.out.println("[TX] Total: " + count + " pour action_id=" + actionId);
        } catch (Exception e) {
            System.err.println("[TX] ERREUR: " + e.getMessage());
            e.printStackTrace();
        }
        return liste;
    }

    private Transaction mapRowSansUser(ResultSet rs) throws SQLException {
        Transaction t = new Transaction(
                rs.getInt("id"),
                rs.getInt("action_id"),
                rs.getInt("utilisateur_id"),
                Transaction.Type.valueOf(rs.getString("type")),
                rs.getInt("quantite"),
                rs.getDouble("prix_unitaire"),
                rs.getDouble("montant_total"),
                rs.getDouble("prix_moyen_avant"),
                rs.getObject("gain_realise") != null ? rs.getDouble("gain_realise") : null,
                rs.getString("note"),
                rs.getTimestamp("date_transaction").toLocalDateTime()
        );

        try {
            Action a = new Action(
                    rs.getInt("action_id"),
                    rs.getString("action_symbole"),
                    rs.getString("action_nom"),
                    rs.getString("action_secteur"),
                    rs.getString("action_marche"),
                    rs.getString("action_devise"),
                    rs.getBoolean("action_actif")
            );
            t.setAction(a);
        } catch (Exception ignored) {}

        return t;
    }

    public int countByActionId(int actionId) throws SQLException {
        PreparedStatement pst = cnx.prepareStatement(
                "SELECT COUNT(*) FROM transaction WHERE action_id = ?");
        pst.setInt(1, actionId);
        ResultSet rs = pst.executeQuery();
        return rs.next() ? rs.getInt(1) : 0;
    }

    public void deleteByActionId(int actionId) throws SQLException {
        PreparedStatement pst = cnx.prepareStatement(
                "DELETE FROM transaction WHERE action_id = ?");
        pst.setInt(1, actionId);
        pst.executeUpdate();
    }

    public List<Transaction> getByUtilisateurId(int utilisateurId) throws SQLException {
        List<Transaction> liste = new ArrayList<>();
        String req = "SELECT t.*, " +
                "a.symbole, a.nom AS action_nom, a.secteur, a.marche, a.devise, a.actif, " +
                "u.nom_utilisateur, u.nom AS user_nom, u.prenom, u.role " +
                "FROM transaction t " +
                "JOIN action a ON t.action_id = a.id " +
                "JOIN utilisateur u ON t.utilisateur_id = u.id " +
                "WHERE t.utilisateur_id=? " +
                "ORDER BY t.date_transaction DESC";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, utilisateurId);
        ResultSet rs = pst.executeQuery();
        while (rs.next()) {
            liste.add(mapRow(rs));
        }
        return liste;
    }

    public List<Transaction> getVentes() throws SQLException {
        List<Transaction> liste = new ArrayList<>();
        String req = "SELECT t.*, " +
                "a.symbole, a.nom AS action_nom, a.secteur, a.marche, a.devise, a.actif, " +
                "u.nom_utilisateur, u.nom AS user_nom, u.prenom, u.role " +
                "FROM transaction t " +
                "JOIN action a ON t.action_id = a.id " +
                "JOIN utilisateur u ON t.utilisateur_id = u.id " +
                "WHERE t.type='VENTE' " +
                "ORDER BY t.date_transaction DESC";
        Statement st = cnx.createStatement();
        ResultSet rs = st.executeQuery(req);
        while (rs.next()) {
            liste.add(mapRow(rs));
        }
        return liste;
    }

    public double getTotalGainRealise() throws SQLException {
        String req = "SELECT COALESCE(SUM(gain_realise), 0) AS total FROM transaction WHERE type='VENTE'";
        Statement st = cnx.createStatement();
        ResultSet rs = st.executeQuery(req);
        if (rs.next()) {
            return rs.getDouble("total");
        }
        return 0.0;
    }

    // ─────────────────────────────────────────────────────────────
    // CORE BUSINESS — Achat & Vente with portfolio synchronization
    // ─────────────────────────────────────────────────────────────

    public Transaction executerAchat(int actionId, int utilisateurId,
                                     int quantite, double prixUnitaire,
                                     String note) throws SQLException {
        double pmaAvant = 0.0;
        var position = servicePortefeuille.getByActionId(actionId);
        if (position != null) {
            pmaAvant = position.getPrixMoyenAchat();
        }

        servicePortefeuille.appliquerAchat(actionId, quantite, prixUnitaire);

        Transaction t = new Transaction(actionId, utilisateurId,
                Transaction.Type.ACHAT, quantite, prixUnitaire, pmaAvant);
        t.setNote(note);
        add(t);
        return t;
    }

    /**
     * Variante de executerAchat acceptant une date explicite — utilisee
     * pour l'import de journal de transactions historiques (bulletin
     * courtier). La version sans date ci-dessus reste inchangee et
     * continue d'utiliser LocalDateTime.now() (fixe par le constructeur
     * de Transaction).
     */
    public Transaction executerAchat(int actionId, int utilisateurId,
                                     int quantite, double prixUnitaire,
                                     String note, LocalDateTime dateTransaction) throws SQLException {
        double pmaAvant = 0.0;
        var position = servicePortefeuille.getByActionId(actionId);
        if (position != null) {
            pmaAvant = position.getPrixMoyenAchat();
        }

        servicePortefeuille.appliquerAchat(actionId, quantite, prixUnitaire);

        Transaction t = new Transaction(actionId, utilisateurId,
                Transaction.Type.ACHAT, quantite, prixUnitaire, pmaAvant);
        t.setNote(note);
        t.setDateTransaction(dateTransaction);
        add(t);
        return t;
    }

    public Transaction executerVente(int actionId, int utilisateurId,
                                     int quantite, double prixVente,
                                     String note) throws SQLException {
        var position = servicePortefeuille.getByActionId(actionId);
        if (position == null || position.getQuantite() < quantite) {
            throw new IllegalArgumentException(
                    "Quantité insuffisante en portefeuille pour cette vente.");
        }
        double pmaAvant = position.getPrixMoyenAchat();

        double gain = servicePortefeuille.appliquerVente(actionId, quantite, prixVente);

        Transaction t = new Transaction(actionId, utilisateurId,
                Transaction.Type.VENTE, quantite, prixVente, pmaAvant, gain);
        t.setNote(note);
        add(t);
        return t;
    }

    /**
     * Variante de executerVente acceptant une date explicite — meme usage
     * que ci-dessus pour l'import historique.
     */
    public Transaction executerVente(int actionId, int utilisateurId,
                                     int quantite, double prixVente,
                                     String note, LocalDateTime dateTransaction) throws SQLException {
        var position = servicePortefeuille.getByActionId(actionId);
        if (position == null || position.getQuantite() < quantite) {
            throw new IllegalArgumentException(
                    "Quantité insuffisante en portefeuille à la date du "
                            + dateTransaction.toLocalDate() + " pour cette vente.");
        }
        double pmaAvant = position.getPrixMoyenAchat();

        double gain = servicePortefeuille.appliquerVente(actionId, quantite, prixVente);

        Transaction t = new Transaction(actionId, utilisateurId,
                Transaction.Type.VENTE, quantite, prixVente, pmaAvant, gain);
        t.setNote(note);
        t.setDateTransaction(dateTransaction);
        add(t);
        return t;
    }

    public java.time.LocalDateTime getDerniereTransactionDate(int actionId) throws SQLException {
        String req = "SELECT MAX(date_transaction) AS derniere FROM transaction WHERE action_id = ?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, actionId);
        ResultSet rs = pst.executeQuery();
        if (rs.next() && rs.getTimestamp("derniere") != null) {
            return rs.getTimestamp("derniere").toLocalDateTime();
        }
        return null;
    }

    // ─────────────────────────────────────────
    // PRIVATE HELPER
    // ─────────────────────────────────────────

    private Transaction mapRow(ResultSet rs) throws SQLException {
        Transaction t = new Transaction(
                rs.getInt("id"),
                rs.getInt("action_id"),
                rs.getInt("utilisateur_id"),
                Transaction.Type.valueOf(rs.getString("type")),
                rs.getInt("quantite"),
                rs.getDouble("prix_unitaire"),
                rs.getDouble("montant_total"),
                rs.getDouble("prix_moyen_avant"),
                rs.getObject("gain_realise") != null ? rs.getDouble("gain_realise") : null,
                rs.getString("note"),
                rs.getTimestamp("date_transaction").toLocalDateTime()
        );

        Action a = new Action(
                rs.getInt("action_id"),
                rs.getString("symbole"),
                rs.getString("action_nom"),
                rs.getString("secteur"),
                rs.getString("marche"),
                rs.getString("devise"),
                rs.getBoolean("actif")
        );
        t.setAction(a);

        Utilisateur u = new Utilisateur();
        u.setId(rs.getInt("utilisateur_id"));
        u.setNomUtilisateur(rs.getString("nom_utilisateur"));
        u.setNom(rs.getString("user_nom"));
        u.setPrenom(rs.getString("prenom"));
        u.setRole(rs.getString("role"));
        t.setUtilisateur(u);

        return t;
    }

    public double getGainRealiseParAction(int actionId) throws SQLException {
        String req = "SELECT COALESCE(SUM(gain_realise), 0) AS total " +
                "FROM transaction WHERE action_id = ? AND type = 'VENTE'";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, actionId);
        ResultSet rs = pst.executeQuery();
        if (rs.next()) {
            return rs.getDouble("total");
        }
        return 0.0;
    }

    public int getQuantiteADate(int actionId, LocalDate date) throws SQLException {
        String req = "SELECT COALESCE(SUM(CASE WHEN type = 'ACHAT' THEN quantite ELSE -quantite END), 0) AS qte " +
                "FROM transaction WHERE action_id = ? AND date_transaction <= ?";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setInt(1, actionId);
        pst.setDate(2, java.sql.Date.valueOf(date));
        ResultSet rs = pst.executeQuery();
        if (rs.next()) {
            return rs.getInt("qte");
        }
        return 0;
    }
}