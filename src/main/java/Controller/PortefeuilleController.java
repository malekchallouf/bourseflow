package Controller;

import Entities.Portefeuille;
import Services.ServicePortefeuille;
import Services.ServicePrixMarche;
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
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import Utils.FormatUtil;

public class PortefeuilleController {

    @FXML private TextField                          searchField;
    @FXML private Button                              btnRefresh;
    @FXML private TableView<Portefeuille>            portefeuilleTable;
    @FXML private TableColumn<Portefeuille, Void> colResultatConcretise;

    @FXML private TableColumn<Portefeuille, Void> colResultatComptable;
    @FXML private TableColumn<Portefeuille, String>  colIsin;
    @FXML private TableColumn<Portefeuille, String>  colNom;
    @FXML private TableColumn<Portefeuille, String> colSecteur;
    @FXML private TableColumn<Portefeuille, Integer> colQuantite;
    @FXML private TableColumn<Portefeuille, Double>  colPMA;
    @FXML private TableColumn<Portefeuille, Void>    colPrixActuel;
    @FXML private TableColumn<Portefeuille, Void>    colValeurPosition;
    @FXML private TableColumn<Portefeuille, Void>    colPL;
    @FXML private TableColumn<Portefeuille, Void>    colPLPct;
    @FXML private TableColumn<Portefeuille, Void>    colActions;
    @FXML private TableColumn<Portefeuille, Double>  colProvision;
    @FXML private TableColumn<Portefeuille, Void> colDividende;

    @FXML private Label lblTotalInvesti;
    @FXML private Label lblValeurActuelle;
    @FXML private Label lblPLLatente;
    @FXML private Label lblNbPositions;
    @FXML private Label lblStatus;
    @FXML private Label lblRefreshTime;
    private final Services.ServiceCoursHistorique serviceCoursHistorique = new Services.ServiceCoursHistorique();
    @FXML private TableColumn<Portefeuille, Void> colProvisionNette;
    @FXML private TableColumn<Portefeuille, Void>    colSoldeComptable;
    private final ServicePortefeuille servicePortefeuille = new ServicePortefeuille();
    private final ServicePrixMarche   servicePrixMarche   = new ServicePrixMarche();
    private final Services.ServicePmaHistorique servicePmaHistorique = new Services.ServicePmaHistorique();
    private ObservableList<Portefeuille> allPositions = FXCollections.observableArrayList();
    private Map<String, Double>          coursMap     = Map.of();
    private StackPane                    contentArea;
    private final Services.ServiceTransaction serviceTransaction = new Services.ServiceTransaction();
    private javafx.animation.Timeline blinkTimeline;
    private boolean blinkOn = true;
    private final Map<Integer, Double> resultatConcretiseCache = new java.util.HashMap<>();
    private final Services.ServiceDividende serviceDividende = new Services.ServiceDividende();
    private final Map<Integer, Double> dividendeCache = new java.util.HashMap<>();
    public void setContentArea(StackPane contentArea) { this.contentArea = contentArea; }
    private final Map<Integer, java.time.LocalDateTime> derniereTransactionCache = new java.util.HashMap<>();
    @FXML

    private void initialize() {
        int anneePrecedente = java.time.Year.now().getValue() - 1;
        colProvision.setText("Provision " + anneePrecedente);
        setupColumns();
        loadPortefeuille();
        fetchCoursAsync(false);
    }
    /**
     * Fait clignoter les lignes ayant eu une transaction recente (24h) entre
     * rouge et leur couleur de secteur normale — un fond rouge fixe se
     * fondait trop avec les autres couleurs de secteur pour servir d'alerte
     * visuelle efficace.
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

    private void setupColumns() {
        portefeuilleTable.setRowFactory(tv -> new TableRow<Portefeuille>() {
            @Override
            protected void updateItem(Portefeuille item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setStyle("");
                    return;
                }
                if (aTransactionRecente(item)) {
                    setStyle("-fx-background-color:#FF9D9D;");
                } else {
                    String secteur = (item.getAction() != null && item.getAction().getSecteur() != null)
                            ? item.getAction().getSecteur().toUpperCase() : "";
                    setStyle("-fx-background-color:" + getSecteurColor(secteur) + ";");
                }
            }
        });
        /*colIsin.setCellValueFactory(data -> {
            Portefeuille p = data.getValue();
            String isin = (p.getAction() != null) ? p.getAction().getIsin() : null;
            return new SimpleStringProperty(isin != null && !isin.isBlank() ? isin : "—");
        });
        colIsin.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty || v == null) { setText(null); return; }
                setText(v);
                setStyle("-fx-font-family:monospace;-fx-font-size:11px;" +
                        "-fx-text-fill:" + (v.equals("—") ? "#d1d5db" : "#374151") + ";");
            }
        });
*/
        colNom.setCellValueFactory(data -> {
            Portefeuille p = data.getValue();
            return new SimpleStringProperty(
                    p.getAction() != null ? p.getAction().getNom() : "");
        });
        colSecteur.setCellValueFactory(data -> {
            Portefeuille p = data.getValue();
            String secteur = (p.getAction() != null && p.getAction().getSecteur() != null
                    && !p.getAction().getSecteur().isBlank())
                    ? p.getAction().getSecteur() : "—";
            return new SimpleStringProperty(secteur);
        });
        colSecteur.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty || v == null) { setText(null); return; }
                setText(v);
                setStyle("-fx-text-fill:#1e40af;-fx-font-size:12px;-fx-font-weight:600;");
            }
        });

        colQuantite.setCellValueFactory(new PropertyValueFactory<>("quantite"));
        colQuantite.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Integer v, boolean empty) {
                super.updateItem(v, empty);
                setText(empty || v == null ? null : FormatUtil.entier(v));
                setAlignment(Pos.CENTER);
            }
        });

        // Solde comptable = PMA × Quantité (coût d'acquisition)
        colSoldeComptable.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setText(null); return; }
                Portefeuille p = getTableView().getItems().get(getIndex());
                double solde = p.getPrixMoyenAchat() * p.getQuantite();
                setText(FormatUtil.montant(solde));
                setAlignment(Pos.CENTER_RIGHT);
            }
        });
        // Résultat concrétisé — somme du gain_realise sur toutes les ventes
