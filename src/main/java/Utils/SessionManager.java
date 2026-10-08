package Utils;



import Entities.Utilisateur;

public class SessionManager {

    private static Utilisateur utilisateurConnecte;

    public static void start(Utilisateur utilisateur) {
        utilisateurConnecte = utilisateur;
    }

    public static Utilisateur getUtilisateurConnecte() {
        return utilisateurConnecte;
    }

    public static void stop() {
        utilisateurConnecte = null;
    }

    public static boolean isAdmin() {
        return utilisateurConnecte != null &&
                "admin".equalsIgnoreCase(utilisateurConnecte.getRole());
    }
    public static boolean isAgent() {
        return utilisateurConnecte != null &&
                "agent".equalsIgnoreCase(utilisateurConnecte.getRole());
    }

    public static boolean isVisiteur() {
        return utilisateurConnecte != null &&
                "visiteur".equalsIgnoreCase(utilisateurConnecte.getRole());
    }
}