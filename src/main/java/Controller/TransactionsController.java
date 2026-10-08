package Controller;

import Entities.Transaction;
import Services.ServiceTransaction;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.StackPane;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import Utils.FormatUtil;

public class TransactionsController {

    // ── FXML injections ──────────────────────────────────────────────────
    @FXML private Label                          lblNbTransactions;
    @FXML private Label                          lblTotalAchete;
    @FXML private Label                          lblTotalVendu;
    @FXML private Label                          lblGainRealise;

    @FXML private TextField                      searchField;
    @FXML private ComboBox<String>               cbTypeFilter;
    @FXML private ComboBox<String>               cbPeriodeFilter;

    @FXML private TableView<Transaction>         transactionsTable;
    @FXML private TableColumn<Transaction, String>  colDate;
    @FXML private TableColumn<Transaction, Void>    colType;
    @FXML private TableColumn<Transaction, String>  colAction;
    @FXML private TableColumn<Transaction, Integer> colQuantite;
    @FXML private TableColumn<Transaction, Double>  colPrixUnitaire;
    @FXML private TableColumn<Transaction, Double>  colMontantTotal;
    @FXML private TableColumn<Transaction, Void>    colGainRealise;
    @FXML private TableColumn<Transaction, Double>  colPMASnapshot;

    @FXML private Label                          lblStatus;

    // ── Services & state ─────────────────────────────────────────────────
    private final ServiceTransaction serviceTransaction = new ServiceTransaction();
    private ObservableList<Transaction> allTransactions = FXCollections.observableArrayList();

    private static final DateTimeFormatter FMT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private StackPane contentArea;

    public void setContentArea(StackPane contentArea) {
        this.contentArea = contentArea;
    }
    // ── Lifecycle ────────────────────────────────────────────────────────
    @FXML
    private void initialize() {
        setupFilters();
        setupColumns();
        loadTransactions();
    }
    @FXML
    private void openBuyDialog() {
        openTransactionDialog(true);
    }

    @FXML
    private void openSellDialog() {
        openTransactionDialog(false);
    }

    @FXML
    private void onImporterJournal() {
        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/ImportJournalTransactions.fxml"));
            Node page = loader.load();
            ImportJournalTransactionsController ctrl = loader.getController();
            ctrl.setContentArea(contentArea);
            if (contentArea != null) contentArea.getChildren().setAll(page);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
    private void openTransactionDialog(boolean isBuy) {
        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/TransactionDialog.fxml"));
            Node page = loader.load();
            TransactionDialogController ctrl = loader.getController();
            ctrl.setMode(isBuy);
            ctrl.setContentArea(contentArea);
            ctrl.setOrigin("transactions");
            if (contentArea != null) {
                contentArea.getChildren().clear();
                contentArea.getChildren().add(page);
            }
        } catch (Exception e) {
            e.printStackTrace();
            System.err.println("openTransactionDialog error: " + e.getMessage());
        }
    }

    // ── Filters setup ────────────────────────────────────────────────────
    private void setupFilters() {
        cbTypeFilter.setItems(FXCollections.observableArrayList(
                "Tous", "Achat", "Vente"));
        cbTypeFilter.setValue("Tous");

        cbPeriodeFilter.setItems(FXCollections.observableArrayList(
                "Toute la période", "Aujourd'hui", "Cette semaine", "Ce mois"));
        cbPeriodeFilter.setValue("Toute la période");
    }

