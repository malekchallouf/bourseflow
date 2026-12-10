package Controller;

import Entities.Utilisateur;
import Utils.FormatUtil;
import Utils.SceneUtil;
import Utils.SessionManager;
import javafx.animation.Interpolator;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/**
 * Coquille de l'application : barre latérale, barre du haut, navigation,
 * clôture de journée et ticker. Le contenu de chaque page (dont la coquille
 * du Dashboard et ses trois vues) est chargé dans contentArea.
 */
public class MainDashboardController {

    // ── Boutons de la barre latérale ──────────────
    @FXML private Button btnDashboard;
    @FXML private Button btnActions;
    @FXML private Button btnPortefeuille;
    @FXML private Button btnHistorique;
    @FXML private Button btnTransactions;
    @FXML private Button btnActualites;
    @FXML private Button btnImportExport;
    @FXML private Button btnUtilisateurs;
    @FXML private Button btnParametres;
    @FXML private Button btnClotureJournee;

    // ── Barre du haut / utilisateur ───────────────
    @FXML private Label lblPageTitle;
    @FXML private Label lblPageIcone;
    @FXML private Label lblPageSousTitre;
    @FXML private Label lblDate;
    @FXML private Label lblNomUtilisateur;
    @FXML private Label lblRole;

    // ── Zone de contenu ───────────────────────────
    @FXML private StackPane contentArea;
    @FXML private VBox      sidebarContainer;

    // ── Ticker (bande actuellement commentée dans le FXML) ──
    @FXML private Label lblTicker;
    @FXML private javafx.scene.layout.Pane tickerPane;
    private javafx.animation.TranslateTransition tickerAnimation;

    // ── Dashboard (coquille + 3 vues, chargé une fois, réutilisé) ──
    private Node                pageDashboard;
    private DashboardController dashboardController;

    /** Icône et description affichées dans l'en-tête de chaque page. */
    private static final java.util.Map<String, String[]> EN_TETES = java.util.Map.of(
            "Dashboard",               new String[]{"◫", "Vue d'ensemble du portefeuille et performance face au Tunindex"},
            "Actions",                 new String[]{"◈", "Titres cotés à la BVMT et cours en direct"},
            "Portefeuille",            new String[]{"◫", "Positions ouvertes, plus-values latentes et provisions"},
            "Portefeuille historique", new String[]{"◷", "Évolution du portefeuille, clôture après clôture"},
            "Transactions",            new String[]{"⇄", "Journal des achats et des ventes"},
            "Actualités",              new String[]{"▤", "Actualités du marché tunisien et de vos valeurs"},
            "Import / Export",         new String[]{"⇅", "Import du portefeuille et export des données"},
            "Utilisateurs",            new String[]{"👤", "Comptes et droits d'accès"},
            "Paramètres",              new String[]{"⚙", "Profil, sauvegarde et informations de l'application"});
    // ══════════════════════════════════════════════
    // Cycle de vie
    // ══════════════════════════════════════════════

    @FXML
    private void initialize() {
        setupUserInfo();
        setupDate();
        afficherDashboard();
        startTicker();
        rafraichirEtatCloture();

        if (!SessionManager.isAdmin() && btnUtilisateurs != null) {
            btnUtilisateurs.setVisible(false);
            btnUtilisateurs.setManaged(false);
        }
        if (SessionManager.isVisiteur() && btnClotureJournee != null) {
            btnClotureJournee.setVisible(false);
            btnClotureJournee.setManaged(false);
        }
    }

    private void setupUserInfo() {
        Utilisateur u = SessionManager.getUtilisateurConnecte();
        if (u != null) {
            if (lblNomUtilisateur != null) lblNomUtilisateur.setText(u.getNomComplet());
            if (lblRole           != null) lblRole.setText(u.getRole());
        }
    }

