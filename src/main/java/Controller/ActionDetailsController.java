package Controller;
/*git add .
git commit -m "Ajout de la vue portefeuille historique"
git push*/
import Utils.FormatUtil;
import Entities.Action;
import Entities.Transaction;
import Entities.Dividende;
import Entities.Portefeuille;
import Services.ServiceTransaction;
import Services.ServiceDividende;
import Services.ServicePortefeuille;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

public class ActionDetailsController {

    // ── Identité ──────────────────────────────────────────────────────────
    @FXML private Label lblTitrePage;
    @FXML private Label lblStatut;
    @FXML private Label lblMnemo;
    @FXML private Label lblIsin;
    @FXML private Label lblNom;
    @FXML private Label lblSecteur;
    @FXML private Label lblCompartiment;
    @FXML private Label lblGroupeMode;
    @FXML private Label lblNominal;
    @FXML private Label lblFlottant;
    @FXML private Label lblNombreTitres;
    @FXML private Label lblDepositaire;

    // ── Cours + Position ──────────────────────────────────────────────────
    @FXML private Label lblCoursActuel;
    @FXML private Label lblVariation;
    @FXML private Label lblQuantite;
    @FXML private Label lblPma;
    @FXML private Label lblValorisation;
    @FXML private Label lblPL;

    // ── Transactions ──────────────────────────────────────────────────────
    @FXML private Label                    lblNbTransactions;
    @FXML private TableView<Transaction>   tableTransactions;
    @FXML private TableColumn<Transaction, String> colTxDate;
    @FXML private TableColumn<Transaction, String> colTxType;
    @FXML private TableColumn<Transaction, String> colTxQte;
    @FXML private TableColumn<Transaction, String> colTxPrix;
    @FXML private TableColumn<Transaction, String> colTxMontant;
    @FXML private TableColumn<Transaction, String> colTxGain;

    // ── Dividendes ────────────────────────────────────────────────────────
    @FXML private TableView<Dividende>   tableDividendes;
    @FXML private TableColumn<Dividende, String> colDivDate;
    @FXML private TableColumn<Dividende, String> colDivMontant;
    @FXML private TableColumn<Dividende, String> colDivTotal;
    @FXML private TableColumn<Dividende, String> colDivNote;

    private StackPane contentArea;
    private Action    action;

    private final ServiceTransaction  serviceTx   = new ServiceTransaction();
    private final ServiceDividende    serviceDiv  = new ServiceDividende();
    private final ServicePortefeuille servicePf   = new ServicePortefeuille();

    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter DATE_ONLY =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    // ── Init ─────────────────────────────────────────────────────────────

    public void setContentArea(StackPane contentArea) {
        this.contentArea = contentArea;
    }

    public void setAction(Action action, Map<String, Double> coursMap) {
        this.action = action;
        remplirIdentite();
        remplirCours(coursMap);
        chargerPosition(coursMap);
        chargerTransactions();
        chargerDividendes();
    }

    // ── Identité ──────────────────────────────────────────────────────────

    private void remplirIdentite() {
        lblTitrePage.setText(action.getSymbole() + "  —  " + action.getNom());

        // Statut
        if (action.getId() == 0) {
            lblStatut.setText("Non importé");
            lblStatut.setStyle("-fx-background-color:#fef9c3;-fx-text-fill:#854d0e;" +
                    "-fx-font-size:11px;-fx-font-weight:700;-fx-padding:4 12;" +
                    "-fx-background-radius:20;");
        } else if (action.isActif()) {
            lblStatut.setText("✓ Actif");
            lblStatut.setStyle("-fx-background-color:#dcfce7;-fx-text-fill:#166534;" +
                    "-fx-font-size:11px;-fx-font-weight:700;-fx-padding:4 12;" +
                    "-fx-background-radius:20;");
        } else {
            lblStatut.setText("Inactif");
            lblStatut.setStyle("-fx-background-color:#f3f4f6;-fx-text-fill:#6b7280;" +
                    "-fx-font-size:11px;-fx-font-weight:700;-fx-padding:4 12;" +
                    "-fx-background-radius:20;");
        }

        lblMnemo.setText(nvl(action.getSymbole()));
        lblIsin.setText(nvl(action.getIsin()));
        lblNom.setText(nvl(action.getNom()));
        lblSecteur.setText(nvl(action.getSecteur()));
        lblCompartiment.setText(nvl(action.getCompartiment()));
        lblGroupeMode.setText("Groupe " + nvl(action.getGroupe())
                + "  —  " + nvl(action.getModeCotation()));
        lblNominal.setText(nvl(action.getNominal()) + " TND");
        lblFlottant.setText(nvl(action.getFlottant()));
        lblNombreTitres.setText(action.getNombreTitres() != null && action.getNombreTitres() > 0
                ? FormatUtil.entier(action.getNombreTitres())
                : "—");
        lblDepositaire.setText(action.getDepositaire() != null
                ? action.getDepositaire() : "—");
    }

    // ── Cours ─────────────────────────────────────────────────────────────

    private void remplirCours(Map<String, Double> coursMap) {
        double cours = -1;

        if (action.isModeManuel() && action.getCoursManuel() != null) {
            cours = action.getCoursManuel();
        } else if (coursMap != null) {
            String key = action.getNomIlboursa() != null
                    ? action.getNomIlboursa().toUpperCase() : "";
            Double c = coursMap.get(key);
            if (c == null) c = coursMap.get(action.getNom().toUpperCase());
            if (c != null) cours = c;
        }

        if (cours > 0) {
            lblCoursActuel.setText(String.format("%.3f TND", cours));
        } else {
            lblCoursActuel.setText("—");
        }
    }