    // ── Column setup ─────────────────────────────────────────────────────
    private void setupColumns() {

        // Date
        colDate.setCellValueFactory(data -> {
            LocalDateTime d = data.getValue().getDateTransaction();
            return new SimpleStringProperty(d != null ? d.format(FMT) : "");
        });

        // Type — badge vert/rouge
        colType.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); return; }
                Transaction t = getTableView().getItems().get(getIndex());
                Label badge = new Label(t.isAchat() ? "Achat" : "Vente");
                badge.setStyle(t.isAchat()
                        ? "-fx-background-color:#dcfce7;-fx-text-fill:#166534;-fx-background-radius:20;-fx-padding:3 10;-fx-font-size:11px;-fx-font-weight:700;"
                        : "-fx-background-color:#fee2e2;-fx-text-fill:#991b1b;-fx-background-radius:20;-fx-padding:3 10;-fx-font-size:11px;-fx-font-weight:700;");
                setGraphic(badge);
                setAlignment(Pos.CENTER);
            }
        });

        // Action — "SYMBOLE — Nom"
        colAction.setCellValueFactory(data -> {
            Transaction t = data.getValue();
            if (t.getAction() == null) return new SimpleStringProperty("");
            return new SimpleStringProperty(
                    t.getAction().getSymbole() + "  —  " + t.getAction().getNom());
        });

        // Quantité
        colQuantite.setCellValueFactory(new PropertyValueFactory<>("quantite"));
        colQuantite.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Integer v, boolean empty) {
                super.updateItem(v, empty);
                setText(empty || v == null ? null : FormatUtil.entier(v));
                setAlignment(Pos.CENTER);
            }
        });

        // Prix unitaire
        colPrixUnitaire.setCellValueFactory(new PropertyValueFactory<>("prixUnitaire"));
        colPrixUnitaire.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Double v, boolean empty) {
                super.updateItem(v, empty);
                setText(empty || v == null ? null : FormatUtil.montant(v));
                setAlignment(Pos.CENTER_RIGHT);
            }
        });
        // Montant total
        colMontantTotal.setCellValueFactory(new PropertyValueFactory<>("montantTotal"));
        colMontantTotal.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Double v, boolean empty) {
                super.updateItem(v, empty);
                setText(empty || v == null ? null : FormatUtil.montant(v));
                setAlignment(Pos.CENTER_RIGHT);
            }
        });

        // Gain réalisé — null for achats, coloured for ventes
        colGainRealise.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); setText(null); return; }
                Transaction t = getTableView().getItems().get(getIndex());
                Double gain = t.getGainRealise();
                if (gain == null) {
                    Label dash = new Label("—");
                    dash.setStyle("-fx-text-fill:#9ca3af;");
                    setGraphic(dash);
                } else {
                    Label lbl = new Label(FormatUtil.montantSigne(gain));
                    lbl.setStyle(gain >= 0
                            ? "-fx-text-fill:#166534;-fx-font-weight:700;"
                            : "-fx-text-fill:#991b1b;-fx-font-weight:700;");
                    setGraphic(lbl);
                }
                setAlignment(Pos.CENTER_RIGHT);
            }
        });

        // PMA snapshot
        colPMASnapshot.setCellValueFactory(new PropertyValueFactory<>("prixMoyenAvant"));
        colPMASnapshot.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Double v, boolean empty) {
                super.updateItem(v, empty);
                setText(empty || v == null ? null : FormatUtil.montant(v));
                setAlignment(Pos.CENTER_RIGHT);
            }
        });
    }

    // ── Data loading ─────────────────────────────────────────────────────
    private void loadTransactions() {
        try {
            List<Transaction> liste = serviceTransaction.getAll();
            allTransactions = FXCollections.observableArrayList(liste);
            transactionsTable.setItems(allTransactions);
            updateSummaryCards(allTransactions);
            lblStatus.setText(FormatUtil.entier(liste.size()) + " transaction(s) trouvée(s)");
        } catch (SQLException e) {
            e.printStackTrace();
            lblStatus.setText("Erreur lors du chargement.");
        }
    }

    // ── Summary cards ─────────────────────────────────────────────────────
    private void updateSummaryCards(ObservableList<Transaction> list) {
        int    nb          = list.size();
        double totalAchete = list.stream()
                .filter(Transaction::isAchat)
                .mapToDouble(Transaction::getMontantTotal).sum();
        double totalVendu  = list.stream()
                .filter(Transaction::isVente)
                .mapToDouble(Transaction::getMontantTotal).sum();
        double gain        = list.stream()
                .filter(t -> t.getGainRealise() != null)
                .mapToDouble(Transaction::getGainRealise).sum();

        lblNbTransactions.setText(FormatUtil.entier(nb));
        lblTotalAchete.setText(FormatUtil.montant(totalAchete));
        lblTotalVendu.setText(FormatUtil.montant(totalVendu));
        lblGainRealise.setText(FormatUtil.montantSigne(gain));
        lblGainRealise.setStyle(gain >= 0
                ? "-fx-text-fill:#166534;-fx-font-size:22px;-fx-font-weight:700;"
                : "-fx-text-fill:#991b1b;-fx-font-size:22px;-fx-font-weight:700;");
    }

    // ── Filter & Search ───────────────────────────────────────────────────
    @FXML
    private void onSearch() {
        applyFilters();
    }

    @FXML
    private void onFilter() {
        applyFilters();
    }

    @FXML
    private void onReset() {
        searchField.clear();
        cbTypeFilter.setValue("Tous");
        cbPeriodeFilter.setValue("Toute la période");
        transactionsTable.setItems(allTransactions);
        updateSummaryCards(allTransactions);
        lblStatus.setText(FormatUtil.entier(allTransactions.size()) + " transaction(s) trouvée(s)");
    }

    private void applyFilters() {
        String  keyword = searchField.getText().trim().toLowerCase();
        String  type    = cbTypeFilter.getValue();
        String  periode = cbPeriodeFilter.getValue();
        LocalDate today = LocalDate.now();

        ObservableList<Transaction> filtered = allTransactions.filtered(t -> {

            // ── keyword filter ──
            if (!keyword.isBlank()) {
                String symbole = t.getAction() != null ? t.getAction().getSymbole().toLowerCase() : "";
                String nom     = t.getAction() != null ? t.getAction().getNom().toLowerCase()     : "";
                if (!symbole.contains(keyword) && !nom.contains(keyword)) return false;
            }

            // ── type filter ──
            if (type != null && !type.equals("Tous")) {
                boolean wantAchat = type.equals("Achat");
                if (wantAchat != t.isAchat()) return false;
            }

            // ── période filter ──
            if (periode != null && !periode.equals("Toute la période")) {
                LocalDate dateT = t.getDateTransaction().toLocalDate();
                switch (periode) {
                    case "Aujourd'hui"   -> { if (!dateT.isEqual(today)) return false; }
                    case "Cette semaine" -> { if (dateT.isBefore(today.minusDays(7))) return false; }
                    case "Ce mois"       -> { if (dateT.getMonth() != today.getMonth()
                            || dateT.getYear() != today.getYear()) return false; }
                }
            }

            return true;
        });

        transactionsTable.setItems(filtered);
        updateSummaryCards(filtered);
        lblStatus.setText(FormatUtil.entier(filtered.size()) + " transaction(s) trouvée(s)");
    }


}