package Controller;

import Export.RapportExport;

/**
 * Contrat commun aux trois vues du Dashboard (Aujourd'hui, Période, Vue globale) :
 * la coquille DashboardController appelle rafraichir() quand la vue redevient
 * visible ou après une clôture / réouverture de journée, et construireRapport()
 * quand l'utilisateur clique sur « Excel » ou « PDF ».
 */
public interface VueDashboard {

    void rafraichir();

    /** Rapport de la vue telle qu'elle est affichée, ou null s'il n'y a rien à exporter. */
    default RapportExport construireRapport() {
        return null;
    }
}
