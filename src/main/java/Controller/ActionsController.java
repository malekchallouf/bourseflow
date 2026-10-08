package Controller;
import Utils.FormatUtil;
import Entities.Action;
import Services.ServiceAction;
import Services.ServiceIsin;
import Services.ServicePrixMarche;
import Services.ServiceDividende;
import Services.ServiceTransaction;
import Services.ServicePortefeuille;

import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.io.File;
import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class ActionsController {

    @FXML private TextField         searchField;
    @FXML private Button            btnRefresh;
    @FXML private ComboBox<String>  cbFilter;
    @FXML private ComboBox<String>  cbSecteur;
    @FXML private ComboBox<String>  cbCompartiment;
    @FXML private ComboBox<String>  cbGroupe;
    @FXML private ComboBox<String>  cbMode;
    @FXML private ComboBox<String>  cbSort;
    @FXML private TableColumn<Action, String> colMnemo;
    @FXML private TableColumn<Action, String> colCompartiment;
    @FXML private TableColumn<Action, String> colGroupe;
    @FXML private TableColumn<Action, String> colMode;
    @FXML private TableView<Action> actionsTable;

    @FXML private TableColumn<Action, String>  colSymbole;
    @FXML private TableColumn<Action, String>  colIsin;
    @FXML private TableColumn<Action, String>  colNom;
    @FXML private TableColumn<Action, String>  colSecteur;
    @FXML private TableColumn<Action, Void>    colCours;
    @FXML private TableColumn<Action, Void>    colStatut;
    @FXML private TableColumn<Action, Void>    colActions;

    @FXML private Label lblStatus;
    @FXML private Label lblRefreshTime;
    @FXML private TableColumn<Action, Long>   colNombreTitres;
    @FXML private TableColumn<Action, String> colFlottant;
    @FXML private TableColumn<Action, String> colNominal;
    @FXML private TableColumn<Action, String> colDepositaire;
    private final ServiceAction     serviceAction     = new ServiceAction();
    private final ServicePrixMarche servicePrixMarche = new ServicePrixMarche();
    private final ServicePortefeuille     servicePortefeuille     = new ServicePortefeuille();
    private final ServiceDividende     serviceDividende     = new ServiceDividende();
    private final ServiceTransaction     serviceTransaction     = new ServiceTransaction();
    private Map<String, Double> variationMap = new HashMap<>();
    private static Map<String, Double> variationMapCache = new HashMap<>();
    private final ServiceIsin       serviceIsin       = new ServiceIsin();

    private ObservableList<Action> allRows   = FXCollections.observableArrayList();
    private Map<String, Double>    coursMap  = new HashMap<>();
    private Set<String>            inDbNames = new HashSet<>();
    private StackPane              contentArea;
    private static long lastCoursLoad = 0;
    private static Map<String, Double> coursMapCache = new HashMap<>();
    public void setContentArea(StackPane contentArea) {
        this.contentArea = contentArea;
    }

    @FXML
    private void initialize() {
        cbFilter.setItems(FXCollections.observableArrayList(
                "Actives", "Tous", "En base", "Non importés", "Inactives"));
        cbFilter.setValue("Actives");
        cbFilter.setItems(FXCollections.observableArrayList(
                "Actives", "Toutes", "En base", "Non importés", "Inactives"));
        cbFilter.setOnAction(e -> applyFilter());

        // Secteurs depuis BvmtDictionary
        List<String> secteurs = new ArrayList<>();
        secteurs.add("Tous les secteurs");
        Utils.BvmtDictionary.getAllTitres().stream()
                .map(t -> t.secteurBvmt).filter(s -> s != null && !s.isBlank())
                .distinct().sorted().forEach(secteurs::add);
        cbSecteur.setItems(FXCollections.observableArrayList(secteurs));
        cbSecteur.setOnAction(e -> applyFilter());

        cbCompartiment.setItems(FXCollections.observableArrayList("Tous", "A", "B"));
        cbCompartiment.setOnAction(e -> applyFilter());

        cbGroupe.setItems(FXCollections.observableArrayList("Tous", "11", "12", "99"));
        cbGroupe.setOnAction(e -> applyFilter());

        cbMode.setItems(FXCollections.observableArrayList("Tous", "Continu", "Fixing"));
        cbMode.setOnAction(e -> applyFilter());

        cbSort.setItems(FXCollections.observableArrayList(
                "Secteur", "Nom", "Mnemo", "Cours ↑", "Cours ↓", "Compartiment"));
        cbSort.setValue("Secteur");
        cbSort.setOnAction(e -> applyFilter());

        setupColumns();
        fetchCoursAndMerge(false);
    }

    private void setupColumns() {

        if (colMnemo != null)
            colMnemo.setCellValueFactory(new PropertyValueFactory<>("symbole"));
        colNom.setCellValueFactory(new PropertyValueFactory<>("nom"));
        colSecteur.setCellValueFactory(new PropertyValueFactory<>("secteur"));
        if (colCompartiment != null)
            colCompartiment.setCellValueFactory(new PropertyValueFactory<>("compartiment"));
        if (colGroupe != null)
            colGroupe.setCellValueFactory(new PropertyValueFactory<>("groupe"));
        if (colMode != null)
            colMode.setCellValueFactory(new PropertyValueFactory<>("modeCotation"));
        if (colNombreTitres != null)
            colNombreTitres.setCellValueFactory(new PropertyValueFactory<>("nombreTitres"));

        if (colFlottant != null)
            colFlottant.setCellValueFactory(new PropertyValueFactory<>("flottant"));

        if (colNominal != null)
            colNominal.setCellValueFactory(new PropertyValueFactory<>("nominal"));

        if (colDepositaire != null)
            colDepositaire.setCellValueFactory(new PropertyValueFactory<>("depositaire"));

// Formater nombre_titres avec séparateur de milliers
        if (colNombreTitres != null) {
            colNombreTitres.setCellFactory(col -> new TableCell<>() {
                @Override protected void updateItem(Long item, boolean empty) {
                    super.updateItem(item, empty);
                    if (empty || item == null || item == 0) setText("—");
                    else setText(FormatUtil.entier(item));
                }
            });
        }
        // Couleurs par secteur — chaque ligne prend la couleur de son secteur
        actionsTable.setRowFactory(tv -> {
            TableRow<Action> row = new javafx.scene.control.TableRow<>() {
                @Override
                protected void updateItem(Action item, boolean empty) {
                    super.updateItem(item, empty);
                    if (empty || item == null) {
                        setStyle("");
                        return;
                    }
                    String secteur = item.getSecteur() != null
                            ? item.getSecteur().toUpperCase() : "";
                    String bg = getSecteurColor(secteur);
                    setStyle("-fx-background-color:" + bg + ";");
                }
            };

            row.setOnMouseClicked(e -> {
                if (e.getClickCount() != 1 || row.isEmpty()) return;

                // Remonte la chaine des parents depuis la cible du clic :
                //  - si on croise un Button, c'est une action de la ligne
                //    (Modifier/Supprimer/✏ cours manuel) → on n'ouvre pas le detail
                //  - si on croise un TableCell, le clic vient bien d'une cellule
                //    de cette ligne → on ouvre le detail
                // L'ancien test "e.getTarget() instanceof TableCell" echouait des
                // que la colonne utilisait setGraphic() (Label, HBox, Button...),
                // ce qui rendait le clic actif seulement sur certaines colonnes.
                javafx.scene.Node node = (javafx.scene.Node) e.getTarget();
                while (node != null && node != row) {
                    if (node instanceof javafx.scene.control.Button) return;
                    if (node instanceof javafx.scene.control.TableCell) {
                        openDetailsPage(row.getItem());
                        return;
                    }
                    node = node.getParent();
                }
            });

            return row;
        });

        colIsin.setCellValueFactory(data -> {
            String isin = data.getValue().getIsin();
            return new SimpleStringProperty(
                    isin != null && !isin.isBlank() ? isin : "—");
        });
        colIsin.setCellFactory(col -> new TableCell<Action, String>() {
            @Override
            protected void updateItem(String isin, boolean empty) {
                super.updateItem(isin, empty);
                if (empty || isin == null) { setText(null); return; }
                if (!"—".equals(isin)) {
                    setText(isin);
                    setStyle("-fx-font-family:monospace;-fx-font-size:11px;" +
                            "-fx-text-fill:#374151;-fx-font-weight:700;");
                } else {
                    setText("—");
                    setStyle("-fx-text-fill:#d1d5db;-fx-font-size:12px;");
                }
                setAlignment(Pos.CENTER_LEFT);
            }
        });

        colCours.setCellFactory(col -> new TableCell<>() {
            private final Label  lblCours = new Label();
            private final Label  lblVar   = new Label();
            private final VBox   texte    = new VBox(2, lblCours, lblVar);
            private final Button btnEdit  = new Button("✏");
            private final HBox   box      = new HBox(6, texte, btnEdit);
            {
                box.setAlignment(Pos.CENTER_RIGHT);
                texte.setAlignment(Pos.CENTER_RIGHT);
                btnEdit.setStyle(
                        "-fx-background-color:transparent;-fx-text-fill:#9ca3af;" +
                                "-fx-font-size:11px;-fx-cursor:hand;-fx-padding:0 2;" +
                                "-fx-border-color:transparent;");
                btnEdit.setOnAction(e -> {
                    Action a = getTableView().getItems().get(getIndex());
                    openManualCoursDialog(a);
                });
            }
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); return; }
                Action a = getTableView().getItems().get(getIndex());

                if (a.isModeManuel() && a.getCoursManuel() != null) {
                    lblCours.setText(String.format("%.3f TND", a.getCoursManuel()));
                    lblCours.setStyle("-fx-font-weight:700;-fx-text-fill:#854d0e;");
                    lblVar.setText("");
                } else {
                    double cours = getCours(a);
                    lblCours.setText(cours >= 0 ? String.format("%.3f TND", cours) : "—");
                    lblCours.setStyle(cours >= 0
                            ? "-fx-font-weight:700;-fx-text-fill:#111827;"
                            : "-fx-text-fill:#9ca3af;");

                    Double var = getVariation(a);
                    if (var != null) {
                        lblVar.setText(String.format("%+.2f%%", var));
                        lblVar.setStyle("-fx-font-size:10px;-fx-font-weight:700;-fx-text-fill:"
                                + (var >= 0 ? "#166534" : "#dc2626") + ";");
                    } else {
                        lblVar.setText("");
                    }
                }

                btnEdit.setVisible(a.getId() > 0);
                btnEdit.setManaged(a.getId() > 0);

                setGraphic(box);
                setAlignment(Pos.CENTER_RIGHT);
            }
        });

        colStatut.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); return; }
                Action a = getTableView().getItems().get(getIndex());
                boolean inDb    = a.getId() > 0;
                boolean hasLive = getCours(a) >= 0;
                Label badge;
                if (a.isModeManuel()) {
                    badge = new Label("✏ Manuel");
                    badge.setStyle("-fx-background-color:#fef3c7;-fx-text-fill:#92400e;" +
                            "-fx-background-radius:20;-fx-padding:3 10;-fx-font-size:11px;-fx-font-weight:700;");
                } else if (inDb && hasLive) {
                    badge = new Label("● Live");
                    badge.setStyle("-fx-background-color:#dcfce7;-fx-text-fill:#166534;" +
                            "-fx-background-radius:20;-fx-padding:3 10;-fx-font-size:11px;-fx-font-weight:700;");
                } else if (inDb) {
                    badge = new Label("En base");
                    badge.setStyle("-fx-background-color:#dbeafe;-fx-text-fill:#1e40af;" +
                            "-fx-background-radius:20;-fx-padding:3 10;-fx-font-size:11px;-fx-font-weight:700;");
                } else {
                    badge = new Label("Non importé");
                    badge.setStyle("-fx-background-color:#fef9c3;-fx-text-fill:#854d0e;" +
                            "-fx-background-radius:20;-fx-padding:3 10;-fx-font-size:11px;-fx-font-weight:700;");
                }
                setGraphic(badge);
                setAlignment(Pos.CENTER);
            }
        });

        colActions.setCellFactory(col -> new TableCell<>() {

            private final Button btnEdit       = new Button("Modifier");
            private final Button btnDesactiver = new Button();
            private final Button btnDelete     = new Button("🗑 Supprimer");
            private final HBox   boxDb         = new HBox(6, btnEdit, btnDesactiver, btnDelete);
            private final Button btnImport = new Button("⬇  Importer");
            private final HBox   boxGhost  = new HBox(btnImport);
            {
                boxDb.setAlignment(Pos.CENTER);
                boxGhost.setAlignment(Pos.CENTER);
                btnEdit.setStyle("-fx-background-color:#dbeafe;-fx-text-fill:#1e40af;-fx-font-size:11px;-fx-font-weight:700;-fx-background-radius:6;-fx-cursor:hand;-fx-padding:4 10;");
                btnDelete.setStyle("-fx-background-color:#fee2e2;-fx-text-fill:#991b1b;-fx-font-size:11px;-fx-font-weight:700;-fx-background-radius:6;-fx-cursor:hand;-fx-padding:4 10;");
                btnImport.setStyle("-fx-background-color:#fef9c3;-fx-text-fill:#854d0e;-fx-font-size:11px;-fx-font-weight:700;-fx-background-radius:6;-fx-cursor:hand;-fx-padding:4 12;");

                btnEdit.setOnAction(e   -> openFormPage(getTableView().getItems().get(getIndex())));
                btnImport.setOnAction(e -> openImportPage(getTableView().getItems().get(getIndex())));
                btnDesactiver.setOnAction(e -> toggleActif(getTableView().getItems().get(getIndex())));
                btnDelete.setOnAction(e    -> confirmDelete(getTableView().getItems().get(getIndex())));
            }
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); return; }
                Action a = getTableView().getItems().get(getIndex());

                // Texte/style recalcules a chaque rendu selon l'etat reel de
                // l'action — avant, le texte etait fige a "Desactiver" une fois
                // pour toutes dans le bloc d'initialisation, donc ne refletait
                // jamais le changement d'etat apres un clic.
                if (a.isActif()) {
                    btnDesactiver.setText("⏸ Désactiver");
                    btnDesactiver.setStyle("-fx-background-color:#fef9c3;-fx-text-fill:#854d0e;-fx-font-size:11px;-fx-font-weight:700;-fx-background-radius:6;-fx-cursor:hand;-fx-padding:4 8;");
                } else {
                    btnDesactiver.setText("▶ Activer");
                    btnDesactiver.setStyle("-fx-background-color:#dcfce7;-fx-text-fill:#166534;-fx-font-size:11px;-fx-font-weight:700;-fx-background-radius:6;-fx-cursor:hand;-fx-padding:4 8;");
                }

                setGraphic(a.getId() > 0 ? boxDb : boxGhost);
            }
        });
    }
    private void toggleActif(Action a) {
        try {
            a.setActif(!a.isActif());
            serviceAction.update(a);
            fetchCoursAndMerge(false);
            lblStatus.setText(a.isActif()
                    ? a.getSymbole() + " activé"
                    : a.getSymbole() + " désactivé");
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }
    private void openDetailsPage(Action action) {
        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/ActionDetails.fxml"));
            AnchorPane page = loader.load();
            ActionDetailsController ctrl = loader.getController();
            ctrl.setAction(action, coursMap);
            ctrl.setContentArea(contentArea);

            // Forcer la page à prendre toute la hauteur du contentArea
            page.prefWidthProperty().bind(contentArea.widthProperty());
            page.prefHeightProperty().bind(contentArea.heightProperty());

            contentArea.getChildren().setAll(page);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void fetchCoursAndMerge(boolean forceRefresh) {
        long now = System.currentTimeMillis();
        // Utiliser le cache si moins de 5 minutes
        if (!forceRefresh && !coursMapCache.isEmpty()
                && (now - lastCoursLoad) < 5 * 60 * 1000L) {
            coursMap = coursMapCache;
            variationMap = variationMapCache;   // ← ajouté
            mergeAndDisplay();
            return;
        }
        btnRefresh.setDisable(true);
        btnRefresh.setText("↻  Chargement...");
        lblRefreshTime.setText("Connexion à ilboursa.com...");

        Task<Map<String, ServicePrixMarche.CoursInfo>> task = new Task<>() {
            @Override protected Map<String, ServicePrixMarche.CoursInfo> call() {
                return forceRefresh
                        ? servicePrixMarche.forceRefreshAvecVariation()
                        : servicePrixMarche.getTousLesCoursAvecVariation();
            }
        };

        task.setOnSucceeded(e -> {
            try {
                Map<String, ServicePrixMarche.CoursInfo> infos = task.getValue();
                coursMap = new HashMap<>();
                variationMap = new HashMap<>();
                infos.forEach((k, v) -> {
                    coursMap.put(k, v.cours);
                    variationMap.put(k, v.variationPct);
                });
                coursMapCache = coursMap;
                variationMapCache = variationMap;
                lastCoursLoad = System.currentTimeMillis();

                mergeAndDisplay();

                String heure = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
                lblRefreshTime.setText("Mis à jour : " + heure + " — "
                        + FormatUtil.entier(coursMap.size()) + " titres BVMT");

                autoFetchMissingIsin();
            } catch (Exception ex) {
                ex.printStackTrace();
                lblRefreshTime.setText("⚠ Erreur d'affichage : " + ex.getMessage());
            } finally {
                btnRefresh.setDisable(false);
                btnRefresh.setText("↻  Actualiser");
            }
        });
        // Dans fetchCoursAndMerge, dans task.setOnSucceeded :
        System.out.println("[coursMap] " + coursMap.size() + " entrées");
        coursMap.forEach((k, v) -> System.out.println("  [" + k + "] = " + v));

        task.setOnFailed(e -> {
            try {
                mergeAndDisplay();
                lblRefreshTime.setText("⚠ Hors ligne — base de données uniquement");
            } catch (Exception ex) {
                ex.printStackTrace();
            } finally {
                btnRefresh.setDisable(false);
                btnRefresh.setText("↻  Actualiser");
            }
        });
        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }
    @FXML
    private void onImporterTunindex() {
        javafx.stage.FileChooser chooser = new javafx.stage.FileChooser();
        chooser.setTitle("Sélectionner le PDF composition TUNINDEX");
        chooser.getExtensionFilters().add(
                new javafx.stage.FileChooser.ExtensionFilter("PDF", "*.pdf"));
        File file = chooser.showOpenDialog(
                actionsTable.getScene().getWindow());
        if (file == null) return;

        javafx.concurrent.Task<Services.ServiceImportTunindex.ImportResult> task =
                new javafx.concurrent.Task<>() {
                    @Override protected Services.ServiceImportTunindex.ImportResult call() throws Exception {
                        return new Services.ServiceImportTunindex().importerDepuisPdf(file);
                    }
                };

        task.setOnSucceeded(e -> {
            Services.ServiceImportTunindex.ImportResult r = task.getValue();
            lblStatus.setText(r.toString());
            fetchCoursAndMerge(false); // recharger le tableau
        });

        task.setOnFailed(e -> lblStatus.setText(
                "Erreur import : " + task.getException().getMessage()));

        new Thread(task).start();
    }

    private void mergeAndDisplay() {
        try {
            List<Action> dbActions = serviceAction.getAll();
            inDbNames.clear();
            for (Action a : dbActions) {
                if (a.getIsin()    != null) inDbNames.add(a.getIsin().trim().toUpperCase());
                if (a.getSymbole() != null) inDbNames.add(a.getSymbole().trim().toUpperCase());
            }

            List<Action> merged = new ArrayList<>(dbActions);

            // Ghost rows depuis BvmtDictionary (pas ilboursa)
            for (Utils.BvmtDictionary.TitreBVMT titre : Utils.BvmtDictionary.getAllTitres()) {
                // Déjà en base ? skip
                if (inDbNames.contains(titre.isin.toUpperCase()) ||
                        inDbNames.contains(titre.mnemo.toUpperCase())) continue;

                Action ghost = new Action();
                ghost.setId(0);
                ghost.setSymbole(titre.mnemo);
                ghost.setNom(titre.nomBvmt);
                ghost.setIsin(titre.isin);
                ghost.setSecteur(titre.secteurBvmt);
                ghost.setCompartiment(titre.compartiment);
                ghost.setGroupe(titre.groupe);
                ghost.setModeCotation(titre.mode);
                ghost.setNombreTitres(titre.nombreTitres);
                ghost.setFlottant(titre.flottant);
                ghost.setNominal(titre.nominal);
                ghost.setNomIlboursa(titre.nomBvmt);
                ghost.setNomIlboursa(titre.nomIlboursa); // ← utilise le vrai nom ilboursa
                ghost.setMarche("BVMT");
                ghost.setDevise("TND");
                ghost.setActif(true);
                merged.add(ghost);
            }

            merged.sort(Comparator
                    .comparingInt((Action a) -> a.getId() > 0 ? 0 : 1)
                    .thenComparing(a -> a.getSecteur() != null ? a.getSecteur() : ""));

            allRows = FXCollections.observableArrayList(merged);
            actionsTable.setItems(allRows);
            applyFilter();

        } catch (SQLException e) {
            e.printStackTrace();
            lblStatus.setText("Erreur chargement BDD.");
        }
    }
    /**
     * Récupère automatiquement, en arrière-plan, l'ISIN de toutes les
     * actions en base qui n'en ont pas encore — sans aucune action de
     * l'utilisateur. Déclenché à chaque chargement de la page.
     * Utilise 4 threads en parallèle pour aller plus vite, scrape la
     * même page ilboursa que celle qui fournit les cours (même source,
     * pas de problème de correspondance de noms entre sites différents).
     */
    private void autoFetchMissingIsin() {
        List<Action> needIsin = allRows.stream()
                .filter(a -> a.getIsin() == null || a.getIsin().isBlank())
                .filter(a -> (a.getNomIlboursa() != null && !a.getNomIlboursa().isBlank())
                        || (a.getSymbole() != null && !a.getSymbole().equals("—")))
                .toList();

        if (needIsin.isEmpty()) return;

        Task<Void> task = new Task<>() {
            @Override protected Void call() {
                ExecutorService pool = Executors.newFixedThreadPool(4);
                List<Future<?>> futures = new ArrayList<>();

                for (Action a : needIsin) {
                    futures.add(pool.submit(() -> {
                        String ticker = (a.getNomIlboursa() != null && !a.getNomIlboursa().isBlank())
                                ? a.getNomIlboursa() : a.getSymbole();
                        String isin = serviceIsin.getIsin(ticker);
                        if (isin != null) {
                            a.setIsin(isin);
                            // Persister en BDD seulement pour les actions déjà existantes
                            // (id > 0). Les ghost rows (id == 0) gardent l'ISIN en mémoire
                            // uniquement, le temps que l'utilisateur les importe.
                            if (a.getId() > 0) {
                                try {
                                    serviceAction.update(a);
                                } catch (SQLException ex) {
                                    ex.printStackTrace();
                                }
                            }
                            Platform.runLater(() -> actionsTable.refresh());
                        }
                    }));
                }
                for (Future<?> f : futures) {
                    try { f.get(); } catch (Exception ignored) {}
                }
                pool.shutdown();
                return null;
            }
        };

        task.setOnSucceeded(e -> actionsTable.refresh());

        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    private void applyFilter() {
        String filter       = cbFilter.getValue();
        String secteur      = cbSecteur != null ? cbSecteur.getValue() : null;
        String compartiment = cbCompartiment != null ? cbCompartiment.getValue() : null;
        String groupe       = cbGroupe != null ? cbGroupe.getValue() : null;
        String mode         = cbMode != null ? cbMode.getValue() : null;
        String sort         = cbSort != null ? cbSort.getValue() : "Secteur";
        String keyword      = searchField.getText().trim().toLowerCase();

        List<Action> filtered = allRows.stream().filter(a -> {
            // Filtre texte
            if (!keyword.isBlank()) {
                String nom  = a.getNom()     != null ? a.getNom().toLowerCase()     : "";
                String sym  = a.getSymbole() != null ? a.getSymbole().toLowerCase() : "";
                String sec  = a.getSecteur() != null ? a.getSecteur().toLowerCase() : "";
                String isin = a.getIsin()    != null ? a.getIsin().toLowerCase()    : "";
                if (!nom.contains(keyword) && !sym.contains(keyword)
                        && !sec.contains(keyword) && !isin.contains(keyword)) return false;
            }
            // Filtre statut
            if ("En base".equals(filter))      { if (a.getId() == 0) return false; }
            else if ("Non importés".equals(filter)) { if (a.getId() > 0) return false; }
            else if ("Actives".equals(filter))  { if (!a.isActif()) return false; }
            else if ("Inactives".equals(filter)){ if (a.getId() == 0 || a.isActif()) return false; }

            // Filtre secteur
            if (secteur != null && !secteur.isBlank() && !"Tous les secteurs".equals(secteur)) {
                String s = a.getSecteur() != null ? a.getSecteur().toUpperCase() : "";
                if (!s.contains(secteur.toUpperCase())) return false;
            }
            // Filtre compartiment
            if (compartiment != null && !compartiment.isBlank() && !"Tous".equals(compartiment)) {
                String c = a.getCompartiment() != null ? a.getCompartiment() : "";
                if (!c.equalsIgnoreCase(compartiment)) return false;
            }
            // Filtre groupe
            if (groupe != null && !groupe.isBlank() && !"Tous".equals(groupe)) {
                String g = a.getGroupe() != null ? a.getGroupe() : "";
                if (!g.equals(groupe)) return false;
            }
            // Filtre mode
            if (mode != null && !mode.isBlank() && !"Tous".equals(mode)) {
                String m = a.getModeCotation() != null ? a.getModeCotation() : "";
                if (!m.equalsIgnoreCase(mode)) return false;
            }
            return true;
        }).collect(java.util.stream.Collectors.toList());

        // Tri
        Comparator<Action> comparator;
        String sortVal = sort != null ? sort : "Secteur";
        if ("Nom".equals(sortVal)) {
            comparator = Comparator.comparing((Action a) -> a.getNom() != null ? a.getNom() : "");
        } else if ("Mnemo".equals(sortVal)) {
            comparator = Comparator.comparing((Action a) -> a.getSymbole() != null ? a.getSymbole() : "");
        } else if ("Cours ↑".equals(sortVal)) {
            comparator = (a1, a2) -> Double.compare(getCours(a2), getCours(a1));
        } else if ("Cours ↓".equals(sortVal)) {
            comparator = (a1, a2) -> Double.compare(getCours(a1), getCours(a2));
        } else if ("Compartiment".equals(sortVal)) {
            comparator = Comparator.comparing((Action a) -> a.getCompartiment() != null ? a.getCompartiment() : "");
        } else {
            // Secteur par défaut
            comparator = Comparator.comparing((Action a) -> a.getSecteur() != null ? a.getSecteur() : "");
        }
        // Toujours mettre les actions en base avant les ghost rows
        Comparator<Action> finalComparator = Comparator
                .comparingInt((Action a) -> a.getId() > 0 ? 0 : 1)
                .thenComparing(comparator);
        filtered.sort(finalComparator);

        actionsTable.setItems(FXCollections.observableArrayList(filtered));
        long inDb  = filtered.stream().filter(a -> a.getId() > 0).count();
        long ghost = filtered.stream().filter(a -> a.getId() == 0).count();
        lblStatus.setText(FormatUtil.entier(filtered.size()) + " titre(s)  —  "
                + FormatUtil.entier(inDb) + " en base  —  " + FormatUtil.entier(ghost) + " non importé(s)");
    }

    @FXML
    private void onResetFiltres() {
        if (cbSecteur      != null) cbSecteur.setValue(null);
        if (cbCompartiment != null) cbCompartiment.setValue(null);
        if (cbGroupe       != null) cbGroupe.setValue(null);
        if (cbMode         != null) cbMode.setValue(null);
        if (cbSort         != null) cbSort.setValue("Secteur");
        cbFilter.setValue("Actives");
        searchField.clear();
        applyFilter();
    }

    /**
     * Couleur de fond par secteur BVMT — palette pastel distincte.
     * Les couleurs sont légères (opacity ~10-15%) pour rester lisibles.
     */
    private String getSecteurColor(String secteur) {
        if (secteur == null || secteur.isBlank()) return "#f3f4f6"; // gris neutre — pas de secteur défini

        if (secteur.contains("BANQUE"))           return "#dbeafe"; // bleu clair
        if (secteur.contains("ASSURANCE"))        return "#fce7f3"; // rose
        if (secteur.contains("LEASING") || secteur.contains("SERVICES FINANCIERS"))
            return "#ede9fe"; // violet clair
        if (secteur.contains("AGRO") || secteur.contains("BOISSON"))
            return "#dcfce7"; // vert clair
        if (secteur.contains("DISTRIBUTION"))     return "#fef9c3"; // jaune
        if (secteur.contains("PRODUITS MENAGERS") || secteur.contains("SOIN PERSONNEL"))
            return "#f5f3ff"; // indigo clair
        if (secteur.contains("BIENS") || secteur.contains("INDUSTRIE"))
            return "#ffedd5"; // orange clair
        if (secteur.contains("TECHNOLOGIE"))      return "#e0f2fe"; // cyan
        if (secteur.contains("TELECOM"))          return "#cffafe"; // teal clair
        if (secteur.contains("BATIMENT") || secteur.contains("MATERIAUX DE CONSTRUCTION"))
            return "#f0fdf4"; // vert très clair
        if (secteur.contains("CHIMIE"))           return "#ecfccb"; // citron vert clair
        if (secteur.contains("AUTOMOBILE"))       return "#fff7ed"; // beige
        if (secteur.contains("SANTE"))            return "#fdf4ff"; // lavande
        if (secteur.contains("VOYAGE") || secteur.contains("LOISIRS") || secteur.contains("TRANSPORT"))
            return "#f0f9ff"; // bleu très clair
        if (secteur.contains("IMMOBILIER"))       return "#fafaf9"; // gris très clair
        if (secteur.contains("MATIERES"))         return "#C7EABB"; // vert clair (custom)
        if (secteur.contains("PETROLE") || secteur.contains("GAZ"))
            return "#fef3c7"; // ambre clair
        if (secteur.contains("TEXTILE"))          return "#ede0fe"; // violet clair (distinct de leasing)

        return "#f3f4f6"; // secteur non reconnu — gris neutre au lieu de transparent
    }

    /**
     * Retourne le cours à afficher pour une action.
     * Priorité au mode manuel s'il est actif — sinon cours live ilboursa.
     */
    private double getCours(Action a) {
        if (a.isModeManuel() && a.getCoursManuel() != null) {
            return a.getCoursManuel();
        }

        // 1. Par nom_ilboursa en base
        if (a.getNomIlboursa() != null && !a.getNomIlboursa().isBlank()) {
            Double c = coursMap.get(a.getNomIlboursa().trim().toUpperCase());
            if (c != null) return c;
        }

        // 2. Par symbole/mnemo
        if (a.getSymbole() != null && !a.getSymbole().isBlank()) {
            Double c = coursMap.get(a.getSymbole().trim().toUpperCase());
            if (c != null) return c;
        }

        // 3. Fallback BvmtDictionary — chercher le nomIlboursa officiel
        Utils.BvmtDictionary.TitreBVMT titre = null;
        if (a.getIsin() != null)
            titre = Utils.BvmtDictionary.getByIsin(a.getIsin());
        if (titre == null && a.getSymbole() != null)
            titre = Utils.BvmtDictionary.getByMnemo(a.getSymbole());
        if (titre != null && titre.nomIlboursa != null) {
            Double c = coursMap.get(titre.nomIlboursa.trim().toUpperCase());
            if (c != null) return c;
        }

        return -1.0;
    }
    private Double getVariation(Action a) {
        if (a.getNomIlboursa() != null && !a.getNomIlboursa().isBlank()) {
            Double v = variationMap.get(a.getNomIlboursa().trim().toUpperCase());
            if (v != null) return v;
        }
        if (a.getSymbole() != null && !a.getSymbole().isBlank()) {
            Double v = variationMap.get(a.getSymbole().trim().toUpperCase());
            if (v != null) return v;
        }
        Utils.BvmtDictionary.TitreBVMT titre = null;
        if (a.getIsin() != null) titre = Utils.BvmtDictionary.getByIsin(a.getIsin());
        if (titre == null && a.getSymbole() != null) titre = Utils.BvmtDictionary.getByMnemo(a.getSymbole());
        if (titre != null && titre.nomIlboursa != null) {
            Double v = variationMap.get(titre.nomIlboursa.trim().toUpperCase());
            if (v != null) return v;
        }
        return null;
    }

    @FXML private void onRefreshCours() { fetchCoursAndMerge(true); }
    @FXML private void onSearch()       { applyFilter(); }
    @FXML private void openAddDialog()  { openFormPage(null); }

    private void openFormPage(Action action) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/ActionDialog.fxml"));
            Node page = loader.load();
            ActionDialogController ctrl = loader.getController();
            ctrl.setAction(action);
            ctrl.setContentArea(contentArea);
            if (contentArea != null) contentArea.getChildren().setAll(page);
        } catch (Exception e) {
            e.printStackTrace();
            lblStatus.setText("Erreur ouverture formulaire : " + e.getClass().getSimpleName() + " — " + e.getMessage());
        }
    }

    private void openImportPage(Action ghost) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/ActionDialog.fxml"));
            Node page = loader.load();
            ActionDialogController ctrl = loader.getController();
            ctrl.prefillFromIlboursa(ghost.getNomIlboursa());
            ctrl.setContentArea(contentArea);
            if (contentArea != null) contentArea.getChildren().setAll(page);
        } catch (IOException e) { e.printStackTrace(); }
    }

    // ── Saisie manuelle du cours — popup compacte ──────────────────────────
    /**
     * Ouvre une petite fenêtre permettant de :
     *  - activer le mode manuel et saisir un cours fixe
     *  - ou revenir au cours live ilboursa
     * Utile quand ilboursa est désynchronisé ou inaccessible.
     */
    private void openManualCoursDialog(Action action) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("Cours manuel — " + action.getNom());
        dialog.initOwner(actionsTable.getScene().getWindow());

        DialogPane pane = dialog.getDialogPane();
        pane.getButtonTypes().addAll(ButtonType.CANCEL);
        pane.setStyle("-fx-background-color:white;");

        VBox content = new VBox(14);
        content.setStyle("-fx-padding:10 4 4 4;");
        content.setPrefWidth(340);

        Label lblInfo = new Label(
                action.isModeManuel()
                        ? "Mode manuel actif — cours fixe utilisé au lieu du flux ilboursa."
                        : "Activez le mode manuel si le cours ilboursa est incorrect ou indisponible.");
        lblInfo.setWrapText(true);
        lblInfo.setStyle("-fx-text-fill:#6b7280;-fx-font-size:12px;");

        Label lblChamp = new Label("Cours (TND)");
        lblChamp.setStyle("-fx-font-weight:700;-fx-font-size:12px;-fx-text-fill:#374151;");

        TextField tfCours = new TextField();
        tfCours.setPromptText("ex: 167.000");
        tfCours.setPrefHeight(38);
        tfCours.setStyle("-fx-background-color:#f9fafb;-fx-border-color:#e5e7eb;" +
                "-fx-border-radius:8;-fx-background-radius:8;-fx-padding:0 10;-fx-font-size:13px;");
        if (action.getCoursManuel() != null) {
            tfCours.setText(String.format("%.3f", action.getCoursManuel()));
        } else {
            double live = getCours(action);
            if (live >= 0) tfCours.setText(String.format("%.3f", live));
        }

        Label lblErr = new Label("");
        lblErr.setStyle("-fx-text-fill:#dc2626;-fx-font-size:11px;");
        lblErr.setWrapText(true);

        HBox boxButtons = new HBox(10);
        boxButtons.setAlignment(Pos.CENTER_RIGHT);
        boxButtons.setStyle("-fx-padding:6 0 0 0;");

        Button btnRevenirLive = new Button("↺ Revenir au live");
        btnRevenirLive.setVisible(action.isModeManuel());
        btnRevenirLive.setManaged(action.isModeManuel());
        btnRevenirLive.setStyle(
                "-fx-background-color:#f1f5f9;-fx-text-fill:#374151;-fx-font-size:12px;" +
                        "-fx-font-weight:700;-fx-background-radius:8;-fx-cursor:hand;-fx-padding:8 14;");

        Button btnActiver = new Button(action.isModeManuel() ? "Mettre à jour" : "Activer le mode manuel");
        btnActiver.setStyle(
                "-fx-background-color:#1b5e20;-fx-text-fill:white;-fx-font-size:12px;" +
                        "-fx-font-weight:700;-fx-background-radius:8;-fx-cursor:hand;-fx-padding:8 16;");

        btnRevenirLive.setOnAction(e -> {
            try {
                serviceAction.desactiverModeManuel(action.getId());
                action.setModeManuel(false);
                actionsTable.refresh();
                dialog.close();
                lblStatus.setText(action.getNom() + " — retour au cours live ilboursa.");
            } catch (SQLException ex) {
                lblErr.setText("Erreur : " + ex.getMessage());
            }
        });

        btnActiver.setOnAction(e -> {
            String raw = tfCours.getText() == null ? "" : tfCours.getText().trim().replace(',', '.');
            double cours;
            try {
                cours = Double.parseDouble(raw);
            } catch (NumberFormatException ex) {
                lblErr.setText("Veuillez saisir un nombre valide.");
                return;
            }
            if (cours <= 0) {
                lblErr.setText("Le cours doit être supérieur à 0.");
                return;
            }
            try {
                serviceAction.setCoursManuel(action.getId(), cours, true);
                action.setCoursManuel(cours);
                action.setModeManuel(true);
                actionsTable.refresh();
                dialog.close();
                lblStatus.setText(action.getNom() + " — cours manuel fixé à "
                        + String.format("%.3f", cours) + " TND.");
            } catch (SQLException ex) {
                lblErr.setText("Erreur : " + ex.getMessage());
            }
        });

        boxButtons.getChildren().addAll(btnRevenirLive, btnActiver);
        content.getChildren().addAll(lblInfo, lblChamp, tfCours, lblErr, boxButtons);
        pane.setContent(content);

        dialog.showAndWait();
    }

    // ── Détection automatique du secteur via Groq IA ──────────────────────
    /**
     * Détecte automatiquement le secteur de toutes les actions qui n'en
     * ont pas encore, en utilisant l'API Groq (llama3).
     * Tourne en arrière-plan — déclenché une seule fois au chargement.
     * Idempotent : ne modifie que les actions avec secteur NULL ou vide.
     */
    /**private void autoDetectMissingSecteur() {
        List<Action> sansSection = allRows.stream()
                .filter(a -> a.getId() > 0)
                .filter(a -> a.getSecteur() == null || a.getSecteur().isBlank())
                .toList();

        if (sansSection.isEmpty()) return;

        System.out.println("[ActionsController] " + sansSection.size()
                + " action(s) sans secteur — détection IA en cours...");

        javafx.concurrent.Task<Void> task = new javafx.concurrent.Task<>() {
            @Override protected Void call() {
                Services.ServiceSecteurIA serviceSecteurIA = new Services.ServiceSecteurIA();

                for (Action a : sansSection) {
                    Services.ServiceSecteurIA.DetectionResult r =
                            serviceSecteurIA.detecterEtSauvegarder(
                                    a.getId(), a.getNom(), a.getIsin());
                    if (r.succes) {
                        a.setSecteur(r.secteur);
                        javafx.application.Platform.runLater(
                                () -> actionsTable.refresh());
                    }
                    // Petite pause pour respecter le rate limit Groq
                    try { Thread.sleep(300); } catch (InterruptedException ignored) {}
                }
                return null;
            }
        };

        task.setOnSucceeded(e ->
                lblStatus.setText(lblStatus.getText()
                        + "  •  Secteurs IA mis à jour"));

        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }**/

    private void confirmDelete(Action a) {
        try {
            // Vérifier les dépendances
            int nbTx  = serviceTransaction.countByActionId(a.getId());
            int nbPf  = servicePortefeuille.countByActionId(a.getId());
            int nbDiv = serviceDividende.countByActionId(a.getId());

            StringBuilder msg = new StringBuilder();
            msg.append("Voulez-vous vraiment supprimer ").append(a.getSymbole()).append(" ?\n\n");

            if (nbTx > 0 || nbPf > 0 || nbDiv > 0) {
                msg.append("⚠️  Cette action a des données liées :\n");
                if (nbPf  > 0) msg.append("  • ").append(FormatUtil.entier(nbPf)).append(" position(s) en portefeuille\n");
                if (nbTx  > 0) msg.append("  • ").append(FormatUtil.entier(nbTx)).append(" transaction(s)\n");
                if (nbDiv > 0) msg.append("  • ").append(FormatUtil.entier(nbDiv)).append(" dividende(s)\n");
                msg.append("\nToutes ces données seront supprimées définitivement.");
            }

            Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
            alert.setTitle("Confirmer la suppression");
            alert.setHeaderText("Supprimer " + a.getSymbole() + " — " + a.getNom());
            alert.setContentText(msg.toString());

            ButtonType btnSupprimer = new ButtonType("Supprimer définitivement",
                    ButtonBar.ButtonData.OK_DONE);
            ButtonType btnDesactiver = new ButtonType("Désactiver plutôt",
                    ButtonBar.ButtonData.LEFT);
            ButtonType btnAnnuler = new ButtonType("Annuler",
                    ButtonBar.ButtonData.CANCEL_CLOSE);

            alert.getButtonTypes().setAll(btnSupprimer, btnDesactiver, btnAnnuler);

            alert.showAndWait().ifPresent(result -> {
                if (result == btnSupprimer) {
                    supprimerAction(a);
                } else if (result == btnDesactiver) {
                    toggleActif(a);
                }
            });

        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    private void supprimerAction(Action a) {
        try {
            serviceAction.delete(a); // ← MySQL supprime tout en cascade automatiquement
            fetchCoursAndMerge(false);
            lblStatus.setText(a.getSymbole() + " supprimé.");
        } catch (SQLException e) {
            e.printStackTrace();
            lblStatus.setText("Erreur : " + e.getMessage());
        }
    }
}