// passées de cette action, calculé une fois au chargement (mis en cache
// par position pour éviter de re-requêter à chaque rendu de cellule).
        colResultatConcretise.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setText(null); return; }
                Portefeuille p = getTableView().getItems().get(getIndex());
                double resultat = getResultatConcretise(p);

                setText(FormatUtil.montantSigne(resultat));
                setStyle(resultat > 0
                        ? "-fx-text-fill:#166534;-fx-font-weight:700;"
                        : resultat < 0
                        ? "-fx-text-fill:#991b1b;-fx-font-weight:700;"
                        : "-fx-text-fill:#9ca3af;-fx-font-weight:700;");
                setAlignment(Pos.CENTER_RIGHT);
            }
        });
        colDividende.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setText(null); return; }
                Portefeuille p = getTableView().getItems().get(getIndex());
                double dividende = getDividendeRecu(p);

                setText(FormatUtil.montant(dividende));
                setStyle(dividende > 0
                        ? "-fx-text-fill:#166534;-fx-font-weight:700;"
                        : "-fx-text-fill:#9ca3af;");
                setAlignment(Pos.CENTER_RIGHT);
            }
        });
        // Résultat comptable = Provision nette + Dividendes reçus + Résultat concrétisé
        colResultatComptable.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setText(null); return; }
                Portefeuille p = getTableView().getItems().get(getIndex());

                // Provision nette
                double cours          = getCoursMarche(p);
                double plLatent        = p.getPlusValueLatente(cours);
                double provisionN1     = p.getProvisionAnneePrecedente();
                double provisionNette;
                if (plLatent >= 0) {
                    provisionNette = -provisionN1;
                } else {
                    provisionNette = plLatent - provisionN1;
                }

                // Dividendes reçus
                double dividende = getDividendeRecu(p);

                // Résultat concrétisé
                double concretise = getResultatConcretise(p);

                // Résultat comptable final
                double resultat = provisionNette + dividende + concretise;

                setText(FormatUtil.montantSigne(resultat));
                setStyle(resultat > 0
                        ? "-fx-text-fill:#166534;-fx-font-weight:700;"
                        : resultat < 0
                        ? "-fx-text-fill:#991b1b;-fx-font-weight:700;"
                        : "-fx-text-fill:#9ca3af;-fx-font-weight:700;");
                setAlignment(Pos.CENTER_RIGHT);
            }
        });
        colPMA.setCellValueFactory(new PropertyValueFactory<>("prixMoyenAchat"));
        colPMA.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Double v, boolean empty) {
                super.updateItem(v, empty);
                setText(empty || v == null ? null : String.format("%.4f", v));
                setAlignment(Pos.CENTER_RIGHT);
            }
        });
        // Provision nette = MAX(0, Provision N-1 - P/L latent actuel)
        // Provision nette — logique conditionnelle selon le signe du PL latent
        colProvisionNette.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setText(null); return; }
                Portefeuille p = getTableView().getItems().get(getIndex());

                double cours       = getCoursMarche(p);
                double plLatent     = p.getPlusValueLatente(cours);
                double provisionN1  = p.getProvisionAnneePrecedente();
                double provisionNette;

                if (plLatent >= 0) {
                    // Titre en plus-value : reprise de la provision N-1 (si elle existait)
                    // Provision N-1 ne peut être que négative ou nulle par définition.
                    provisionNette = -provisionN1;
                } else {
                    // Titre en moins-value : la perte latente s'ajoute (ou compense)
                    // la provision déjà constatée à la clôture N-1.
                    provisionNette = plLatent - provisionN1;
                }

                setText(FormatUtil.montantSigne(provisionNette));
                setStyle(provisionNette > 0
                        ? "-fx-text-fill:#166534;-fx-font-weight:700;"   // positif = reprise/gain
                        : provisionNette < 0
                        ? "-fx-text-fill:#991b1b;-fx-font-weight:700;" // négatif = perte à provisionner
                        : "-fx-text-fill:#9ca3af;-fx-font-weight:700;"); // = 0
                setAlignment(Pos.CENTER_RIGHT);
            }
        });

        colPrixActuel.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); return; }
                Portefeuille p = getTableView().getItems().get(getIndex());
                double cours = getCoursMarche(p);
                boolean isLive = isCoursLive(p);

                Label lbl = new Label(String.format("%.3f", cours));
                lbl.setStyle(isLive
                        ? "-fx-font-weight:700;-fx-text-fill:#111827;"
                        : "-fx-font-weight:700;-fx-text-fill:#9ca3af;");
                setGraphic(lbl);
                setAlignment(Pos.CENTER_RIGHT);
            }
        });

        colValeurPosition.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setText(null); return; }
                Portefeuille p = getTableView().getItems().get(getIndex());
                double cours = getCoursMarche(p);
                double valeur = p.getQuantite() * cours;
                setText(FormatUtil.montant(valeur));
                setAlignment(Pos.CENTER_RIGHT);
            }
        });

        colPL.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); return; }
                Portefeuille p = getTableView().getItems().get(getIndex());
                double cours = getCoursMarche(p);
                double pl = p.getPlusValueLatente(cours);
                Label lbl = new Label(FormatUtil.montantSigne(pl));
                lbl.setStyle(pl >= 0
                        ? "-fx-text-fill:#166534;-fx-font-weight:700;"
                        : "-fx-text-fill:#991b1b;-fx-font-weight:700;");
                setGraphic(lbl);
                setAlignment(Pos.CENTER_RIGHT);
            }
        });

        colPLPct.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); return; }
                Portefeuille p  = getTableView().getItems().get(getIndex());
                double cours    = getCoursMarche(p);
                double pl       = p.getPlusValueLatente(cours);
                double base     = p.getPrixMoyenAchat() * p.getQuantite();
                double pct      = base == 0 ? 0 : (pl / base) * 100;
                Label badge = new Label(String.format("%+.3f%%", pct));
                badge.setStyle(pct >= 0
                        ? "-fx-background-color:#dcfce7;-fx-text-fill:#166534;-fx-background-radius:20;-fx-padding:3 10;-fx-font-size:11px;-fx-font-weight:700;"
                        : "-fx-background-color:#fee2e2;-fx-text-fill:#991b1b;-fx-background-radius:20;-fx-padding:3 10;-fx-font-size:11px;-fx-font-weight:700;");
                setGraphic(badge);
                setAlignment(Pos.CENTER);
            }
        });
