package Controller;

import Entities.Portefeuille;
import Entities.Transaction;
import Entities.Utilisateur;
import Services.ServicePortefeuille;
import Services.ServicePrixMarche;
import Services.ServiceTransaction;
import Utils.FormatUtil;
import Utils.SceneUtil;
import Utils.SessionManager;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.Circle;
import javafx.scene.shape.StrokeLineCap;
import javafx.util.Duration;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;


public class MainDashboardController {

    // ── Sidebar buttons ───────────────────────────
    @FXML private Button btnDashboard;
    @FXML private Button btnActions;
    @FXML private Button btnPortefeuille;
    @FXML private Button btnTransactions;
    @FXML private Button btnUtilisateurs;
    // Donnees de la courbe conservees pour permettre un redessin au
// redimensionnement sans devoir tout recalculer depuis la base.
    private List<Double> comparaisonSeriePf     = new ArrayList<>();
    private List<Double> comparaisonSerieIndice = new ArrayList<>();
    private List<String> comparaisonLabels      = new ArrayList<>();
    private boolean      comparaisonListenersInstalles = false;
    // ── Nouveaux widgets dashboard ────────────────
    @FXML private VBox      boxComparaisonVide;
    @FXML private Label     lblComparaisonVideDetail;
    @FXML private StackPane gaugeContainer;
    @FXML private Label     lblGaugeLegende;
    @FXML private StackPane stackComparaison;
    @FXML private Canvas    canvasComparaison;
    @FXML private StackPane donutContainer;
    @FXML private VBox      boxLegendeSecteurs;
    @FXML private VBox      boxDernieresTransactions;
    @FXML private Button btnHistorique;

    @FXML private VBox boxTop10;
    // ── Top bar ───────────────────────────────────
    @FXML private Label lblPageTitle;
    @FXML private Label lblDate;

    // ── User info ─────────────────────────────────
    @FXML private Label lblNomUtilisateur;
    @FXML private Label lblRole;

    // ── Content area ──────────────────────────────
    @FXML private StackPane contentArea;
    @FXML private VBox      sidebarContainer;
    @FXML private Label     lblLogoFull;
    @FXML private Label     lblLogoIcon;
    @FXML private Label     lblSectionPrincipal;
    @FXML private Label     lblSectionAnalyse;
    @FXML private Button    btnObjectifs;
    @FXML private Button    btnStatistiques;
    @FXML private Button    btnPrediction;
    @FXML private Button    btnImportExport;
    @FXML private Button    btnParametres;
    @FXML private VBox      homeView;

    // ── Summary cards ─────────────────────────────
    @FXML private Label lblWelcome;
    @FXML private Label lblTotalInvesti;
    @FXML private Label lblGainRealise;
    @FXML private Label lblNbActions;
    @FXML private Label lblNbTransactions;
    @FXML private Label lblTicker;
    @FXML private javafx.scene.layout.Pane tickerPane;

    // ── Anciens charts (conservés — plus utilisés) ─
    @FXML private LineChart<String, Number> chartEvolution;
    @FXML private CategoryAxis              axisEvolutionX;
    @FXML private NumberAxis                axisEvolutionY;
    @FXML private PieChart                  chartSecteurs;
    @FXML private VBox                      boxGainersLosers;
    @FXML private BarChart<String, Number>  chartPLMensuel;
    @FXML private CategoryAxis              axisPLX;
    @FXML private NumberAxis                axisPLY;
    @FXML private StackPane donutValeurContainer;
    @FXML private VBox      boxLegendeValeurs;
    @FXML private Button btnClotureJournee;

    @FXML private javafx.scene.control.ScrollPane homeScrollPane;


    @FXML private Label lblKpiValeur;
    @FXML private Label lblKpiValeurVar;
    @FXML private Label lblKpiPlLatente;
    @FXML private Label lblKpiPlLatentePct;
    @FXML private Label lblKpiPlRealisee;
    @FXML private Label lblKpiPlRealiseeDetail;
    @FXML private Label lblKpiTwr;
    @FXML private Label lblKpiTwrDetail;
    @FXML private Label lblKpiBenchmark;
    @FXML private Label lblKpiBenchmarkEcart;

    private javafx.animation.TranslateTransition tickerAnimation;

    // ── Services ──────────────────────────────────
    private final ServicePortefeuille servicePortefeuille = new ServicePortefeuille();
    private final ServiceTransaction  serviceTransaction  = new ServiceTransaction();
    private final ServicePrixMarche   servicePrixMarche   = new ServicePrixMarche();

    // ══════════════════════════════════════════════
    // Lifecycle
    // ══════════════════════════════════════════════

    @FXML
    private void initialize() {
        setupUserInfo();
        setupDate();
        loadSummaryCards();
        loadNouveauxWidgets();
        startTicker();
        rafraichirEtatCloture();

        // capturerSnapshotJourEnArrierePlan();  ← supprimé : la capture se
        // fait desormais explicitement via le bouton "Clôture de la journée"
        if (!SessionManager.isAdmin() && btnUtilisateurs != null) {
            btnUtilisateurs.setVisible(false);
            btnUtilisateurs.setManaged(false);
        }
        if (SessionManager.isVisiteur() && btnClotureJournee != null) {
            btnClotureJournee.setVisible(false);
            btnClotureJournee.setManaged(false);
        }
    }


