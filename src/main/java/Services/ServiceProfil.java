package Services;

import Utils.MyDatabase;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Profil de l'utilisateur connecté : lecture, modification des informations
 * et changement du mot de passe (table utilisateur).
 *
 * Les mots de passe restent au format actuel de la base (SHA-256 en
 * hexadécimal minuscule), pour rester compatibles avec l'écran de connexion.
 */
public class ServiceProfil {

    public record Profil(int id, String nomUtilisateur, String prenom, String nom, String role,
                         LocalDateTime derniereConnexion, LocalDateTime dateCreation) {}

    public static final int LONGUEUR_MIN_MDP = 8;
    private static final Pattern IDENTIFIANT = Pattern.compile("[A-Za-z0-9._-]{3,50}");

    private Connection cnx() {
        return MyDatabase.getInstance().getCnx();
    }

    public Profil charger(int id) throws SQLException {
        String sql = "SELECT id, nom_utilisateur, prenom, nom, role, derniere_connexion, date_creation "
                + "FROM utilisateur WHERE id = ?";
        try (PreparedStatement pst = cnx().prepareStatement(sql)) {
            pst.setInt(1, id);
            try (ResultSet rs = pst.executeQuery()) {
                if (!rs.next()) throw new SQLException("Utilisateur introuvable (id " + id + ").");
                return new Profil(rs.getInt("id"), rs.getString("nom_utilisateur"), rs.getString("prenom"),
                        rs.getString("nom"), rs.getString("role"),
                        date(rs.getTimestamp("derniere_connexion")), date(rs.getTimestamp("date_creation")));
            }
        }
    }

    /**
     * Contrôle les informations saisies ; renvoie la liste des problèmes
     * (vide si tout est correct).
     */
    public List<String> verifierInfos(int id, String identifiant, String prenom, String nom) throws SQLException {
        List<String> erreurs = new ArrayList<>();
        if (prenom == null || prenom.isBlank()) erreurs.add("Le prénom est obligatoire.");
        else if (prenom.trim().length() > 100) erreurs.add("Le prénom ne doit pas dépasser 100 caractères.");
        if (nom == null || nom.isBlank()) erreurs.add("Le nom est obligatoire.");
        else if (nom.trim().length() > 100) erreurs.add("Le nom ne doit pas dépasser 100 caractères.");

        if (identifiant == null || !IDENTIFIANT.matcher(identifiant.trim()).matches()) {
            erreurs.add("L'identifiant doit contenir de 3 à 50 caractères : lettres, chiffres, point, tiret ou tiret bas, sans espace.");
        } else if (identifiantPris(id, identifiant.trim())) {
            erreurs.add("L'identifiant « " + identifiant.trim() + " » est déjà utilisé par un autre compte.");
        }
        return erreurs;
    }

    public void enregistrerInfos(int id, String identifiant, String prenom, String nom) throws SQLException {
        String sql = "UPDATE utilisateur SET nom_utilisateur = ?, prenom = ?, nom = ? WHERE id = ?";
        try (PreparedStatement pst = cnx().prepareStatement(sql)) {
            pst.setString(1, identifiant.trim());
            pst.setString(2, prenom.trim());
            pst.setString(3, nom.trim());
            pst.setInt(4, id);
            if (pst.executeUpdate() == 0) throw new SQLException("Utilisateur introuvable (id " + id + ").");
        }
    }

    /** Règles du nouveau mot de passe ; liste vide si tout est respecté. */
    public static List<String> verifierNouveauMotDePasse(String actuel, String nouveau, String confirmation) {
        List<String> erreurs = new ArrayList<>();
        if (nouveau == null || nouveau.length() < LONGUEUR_MIN_MDP)
            erreurs.add("Le nouveau mot de passe doit contenir au moins " + LONGUEUR_MIN_MDP + " caractères.");
        if (nouveau != null && (!nouveau.matches(".*[A-Za-z].*") || !nouveau.matches(".*\\d.*")))
            erreurs.add("Il doit contenir au moins une lettre et un chiffre.");
        if (nouveau != null && nouveau.contains(" "))
            erreurs.add("Il ne doit pas contenir d'espace.");
        if (nouveau != null && nouveau.equals(actuel))
            erreurs.add("Le nouveau mot de passe doit être différent de l'actuel.");
        if (nouveau != null && !nouveau.equals(confirmation))
            erreurs.add("La confirmation ne correspond pas au nouveau mot de passe.");
        return erreurs;
    }

    /** 0 à 4 : longueur, majuscules et minuscules, chiffres, caractères spéciaux. */
    public static int force(String mdp) {
        if (mdp == null || mdp.isEmpty()) return 0;
        int score = 0;
        if (mdp.length() >= LONGUEUR_MIN_MDP) score++;
        if (mdp.length() >= 12) score++;
        if (mdp.matches(".*[a-z].*") && mdp.matches(".*[A-Z].*")) score++;
        if (mdp.matches(".*\\d.*") && mdp.matches(".*[^A-Za-z0-9].*")) score++;
        if (mdp.length() < LONGUEUR_MIN_MDP) score = Math.min(score, 1);
        return score;
    }

    /**
     * Remplace le mot de passe si l'actuel est correct. La vérification et la
     * mise à jour se font dans la même requête.
     *
     * @return false si le mot de passe actuel est incorrect
     */
    public boolean changerMotDePasse(int id, String actuel, String nouveau) throws SQLException {
        String sql = "UPDATE utilisateur SET mot_de_passe_hash = ? WHERE id = ? AND mot_de_passe_hash = ?";
        try (PreparedStatement pst = cnx().prepareStatement(sql)) {
            pst.setString(1, hacher(nouveau));
            pst.setInt(2, id);
            pst.setString(3, hacher(actuel));
            return pst.executeUpdate() == 1;
        }
    }

    // ══════════════════════════════════════════════

    private boolean identifiantPris(int id, String identifiant) throws SQLException {
        try (PreparedStatement pst = cnx().prepareStatement(
                "SELECT COUNT(*) FROM utilisateur WHERE nom_utilisateur = ? AND id <> ?")) {
            pst.setString(1, identifiant);
            pst.setInt(2, id);
            try (ResultSet rs = pst.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    /** Même format que la base : SHA-256 en hexadécimal minuscule. */
    static String hacher(String mdp) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(mdp.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static LocalDateTime date(Timestamp t) {
        return t == null ? null : t.toLocalDateTime();
    }
}
