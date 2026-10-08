package Services;

import Entities.IndiceHistorique;
import Utils.MyDatabase;

import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Gere l'historique quotidien du Tunindex (indice de reference BVMT) —
 * utilise pour la courbe de comparaison Portefeuille vs Tunindex sur le
 * dashboard.
 *
 * La valeur du jour est deja disponible via ServicePrixMarche —
 * TUNINDEX apparait dans la meme page (aaz) que les cotations actions,
 * sous la cle "TUNINDEX" — donc aucun scraping supplementaire n'est
 * necessaire, seulement la persistance quotidienne.
 */
public class ServiceIndiceHistorique {

    Connection cnx;

    public ServiceIndiceHistorique() {
        cnx = MyDatabase.getInstance().getCnx();
    }

    /**
     * Capture la valeur du Tunindex du jour a partir de la coursMap deja
     * recuperee par ServicePrixMarche (evite un appel reseau redondant
     * si coursMap est deja disponible cote appelant).
     */
    public boolean capturerDepuisCoursMap(LocalDate date, Map<String, Double> coursMap) {
        Double valeur = coursMap.get("TUNINDEX");
        if (valeur == null) {
            System.out.println("[ServiceIndiceHistorique] TUNINDEX introuvable dans coursMap - capture ignoree.");
            return false;
        }
        return enregistrer(date, valeur);
    }

    public boolean enregistrer(LocalDate date, double valeur) {
        String req = "INSERT INTO indice_historique (date_cours, valeur) VALUES (?, ?) " +
                "ON DUPLICATE KEY UPDATE valeur = VALUES(valeur)";
        try {
            PreparedStatement pst = cnx.prepareStatement(req);
            pst.setDate(1, Date.valueOf(date));
            pst.setDouble(2, valeur);
            pst.executeUpdate();
            return true;
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    public List<IndiceHistorique> getHistoriqueDepuis(LocalDate depuis) throws SQLException {
        List<IndiceHistorique> liste = new ArrayList<>();
        String req = "SELECT * FROM indice_historique WHERE date_cours >= ? ORDER BY date_cours ASC";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setDate(1, Date.valueOf(depuis));
        ResultSet rs = pst.executeQuery();
        while (rs.next()) {
            liste.add(new IndiceHistorique(
                    rs.getInt("id"),
                    rs.getDate("date_cours").toLocalDate(),
                    rs.getDouble("valeur"),
                    rs.getTimestamp("created_at").toLocalDateTime()
            ));
        }
        return liste;
    }
    /**
     * Supprime la valeur du Tunindex enregistree pour cette date — utilise
     * lors de la reouverture d'une journee cloturee.
     */
    public boolean supprimerParDate(LocalDate date) {
        String req = "DELETE FROM indice_historique WHERE date_cours = ?";
        try {
            PreparedStatement pst = cnx.prepareStatement(req);
            pst.setDate(1, Date.valueOf(date));
            return pst.executeUpdate() > 0;
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    public Double getValeurADate(LocalDate date) throws SQLException {
        String req = "SELECT valeur FROM indice_historique WHERE date_cours <= ? " +
                "ORDER BY date_cours DESC LIMIT 1";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setDate(1, Date.valueOf(date));
        ResultSet rs = pst.executeQuery();
        if (rs.next()) return rs.getDouble("valeur");
        return null;
    }
}