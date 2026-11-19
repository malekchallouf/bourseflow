package Controller;

import Entities.Utilisateur;
import Export.ExportExcel;
import Export.ExportPdf;
import Export.RapportExport;
import Utils.SessionManager;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.StackPane;
import javafx.stage.FileChooser;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * Coquille du Dashboard : message d'accueil, sélecteur de vue
 * (Aujourd'hui | Période | Vue globale) et zone d'affichage.
 *
 * Chaque vue est chargée au premier clic puis gardée en mémoire : revenir
 * sur une vue la rafraîchit au lieu de la recréer. La vue choisie est
 * conservée quand on navigue vers une autre page puis qu'on revient.
 */
public class DashboardController {

    private static final String VUE_JOUR    = "/DashboardJour.fxml";
    private static final String VUE_PERIODE = "/DashboardPeriode.fxml";
    private static final String VUE_GLOBALE = "/DashboardGlobal.fxml";

    private static final String STYLE_BOUTON =
            "-fx-font-family:'Segoe UI';-fx-font-size:12px;-fx-font-weight:700;"
                    + "-fx-padding:7 16;-fx-background-radius:8;-fx-cursor:hand;"
                    + "-fx-border-color:transparent;-fx-focus-color:transparent;-fx-faint-focus-color:transparent;";
    private static final String STYLE_ACTIF   = STYLE_BOUTON + "-fx-background-color:#1E2A78;-fx-text-fill:white;";
    private static final String STYLE_INACTIF = STYLE_BOUTON + "-fx-background-color:transparent;-fx-text-fill:#5A6178;";

    @FXML private Label        lblWelcome;
    @FXML private ToggleButton btnVueJour;
    @FXML private ToggleButton btnVuePeriode;
    @FXML private ToggleButton btnVueGlobale;
    @FXML private StackPane    zoneVue;
    @FXML private Button       btnExportExcel;
    @FXML private Button       btnExportPdf;

    private final ToggleGroup               groupe      = new ToggleGroup();
    private final Map<String, Node>         pages       = new HashMap<>();
    private final Map<String, VueDashboard> controleurs = new HashMap<>();
    private String vueCourante;

    @FXML
    private void initialize() {
        Utilisateur u = SessionManager.getUtilisateurConnecte();
        if (u != null) lblWelcome.setText("Bonjour, " + u.getPrenom() + " 👋");

        btnVueJour.setUserData(VUE_JOUR);
        btnVuePeriode.setUserData(VUE_PERIODE);
        btnVueGlobale.setUserData(VUE_GLOBALE);
        for (ToggleButton b : new ToggleButton[]{btnVueJour, btnVuePeriode, btnVueGlobale}) {
            b.setToggleGroup(groupe);
        }

        groupe.selectedToggleProperty().addListener((obs, ancien, nouveau) -> {
            // Un clic sur le bouton déjà actif le désélectionne : on l'en empêche
            if (nouveau == null) {
                groupe.selectToggle(ancien);
                return;
            }
            majStyles();
            afficherVue((String) nouveau.getUserData());
        });

        groupe.selectToggle(btnVueGlobale);   // vue par défaut
    }

    private void majStyles() {
        for (ToggleButton b : new ToggleButton[]{btnVueJour, btnVuePeriode, btnVueGlobale}) {
            b.setStyle(b.isSelected() ? STYLE_ACTIF : STYLE_INACTIF);
        }
    }

    private void afficherVue(String fxml) {
        try {
            Node page = pages.get(fxml);
            if (page == null) {
                FXMLLoader loader = new FXMLLoader(getClass().getResource(fxml));
                page = loader.load();                         // initialize() de la vue charge ses données
                pages.put(fxml, page);
                controleurs.put(fxml, loader.getController());
                if (loader.getController() instanceof DashboardGlobalController globale) {
                    globale.setOuvrirPeriode(this::ouvrirPeriode);
                }
            } else {
                controleurs.get(fxml).rafraichir();
            }
            zoneVue.getChildren().setAll(page);
            vueCourante = fxml;
        } catch (Exception e) {
            e.printStackTrace();
            System.err.println("Chargement de la vue " + fxml + " impossible : " + e.getMessage());
        }
    }

    /** Bascule sur la vue Période et l'ouvre sur les dates données. */
    private void ouvrirPeriode(java.time.LocalDate debut, java.time.LocalDate fin) {
        groupe.selectToggle(btnVuePeriode);             // charge la vue si besoin
        if (controleurs.get(VUE_PERIODE) instanceof DashboardPeriodeController periode) {
            periode.afficherPeriode(debut, fin);
        }
    }

    // ══════════════════════════════════════════════
    // Export de la vue affichée
    // ══════════════════════════════════════════════

    @FXML private void exporterExcel() { exporter(false); }
    @FXML private void exporterPdf()   { exporter(true);  }

    private void exporter(boolean pdf) {
        VueDashboard vue = vueCourante != null ? controleurs.get(vueCourante) : null;
        RapportExport rapport = vue != null ? vue.construireRapport() : null;
        if (rapport == null) {
            alerte(Alert.AlertType.INFORMATION, "Rien à exporter",
                    "Cette vue ne contient pas encore de données à exporter.");
            return;
        }

        String extension = pdf ? ".pdf" : ".xlsx";
        FileChooser chooser = new FileChooser();
        chooser.setTitle(pdf ? "Exporter le rapport en PDF" : "Exporter le rapport en Excel");
        chooser.setInitialFileName(rapport.nomFichier() + extension);
        chooser.getExtensionFilters().add(pdf
                ? new FileChooser.ExtensionFilter("Document PDF (*.pdf)", "*.pdf")
                : new FileChooser.ExtensionFilter("Classeur Excel (*.xlsx)", "*.xlsx"));
        File fichier = chooser.showSaveDialog(zoneVue.getScene().getWindow());
        if (fichier == null) return;
        if (!fichier.getName().toLowerCase().endsWith(extension)) {
            fichier = new File(fichier.getParentFile(), fichier.getName() + extension);
        }

        try {
            if (pdf) new ExportPdf().ecrire(rapport, fichier);
            else     new ExportExcel().ecrire(rapport, fichier);
        } catch (Exception e) {
            e.printStackTrace();
            alerte(Alert.AlertType.ERROR, "Erreur d'export", "L'export a échoué : " + e.getMessage());
            return;
        }

        // Proposer d'ouvrir le fichier
        ButtonType ouvrir = new ButtonType("Ouvrir", ButtonBar.ButtonData.OK_DONE);
        ButtonType fermer = new ButtonType("Fermer", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert ok = new Alert(Alert.AlertType.INFORMATION, "Rapport enregistré :\n" + fichier.getAbsolutePath(), ouvrir, fermer);
        ok.setTitle("Export terminé");
        ok.setHeaderText(null);
        File cible = fichier;
        ok.showAndWait().ifPresent(rep -> {
            if (rep == ouvrir && java.awt.Desktop.isDesktopSupported()) {
                new Thread(() -> {
                    try { java.awt.Desktop.getDesktop().open(cible); }
                    catch (Exception ex) { ex.printStackTrace(); }
                }).start();
            }
        });
    }

    private static void alerte(Alert.AlertType type, String titre, String message) {
        Alert a = new Alert(type);
        a.setTitle(titre);
        a.setHeaderText(null);
        a.setContentText(message);
        a.showAndWait();
    }

    /** Rafraîchit la vue actuellement affichée (appelé par MainDashboardController). */
    public void rafraichir() {
        if (vueCourante != null && controleurs.containsKey(vueCourante)) {
            controleurs.get(vueCourante).rafraichir();
        }
    }
}