    // ── Position ──────────────────────────────────────────────────────────

    private void chargerPosition(Map<String, Double> coursMap) {
        if (action.getId() == 0) {
            lblQuantite.setText("—");
            lblPma.setText("—");
            lblValorisation.setText("—");
            lblPL.setText("—");
            return;
        }
        try {
            Portefeuille p = servicePf.getByActionId(action.getId());
            if (p == null) {
                lblQuantite.setText("Non en portefeuille");
                lblPma.setText("—");
                lblValorisation.setText("—");
                lblPL.setText("—");
                return;
            }

            int qte = p.getQuantite();
            double pma = p.getPrixMoyenAchat();

            // Cours actuel
            double cours = pma;
            if (coursMap != null) {
                String key = action.getNomIlboursa() != null
                        ? action.getNomIlboursa().toUpperCase() : "";
                Double c = coursMap.get(key);
                if (c == null) c = coursMap.get(action.getNom().toUpperCase());
                if (c != null) cours = c;
            }

            double valorisation = cours * qte;
            double pl = (cours - pma) * qte;
            double plPct = pma > 0 ? (pl / (pma * qte)) * 100 : 0;

            lblQuantite.setText(FormatUtil.entier(qte) + " titres");
            lblPma.setText(String.format("%.3f TND", pma));
            lblValorisation.setText(FormatUtil.montant(valorisation) + " TND");
            lblPL.setText(FormatUtil.montantSigne(pl) + " TND  (" + String.format("%+.2f%%", plPct) + ")");
            lblPL.setStyle(pl >= 0
                    ? "-fx-text-fill:#166534;-fx-font-size:13px;-fx-font-weight:700;"
                    : "-fx-text-fill:#dc2626;-fx-font-size:13px;-fx-font-weight:700;");

        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    // ── Transactions ──────────────────────────────────────────────────────
    private void chargerTransactions() {
        if (action.getId() == 0) return;
        try {
            List<Transaction> txs = serviceTx.getByActionId(action.getId());
            lblNbTransactions.setText(FormatUtil.entier(txs.size()) + " transaction(s)");

            if (txs.isEmpty()) return;

            // Setup colonnes
            colTxDate.setCellValueFactory(d ->
                    new SimpleStringProperty(d.getValue().getDateTransaction() != null
                            ? d.getValue().getDateTransaction().format(DATE_FMT) : "—"));
            colTxType.setCellValueFactory(d ->
                    new SimpleStringProperty(d.getValue().getType() != null
                            ? d.getValue().getType().toString() : "—"));
            colTxQte.setCellValueFactory(d ->
                    new SimpleStringProperty(FormatUtil.entier(d.getValue().getQuantite())));
            colTxPrix.setCellValueFactory(d ->
                    new SimpleStringProperty(String.format("%.3f", d.getValue().getPrixUnitaire())));
            colTxMontant.setCellValueFactory(d ->
                    new SimpleStringProperty(FormatUtil.montant(d.getValue().getMontantTotal())));
            colTxGain.setCellValueFactory(d -> {
                Double gain = d.getValue().getGainRealise();
                return new SimpleStringProperty(
                        (gain != null && gain != 0) ? FormatUtil.montantSigne(gain) : "—"
                );
            });

            tableTransactions.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);

            // Setter les items PUIS forcer via Platform.runLater double niveau
            tableTransactions.setItems(FXCollections.observableArrayList(txs));

            javafx.application.Platform.runLater(() ->
                    javafx.application.Platform.runLater(() -> {
                        tableTransactions.setMinHeight(220);
                        tableTransactions.setPrefHeight(220);
                        tableTransactions.refresh();
                    })
            );

        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    // ── Dividendes ────────────────────────────────────────────────────────

    private void chargerDividendes() {
        if (action.getId() == 0) return;
        try {
            List<Dividende> divs = serviceDiv.getByActionId(action.getId());

            // Récupérer la quantité détenue pour calculer le total reçu
            int qte = 0;
            try {
                Portefeuille p = servicePf.getByActionId(action.getId());
                if (p != null) qte = p.getQuantite();
            } catch (Exception ignored) {}
            final int qteFinal = qte;

            colDivDate.setCellValueFactory(d ->
                    new SimpleStringProperty(d.getValue().getDateDetachement() != null
                            ? d.getValue().getDateDetachement().format(DATE_ONLY) : "—"));

            colDivMontant.setCellValueFactory(d ->
                    new SimpleStringProperty(
                            String.format("%.4f TND", d.getValue().getMontantParAction())));

            colDivTotal.setCellValueFactory(d ->
                    new SimpleStringProperty(qteFinal > 0
                            ? FormatUtil.montant(d.getValue().getMontantParAction() * qteFinal) + " TND"
                            : "—"));

            colDivNote.setCellValueFactory(d ->
                    new SimpleStringProperty(
                            d.getValue().getNote() != null ? d.getValue().getNote() : ""));

            tableDividendes.setItems(FXCollections.observableArrayList(divs));

        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    // ── Navigation ────────────────────────────────────────────────────────

    @FXML
    private void onRetour() {
        try {
            javafx.fxml.FXMLLoader loader = new javafx.fxml.FXMLLoader(
                    getClass().getResource("/Actions.fxml"));
            javafx.scene.Node page = loader.load();
            ActionsController ctrl = loader.getController();
            ctrl.setContentArea(contentArea);
            contentArea.getChildren().setAll(page);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private String nvl(String s) { return s != null && !s.isBlank() ? s : "—"; }
}