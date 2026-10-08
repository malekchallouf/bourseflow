package Controller;

import Services.ServiceExportCSV;
import Services.ServiceImportCSV;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

public class ImportExportController {
    @FXML
    private HBox boxDateRange;
    // ── Import ────────────────────────────────────────────────────────────
    @FXML private TextField   tfCheminImport;
    @FXML private CheckBox    cbCreerActions;
    @FXML private Button      btnImporter;
    @FXML private ProgressBar progressImport;
    @FXML private VBox        boxResultatImport;
    @FXML private Label       lblResultatImport;
    @FXML private TextArea    taDetailsImport;
    @FXML private Label       lblErreurImport;

    private StackPane contentArea;
    // ── Export ────────────────────────────────────────────────────────────
    @FXML private TextField   tfDossierExport;
    @FXML private RadioButton rbExportPortefeuille;
    @FXML private RadioButton rbExportTransactions;
    @FXML private RadioButton rbExportComplet;
    @FXML private DatePicker  dpDebut;
    @FXML private DatePicker  dpFin;
    @FXML private Button      btnExporter;
    @FXML private Label       lblResultatExport;
    @FXML private Label       lblErreurExport;

    private final ServiceImportCSV serviceImport = new ServiceImportCSV();
    private final ServiceExportCSV serviceExport = new ServiceExportCSV();

    private File importFile;
    private File exportDir;

    @FXML
    private void initialize() {
        dpDebut.setValue(LocalDate.now().withDayOfYear(1));
        dpFin.setValue(LocalDate.now());

        // Masquer plage de dates si pas export transactions
        boxDateRange.setVisible(false);
        boxDateRange.setManaged(false);

        rbExportTransactions.selectedProperty().addListener((obs, old, val) -> {
            boxDateRange.setVisible(val);
            boxDateRange.setManaged(val);
        });
    }

    public void setContentArea(StackPane contentArea) {
        this.contentArea = contentArea;
    }
    @FXML
    private void onRetour() {
        retourPortefeuille();
    }

    private void retourPortefeuille() {
        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/Portefeuille.fxml"));
            Node page = loader.load();
            PortefeuilleController ctrl = loader.getController();
            ctrl.setContentArea(contentArea);
            if (contentArea != null) contentArea.getChildren().setAll(page);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
    // ── Import ────────────────────────────────────────────────────────────

    @FXML
    private void onParcourirImport() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Sélectionner le fichier CSV du portefeuille");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("CSV", "*.csv", "*.CSV"));
        Stage stage = (Stage) tfCheminImport.getScene().getWindow();
        File f = chooser.showOpenDialog(stage);
        if (f != null) {
            importFile = f;
            tfCheminImport.setText(f.getAbsolutePath());
            lblErreurImport.setText("");
            boxResultatImport.setVisible(false);
        }
    }

    @FXML
    private void onImporter() {
        if (importFile == null || !importFile.exists()) {
            lblErreurImport.setText("Veuillez sélectionner un fichier CSV.");
            return;
        }

        btnImporter.setDisable(true);
        progressImport.setVisible(true);
        progressImport.setProgress(-1);
        lblErreurImport.setText("");
        boxResultatImport.setVisible(false);

        boolean creerActions = cbCreerActions.isSelected();

        Task<ServiceImportCSV.ImportResult> task = new Task<>() {
            @Override
            protected ServiceImportCSV.ImportResult call() throws Exception {
                return serviceImport.importerPortefeuille(importFile, creerActions);
            }
        };

        task.setOnSucceeded(e -> {
            progressImport.setVisible(false);
            btnImporter.setDisable(false);
            ServiceImportCSV.ImportResult result = task.getValue();

            boxResultatImport.setVisible(true);
            lblResultatImport.setText(result.toString());

            StringBuilder sb = new StringBuilder();
            for (String d : result.details) sb.append(d).append("\n");
            if (!result.erreurs.isEmpty()) {
                sb.append("\n── Erreurs ──\n");
                for (String err : result.erreurs) sb.append(err).append("\n");
            }
            taDetailsImport.setText(sb.toString());

            lblResultatImport.setStyle(result.erreurs.isEmpty()
                    ? "-fx-text-fill:#166534;-fx-font-weight:700;"
                    : "-fx-text-fill:#854d0e;-fx-font-weight:700;");
        });

        task.setOnFailed(e -> {
            progressImport.setVisible(false);
            btnImporter.setDisable(false);
            lblErreurImport.setText("Erreur : " + task.getException().getMessage());
            task.getException().printStackTrace();
        });

        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    // ── Export ────────────────────────────────────────────────────────────

    @FXML
    private void onParcourirExport() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Sélectionner le dossier d'export");
        Stage stage = (Stage) tfDossierExport.getScene().getWindow();
        File f = chooser.showDialog(stage);
        if (f != null) {
            exportDir = f;
            tfDossierExport.setText(f.getAbsolutePath());
            lblErreurExport.setText("");
        }
    }

    @FXML
    private void onExporter() {
        if (exportDir == null || !exportDir.exists()) {
            lblErreurExport.setText("Veuillez sélectionner un dossier.");
            return;
        }

        btnExporter.setDisable(true);
        lblErreurExport.setText("");
        lblResultatExport.setText("Export en cours...");

        Task<String> task = new Task<>() {
            @Override
            protected String call() throws Exception {
                String date = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));

                if (rbExportPortefeuille.isSelected()) {
                    File f = new File(exportDir, "portefeuille_" + date + ".csv");
                    serviceExport.exporterPortefeuille(f);
                    return "Portefeuille exporté → " + f.getName();

                } else if (rbExportTransactions.isSelected()) {
                    File f = new File(exportDir, "transactions_" + date + ".csv");
                    LocalDate debut = dpDebut.getValue();
                    LocalDate fin   = dpFin.getValue();
                    serviceExport.exporterTransactions(f, debut, fin);
                    return "Transactions exportées → " + f.getName();

                } else {
                    // Export complet
                    File dossier = new File(exportDir, "bourseflow_backup_" + date);
                    serviceExport.exporterComplet(dossier);
                    return "Backup complet exporté → " + dossier.getName() + "/";
                }
            }
        };

        task.setOnSucceeded(e -> {
            btnExporter.setDisable(false);
            lblResultatExport.setText("✓ " + task.getValue());
            lblResultatExport.setStyle("-fx-text-fill:#166534;-fx-font-weight:700;");
        });

        task.setOnFailed(e -> {
            btnExporter.setDisable(false);
            lblErreurExport.setText("Erreur : " + task.getException().getMessage());
            task.getException().printStackTrace();
        });

        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }
}