// Provision N-1 — champ editable inline, sauvegarde en BDD au focus-out
        colProvision.setCellValueFactory(new PropertyValueFactory<>("provisionAnneePrecedente"));
        colProvision.setCellFactory(col -> new TableCell<Portefeuille, Double>() {
            private final TextField tf = new TextField();
            {
                tf.setPrefWidth(95);
                tf.setStyle("-fx-font-size:12px;-fx-padding:3 6;-fx-background-color:#f9fafb;" +
                        "-fx-border-color:#e5e7eb;-fx-border-radius:6;-fx-background-radius:6;");
                tf.setOnAction(e -> commitEdit());
                tf.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
                    if (!isFocused) commitEdit();
                });
            }
            private void commitEdit() {
                int idx = getIndex();
                if (idx < 0 || idx >= getTableView().getItems().size()) return;
                Portefeuille p = getTableView().getItems().get(idx);
                // Retire les separateurs de milliers avant de parser — sinon la
                // valeur formatee affichee (ex: "-1 234.500") ne peut plus etre
                // relue par Double.parseDouble au focus-out.
                String raw = tf.getText() == null ? ""
                        : tf.getText().trim()
                        .replace(" ", "")
                        .replace("\u00A0", "")
                        .replace(',', '.');
                double val;
                try {
                    val = raw.isEmpty() ? 0.0 : Double.parseDouble(raw);
                } catch (NumberFormatException ex) {
                    tf.setText(FormatUtil.montantSigne(p.getProvisionAnneePrecedente()));
                    return;
                }
                p.setProvisionAnneePrecedente(val);
                try {
                    servicePortefeuille.setProvisionAnneePrecedente(p.getId(), val);
                } catch (SQLException ex) {
                    ex.printStackTrace();
                    lblStatus.setText("Erreur sauvegarde provision : " + ex.getMessage());
                }
            }
            @Override protected void updateItem(Double v, boolean empty) {
                super.updateItem(v, empty);
                if (empty) { setGraphic(null); return; }
                tf.setText(FormatUtil.montantSigne(v != null ? v : 0.0));
                tf.setStyle(tf.getStyle() + (v != null && v < 0
                        ? "-fx-text-fill:#166534;"   // négatif = vert (plus-value à cette date)
                        : "-fx-text-fill:#854d0e;")); // positif = orange (perte à provisionner)
                setGraphic(tf);
                setAlignment(Pos.CENTER_RIGHT);
            }
        });
        colActions.setCellFactory(col -> new TableCell<>() {
            private final Button btnSimuler = new Button("🔍 Simuler");
            private final HBox   box        = new HBox(btnSimuler);
            {
                box.setAlignment(Pos.CENTER);
                btnSimuler.setStyle("-fx-background-color:#ede9fe;-fx-text-fill:#5b21b6;-fx-font-size:11px;-fx-font-weight:700;-fx-background-radius:6;-fx-cursor:hand;-fx-padding:4 14;");
                btnSimuler.setOnAction(e ->
                        ouvrirSimulateur(getTableView().getItems().get(getIndex())));
            }
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty ? null : box);
            }
        });
    }
    /**
     * Simulateur "what-if" — montre l'impact d'un achat ou d'une vente sur
     * la position (quantite, PMA, valorisation, P/L) SANS rien ecrire en
     * base. L'utilisateur peut ensuite executer reellement l'operation si
     * le resultat lui convient.
     */
    private void ouvrirSimulateur(Portefeuille position) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("Simulation — " + (position.getAction() != null
                ? position.getAction().getSymbole() : ""));
        dialog.initOwner(portefeuilleTable.getScene().getWindow());

        DialogPane pane = dialog.getDialogPane();
        pane.getButtonTypes().add(ButtonType.CLOSE);
        pane.setStyle("-fx-background-color:white;");

        // ── Etat actuel ──────────────────────────────────────────────────
        int    qteActuelle   = position.getQuantite();
        double pmaActuel     = position.getPrixMoyenAchat();
        double coursMarche   = getCoursMarche(position);
        double valorisationActuelle = qteActuelle * coursMarche;
        double plActuel      = position.getPlusValueLatente(coursMarche);

        VBox content = new VBox(16);
        content.setStyle("-fx-padding:12 4 4 4;");
        content.setPrefWidth(520);

        // ── Bandeau titre ────────────────────────────────────────────────
        Label lblTitre = new Label(position.getAction() != null
                ? position.getAction().getSymbole() + " — " + position.getAction().getNom() : "");
        lblTitre.setStyle("-fx-font-size:15px;-fx-font-weight:800;-fx-text-fill:#111827;");
        Label lblCours = new Label("Cours marché : " + FormatUtil.montant(coursMarche) + " TND");
        lblCours.setStyle("-fx-font-size:12px;-fx-text-fill:#6b7280;");

        // ── Toggle Achat / Vente ─────────────────────────────────────────
        ToggleGroup groupe = new ToggleGroup();
        ToggleButton tbAchat = new ToggleButton("Achat");
        ToggleButton tbVente = new ToggleButton("Vente");
        tbAchat.setToggleGroup(groupe);
        tbVente.setToggleGroup(groupe);
        tbAchat.setSelected(true);
        tbAchat.setPrefHeight(34);
        tbVente.setPrefHeight(34);
        String styleToggleOff = "-fx-background-color:#f1f5f9;-fx-text-fill:#374151;-fx-font-weight:700;-fx-font-size:12px;-fx-cursor:hand;-fx-padding:0 20;";
        tbAchat.setStyle(styleToggleOff);
        tbVente.setStyle(styleToggleOff);
        HBox boxToggle = new HBox(0, tbAchat, tbVente);
        boxToggle.setAlignment(Pos.CENTER_LEFT);

        // ── Champs de saisie ─────────────────────────────────────────────
        TextField tfQte  = new TextField();
        TextField tfPrix = new TextField(String.format("%.3f", coursMarche));
        tfQte.setPromptText("Quantité");
        String champStyle = "-fx-background-color:#f9fafb;-fx-border-color:#e5e7eb;" +
                "-fx-border-radius:8;-fx-background-radius:8;-fx-padding:0 10;-fx-font-size:13px;";
        tfQte.setPrefHeight(38);  tfQte.setStyle(champStyle);
        tfPrix.setPrefHeight(38); tfPrix.setStyle(champStyle);

        HBox boxChamps = new HBox(12,
                new VBox(6, labelPetit("Quantité"), tfQte),
                new VBox(6, labelPetit("Prix unitaire (TND)"), tfPrix));
        HBox.setHgrow(tfQte, Priority.ALWAYS);

        // ── Tableau comparatif Avant / Après ─────────────────────────────
        GridPane grille = new GridPane();
        grille.setHgap(20);
        grille.setVgap(10);
        grille.setStyle("-fx-background-color:#f8fafc;-fx-background-radius:10;-fx-padding:16;");

        grille.add(labelEntete(""),            0, 0);
        grille.add(labelEntete("Actuel"),      1, 0);
        grille.add(labelEntete("Après opération"), 2, 0);

        Label[] valeursActuelles = new Label[4];
        Label[] valeursSimulees  = new Label[4];
        String[] libelles = {"Quantité", "PMA", "Valorisation", "P/L latent"};

        for (int i = 0; i < libelles.length; i++) {
            grille.add(labelLigne(libelles[i]), 0, i + 1);
            valeursActuelles[i] = labelValeur("");
            valeursSimulees[i]  = labelValeur("");
            grille.add(valeursActuelles[i], 1, i + 1);
            grille.add(valeursSimulees[i],  2, i + 1);
        }

        valeursActuelles[0].setText(FormatUtil.entier(qteActuelle) + " titres");
        valeursActuelles[1].setText(FormatUtil.montant(pmaActuel) + " TND");
        valeursActuelles[2].setText(FormatUtil.montant(valorisationActuelle) + " TND");
        valeursActuelles[3].setText(FormatUtil.montantSigne(plActuel) + " TND");
        valeursActuelles[3].setStyle(valeursActuelles[3].getStyle()
                + (plActuel >= 0 ? "-fx-text-fill:#166534;" : "-fx-text-fill:#991b1b;"));

        Label lblAlerte = new Label("");
        lblAlerte.setWrapText(true);
        lblAlerte.setStyle("-fx-text-fill:#dc2626;-fx-font-size:11px;-fx-font-weight:700;");

        Button btnExecuter = new Button("Exécuter réellement");
        btnExecuter.setDisable(true);
        btnExecuter.setPrefHeight(40);
        btnExecuter.setStyle("-fx-background-color:#1b5e20;-fx-text-fill:white;-fx-font-size:13px;" +
                "-fx-font-weight:700;-fx-background-radius:8;-fx-cursor:hand;-fx-padding:0 20;");

        // ── Recalcul en temps reel ───────────────────────────────────────
        Runnable recalculer = () -> {
            Integer qte  = parseEntierSimulateur(tfQte.getText());
            Double  prix = parseDecimalSimulateur(tfPrix.getText());

            lblAlerte.setText("");
            btnExecuter.setDisable(true);

            if (qte == null || prix == null || qte <= 0 || prix <= 0) {
                for (Label l : valeursSimulees) l.setText("—");
                return;
            }

            boolean estAchat = tbAchat.isSelected();

            int    nouvelleQte;
            double nouveauPma;

            if (estAchat) {
                // Meme formule que Portefeuille.appliquerAchat() — moyenne
                // ponderee entre la position existante et le nouvel achat.
                double valeurActuelle = qteActuelle * pmaActuel;
                double nouvelleValeur = valeurActuelle + (qte * prix);
                nouvelleQte = qteActuelle + qte;
                nouveauPma  = nouvelleValeur / nouvelleQte;
            } else {
                if (qte > qteActuelle) {
                    lblAlerte.setText("Quantité supérieure à la position détenue ("
                            + FormatUtil.entier(qteActuelle) + " disponible).");
                    for (Label l : valeursSimulees) l.setText("—");
                    return;
                }
                // A la vente, le PMA reste inchange — seule la quantite baisse.
                nouvelleQte = qteActuelle - qte;
                nouveauPma  = nouvelleQte > 0 ? pmaActuel : 0;
            }

            double nouvelleValorisation = nouvelleQte * coursMarche;
            double nouveauPl = (coursMarche - nouveauPma) * nouvelleQte;

            valeursSimulees[0].setText(FormatUtil.entier(nouvelleQte) + " titres");
            valeursSimulees[1].setText(FormatUtil.montant(nouveauPma) + " TND");
            valeursSimulees[2].setText(FormatUtil.montant(nouvelleValorisation) + " TND");
            valeursSimulees[3].setText(FormatUtil.montantSigne(nouveauPl) + " TND");
            valeursSimulees[3].setStyle(labelValeur("").getStyle()
                    + (nouveauPl >= 0 ? "-fx-text-fill:#166534;" : "-fx-text-fill:#991b1b;"));

            // Gain realise estime (vente uniquement)
            if (!estAchat) {
                double gainEstime = (prix - pmaActuel) * qte;
                lblAlerte.setText("Gain/Perte réalisé estimé : "
                        + FormatUtil.montantSigne(gainEstime) + " TND");
                lblAlerte.setStyle("-fx-font-size:11px;-fx-font-weight:700;-fx-text-fill:"
                        + (gainEstime >= 0 ? "#166534" : "#991b1b") + ";");
            }

            btnExecuter.setDisable(false);
        };

        tfQte.textProperty().addListener((o, ov, nv) -> recalculer.run());
        tfPrix.textProperty().addListener((o, ov, nv) -> recalculer.run());
        groupe.selectedToggleProperty().addListener((o, ov, nv) -> {
            // Empeche de deselectionner les deux
            if (nv == null) ov.setSelected(true);
            tbAchat.setStyle(tbAchat.isSelected()
                    ? "-fx-background-color:#1b5e20;-fx-text-fill:white;-fx-font-weight:700;-fx-font-size:12px;-fx-cursor:hand;-fx-padding:0 20;"
                    : styleToggleOff);
            tbVente.setStyle(tbVente.isSelected()
                    ? "-fx-background-color:#b71c1c;-fx-text-fill:white;-fx-font-weight:700;-fx-font-size:12px;-fx-cursor:hand;-fx-padding:0 20;"
                    : styleToggleOff);
            recalculer.run();
        });
        tbAchat.setStyle("-fx-background-color:#1b5e20;-fx-text-fill:white;-fx-font-weight:700;-fx-font-size:12px;-fx-cursor:hand;-fx-padding:0 20;");

        // ── Execution reelle ─────────────────────────────────────────────
        btnExecuter.setOnAction(e -> {
            Integer qte  = parseEntierSimulateur(tfQte.getText());
            Double  prix = parseDecimalSimulateur(tfPrix.getText());
            if (qte == null || prix == null) return;

            boolean estAchat = tbAchat.isSelected();

            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
            confirm.setTitle("Confirmer l'opération");
            confirm.setHeaderText((estAchat ? "Achat" : "Vente") + " de "
                    + FormatUtil.entier(qte) + " titres à " + FormatUtil.montant(prix) + " TND");
            confirm.setContentText("Cette opération sera enregistrée définitivement.");
            ButtonType btnOui = new ButtonType("Confirmer", ButtonBar.ButtonData.OK_DONE);
            ButtonType btnNon = new ButtonType("Annuler", ButtonBar.ButtonData.CANCEL_CLOSE);
            confirm.getButtonTypes().setAll(btnOui, btnNon);

            confirm.showAndWait().ifPresent(res -> {
                if (res != btnOui) return;
                try {
                    int userId = Utils.SessionManager.getUtilisateurConnecte().getId();
                    if (estAchat) {
                        serviceTransaction.executerAchat(position.getActionId(), userId, qte, prix, "Via simulateur");
                    } else {
                        serviceTransaction.executerVente(position.getActionId(), userId, qte, prix, "Via simulateur");
                    }
                    dialog.close();
                    loadPortefeuille();
                    lblStatus.setText("Opération exécutée sur "
                            + (position.getAction() != null ? position.getAction().getSymbole() : "") + ".");
                } catch (Exception ex) {
                    ex.printStackTrace();
                    lblAlerte.setText("Erreur : " + ex.getMessage());
                    lblAlerte.setStyle("-fx-text-fill:#dc2626;-fx-font-size:11px;-fx-font-weight:700;");
                }
            });
        });

        HBox boxBouton = new HBox(btnExecuter);
        boxBouton.setAlignment(Pos.CENTER_RIGHT);

        content.getChildren().addAll(lblTitre, lblCours, boxToggle, boxChamps,
                grille, lblAlerte, boxBouton);
        pane.setContent(content);

        recalculer.run();
        dialog.showAndWait();
    }