    /**
     * Cloture de la journee — declenche explicitement toutes les captures
     * quotidiennes (cours + quantites des positions, valeur du Tunindex,
     * snapshot PMA annuel). Remplace l'ancienne capture automatique au
     * demarrage de l'app, qui dependait du moment ou l'agent ouvrait
     * l'application et ratait les jours sans connexion.
     */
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
            if (res != btnRouvrir) return;
            executerReouverture(date);
        });
    }

    private void executerReouverture(LocalDate date) {
        Services.ServiceCoursHistorique serviceCours = new Services.ServiceCoursHistorique();
        Services.ServiceIndiceHistorique serviceIndice = new Services.ServiceIndiceHistorique();

        int supprimes = serviceCours.annulerCloture(date);
        boolean indiceSupprime = serviceIndice.supprimerParDate(date);

        rafraichirEtatCloture();
        loadSummaryCards();
        loadNouveauxWidgets();

        Alert info = new Alert(Alert.AlertType.INFORMATION);
        info.setTitle("Journée rouverte");
        info.setHeaderText("Journée du "
                + date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + " rouverte");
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

                Services.ServiceCoursHistorique serviceCoursHistorique =
                        new Services.ServiceCoursHistorique();
                int nb = serviceCoursHistorique.capturerSnapshotDuJour();
                rapport.append("  •  ").append(FormatUtil.entier(nb))
                        .append(" position(s) historisée(s)\n");

                Services.ServicePrixMarche spm = new Services.ServicePrixMarche();
                Services.ServiceIndiceHistorique serviceIndiceHistorique =
                        new Services.ServiceIndiceHistorique();
                Map<String, Double> coursMap = spm.getTousLesCours();
                boolean okIndice = serviceIndiceHistorique.capturerDepuisCoursMap(date, coursMap);
                rapport.append("  •  Tunindex : ")
                        .append(okIndice ? "enregistré" : "non disponible").append("\n");

                Services.ServicePmaHistorique servicePmaHistorique =
                        new Services.ServicePmaHistorique();
                int nbPma = servicePmaHistorique.capturerSnapshotAnneePrecedente();
                if (nbPma > 0) {
                    rapport.append("  •  ").append(FormatUtil.entier(nbPma))
                            .append(" snapshot(s) PMA capturé(s)\n");
                }

                return rapport.toString();
            }
        };
        task.setOnSucceeded(e -> {
            btnClotureJournee.setDisable(false);
            rafraichirEtatCloture();

            Alert succes = new Alert(Alert.AlertType.INFORMATION);
            succes.setTitle("Clôture effectuée");
            succes.setHeaderText("Journée du "
                    + date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + " clôturée");
            succes.setContentText(task.getValue());
            succes.showAndWait();

            loadSummaryCards();
            loadNouveauxWidgets();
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
    /**
     * Met a jour l'apparence du bouton selon l'etat de cloture de la
     * journee courante.
     */
    private void rafraichirEtatCloture() {
        if (btnClotureJournee == null) return;

        Services.ServiceCoursHistorique service = new Services.ServiceCoursHistorique();
        boolean cloturee = service.journeeEstCloturee(LocalDate.now());

        if (cloturee) {
            btnClotureJournee.setText("Journée fermée");
            btnClotureJournee.setStyle(
                    "-fx-background-color:rgba(220,38,38,0.15);" +
                            "-fx-text-fill:#fca5a5;-fx-font-size:13px;-fx-font-weight:700;" +
                            "-fx-font-family:'Segoe UI';-fx-alignment:CENTER_LEFT;" +
                            "-fx-padding:12 16 12 16;-fx-cursor:hand;" +
                            "-fx-background-radius:12;-fx-graphic-text-gap:12;" +
                            "-fx-border-color:rgba(252,165,165,0.35);-fx-border-width:1;-fx-border-radius:12;");
            if (btnClotureJournee.getGraphic() instanceof Label icone) {
                icone.setText("🔓");
            }
        } else {
            btnClotureJournee.setText("Clôture de la journée");
            btnClotureJournee.setStyle(
                    "-fx-background-color:rgba(169,219,184,0.15);" +
                            "-fx-text-fill:#a9dbb8;-fx-font-size:13px;-fx-font-weight:700;" +
                            "-fx-font-family:'Segoe UI';-fx-alignment:CENTER_LEFT;" +
                            "-fx-padding:12 16 12 16;-fx-cursor:hand;" +
                            "-fx-background-radius:12;-fx-graphic-text-gap:12;" +
                            "-fx-border-color:rgba(169,219,184,0.35);-fx-border-width:1;-fx-border-radius:12;");
            if (btnClotureJournee.getGraphic() instanceof Label icone) {
                icone.setText("🔒");
            }
        }
    }
    private void setupUserInfo() {
        Utilisateur u = SessionManager.getUtilisateurConnecte();
        if (u != null) {
            if (lblNomUtilisateur != null) lblNomUtilisateur.setText(u.getNomComplet());
            if (lblRole           != null) lblRole.setText(u.getRole());
            if (lblWelcome        != null) lblWelcome.setText("Bonjour, " + u.getPrenom() + " 👋");
        }
    }

    private void setupDate() {
        String date = LocalDate.now()
                .format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH));
        if (lblDate != null) lblDate.setText(date.substring(0, 1).toUpperCase() + date.substring(1));
    }

    // ══════════════════════════════════════════════
    // Navigation active state
    // ══════════════════════════════════════════════


    /**
     * Tableau des 10 plus grosses positions par valeur de marche, avec
     * poids dans le portefeuille et performance depuis le debut de l'annee.
     * Les positions au-dela du top 10 sont regroupees en ligne "Autres",
     * suivie d'une ligne de total.
     */
    private void buildTop10Positions(List<Portefeuille> positions) {
        if (boxTop10 == null) return;
        boxTop10.getChildren().clear();

        if (positions.isEmpty()) {
            Label vide = new Label("Aucune position ouverte.");
            vide.setStyle("-fx-text-fill:#8B92AB;-fx-font-size:11px;-fx-font-family:'Segoe UI';");
            boxTop10.getChildren().add(vide);
            return;
        }

        Map<String, Double> coursMap = servicePrixMarche.getTousLesCours();

        // Valorisation au cours marche pour chaque position
        record LignePosition(String symbole, int quantite, double cours,
                             double valorisation, int actionId) {}

        List<LignePosition> lignes = new ArrayList<>();
        for (Portefeuille p : positions) {
            String symbole = p.getAction() != null ? p.getAction().getSymbole() : "?";
            double cours = resoudreCoursPourGauge(p, coursMap);
            lignes.add(new LignePosition(symbole, p.getQuantite(), cours,
                    p.getQuantite() * cours, p.getActionId()));
        }

        double totalValorisation = lignes.stream()
                .mapToDouble(LignePosition::valorisation).sum();
        if (totalValorisation <= 0) return;

        lignes.sort(Comparator.comparingDouble(LignePosition::valorisation).reversed());

        // En-tete
        boxTop10.getChildren().add(construireLigneTop10(
                "Valeur", "Quantité", "Cours (TND)", "Valeur de marché", "Poids", "Perf. YTD",
                true, false, 0));

        Services.ServiceCoursHistorique serviceCoursHist = new Services.ServiceCoursHistorique();
        LocalDate debutAnnee = LocalDate.of(LocalDate.now().getYear(), 1, 1);

        int limite = Math.min(10, lignes.size());
        double valorisationAutres = 0;

        for (int i = 0; i < lignes.size(); i++) {
            LignePosition l = lignes.get(i);

            if (i >= limite) {
                valorisationAutres += l.valorisation();
                continue;
            }

            double poids = (l.valorisation() / totalValorisation) * 100;

            // Perf YTD — necessite le cours au 1er janvier dans
            // cours_historique ; affiche "—" si l'historique ne remonte
            // pas jusque-la (cas frequent tant que la capture quotidienne
            // n'a pas tourne depuis assez longtemps).
            String perfYtd = "—";
            double perfValeur = 0;
            try {
                Double coursDebut = serviceCoursHist.getCoursADate(l.actionId(), debutAnnee);
                if (coursDebut != null && coursDebut > 0) {
                    perfValeur = ((l.cours() - coursDebut) / coursDebut) * 100;
                    perfYtd = String.format("%+.1f%%", perfValeur);
                }
            } catch (SQLException e) {
                e.printStackTrace();
            }

            boxTop10.getChildren().add(construireLigneTop10(
                    l.symbole(),
                    FormatUtil.entier(l.quantite()),
                    FormatUtil.montant(l.cours()),
                    FormatUtil.montant(l.valorisation()),
                    String.format("%.1f%%", poids),
                    perfYtd,
                    false, false, perfValeur));
        }

        if (valorisationAutres > 0) {
            double poidsAutres = (valorisationAutres / totalValorisation) * 100;
            boxTop10.getChildren().add(construireLigneTop10(
                    "AUTRES", "—", "—",
                    FormatUtil.montant(valorisationAutres),
                    String.format("%.1f%%", poidsAutres), "—",
                    false, false, 0));
        }

        // Ligne de total
        boxTop10.getChildren().add(construireLigneTop10(
                "Total portefeuille", "", "",
                FormatUtil.montant(totalValorisation),
                "100.0%", "",
                false, true, 0));
    }

    /**
     * Construit une ligne du tableau Top 10 — en-tete, ligne de donnees ou
     * ligne de total selon les drapeaux.
     */
    private HBox construireLigneTop10(String col1, String col2, String col3,
                                      String col4, String col5, String col6,
                                      boolean estEntete, boolean estTotal, double perfValeur) {
        HBox ligne = new HBox();
        ligne.setAlignment(Pos.CENTER_LEFT);

        String bordure = estEntete
                ? "-fx-border-color:transparent transparent #E5E8F2 transparent;-fx-border-width:0 0 1.5 0;"
                : estTotal
                ? "-fx-border-color:#E5E8F2 transparent transparent transparent;-fx-border-width:1.5 0 0 0;"
                : "-fx-border-color:transparent transparent #F4F6FB transparent;-fx-border-width:0 0 1 0;";
        ligne.setStyle("-fx-padding:7 2;" + bordure);

        String styleBase = "-fx-font-family:'Segoe UI';-fx-font-size:10.5px;";
        String styleTexte = estEntete
                ? styleBase + "-fx-text-fill:#8B92AB;-fx-font-weight:700;"
                : estTotal
                ? styleBase + "-fx-text-fill:#1E2A78;-fx-font-weight:800;"
                : styleBase + "-fx-text-fill:#3D4560;-fx-font-weight:600;";

        // Colonne 1 — nom de la valeur, alignee a gauche
        Label l1 = new Label(col1);
        l1.setStyle(estEntete || estTotal ? styleTexte
                : styleBase + "-fx-text-fill:#1E2A78;-fx-font-weight:700;");
        l1.setPrefWidth(150);
        l1.setMinWidth(150);

        Label l2 = labelColonne(col2, styleTexte, 110);
        Label l3 = labelColonne(col3, styleTexte, 100);
        Label l4 = labelColonne(col4, styleTexte, 140);
        Label l5 = labelColonne(col5, styleTexte, 70);

        // Colonne 6 — perf YTD, coloree selon le signe
        Label l6 = new Label(col6);
        if (estEntete || estTotal || col6.equals("—") || col6.isEmpty()) {
            l6.setStyle(styleTexte);
        } else {
            l6.setStyle(styleBase + "-fx-font-weight:700;-fx-text-fill:"
                    + (perfValeur >= 0 ? "#16A34A" : "#DC2626") + ";");
        }
        l6.setPrefWidth(85);
        l6.setMinWidth(85);
        l6.setAlignment(Pos.CENTER_RIGHT);

        ligne.getChildren().addAll(l1, l2, l3, l4, l5, l6);
        return ligne;
    }

    private Label labelColonne(String texte, String style, double largeur) {
        Label l = new Label(texte);
        l.setStyle(style);
        l.setPrefWidth(largeur);
        l.setMinWidth(largeur);
        l.setAlignment(Pos.CENTER_RIGHT);
        return l;
    }
    private void setActiveButton(Button active) {
        String styleInactive = "-fx-background-color:transparent;" +
                "-fx-text-fill:rgba(198,235,190,0.8);-fx-font-size:15px;-fx-font-weight:600;" +
                "-fx-font-family:'Segoe UI';-fx-alignment:CENTER_LEFT;" +
                "-fx-padding:13 16 13 16;-fx-cursor:hand;" +
                "-fx-background-radius:12;-fx-graphic-text-gap:12;";

        String styleActive = "-fx-background-color:rgba(169,219,184,0.18);" +
                "-fx-text-fill:#a9dbb8;-fx-font-size:15px;-fx-font-weight:700;" +
                "-fx-font-family:'Segoe UI';-fx-alignment:CENTER_LEFT;" +
                "-fx-padding:13 16 13 16;-fx-cursor:hand;" +
                "-fx-background-radius:12;-fx-graphic-text-gap:12;" +
                "-fx-border-color:#a9dbb8;-fx-border-width:1;-fx-border-radius:12;";

        Button[] allBtns = {btnDashboard, btnActions, btnPortefeuille,
                btnTransactions, btnStatistiques, btnPrediction,
                btnImportExport, btnUtilisateurs};

        for (Button b : allBtns) {
            if (b != null) b.setStyle(styleInactive);
        }
        if (active != null) active.setStyle(styleActive);
    }

    private void setActivePage(String title, Button activeBtn) {
        if (lblPageTitle != null) lblPageTitle.setText(title);
        setActiveButton(activeBtn);
    }

    // ══════════════════════════════════════════════
    // Capture quotidienne en arrière-plan
    // ══════════════════════════════════════════════

    /**
     * Lance la capture du snapshot quotidien des cours en arrière-plan.
     * Ne bloque jamais l'UI — la capture est silencieuse pour l'utilisateur.
     * ServiceCoursHistorique gère déjà l'idempotence (pas de doublon si
     * l'app est relancée plusieurs fois le même jour) et le filtrage
     * weekend/jours fériés.
     */
    /**
     * Donut de repartition par valeur (par titre individuel) — complement du
     * donut sectoriel. Affiche les 5 plus grosses positions, le reste etant
     * regroupe sous "Autres" pour garder la legende lisible.
     */
    private void buildValeurDonut(List<Portefeuille> positions) {
        if (donutValeurContainer == null || boxLegendeValeurs == null) return;

        donutValeurContainer.getChildren().clear();
        boxLegendeValeurs.getChildren().clear();

        if (positions.isEmpty()) {
            Label vide = new Label("Aucune position.");
            vide.setStyle("-fx-text-fill:#8B92AB;-fx-font-size:11px;");
            boxLegendeValeurs.getChildren().add(vide);
            return;
        }

        Map<String, Double> coursMap = servicePrixMarche.getTousLesCours();

        // Valorisation au cours marche (pas au PMA) — coherent avec la
        // "Valeur du portefeuille" affichee dans les KPI du haut.
        Map<String, Double> parValeur = new LinkedHashMap<>();
        for (Portefeuille p : positions) {
            String symbole = p.getAction() != null ? p.getAction().getSymbole() : "?";
            double valorisation = p.getQuantite() * resoudreCoursPourGauge(p, coursMap);
            parValeur.merge(symbole, valorisation, Double::sum);
        }

        double total = parValeur.values().stream().mapToDouble(Double::doubleValue).sum();
        if (total <= 0) return;

        // Top 5 + regroupement du reste
        List<Map.Entry<String, Double>> trie = parValeur.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .collect(Collectors.toList());

        LinkedHashMap<String, Double> affichage = new LinkedHashMap<>();
        double autres = 0;
        for (int i = 0; i < trie.size(); i++) {
            if (i < 5) affichage.put(trie.get(i).getKey(), trie.get(i).getValue());
            else       autres += trie.get(i).getValue();
        }
        if (autres > 0) affichage.put("Autres", autres);

        PieChart pie = new PieChart();
        pie.setLabelsVisible(false);
        pie.setLegendVisible(false);
        pie.setPrefSize(150, 150);
        pie.setStartAngle(90);
        pie.setAnimated(false);

        List<PieChart.Data> slices = new ArrayList<>();
        for (Map.Entry<String, Double> e : affichage.entrySet()) {
            slices.add(new PieChart.Data(e.getKey(), e.getValue()));
        }
        pie.setData(FXCollections.observableArrayList(slices));

        Circle trou = new Circle(38);
        trou.setFill(Color.WHITE);
        donutValeurContainer.getChildren().add(new StackPane(pie, trou));

        // Degrade de bleus — coherent avec la palette du dashboard
        String[] nuances = {"#1E2A78", "#2E3D9E", "#3B4BC8", "#5C6BD9", "#8792E5", "#B8BFF0"};

        int idx = 0;
        for (PieChart.Data d : pie.getData()) {
            String couleur = nuances[idx % nuances.length];
            double pct = (d.getPieValue() / total) * 100;

            if (d.getNode() != null) {
                Node node = d.getNode();
                node.setStyle("-fx-pie-color:" + couleur + ";");

                Tooltip tooltip = new Tooltip(String.format("%s%n%s TND (%.1f%%)",
                        d.getName(), FormatUtil.montant(d.getPieValue()), pct));
                tooltip.setShowDelay(Duration.millis(100));
                Tooltip.install(node, tooltip);
            }

            HBox ligne = new HBox(6);
            ligne.setAlignment(Pos.CENTER_LEFT);
            Region swatch = new Region();
            swatch.setPrefSize(8, 8);
            swatch.setStyle("-fx-background-color:" + couleur + ";-fx-background-radius:2;");
            Label lblNom = new Label(d.getName());
            lblNom.setStyle("-fx-font-size:10px;-fx-text-fill:#5A6178;-fx-font-weight:600;-fx-font-family:'Segoe UI';");
            lblNom.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(lblNom, Priority.ALWAYS);
            Label lblPct = new Label(String.format("%.0f%%", pct));
            lblPct.setStyle("-fx-font-size:10px;-fx-text-fill:#1E2A78;-fx-font-weight:700;-fx-font-family:'Segoe UI';");
            lblPct.setMinWidth(32);
            lblPct.setAlignment(Pos.CENTER_RIGHT);
            ligne.getChildren().addAll(swatch, lblNom, lblPct);
            boxLegendeValeurs.getChildren().add(ligne);
            idx++;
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
            contentArea.getChildren().clear();
            contentArea.getChildren().add(page);
        } catch (Exception e) {
            e.printStackTrace();
            System.err.println("showPortefeuilleHistorique error: " + e.getMessage());
        }
    }
    private void capturerSnapshotJourEnArrierePlan() {
        Thread t = new Thread(() -> {
            Services.ServiceCoursHistorique serviceCoursHistorique =
                    new Services.ServiceCoursHistorique();
            int nb = serviceCoursHistorique.capturerSnapshotDuJour();
            if (nb > 0) {
                System.out.println("[MainDashboard] " + nb + " cours historisés pour aujourd'hui.");
            }

            // Capture la valeur du Tunindex du jour — même cadence que
            // cours_historique, utilisé pour la courbe de comparaison
            // Portefeuille vs Tunindex sur le dashboard.
            Services.ServicePrixMarche spm = new Services.ServicePrixMarche();
            Services.ServiceIndiceHistorique serviceIndiceHistorique =
                    new Services.ServiceIndiceHistorique();
            java.util.Map<String, Double> coursMap = spm.getTousLesCours();
            boolean okIndice = serviceIndiceHistorique.capturerDepuisCoursMap(java.time.LocalDate.now(), coursMap);
            if (okIndice) {
                System.out.println("[MainDashboard] Tunindex historisé pour aujourd'hui.");
            }

            Services.ServicePmaHistorique servicePmaHistorique =
                    new Services.ServicePmaHistorique();
            int nbPma = servicePmaHistorique.capturerSnapshotAnneePrecedente();
            if (nbPma > 0) {
                System.out.println("[MainDashboard] " + nbPma + " snapshot(s) PMA capturés.");
            }
        });
        t.setDaemon(true);
        t.start();
    }

    // ══════════════════════════════════════════════
    // Summary cards
    // ══════════════════════════════════════════════

    private void loadSummaryCards() {
        if (lblKpiValeur == null) return; // FXML pas encore à jour

        try {
            List<Portefeuille> positions = servicePortefeuille.getPositionsOuvertes();
            Map<String, Double> coursMap = servicePrixMarche.getTousLesCours();

            // ── 1. Valeur du portefeuille ────────────────────────────────
            double valeurActuelle = positions.stream()
                    .mapToDouble(p -> p.getQuantite() * resoudreCoursPourGauge(p, coursMap))
                    .sum();
            lblKpiValeur.setText(FormatUtil.montant(valeurActuelle) + " TND");

            // ── 2. Plus-value latente ────────────────────────────────────
            double totalInvesti = positions.stream()
                    .mapToDouble(Portefeuille::getValeurTotaleInvestie).sum();
            double plLatente = valeurActuelle - totalInvesti;
            double plLatentePct = totalInvesti > 0 ? (plLatente / totalInvesti) * 100 : 0;

            lblKpiPlLatente.setText(FormatUtil.montantSigne(plLatente) + " TND");
            lblKpiPlLatente.setStyle("-fx-font-size:22px;-fx-font-weight:800;-fx-text-fill:#1E2A78;-fx-font-family:'Segoe UI';");
            lblKpiPlLatentePct.setText(formatVariation(plLatentePct));
            lblKpiPlLatentePct.setStyle(styleVariation(plLatentePct));

            // ── 3. Plus-value réalisée (+ dividendes encaissés) ──────────
            double gainRealise = serviceTransaction.getTotalGainRealise();
            double totalDividendes = 0;
            Services.ServiceDividende serviceDiv = new Services.ServiceDividende();
            for (Portefeuille p : positions) {
                totalDividendes += serviceDiv.getDividendeRecuParAction(p.getActionId());
            }
            double plRealiseeTotale = gainRealise + totalDividendes;

            // Plus-value réalisée
            lblKpiPlRealisee.setText(FormatUtil.montantSigne(plRealiseeTotale) + " TND");
            lblKpiPlRealisee.setStyle("-fx-font-size:22px;-fx-font-weight:800;-fx-text-fill:#1E2A78;-fx-font-family:'Segoe UI';");
            lblKpiPlRealiseeDetail.setText("dont " + FormatUtil.montant(totalDividendes) + " TND de dividendes");

            // ── 4 & 5. TWR et Benchmark ─────────────────────────────────
            calculerRendementEtBenchmark();

        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    /**
     * Rendement TWR (Time-Weighted Return) du portefeuille et performance du
     * Tunindex sur la meme periode, pour comparaison.
     *
     * Le TWR est calcule par chainage des rendements quotidiens issus de
     * cours_historique — c'est la mesure standard de performance d'un gerant
     * car elle neutralise l'effet des apports/retraits de capital.
     *
     * IMPORTANT : cette implementation reste approximative tant que
     * getValeurPortefeuilleADate() se base sur les positions ACTUELLES et
     * non sur celles reellement detenues a chaque date passee (limitation
     * connue, deja signalee pour la courbe de comparaison).
     */
    private void calculerRendementEtBenchmark() {
        if (lblKpiTwr == null || lblKpiBenchmark == null) return;

        try {
            Services.ServiceIndiceHistorique serviceIndice = new Services.ServiceIndiceHistorique();
            Services.ServiceCoursHistorique  serviceCoursHist = new Services.ServiceCoursHistorique();

            // Fenetre = depuis le debut de l'annee (YTD)
            LocalDate debutAnnee = LocalDate.of(LocalDate.now().getYear(), 1, 1);
            List<Entities.IndiceHistorique> histo = serviceIndice.getHistoriqueDepuis(debutAnnee);

            if (histo.size() < 2) {
                lblKpiTwr.setText("—");
                lblKpiTwrDetail.setText("Historique insuffisant");
                lblKpiBenchmark.setText("—");
                lblKpiBenchmarkEcart.setText("");
                return;
            }

            // ── TWR portefeuille par chainage des rendements quotidiens ──
            double facteurCumule = 1.0;
            Double valeurPrecedente = null;

            for (Entities.IndiceHistorique ih : histo) {
                double valeurJour = serviceCoursHist.getValeurPortefeuilleADate(
                        ih.getDateCours(), servicePortefeuille);
                if (valeurPrecedente != null && valeurPrecedente > 0) {
                    double rendementJour = valeurJour / valeurPrecedente;
                    // Ignore les variations quotidiennes aberrantes (> ±20%) — elles
                    // proviennent de trous dans cours_historique ou l'app retombe sur
                    // le PMA en fallback, pas d'un vrai mouvement de marche.
                    if (rendementJour > 0.8 && rendementJour < 1.2) {
                        facteurCumule *= rendementJour;
                    }
                }
                valeurPrecedente = valeurJour;
            }
            double twr = (facteurCumule - 1) * 100;

            // ── Performance du Tunindex sur la meme periode ─────────────
            double indiceDebut = histo.get(0).getValeur();
            double indiceFin   = histo.get(histo.size() - 1).getValeur();
            double perfIndice  = indiceDebut > 0 ? ((indiceFin - indiceDebut) / indiceDebut) * 100 : 0;

            // TWR
            lblKpiTwr.setText(String.format("%+.1f%%", twr));
            lblKpiTwr.setStyle("-fx-font-size:22px;-fx-font-weight:800;-fx-text-fill:"
                    + (twr >= 0 ? "#16A34A" : "#DC2626") + ";-fx-font-family:'Segoe UI';");
            lblKpiTwrDetail.setText("YTD");

// Benchmark
            lblKpiBenchmark.setText(String.format("%+.1f%%", perfIndice));
            lblKpiBenchmark.setStyle("-fx-font-size:22px;-fx-font-weight:800;-fx-text-fill:"
                    + (perfIndice >= 0 ? "#16A34A" : "#DC2626") + ";-fx-font-family:'Segoe UI';");
            double ecart = twr - perfIndice;
            lblKpiBenchmarkEcart.setText(formatVariation(ecart) + " vs benchmark");
            lblKpiBenchmarkEcart.setStyle(styleVariation(ecart));

        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    /**
     * Formate une variation en pourcentage avec le triangle directionnel de
     * la maquette (▲ hausse / ▼ baisse) et la couleur correspondante.
     * Retourne le texte ; le style est applique par l'appelant.
     */
    private String formatVariation(double pct) {
        String fleche = pct >= 0 ? "▲" : "▼";
        return fleche + " " + String.format("%+.1f%%", pct);
    }

    private String styleVariation(double pct) {
        return "-fx-font-size:11px;-fx-font-weight:700;-fx-font-family:'Segoe UI';-fx-text-fill:"
                + (pct >= 0 ? "#16A34A" : "#DC2626") + ";";
    }

    // ══════════════════════════════════════════════
    // Nouveaux widgets dashboard
    // ══════════════════════════════════════════════

    private void loadNouveauxWidgets() {
        if (gaugeContainer == null && donutContainer == null
                && boxDernieresTransactions == null && canvasComparaison == null) {
            return;
        }
        try {
            List<Portefeuille> positions = servicePortefeuille.getPositionsOuvertes();
            buildScoreGauge(positions);
            buildSecteurDonut(positions);
            buildValeurDonut(positions);
            buildTop10Positions(positions);
        } catch (SQLException e) {
            e.printStackTrace();
        }
        buildDernieresTransactions();
        buildComparaisonChart();
    }
    // ── 1. Jauge de score ──────────────────────────

    /**
     * Score = pourcentage de positions actuellement en plus-value latente
     * parmi les positions ouvertes.
     */
    private void buildScoreGauge(List<Portefeuille> positions) {
        if (gaugeContainer == null) return;

        if (positions.isEmpty()) {
            gaugeContainer.getChildren().setAll(construireGaugeNode(0));
            if (lblGaugeLegende != null) lblGaugeLegende.setText("Aucune position ouverte pour le moment.");
            return;
        }

        Map<String, Double> coursMap = servicePrixMarche.getTousLesCours();
        long gagnantes = positions.stream().filter(p -> {
            double cours = resoudreCoursPourGauge(p, coursMap);
            return p.getPlusValueLatente(cours) > 0;
        }).count();

        double pct = (gagnantes * 100.0) / positions.size();
        gaugeContainer.getChildren().setAll(construireGaugeNode(pct));
        if (lblGaugeLegende != null) {
            lblGaugeLegende.setText(FormatUtil.entier(gagnantes) + " position(s) gagnante(s) sur "
                    + FormatUtil.entier(positions.size()));
        }
    }


    private double resoudreCoursPourGauge(Portefeuille p, Map<String, Double> coursMap) {
        if (p.getAction() == null) return p.getPrixMoyenAchat();
        if (p.getAction().isModeManuel() && p.getAction().getCoursManuel() != null) {
            return p.getAction().getCoursManuel();
        }
        String nomIlboursa = p.getAction().getNomIlboursa();
        if (nomIlboursa != null && !nomIlboursa.isBlank()) {
            Double c = coursMap.get(nomIlboursa.trim().toUpperCase());
            if (c != null) return c;
        }
        String nom = p.getAction().getNom();
        if (nom != null) {
            Double c = coursMap.get(nom.trim().toUpperCase());
            if (c != null) return c;
        }
        return p.getPrixMoyenAchat();
    }

    /**
     * Jauge circulaire dessinée sur Canvas — l'empilement de Shape JavaFX
     * (Arc/Circle + DropShadow) produisait un rendu cassé (anneau en
     * segments disjoints, halo disproportionné) ; le dessin direct via
     * GraphicsContext élimine cette classe de bug.
     */
    private Node construireGaugeNode(double pct) {
        double clamped = Math.max(0, Math.min(100, pct));
        double rayon = 62;
        double epaisseur = 16;
        double taille = 2 * (rayon + epaisseur / 2.0 + 4);

        String couleur       = clamped >= 66 ? "#16a34a" : clamped >= 33 ? "#f59e0b" : "#dc2626";
        String couleurClaire = clamped >= 66 ? "#dcfce7" : clamped >= 33 ? "#fef3c7" : "#fee2e2";

        Canvas canvas = new Canvas(taille, taille);
        GraphicsContext gc = canvas.getGraphicsContext2D();

        double cx = taille / 2.0, cy = taille / 2.0;
        double x = cx - rayon, y = cy - rayon, w = rayon * 2, h = rayon * 2;

        Runnable dessinerPiste = () -> {
            gc.clearRect(0, 0, taille, taille);
            gc.setStroke(Color.web(couleurClaire));
            gc.setLineWidth(epaisseur);
            gc.setLineCap(StrokeLineCap.ROUND);
            // 359.9 plutôt que 360 — un arc à exactement 360 degrés ne se
            // ferme pas correctement en JavaFX.
            gc.strokeArc(x, y, w, h, 90, 359.9, ArcType.OPEN);
        };
        dessinerPiste.run();

        Label lblPct = new Label(String.format("%.0f%%", clamped));
        lblPct.setStyle("-fx-font-size:34px;-fx-font-weight:800;-fx-text-fill:#111827;-fx-font-family:'Segoe UI';");
        Label lblSous = new Label("POSITIONS GAGNANTES");
        lblSous.setStyle("-fx-font-size:9px;-fx-text-fill:#9ca3af;-fx-font-weight:700;-fx-letter-spacing:1.2px;");
        VBox centre = new VBox(2, lblPct, lblSous);
        centre.setAlignment(Pos.CENTER);
        centre.setMouseTransparent(true);

        StackPane stack = new StackPane(canvas, centre);
        stack.setPrefSize(taille, taille);
        stack.setMinSize(taille, taille);

        // Animation d'entrée — redessine le canvas image par image.
        Timeline anim = new Timeline();
        int etapes = 45;
        for (int i = 0; i <= etapes; i++) {
            double avancement = clamped * i / (double) etapes;
            anim.getKeyFrames().add(new KeyFrame(Duration.millis(i * 900.0 / etapes), e -> {
                dessinerPiste.run();
                gc.setStroke(Color.web(couleur));
                gc.setLineWidth(epaisseur);
                gc.setLineCap(StrokeLineCap.ROUND);
                gc.strokeArc(x, y, w, h, 90, -(avancement / 100.0) * 360, ArcType.OPEN);
            }));
        }
        anim.play();

        return stack;
    }

    // ── Couleurs sectorielles ──────────────────────

    private String getSecteurColor(String secteur) {
        if (secteur == null || secteur.isBlank()) return "#f3f4f6";

        if (secteur.contains("BANQUE"))           return "#dbeafe";
        if (secteur.contains("ASSURANCE"))        return "#fce7f3";
        if (secteur.contains("LEASING") || secteur.contains("SERVICES FINANCIERS"))
            return "#ede9fe";
        if (secteur.contains("AGRO") || secteur.contains("BOISSON"))
            return "#dcfce7";
        if (secteur.contains("DISTRIBUTION"))     return "#fef9c3";
        if (secteur.contains("PRODUITS MENAGERS") || secteur.contains("SOIN PERSONNEL"))
            return "#f5f3ff";
        if (secteur.contains("BIENS") || secteur.contains("INDUSTRIE"))
            return "#ffedd5";
        if (secteur.contains("TECHNOLOGIE"))      return "#e0f2fe";
        if (secteur.contains("TELECOM"))          return "#cffafe";
        if (secteur.contains("BATIMENT") || secteur.contains("MATERIAUX DE CONSTRUCTION"))
            return "#f0fdf4";
        if (secteur.contains("CHIMIE"))           return "#ecfccb";
        if (secteur.contains("AUTOMOBILE"))       return "#fff7ed";
        if (secteur.contains("SANTE"))            return "#fdf4ff";
        if (secteur.contains("VOYAGE") || secteur.contains("LOISIRS") || secteur.contains("TRANSPORT"))
            return "#f0f9ff";
        if (secteur.contains("IMMOBILIER"))       return "#fafaf9";
        if (secteur.contains("MATIERES"))         return "#C7EABB";
        if (secteur.contains("PETROLE") || secteur.contains("GAZ"))
            return "#fef3c7";
        if (secteur.contains("TEXTILE"))          return "#ede0fe";

        return "#f3f4f6";
    }

    /** Version saturée — pour le donut, où les pastels ne se distinguent pas. */
    private String getSecteurColorFonce(String secteur) {
        if (secteur == null || secteur.isBlank()) return "#6b7280";

        if (secteur.contains("BANQUE"))           return "#2563eb";
        if (secteur.contains("ASSURANCE"))        return "#db2777";
        if (secteur.contains("LEASING") || secteur.contains("SERVICES FINANCIERS"))
            return "#7c3aed";
        if (secteur.contains("AGRO") || secteur.contains("BOISSON"))
            return "#16a34a";
        if (secteur.contains("DISTRIBUTION"))     return "#ca8a04";
        if (secteur.contains("PRODUITS MENAGERS") || secteur.contains("SOIN PERSONNEL"))
            return "#4f46e5";
        if (secteur.contains("BIENS") || secteur.contains("INDUSTRIE"))
            return "#ea580c";
        if (secteur.contains("TECHNOLOGIE"))      return "#0284c7";
        if (secteur.contains("TELECOM"))          return "#0891b2";
        if (secteur.contains("BATIMENT") || secteur.contains("MATERIAUX DE CONSTRUCTION"))
            return "#059669";
        if (secteur.contains("CHIMIE"))           return "#65a30d";
        if (secteur.contains("AUTOMOBILE"))       return "#b45309";
        if (secteur.contains("SANTE"))            return "#9333ea";
        if (secteur.contains("VOYAGE") || secteur.contains("LOISIRS") || secteur.contains("TRANSPORT"))
            return "#0369a1";
        if (secteur.contains("IMMOBILIER"))       return "#57534e";
        if (secteur.contains("MATIERES"))         return "#15803d";
        if (secteur.contains("PETROLE") || secteur.contains("GAZ"))
            return "#a16207";
        if (secteur.contains("TEXTILE"))          return "#6d28d9";

        return "#6b7280";
    }

    private void buildSecteurDonut(List<Portefeuille> positions) {
        if (donutContainer == null || boxLegendeSecteurs == null) return;

        Map<String, Double> parSecteur = new LinkedHashMap<>();
        for (Portefeuille p : positions) {
            String secteur = (p.getAction() != null && p.getAction().getSecteur() != null
                    && !p.getAction().getSecteur().isBlank())
                    ? p.getAction().getSecteur() : "Non classé";
            parSecteur.merge(secteur, p.getValeurTotaleInvestie(), Double::sum);
        }

        donutContainer.getChildren().clear();
        boxLegendeSecteurs.getChildren().clear();

        if (parSecteur.isEmpty()) {
            Label vide = new Label("Aucune position.");
            vide.setStyle("-fx-text-fill:#8B92AB;-fx-font-size:11px;");
            boxLegendeSecteurs.getChildren().add(vide);
            return;
        }

        double total = parSecteur.values().stream().mapToDouble(Double::doubleValue).sum();

        // ← LE BLOC S'INSÈRE ICI
        // Limite a 5 secteurs + "Autres" — la carte compacte ne peut pas
        // afficher 10 lignes de legende lisiblement.
        List<Map.Entry<String, Double>> trieSecteurs = parSecteur.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .collect(Collectors.toList());
        LinkedHashMap<String, Double> affichageSecteurs = new LinkedHashMap<>();
        double autresSecteurs = 0;
        for (int i = 0; i < trieSecteurs.size(); i++) {
            if (i < 5) affichageSecteurs.put(trieSecteurs.get(i).getKey(), trieSecteurs.get(i).getValue());
            else       autresSecteurs += trieSecteurs.get(i).getValue();
        }
        if (autresSecteurs > 0) affichageSecteurs.put("Autres", autresSecteurs);

        PieChart pie = new PieChart();
        pie.setLabelsVisible(false);
        pie.setLegendVisible(false);
        pie.setPrefSize(150, 150);
        pie.setStartAngle(90);
        pie.setAnimated(false);

        List<PieChart.Data> slices = new ArrayList<>();
        for (Map.Entry<String, Double> e : affichageSecteurs.entrySet()) {   // ← affichageSecteurs, pas parSecteur
            slices.add(new PieChart.Data(e.getKey(), e.getValue()));
        }
        pie.setData(FXCollections.observableArrayList(slices));

        Circle trou = new Circle(38);
        trou.setFill(Color.WHITE);
        donutContainer.getChildren().add(new StackPane(pie, trou));

        for (PieChart.Data d : pie.getData()) {
            String secteurUpper = d.getName().toUpperCase();
            String couleur = getSecteurColorFonce(secteurUpper);
            double pct = (d.getPieValue() / total) * 100;

            if (d.getNode() != null) {
                Node node = d.getNode();
                node.setStyle("-fx-pie-color:" + couleur + ";");

                Tooltip tooltip = new Tooltip(String.format("%s%n%s TND (%.1f%%)",
                        d.getName(), FormatUtil.montant(d.getPieValue()), pct));
                tooltip.setShowDelay(Duration.millis(100));
                Tooltip.install(node, tooltip);

                node.setOnMouseEntered(e -> {
                    node.setScaleX(1.05);
                    node.setScaleY(1.05);
                    node.setStyle("-fx-pie-color:" + couleur + ";-fx-effect:dropshadow(gaussian,rgba(0,0,0,0.25),8,0,0,2);");
                });
                node.setOnMouseExited(e -> {
                    node.setScaleX(1.0);
                    node.setScaleY(1.0);
                    node.setStyle("-fx-pie-color:" + couleur + ";");
                });
            }

            HBox ligne = new HBox(6);
            ligne.setAlignment(Pos.CENTER_LEFT);
            Region swatch = new Region();
            swatch.setPrefSize(8, 8);
            swatch.setStyle("-fx-background-color:" + couleur + ";-fx-background-radius:2;");
            Label lblNom = new Label(d.getName());
            lblNom.setStyle("-fx-font-size:10px;-fx-text-fill:#5A6178;-fx-font-weight:600;-fx-font-family:'Segoe UI';");
            lblNom.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(lblNom, Priority.ALWAYS);
            Label lblPct = new Label(String.format("%.0f%%", pct));
            lblPct.setStyle("-fx-font-size:10px;-fx-text-fill:#1E2A78;-fx-font-weight:700;-fx-font-family:'Segoe UI';");
            lblPct.setMinWidth(32);
            lblPct.setAlignment(Pos.CENTER_RIGHT);
            ligne.getChildren().addAll(swatch, lblNom, lblPct);
            boxLegendeSecteurs.getChildren().add(ligne);
        }
    }
    // ── 3. Dernières transactions ──────────────────

    private void buildDernieresTransactions() {
        if (boxDernieresTransactions == null) return;
        boxDernieresTransactions.getChildren().clear();
        try {
            List<Transaction> recentes = serviceTransaction.getAll().stream()
                    .limit(5)
                    .collect(Collectors.toList());

            if (recentes.isEmpty()) {
                Label vide = new Label("Aucune transaction enregistrée.");
                vide.setStyle("-fx-text-fill:#9ca3af;-fx-font-size:11px;");
                boxDernieresTransactions.getChildren().add(vide);
                return;
            }

            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yy");
            for (Transaction t : recentes) {
                VBox ligne = new VBox(3);
                ligne.setStyle("-fx-padding:6 2;-fx-border-color:transparent transparent #f3f4f6 transparent;-fx-border-width:0 0 1 0;");

                HBox top = new HBox(6);
                top.setAlignment(Pos.CENTER_LEFT);
                Label badge = new Label(t.isAchat() ? "Achat" : "Vente");
                badge.setStyle(t.isAchat()
                        ? "-fx-background-color:#dcfce7;-fx-text-fill:#166534;-fx-background-radius:10;-fx-padding:2 8;-fx-font-size:9px;-fx-font-weight:700;"
                        : "-fx-background-color:#fee2e2;-fx-text-fill:#991b1b;-fx-background-radius:10;-fx-padding:2 8;-fx-font-size:9px;-fx-font-weight:700;");
                String symbole = t.getAction() != null ? t.getAction().getSymbole() : "?";
                Label lblAction = new Label(symbole);
                lblAction.setStyle("-fx-font-size:12px;-fx-font-weight:700;-fx-text-fill:#111827;");
                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);
                Label lblDate2 = new Label(t.getDateTransaction() != null
                        ? t.getDateTransaction().format(fmt) : "");
                lblDate2.setStyle("-fx-font-size:10px;-fx-text-fill:#9ca3af;");
                top.getChildren().addAll(badge, lblAction, spacer, lblDate2);

                Label lblQte = new Label(FormatUtil.entier(t.getQuantite()) + " titres");
                lblQte.setStyle("-fx-font-size:10px;-fx-text-fill:#9ca3af;");

                ligne.getChildren().addAll(top, lblQte);
                boxDernieresTransactions.getChildren().add(ligne);
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    // ── 4. Comparaison Portefeuille vs Tunindex ────

    private void buildComparaisonChart() {
        if (canvasComparaison == null || stackComparaison == null) return;
        try {
            Services.ServiceIndiceHistorique serviceIndice = new Services.ServiceIndiceHistorique();
            Services.ServiceCoursHistorique  serviceCoursHist = new Services.ServiceCoursHistorique();

            // Fenetre YTD — depuis le 1er janvier de l'annee en cours, comme
            // les KPI du haut (coherence de periode sur tout le dashboard).
            LocalDate debutAnnee = LocalDate.of(LocalDate.now().getYear(), 1, 1);
            List<Entities.IndiceHistorique> histoIndice = serviceIndice.getHistoriqueDepuis(debutAnnee);

            if (histoIndice.size() < 2) {
                canvasComparaison.setVisible(false);
                if (boxComparaisonVide != null) {
                    boxComparaisonVide.setVisible(true);
                    if (lblComparaisonVideDetail != null) {
                        lblComparaisonVideDetail.setText(
                                FormatUtil.entier(histoIndice.size()) + " jour(s) capturé(s) depuis "
                                        + "le début de l'année — la courbe apparaîtra après "
                                        + "quelques jours d'utilisation.");
                    }
                }
                return;
            }

            canvasComparaison.setVisible(true);
            if (boxComparaisonVide != null) boxComparaisonVide.setVisible(false);

            double indiceBase = histoIndice.get(0).getValeur();
            Double valeurPfBase = null;

            List<Double> indexPf = new ArrayList<>();
            List<Double> indexIndice = new ArrayList<>();
            List<String> labels = new ArrayList<>();
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM", Locale.FRENCH);

            for (Entities.IndiceHistorique ih : histoIndice) {
                double valeurPf = serviceCoursHist.getValeurPortefeuilleADate(
                        ih.getDateCours(), servicePortefeuille);
                if (valeurPfBase == null) valeurPfBase = valeurPf;
                if (valeurPfBase == 0) continue;

                indexPf.add((valeurPf / valeurPfBase) * 100);
                indexIndice.add((ih.getValeur() / indiceBase) * 100);
                labels.add(ih.getDateCours().format(fmt));
            }

            // Stocke les series pour permettre le redessin au resize
            comparaisonSeriePf     = indexPf;
            comparaisonSerieIndice = indexIndice;
            comparaisonLabels      = labels;

            // Le Canvas ne se redimensionne pas automatiquement — on lie sa
            // taille au conteneur et on installe UNE SEULE FOIS les listeners
            // de redessin (sinon ils s'empilent a chaque rechargement du
            // dashboard et provoquent des redessins multiples redondants).
            if (!comparaisonListenersInstalles) {
                canvasComparaison.widthProperty().bind(stackComparaison.widthProperty());
                canvasComparaison.heightProperty().bind(stackComparaison.heightProperty());

                // Clip du conteneur — un Canvas dessine sans limite de bordure
                // (contrairement aux noeuds JavaFX classiques), donc tout trace qui
                // depasse les dimensions calculees sortirait visuellement de la
                // carte. Le clip garantit que rien ne deborde, meme pendant les
                // quelques frames ou les dimensions ne sont pas encore synchronisees.
                javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle();
                clip.widthProperty().bind(stackComparaison.widthProperty());
                clip.heightProperty().bind(stackComparaison.heightProperty());
                stackComparaison.setClip(clip);

                canvasComparaison.widthProperty().addListener((o, ov, nv) ->
                        dessinerCourbeComparaison(comparaisonSeriePf, comparaisonSerieIndice, comparaisonLabels));
                canvasComparaison.heightProperty().addListener((o, ov, nv) ->
                        dessinerCourbeComparaison(comparaisonSeriePf, comparaisonSerieIndice, comparaisonLabels));

                comparaisonListenersInstalles = true;
            }

            dessinerCourbeComparaison(indexPf, indexIndice, labels);

        } catch (SQLException e) {
            e.printStackTrace();
        }
    }
    private void dessinerCourbeComparaison(List<Double> seriePf, List<Double> serieIndice, List<String> labels) {
        double w = canvasComparaison.getWidth();
        double h = canvasComparaison.getHeight();
        if (w <= 0 || h <= 0 || seriePf.size() < 2) return;

        GraphicsContext gc = canvasComparaison.getGraphicsContext2D();
        gc.clearRect(0, 0, w, h);

        double margeGauche = 40, margeHaut = 14, margeBas = 28;
        double margeDroite = Math.max(56, w * 0.06);

        double largeurUtile = w - margeGauche - margeDroite;
        double hauteurUtile = h - margeHaut - margeBas;

// Fenetre trop etroite pour dessiner quoi que ce soit de lisible —
// on abandonne plutot que de produire des coordonnees negatives qui
// feraient sortir le trace du cadre.
        if (largeurUtile <= 20 || hauteurUtile <= 20) return;

        double minVal = Math.min(
                seriePf.stream().mapToDouble(Double::doubleValue).min().orElse(100),
                serieIndice.stream().mapToDouble(Double::doubleValue).min().orElse(100));
        double maxVal = Math.max(
                seriePf.stream().mapToDouble(Double::doubleValue).max().orElse(100),
                serieIndice.stream().mapToDouble(Double::doubleValue).max().orElse(100));
        double marge = Math.max((maxVal - minVal) * 0.18, 1.0);
        minVal -= marge;
        maxVal += marge;
        double amplitude = Math.max(maxVal - minVal, 0.001);

        // Grille horizontale — traits fins tres clairs comme la maquette
        gc.setStroke(Color.web("#F0F2F9"));
        gc.setLineWidth(1);
        for (int i = 0; i <= 4; i++) {
            double y = margeHaut + hauteurUtile * i / 4.0;
            gc.strokeLine(margeGauche, y, w - margeDroite, y);
        }

        // Labels Y (base 100)
        gc.setFill(Color.web("#B0B6C9"));
        gc.setFont(javafx.scene.text.Font.font("Segoe UI", 10));
        for (int i = 0; i <= 4; i++) {
            double valeur = maxVal - (amplitude * i / 4.0);
            double y = margeHaut + hauteurUtile * i / 4.0;
            gc.fillText(String.format("%.0f", valeur), 4, y + 3.5);
        }

        // Labels X — un par mois, sans repetition
        String moisPrecedent = null;
        for (int i = 0; i < labels.size(); i++) {
            String mois = labels.get(i);
            if (mois.equals(moisPrecedent)) continue;
            moisPrecedent = mois;
            double x = margeGauche + largeurUtile * i / (double) (labels.size() - 1);
            String affichage = mois.substring(0, 1).toUpperCase() + mois.substring(1);
            gc.fillText(affichage, x - 10, h - 8);
        }

        List<Point2D> ptsPf = convertirEnPoints(seriePf, margeGauche, margeHaut,
                largeurUtile, hauteurUtile, minVal, amplitude);
        List<Point2D> ptsIndice = convertirEnPoints(serieIndice, margeGauche, margeHaut,
                largeurUtile, hauteurUtile, minVal, amplitude);

        dessinerCourbeLisse(gc, ptsIndice, Color.web("#3B4BC8"), 2.2);
        dessinerCourbeLisse(gc, ptsPf, Color.web("#1E2A78"), 2.6);

        // Etiquettes de performance en bout de courbe (comme la maquette :
        // "+8,2%" et "+6,1%" dans des pastilles a droite)
        if (!ptsPf.isEmpty() && !ptsIndice.isEmpty()) {
            double perfPf     = seriePf.get(seriePf.size() - 1) - 100;
            double perfIndice = serieIndice.get(serieIndice.size() - 1) - 100;

            dessinerPastillePerf(gc, ptsPf.get(ptsPf.size() - 1),
                    perfPf, Color.web("#1E2A78"), w - margeDroite);
            dessinerPastillePerf(gc, ptsIndice.get(ptsIndice.size() - 1),
                    perfIndice, Color.web("#3B4BC8"), w - margeDroite);
        }
    }

    /**
     * Dessine une petite pastille avec le pourcentage de performance en bout
     * de courbe — reprend le visuel des etiquettes "+8,2%" / "+6,1%" de la
     * maquette.
     */
    private void dessinerPastillePerf(GraphicsContext gc, Point2D dernierPoint,
                                      double perf, Color couleur, double xLimite) {
        String texte = String.format("%+.1f%%", perf);
        double largeur = 46, hauteur = 18;

        // Pastille dessinee A GAUCHE du dernier point, entierement dans la
        // zone de trace — la dessiner a droite la faisait sortir du Canvas
        // et s'afficher par-dessus les cartes voisines du dashboard.
        double x = dernierPoint.getX() - largeur - 4;
        double y = dernierPoint.getY() - hauteur / 2;

        // Securite : ne jamais sortir des bornes de la zone utile
        if (x < 0) x = 0;
        if (y < 0) y = 0;
        if (y + hauteur > gc.getCanvas().getHeight()) {
            y = gc.getCanvas().getHeight() - hauteur;
        }

        gc.setFill(couleur);
        gc.fillRoundRect(x, y, largeur, hauteur, 9, 9);

        gc.setFill(Color.WHITE);
        gc.setFont(javafx.scene.text.Font.font("Segoe UI",
                javafx.scene.text.FontWeight.BOLD, 9.5));
        gc.fillText(texte, x + 6, y + 12.5);
    }
    private List<Point2D> convertirEnPoints(List<Double> serie, double margeGauche, double margeHaut,
                                            double largeurUtile, double hauteurUtile,
                                            double minVal, double amplitude) {
        List<Point2D> points = new ArrayList<>();
        int n = serie.size();
        for (int i = 0; i < n; i++) {
            double x = margeGauche + largeurUtile * i / (double) (n - 1);
            double yRatio = (serie.get(i) - minVal) / amplitude;
            double y = margeHaut + hauteurUtile * (1 - yRatio);
            points.add(new Point2D(x, y));
        }
        return points;
    }

    /**
     * Spline Catmull-Rom convertie en Bézier cubique — rendu "vague"
     * fluide, sans segments droits ni points anguleux.
     */
    private void dessinerCourbeLisse(GraphicsContext gc, List<Point2D> pts, Color couleur, double epaisseur) {
        if (pts.size() < 2) return;

        gc.setStroke(couleur);
        gc.setLineWidth(epaisseur);
        gc.setLineCap(StrokeLineCap.ROUND);
        gc.setLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);

        // Bornes verticales de la zone de dessin — les points de controle
        // Bezier calcules par la spline Catmull-Rom peuvent sortir de
        // l'enveloppe des points d'origine quand deux points consecutifs
        // ont un ecart vertical important, ce qui fait deborder la courbe
        // hors du cadre. On les borne explicitement.
        double yMin = pts.stream().mapToDouble(Point2D::getY).min().orElse(0);
        double yMax = pts.stream().mapToDouble(Point2D::getY).max().orElse(0);

        gc.beginPath();
        gc.moveTo(pts.get(0).getX(), pts.get(0).getY());

        int n = pts.size();
        for (int i = 0; i < n - 1; i++) {
            Point2D p0 = pts.get(Math.max(i - 1, 0));
            Point2D p1 = pts.get(i);
            Point2D p2 = pts.get(i + 1);
            Point2D p3 = pts.get(Math.min(i + 2, n - 1));

            double cp1x = p1.getX() + (p2.getX() - p0.getX()) / 6.0;
            double cp1y = p1.getY() + (p2.getY() - p0.getY()) / 6.0;
            double cp2x = p2.getX() - (p3.getX() - p1.getX()) / 6.0;
            double cp2y = p2.getY() - (p3.getY() - p1.getY()) / 6.0;

            cp1y = Math.max(yMin, Math.min(yMax, cp1y));
            cp2y = Math.max(yMin, Math.min(yMax, cp2y));

            gc.bezierCurveTo(cp1x, cp1y, cp2x, cp2y, p2.getX(), p2.getY());
        }

        gc.stroke();
    }

    // ══════════════════════════════════════════════
    // Navigation sidebar
    // ══════════════════════════════════════════════

    @FXML
    private void showDashboard(ActionEvent event) {
        setActivePage("Tableau de bord", btnDashboard);
        contentArea.getChildren().clear();
        contentArea.getChildren().add(homeScrollPane);
        loadSummaryCards();
        loadNouveauxWidgets();
    }

    @FXML
    private void showActions(ActionEvent event) {
        setActivePage("Actions", btnActions);
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/Actions.fxml"));
            Node page = loader.load();
            ActionsController ctrl = loader.getController();
            ctrl.setContentArea(contentArea);
            contentArea.getChildren().clear();
            contentArea.getChildren().add(page);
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
            contentArea.getChildren().clear();
            contentArea.getChildren().add(page);
        } catch (Exception e) {
            e.printStackTrace();
            System.err.println("❌ showPortefeuille error: " + e.getMessage());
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
            contentArea.getChildren().clear();
            contentArea.getChildren().add(page);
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
            contentArea.getChildren().clear();
            contentArea.getChildren().add(page);
        } catch (IOException e) {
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

    @FXML private void showStatistiques() { setActivePage("Statistiques", btnStatistiques); }
    @FXML private void showPrediction()   { setActivePage("Prédiction IA", btnPrediction);  }
    @FXML private void showParametres()   { setActivePage("Paramètres", btnParametres);     }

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
        javafx.concurrent.Task<java.util.Map<String, Double>> task =
                new javafx.concurrent.Task<>() {
                    @Override protected java.util.Map<String, Double> call() {
                        return new Services.ServicePrixMarche().getTousLesCours();
                    }
                };

        task.setOnSucceeded(e -> {
            java.util.Map<String, Double> cours = task.getValue();

            StringBuilder sb = new StringBuilder();
            cours.entrySet().stream()
                    .sorted(java.util.Map.Entry.comparingByKey())
                    .forEach(entry -> sb
                            .append(entry.getKey())
                            .append("  ")
                            .append(FormatUtil.montant(entry.getValue()))
                            .append(" TND")
                            .append("     ◆     "));

            String tickerText = sb.toString();

            javafx.scene.text.Text textHelper = new javafx.scene.text.Text(tickerText);
            textHelper.setFont(javafx.scene.text.Font.font("Segoe UI",
                    javafx.scene.text.FontWeight.SEMI_BOLD, 12));
            textHelper.applyCss();
            double computedWidth = textHelper.getBoundsInLocal().getWidth();

            javafx.application.Platform.runLater(() -> {
                if (lblTicker == null) return;
                lblTicker.setText(tickerText);
                doAnimateTicker(computedWidth);
            });
        });

        task.setOnFailed(e -> task.getException().printStackTrace());
        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    private void doAnimateTicker(double textWidth) {
        if (tickerPane == null || lblTicker == null) return;
        if (tickerAnimation != null) tickerAnimation.stop();

        double paneWidth = tickerPane.getWidth();
        if (textWidth <= 0 || paneWidth <= 0) return;

        lblTicker.setTranslateX(paneWidth);

        double duration = (paneWidth + textWidth) / 120.0;

        tickerAnimation = new javafx.animation.TranslateTransition(
                Duration.seconds(duration), lblTicker);
        tickerAnimation.setFromX(paneWidth);
        tickerAnimation.setToX(-textWidth);
        tickerAnimation.setInterpolator(Interpolator.LINEAR);

        // Répétition gérée nativement — l'ancienne version se relançait
        // depuis setOnFinished (playFromStart()), ce qui empilait les
        // rappels sur le thread UI et saturait l'application.
        tickerAnimation.setCycleCount(javafx.animation.Animation.INDEFINITE);

        tickerAnimation.play();
    }

    // ══════════════════════════════════════════════
    // Anciens charts — conservés mais plus appelés
    // ══════════════════════════════════════════════

    private void loadCharts() {
        if (chartEvolution == null || chartSecteurs == null
                || boxGainersLosers == null || chartPLMensuel == null) {
            return;
        }
        try {
            List<Transaction>  allTx     = serviceTransaction.getAll();
            List<Portefeuille> positions = servicePortefeuille.getPositionsOuvertes();

            buildEvolutionChart(allTx);
            buildSecteurDonut(positions);
            buildGainersLosers(allTx);
            buildPLMensuelChart(allTx);
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    private void buildEvolutionChart(List<Transaction> allTx) {
        Map<YearMonth, Double> achatsParMois = new TreeMap<>();
        for (Transaction tx : allTx) {
            if (tx.isAchat() && tx.getDateTransaction() != null) {
                YearMonth ym = YearMonth.from(tx.getDateTransaction());
                achatsParMois.merge(ym, tx.getMontantTotal(), Double::sum);
            }
        }

        if (achatsParMois.isEmpty()) {
            chartEvolution.setVisible(false);
            return;
        }

        XYChart.Series<String, Number> series = new XYChart.Series<>();
        series.setName("Valeur investie");

        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM yy", Locale.FRENCH);
        double cumul = 0;
        for (Map.Entry<YearMonth, Double> entry : achatsParMois.entrySet()) {
            cumul += entry.getValue();
            series.getData().add(new XYChart.Data<>(entry.getKey().format(fmt), cumul));
        }

        chartEvolution.getData().clear();
        chartEvolution.getData().add(series);
        chartEvolution.setCreateSymbols(false);
        chartEvolution.lookup(".chart-series-line").setStyle(
                "-fx-stroke: #1b5e20; -fx-stroke-width: 2.5px;");
    }





    private void buildGainersLosers(List<Transaction> allTx) {
        Map<String, Double> gainParAction = new LinkedHashMap<>();
        for (Transaction tx : allTx) {
            if (tx.isVente() && tx.getGainRealise() != null) {
                String label = tx.getAction() != null
                        ? tx.getAction().getSymbole() : "ID:" + tx.getActionId();
                gainParAction.merge(label, tx.getGainRealise(), Double::sum);
            }
        }

        if (gainParAction.isEmpty()) {
            Label empty = new Label("Aucune vente enregistrée.");
            empty.setStyle("-fx-text-fill:#9ca3af;-fx-font-size:12px;");
            boxGainersLosers.getChildren().add(empty);
            return;
        }

        List<Map.Entry<String, Double>> sorted = gainParAction.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .collect(Collectors.toList());

        Label lblG = new Label("▲  Gainers");
        lblG.setStyle("-fx-text-fill:#166534;-fx-font-size:11px;-fx-font-weight:700;");
        boxGainersLosers.getChildren().add(lblG);

        int gCount = 0;
        for (Map.Entry<String, Double> e : sorted) {
            if (e.getValue() <= 0) break;
            if (gCount++ >= 3) break;
            boxGainersLosers.getChildren().add(buildGainRow(e.getKey(), e.getValue(), true));
        }

        List<Map.Entry<String, Double>> losers = sorted.stream()
                .filter(e -> e.getValue() < 0)
                .sorted(Map.Entry.comparingByValue())
                .limit(3)
                .collect(Collectors.toList());

        if (!losers.isEmpty()) {
            Label lblL = new Label("▼  Losers");
            lblL.setStyle("-fx-text-fill:#991b1b;-fx-font-size:11px;-fx-font-weight:700;-fx-padding:8 0 0 0;");
            boxGainersLosers.getChildren().add(lblL);
            for (Map.Entry<String, Double> e : losers) {
                boxGainersLosers.getChildren().add(buildGainRow(e.getKey(), e.getValue(), false));
            }
        }
    }

    private HBox buildGainRow(String symbole, double gain, boolean isGain) {
        HBox row = new HBox(10);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setStyle("-fx-background-color:" + (isGain ? "#f0fdf4" : "#fef2f2") +
                ";-fx-background-radius:8;-fx-padding:8 12;");

        Label lblSym = new Label(symbole);
        lblSym.setStyle("-fx-font-weight:700;-fx-font-size:12px;-fx-text-fill:#111827;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label lblGain = new Label(FormatUtil.montantSigne(gain) + " TND");
        lblGain.setStyle("-fx-font-weight:700;-fx-font-size:12px;" +
                "-fx-text-fill:" + (isGain ? "#166534" : "#991b1b") + ";");

        row.getChildren().addAll(lblSym, spacer, lblGain);
        return row;
    }

    private void buildPLMensuelChart(List<Transaction> allTx) {
        Map<YearMonth, Double> plParMois = new TreeMap<>();
        for (Transaction tx : allTx) {
            if (tx.isVente() && tx.getGainRealise() != null
                    && tx.getDateTransaction() != null) {
                YearMonth ym = YearMonth.from(tx.getDateTransaction());
                plParMois.merge(ym, tx.getGainRealise(), Double::sum);
            }
        }

        if (plParMois.isEmpty()) {
            chartPLMensuel.setVisible(false);
            return;
        }

        XYChart.Series<String, Number> series = new XYChart.Series<>();
        series.setName("P/L");

        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM yy", Locale.FRENCH);
        for (Map.Entry<YearMonth, Double> entry : plParMois.entrySet()) {
            series.getData().add(new XYChart.Data<>(entry.getKey().format(fmt), entry.getValue()));
        }

        chartPLMensuel.getData().clear();
        chartPLMensuel.getData().add(series);

        chartPLMensuel.getData().get(0).getData().forEach(bar -> {
            double val = bar.getYValue().doubleValue();
            bar.nodeProperty().addListener((obs, oldNode, node) -> {
                if (node != null) {
                    node.setStyle(val >= 0 ? "-fx-bar-fill: #1b5e20;" : "-fx-bar-fill: #dc2626;");
                }
            });
        });
    }
}