    private void setupDate() {
        String date = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH));
        if (lblDate != null) lblDate.setText(date.substring(0, 1).toUpperCase() + date.substring(1));
    }

    // ══════════════════════════════════════════════
    // Dashboard
    // ══════════════════════════════════════════════

    /**
     * Charge la coquille du Dashboard au premier appel, puis la réutilise en
     * rafraîchissant la vue affichée (Aujourd'hui, Période ou Vue globale).
     */
    private void afficherDashboard() {
        try {
            if (pageDashboard == null) {
                FXMLLoader loader = new FXMLLoader(getClass().getResource("/Dashboard.fxml"));
                pageDashboard = loader.load();                 // ouvre la Vue globale par défaut
                dashboardController = loader.getController();
            } else {
                dashboardController.rafraichir();
            }
            contentArea.getChildren().setAll(pageDashboard);
        } catch (Exception e) {
            e.printStackTrace();
            System.err.println("afficherDashboard error: " + e.getMessage());
        }
    }

    /** Rafraîchit le Dashboard seulement s'il est affiché. */
    private void rafraichirDashboardSiAffiche() {
        if (dashboardController != null && contentArea.getChildren().contains(pageDashboard)) {
            dashboardController.rafraichir();
        }
    }

    @FXML
    private void showDashboard(ActionEvent event) {
        setActivePage("Dashboard", btnDashboard);
        afficherDashboard();
    }

    // ══════════════════════════════════════════════
    // Clôture de journée
    // ══════════════════════════════════════════════

    @FXML
    private void cloturerJournee(ActionEvent event) {
        LocalDate aujourdhui = LocalDate.now();
        Services.ServiceCoursHistorique service = new Services.ServiceCoursHistorique();
        if (service.journeeEstCloturee(aujourdhui)) {
            demanderReouverture(aujourdhui);
        } else {
            demanderCloture(aujourdhui);
        }
    }

    private void demanderCloture(LocalDate date) {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Clôture de la journée");
        confirm.setHeaderText("Clôturer la journée du "
                + date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + " ?");
        confirm.setContentText(
                "Cette opération va enregistrer :\n"
                        + "  •  Le cours et la quantité de chaque position\n"
                        + "  •  La valeur de clôture du Tunindex\n"
                        + "  •  Le snapshot PMA de l'exercice précédent (si nécessaire)\n\n"
                        + "Ces données alimentent les graphiques d'évolution et les calculs "
                        + "de performance. À effectuer une fois par jour, après la clôture du marché.");

        ButtonType btnOui = new ButtonType("Clôturer", ButtonBar.ButtonData.OK_DONE);
        ButtonType btnNon = new ButtonType("Annuler", ButtonBar.ButtonData.CANCEL_CLOSE);
        confirm.getButtonTypes().setAll(btnOui, btnNon);

        confirm.showAndWait().ifPresent(res -> {
            if (res == btnOui) executerClotureJournee(date);
        });
    }

    private void demanderReouverture(LocalDate date) {
        Alert confirm = new Alert(Alert.AlertType.WARNING);
        confirm.setTitle("Journée fermée");
        confirm.setHeaderText("La journée du "
                + date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + " est déjà clôturée.");
        confirm.setContentText(
                "Voulez-vous rouvrir cette journée ?\n\n"
                        + "Les snapshots enregistrés (cours, quantités, Tunindex) seront supprimés. "
                        + "Vous pourrez ensuite reclôturer la journée avec des données à jour.\n\n"
                        + "Les graphiques d'évolution et les calculs de performance seront "
                        + "temporairement privés de ce point de données.");

        ButtonType btnRouvrir = new ButtonType("Rouvrir la journée", ButtonBar.ButtonData.OK_DONE);
        ButtonType btnAnnuler = new ButtonType("Annuler", ButtonBar.ButtonData.CANCEL_CLOSE);
        confirm.getButtonTypes().setAll(btnRouvrir, btnAnnuler);

        confirm.showAndWait().ifPresent(res -> {
            if (res == btnRouvrir) executerReouverture(date);
        });
    }

    private void executerReouverture(LocalDate date) {
        Services.ServiceCoursHistorique  serviceCours  = new Services.ServiceCoursHistorique();
        Services.ServiceIndiceHistorique serviceIndice = new Services.ServiceIndiceHistorique();

        int supprimes = serviceCours.annulerCloture(date);
        boolean indiceSupprime = serviceIndice.supprimerParDate(date);

        rafraichirEtatCloture();
        rafraichirDashboardSiAffiche();

        Alert info = new Alert(Alert.AlertType.INFORMATION);
        info.setTitle("Journée rouverte");
        info.setHeaderText("Journée du " + date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + " rouverte");
        info.setContentText(
                "  •  " + FormatUtil.entier(supprimes) + " snapshot(s) supprimé(s)\n"
                        + "  •  Tunindex : " + (indiceSupprime ? "supprimé" : "aucune donnée")
                        + "\n\nVous pouvez maintenant reclôturer la journée.");
        info.showAndWait();
    }

    private void executerClotureJournee(LocalDate date) {
        btnClotureJournee.setDisable(true);
        btnClotureJournee.setText("Clôture en cours...");

        javafx.concurrent.Task<String> task = new javafx.concurrent.Task<>() {
            @Override
            protected String call() {
                StringBuilder rapport = new StringBuilder();

                Services.ServiceCoursHistorique serviceCoursHistorique = new Services.ServiceCoursHistorique();
                int nb = serviceCoursHistorique.capturerSnapshotDuJour();
                rapport.append("  •  ").append(FormatUtil.entier(nb)).append(" position(s) historisée(s)\n");

                Services.ServicePrixMarche spm = new Services.ServicePrixMarche();
                Services.ServiceIndiceHistorique serviceIndiceHistorique = new Services.ServiceIndiceHistorique();
                Map<String, Double> coursMap = spm.getTousLesCours();
                boolean okIndice = serviceIndiceHistorique.capturerDepuisCoursMap(date, coursMap);
                rapport.append("  •  Tunindex : ").append(okIndice ? "enregistré" : "non disponible").append("\n");

                Services.ServicePmaHistorique servicePmaHistorique = new Services.ServicePmaHistorique();
                int nbPma = servicePmaHistorique.capturerSnapshotAnneePrecedente();
                if (nbPma > 0) {
                    rapport.append("  •  ").append(FormatUtil.entier(nbPma)).append(" snapshot(s) PMA capturé(s)\n");
                }
                return rapport.toString();
            }
        };

        task.setOnSucceeded(e -> {
            btnClotureJournee.setDisable(false);
            rafraichirEtatCloture();

            Alert succes = new Alert(Alert.AlertType.INFORMATION);
            succes.setTitle("Clôture effectuée");
            succes.setHeaderText("Journée du " + date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + " clôturée");
            succes.setContentText(task.getValue());
            succes.showAndWait();

            rafraichirDashboardSiAffiche();
        });

        task.setOnFailed(e -> {
            btnClotureJournee.setDisable(false);
            btnClotureJournee.setText("Clôture de la journée");
            task.getException().printStackTrace();

            Alert erreur = new Alert(Alert.AlertType.ERROR);
            erreur.setTitle("Erreur de clôture");
            erreur.setHeaderText(null);
            erreur.setContentText("La clôture a échoué : " + task.getException().getMessage());
            erreur.showAndWait();
        });

        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    /** Met à jour l'apparence du bouton selon l'état de clôture du jour. */
    private void rafraichirEtatCloture() {
        if (btnClotureJournee == null) return;

        Services.ServiceCoursHistorique service = new Services.ServiceCoursHistorique();
        boolean cloturee = service.journeeEstCloturee(LocalDate.now());

        String base = "-fx-font-size:13px;-fx-font-weight:700;-fx-font-family:'Segoe UI';"
                + "-fx-alignment:CENTER_LEFT;-fx-padding:12 16 12 16;-fx-cursor:hand;"
                + "-fx-background-radius:12;-fx-graphic-text-gap:12;-fx-border-width:1;-fx-border-radius:12;";

        if (cloturee) {
            btnClotureJournee.setText("Journée fermée");
            btnClotureJournee.setStyle(base + "-fx-background-color:rgba(220,38,38,0.15);"
                    + "-fx-text-fill:#fca5a5;-fx-border-color:rgba(252,165,165,0.35);");
            if (btnClotureJournee.getGraphic() instanceof Label icone) icone.setText("🔓");
        } else {
            btnClotureJournee.setText("Clôture de la journée");
            btnClotureJournee.setStyle(base + "-fx-background-color:rgba(169,219,184,0.15);"
                    + "-fx-text-fill:#a9dbb8;-fx-border-color:rgba(169,219,184,0.35);");
            if (btnClotureJournee.getGraphic() instanceof Label icone) icone.setText("🔒");
        }
    }

    // ══════════════════════════════════════════════
    // Navigation
    // ══════════════════════════════════════════════

    /** Style d'origine (FXML) des boutons du bas, mémorisé au premier appel. */
    private final java.util.Map<Button, String> styleOrigineBas = new java.util.HashMap<>();

    private void setActiveButton(Button active) {
        String styleInactive = "-fx-background-color:transparent;"
                + "-fx-text-fill:rgba(198,235,190,0.8);-fx-font-size:15px;-fx-font-weight:600;"
                + "-fx-font-family:'Segoe UI';-fx-alignment:CENTER_LEFT;"
                + "-fx-padding:13 16 13 16;-fx-cursor:hand;"
                + "-fx-background-radius:12;-fx-graphic-text-gap:12;";

        String styleActive = "-fx-background-color:rgba(169,219,184,0.18);"
                + "-fx-text-fill:#a9dbb8;-fx-font-size:15px;-fx-font-weight:700;"
                + "-fx-font-family:'Segoe UI';-fx-alignment:CENTER_LEFT;"
                + "-fx-padding:13 16 13 16;-fx-cursor:hand;"
                + "-fx-background-radius:12;-fx-graphic-text-gap:12;"
                + "-fx-border-color:#a9dbb8;-fx-border-width:1;-fx-border-radius:12;";

        // Boutons principaux : tous remis en inactif
        Button[] boutonsPrincipaux = {btnDashboard, btnActions, btnPortefeuille, btnHistorique,
                btnTransactions, btnActualites, btnImportExport};
        for (Button b : boutonsPrincipaux) {
            if (b != null) b.setStyle(styleInactive);
        }

        // Boutons du bas (Utilisateurs, Paramètres) : remis à leur style d'origine
        for (Button b : new Button[]{btnUtilisateurs, btnParametres}) {
            if (b == null) continue;
            styleOrigineBas.putIfAbsent(b, b.getStyle());
            b.setStyle(styleOrigineBas.get(b));
        }

        if (active == null) return;
        if (styleOrigineBas.containsKey(active)) {
            // Actif dans la zone du bas : même cadre, mais on garde leur taille de police
            active.setStyle(styleOrigineBas.get(active)
                    + "-fx-background-color:rgba(169,219,184,0.18);-fx-text-fill:#a9dbb8;-fx-font-weight:700;"
                    + "-fx-border-color:#a9dbb8;-fx-border-width:1;-fx-border-radius:12;");
        } else {
            active.setStyle(styleActive);
        }
    }

    private void setActivePage(String title, Button activeBtn) {
        if (lblPageTitle != null) lblPageTitle.setText(title);
        String[] enTete = EN_TETES.getOrDefault(title, new String[]{"◫", ""});
        if (lblPageIcone != null) lblPageIcone.setText(enTete[0]);
        if (lblPageSousTitre != null) {
            lblPageSousTitre.setText(enTete[1]);
            lblPageSousTitre.setVisible(!enTete[1].isEmpty());
            lblPageSousTitre.setManaged(!enTete[1].isEmpty());
        }
        setActiveButton(activeBtn);
    }

    @FXML
    private void showActions(ActionEvent event) {
        setActivePage("Actions", btnActions);
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/Actions.fxml"));
            Node page = loader.load();
            ActionsController ctrl = loader.getController();
            ctrl.setContentArea(contentArea);
            contentArea.getChildren().setAll(page);
        } catch (Exception e) {
            e.printStackTrace();
            System.err.println("❌ showActions error: " + e.getMessage());
        }
    }

    @FXML
    private void showPortefeuille(ActionEvent event) {
        setActivePage("Portefeuille", btnPortefeuille);
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/Portefeuille.fxml"));
            Node page = loader.load();
            PortefeuilleController ctrl = loader.getController();
            ctrl.setContentArea(contentArea);
            contentArea.getChildren().setAll(page);
        } catch (Exception e) {
            e.printStackTrace();
            System.err.println("❌ showPortefeuille error: " + e.getMessage());
        }
    }

    @FXML
    private void showPortefeuilleHistorique(ActionEvent event) {
        setActivePage("Portefeuille historique", btnHistorique);
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/PortefeuilleHistorique.fxml"));
            Node page = loader.load();
            PortefeuilleHistoriqueController ctrl = loader.getController();
            ctrl.setContentArea(contentArea);
            contentArea.getChildren().setAll(page);
        } catch (Exception e) {
            e.printStackTrace();
            System.err.println("showPortefeuilleHistorique error: " + e.getMessage());
        }
    }

    @FXML
    private void showTransactions(ActionEvent event) {
        setActivePage("Transactions", btnTransactions);
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/Transactions.fxml"));
            Node page = loader.load();
            TransactionsController ctrl = loader.getController();
            ctrl.setContentArea(contentArea);
            contentArea.getChildren().setAll(page);
        } catch (Exception e) {
            e.printStackTrace();
            System.err.println("❌ showTransactions error: " + e.getMessage());
        }
    }

    @FXML
    private void showUtilisateurs(ActionEvent event) {
        setActivePage("Utilisateurs", btnUtilisateurs);
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/Utilisateurs.fxml"));
            Node page = loader.load();
            contentArea.getChildren().setAll(page);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @FXML
    private void showImportExport() {
        setActivePage("Import / Export", btnImportExport);
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/ImportExport.fxml"));
            Node page = loader.load();
            ImportExportController ctrl = loader.getController();
            ctrl.setContentArea(contentArea);
            contentArea.getChildren().setAll(page);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @FXML
    private void showActualites() {
        setActivePage("Actualités", btnActualites);
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/Actualites.fxml"));
            Node page = loader.load();
            contentArea.getChildren().setAll(page);
        } catch (Exception e) {
            e.printStackTrace();
            System.err.println("showActualites error: " + e.getMessage());
        }
    }
    @FXML
    private void showParametres() {
        setActivePage("Paramètres", btnParametres);
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/Parametres.fxml"));
            Node page = loader.load();
            ParametresController ctrl = loader.getController();
            ctrl.setSurProfilModifie(this::setupUserInfo);   // met à jour le nom dans la barre latérale
            contentArea.getChildren().setAll(page);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
    @FXML
    private void logout(ActionEvent event) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Déconnexion");
        alert.setHeaderText(null);
        alert.setContentText("Voulez-vous vraiment vous déconnecter ?");

        ButtonType btnDeconnecter = new ButtonType("Se déconnecter", ButtonBar.ButtonData.OK_DONE);
        ButtonType btnAnnuler = new ButtonType("Annuler", ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().setAll(btnDeconnecter, btnAnnuler);

        alert.showAndWait().ifPresent(result -> {
            if (result == btnDeconnecter) {
                SessionManager.stop();
                SceneUtil.switchScene(event, "/auth/Login.fxml", "Rabih — Connexion");
            }
        });
    }

    // ══════════════════════════════════════════════
    // Ticker défilant
    // ══════════════════════════════════════════════

    private void startTicker() {
        if (lblTicker == null || tickerPane == null) return;   // bande commentée dans le FXML

        javafx.concurrent.Task<Map<String, Double>> task = new javafx.concurrent.Task<>() {
            @Override protected Map<String, Double> call() {
                return new Services.ServicePrixMarche().getTousLesCours();
            }
        };

        task.setOnSucceeded(e -> {
            StringBuilder sb = new StringBuilder();
            task.getValue().entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(entry -> sb.append(entry.getKey()).append("  ")
                            .append(FormatUtil.montant(entry.getValue())).append(" TND")
                            .append("     ◆     "));
            String tickerText = sb.toString();

            javafx.scene.text.Text textHelper = new javafx.scene.text.Text(tickerText);
            textHelper.setFont(javafx.scene.text.Font.font("Segoe UI", javafx.scene.text.FontWeight.SEMI_BOLD, 12));
            double computedWidth = textHelper.getBoundsInLocal().getWidth();

            lblTicker.setText(tickerText);
            doAnimateTicker(computedWidth);
        });

        task.setOnFailed(e -> task.getException().printStackTrace());
        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    private void doAnimateTicker(double textWidth) {
        if (tickerAnimation != null) tickerAnimation.stop();
        double paneWidth = tickerPane.getWidth();
        if (textWidth <= 0 || paneWidth <= 0) return;

        tickerAnimation = new javafx.animation.TranslateTransition(
                Duration.seconds((paneWidth + textWidth) / 120.0), lblTicker);
        tickerAnimation.setFromX(paneWidth);
        tickerAnimation.setToX(-textWidth);
        tickerAnimation.setInterpolator(Interpolator.LINEAR);
        tickerAnimation.setCycleCount(javafx.animation.Animation.INDEFINITE);
        tickerAnimation.play();
    }
}