// ── Helpers du simulateur ─────────────────────────────────────────────

    private Label labelPetit(String texte) {
        Label l = new Label(texte);
        l.setStyle("-fx-font-size:11px;-fx-font-weight:700;-fx-text-fill:#374151;");
        return l;
    }

    private Label labelEntete(String texte) {
        Label l = new Label(texte);
        l.setStyle("-fx-font-size:11px;-fx-font-weight:800;-fx-text-fill:#6b7280;-fx-letter-spacing:0.5px;");
        return l;
    }

    private Label labelLigne(String texte) {
        Label l = new Label(texte);
        l.setStyle("-fx-font-size:12px;-fx-text-fill:#9ca3af;-fx-font-weight:600;");
        return l;
    }

    private Label labelValeur(String texte) {
        Label l = new Label(texte);
        l.setStyle("-fx-font-size:13px;-fx-font-weight:700;-fx-text-fill:#111827;");
        return l;
    }

    private Integer parseEntierSimulateur(String raw) {
        if (raw == null) return null;
        String n = raw.trim().replace(" ", "").replace("\u00A0", "");
        if (n.isEmpty()) return null;
        try { return Integer.parseInt(n); } catch (NumberFormatException e) { return null; }
    }

    private Double parseDecimalSimulateur(String raw) {
        if (raw == null) return null;
        String n = raw.trim().replace(" ", "").replace("\u00A0", "").replace(',', '.');
        if (n.isEmpty()) return null;
        try { return Double.parseDouble(n); } catch (NumberFormatException e) { return null; }
    }
    @FXML
    private void onImporter() {
        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/ImportExport.fxml"));
            Node page = loader.load();
            ImportExportController ctrl = loader.getController();
            ctrl.setContentArea(contentArea);
            if (contentArea != null) contentArea.getChildren().setAll(page);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    @FXML
    private void onImporterDividendes() {
        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/ImportDividendeDialog.fxml"));
            Node page = loader.load();
            ImportDividendeController ctrl = loader.getController();
            ctrl.setContentArea(contentArea);
            if (contentArea != null) contentArea.getChildren().setAll(page);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
    /**
     * Priorite : mode manuel de l'Action > cours live ilboursa > PMA (fallback).
     */
    private double getCoursMarche(Portefeuille p) {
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

    private double getDividendeRecu(Portefeuille p) {
        return dividendeCache.computeIfAbsent(p.getActionId(), actionId -> {
            try {
                return serviceDividende.getDividendeRecuParAction(actionId);
            } catch (SQLException e) {
                e.printStackTrace();
                return 0.0;
            }
        });
    }
    private boolean isCoursLive(Portefeuille p) {
        if (p.getAction() == null) return false;
        if (p.getAction().isModeManuel()) return false;
        String nomIlboursa = p.getAction().getNomIlboursa();
        if (nomIlboursa != null && coursMap.containsKey(nomIlboursa.trim().toUpperCase())) return true;
        String nom = p.getAction().getNom();
        return nom != null && coursMap.containsKey(nom.trim().toUpperCase());
    }

    private void fetchCoursAsync(boolean forceRefresh) {
        btnRefresh.setDisable(true);
        btnRefresh.setText("↻  Chargement...");
        lblRefreshTime.setText("Connexion à ilboursa.com...");

        Task<Map<String, Double>> task = new Task<>() {
            @Override protected Map<String, Double> call() {
                return forceRefresh
                        ? servicePrixMarche.forceRefresh()
                        : servicePrixMarche.getTousLesCours();
            }
        };

        task.setOnSucceeded(e -> {
            coursMap = task.getValue();
            portefeuilleTable.refresh();
            updateSummaryCards();
            btnRefresh.setDisable(false);
            btnRefresh.setText("↻  Actualiser");
            String heure = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
            lblRefreshTime.setText("Cours mis à jour : " + heure);
        });

        task.setOnFailed(e -> {
            btnRefresh.setDisable(false);
            btnRefresh.setText("↻  Actualiser");
            lblRefreshTime.setText("⚠ Hors ligne — cours basés sur le PMA");
        });

        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }
    private void loadPortefeuille() {
        try {
            List<Portefeuille> positions = servicePortefeuille.getPositionsOuvertes();
            positions.sort(Comparator
                    .comparing((Portefeuille p) -> p.getAction() != null && p.getAction().getSecteur() != null
                            ? p.getAction().getSecteur() : "")
                    .thenComparing(p -> p.getAction() != null ? p.getAction().getNom() : ""));

            dividendeCache.clear();
            derniereTransactionCache.clear();   // ← ajouté
            for (Portefeuille p : positions) {
                if (p.getProvisionAnneePrecedente() == 0.0) {
                    Double suggestion = calculerProvisionSuggeree(p);
                    if (suggestion != null) {   // ← retiré "&& suggestion > 0"
                        p.setProvisionAnneePrecedente(suggestion);
                    }
                }
            }

            allPositions = FXCollections.observableArrayList(positions);
            portefeuilleTable.setItems(allPositions);
            updateSummaryCards();
            lblStatus.setText(FormatUtil.entier(positions.size()) + " position(s) ouverte(s)");
        } catch (SQLException e) {
            e.printStackTrace();
            lblStatus.setText("Erreur lors du chargement.");
        }
    }

    private void updateSummaryCards() {
        double totalInvesti = allPositions.stream()
                .mapToDouble(Portefeuille::getValeurTotaleInvestie).sum();

        double valeurActuelle = allPositions.stream()
                .mapToDouble(p -> p.getQuantite() * getCoursMarche(p)).sum();

        double plLatente = valeurActuelle - totalInvesti;
        int    nbPositions = allPositions.size();

        lblTotalInvesti.setText(FormatUtil.montant(totalInvesti));
        lblValeurActuelle.setText(FormatUtil.montant(valeurActuelle));
        lblNbPositions.setText(FormatUtil.entier(nbPositions));
        lblPLLatente.setText(FormatUtil.montantSigne(plLatente));
        lblPLLatente.setStyle(plLatente >= 0
                ? "-fx-text-fill:#166534;-fx-font-size:22px;-fx-font-weight:700;"
                : "-fx-text-fill:#991b1b;-fx-font-size:22px;-fx-font-weight:700;");
    }

    @FXML
    private void onSearch() {
        String keyword = searchField.getText().trim().toLowerCase();
        if (keyword.isBlank()) {
            portefeuilleTable.setItems(allPositions);
            lblStatus.setText(FormatUtil.entier(allPositions.size()) + " position(s) ouverte(s)");
            return;
        }
        ObservableList<Portefeuille> filtered = allPositions.filtered(p -> {
            String sym  = p.getAction() != null ? p.getAction().getSymbole().toLowerCase() : "";
            String nom  = p.getAction() != null ? p.getAction().getNom().toLowerCase()     : "";
            String isin = p.getAction() != null && p.getAction().getIsin() != null
                    ? p.getAction().getIsin().toLowerCase() : "";
            return sym.contains(keyword) || nom.contains(keyword) || isin.contains(keyword);
        });
        portefeuilleTable.setItems(filtered);
        lblStatus.setText(FormatUtil.entier(filtered.size()) + " résultat(s) pour \"" + keyword + "\"");
    }

    @FXML private void onRefreshCours() { fetchCoursAsync(true); }
    @FXML private void openBuyDialog()  { openTransactionDialog(-1, true);  }
    @FXML private void openSellDialog() { openTransactionDialog(-1, false); }

    private void openTransactionDialog(int actionId, boolean isBuy) {
        try {
            java.net.URL url = getClass().getResource("/TransactionDialog.fxml");
            if (url == null) {
                System.err.println("TransactionDialog.fxml introuvable");
                return;
            }
            FXMLLoader loader = new FXMLLoader(url);
            Node page = loader.load();
            TransactionDialogController ctrl = loader.getController();
            ctrl.setMode(isBuy);
            ctrl.setContentArea(contentArea);
            if (actionId > 0) ctrl.setPreselectedActionId(actionId);
            if (contentArea != null) contentArea.getChildren().setAll(page);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * Calcule la provision suggérée à partir du PMA et de la quantité
     * FIGÉS au 31/12 de l'année précédente (pma_historique), comparés
     * au cours de clôture de la même date (cours_historique).
     *
     * On n'utilise JAMAIS le PMA/quantité courants ici — ils peuvent avoir
     * changé depuis (achats/ventes ultérieurs), donc ne représentent plus
     * l'état réel de la position à la date de clôture.
     */
    private Double calculerProvisionSuggeree(Portefeuille p) {
        try {
            int anneePrecedente = java.time.Year.now().getValue() - 1;

            Double pmaFige = servicePmaHistorique.getPmaAnnee(p.getActionId(), anneePrecedente);
            Integer qteFigee = servicePmaHistorique.getQuantiteAnnee(p.getActionId(), anneePrecedente);
            if (pmaFige == null || qteFigee == null) return null;

            java.time.LocalDate dateCloture = java.time.LocalDate.of(anneePrecedente, 12, 31);
            Double coursCloture = serviceCoursHistorique.getCoursADate(p.getActionId(), dateCloture);
            if (coursCloture == null) return null;

            // Provision = Cours - PMA (peut être négative si PMA > Cours)
            return (coursCloture - pmaFige) * qteFigee;
        } catch (SQLException e) {
            e.printStackTrace();
            return null;
        }
    }
    private double getResultatConcretise(Portefeuille p) {
        return resultatConcretiseCache.computeIfAbsent(p.getActionId(), actionId -> {
            try {
                return serviceTransaction.getGainRealiseParAction(actionId);
            } catch (SQLException e) {
                e.printStackTrace();
                return 0.0;
            }
        });
    }
    /**
     * Verifie si une transaction (achat ou vente) a ete effectuee sur cette
     * action dans les dernieres 24h — utilise pour surligner la ligne en
     * rouge dans le tableau, comme signal visuel d'activite recente.
     */
    private boolean aTransactionRecente(Portefeuille p) {
        java.time.LocalDateTime derniere = derniereTransactionCache.computeIfAbsent(p.getActionId(), actionId -> {
            try {
                return serviceTransaction.getDerniereTransactionDate(actionId);
            } catch (SQLException e) {
                e.printStackTrace();
                return null;
            }
        });
        if (derniere == null) return false;
        return derniere.isAfter(java.time.LocalDateTime.now().minusHours(24));
    }
}