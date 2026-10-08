package Controller;

import Services.ServiceImportDividende;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.time.Year;

public class ImportDividendeController {
    private StackPane contentArea;
    @FXML private TextField  tfCheminPdf;
    @FXML private TextField  tfAnnee;
    @FXML private Button     btnImporter;
    @FXML private ProgressBar progressBar;
    @FXML private VBox       boxResultat;
    @FXML private Label      lblResultat;
    @FXML private TextArea   taDetails;
    @FXML private Label      lblErreur;

    private File pdfFile;
    private final ServiceImportDividende serviceImport = new ServiceImportDividende();

    @FXML
    private void initialize() {
        // Pré-remplir l'année de l'exercice (année précédente par défaut)
        tfAnnee.setText(String.valueOf(Year.now().getValue() - 1));
    }

    @FXML
    private void onRetour() {
        retourPortefeuille();
    }
    public void setContentArea(StackPane contentArea) {
        this.contentArea = contentArea;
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

    @FXML
    private void onParcourir() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Sélectionner le bulletin PDF Tunisie Clearing");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Fichiers PDF", "*.pdf"));

        Stage stage = (Stage) tfCheminPdf.getScene().getWindow();
        File selected = chooser.showOpenDialog(stage);

        if (selected != null) {
            pdfFile = selected;
            tfCheminPdf.setText(selected.getAbsolutePath());
            lblErreur.setText("");
            boxResultat.setVisible(false);
        }
    }

    @FXML
    private void onImporter() {
        lblErreur.setText("");
        boxResultat.setVisible(false);

        if (pdfFile == null || !pdfFile.exists()) {
            lblErreur.setText("Veuillez sélectionner un fichier PDF.");
            return;
        }

        int annee;
        try {
            annee = Integer.parseInt(tfAnnee.getText().trim());
            if (annee < 2000 || annee > 2100) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            lblErreur.setText("Année invalide. Entrez un nombre comme 2025.");
            return;
        }

        btnImporter.setDisable(true);
        progressBar.setVisible(true);
        progressBar.setProgress(-1); // indéterminé

        final int anneeFinale = annee;
        Task<ServiceImportDividende.ImportResult> task = new Task<>() {
            @Override
            protected ServiceImportDividende.ImportResult call() throws Exception {
                return serviceImport.importerBulletin(pdfFile, anneeFinale);
            }
        };

        task.setOnSucceeded(e -> {
            progressBar.setVisible(false);
            btnImporter.setDisable(false);

            ServiceImportDividende.ImportResult result = task.getValue();
            boxResultat.setVisible(true);

            lblResultat.setText(result.toString());
            lblResultat.setStyle(result.importes > 0
                    ? "-fx-font-size:13px;-fx-font-weight:700;-fx-text-fill:#166534;"
                    : "-fx-font-size:13px;-fx-font-weight:700;-fx-text-fill:#374151;");

            taDetails.setText(String.join("\n", result.details));
        });

        task.setOnFailed(e -> {
            progressBar.setVisible(false);
            btnImporter.setDisable(false);
            lblErreur.setText("Erreur : " + task.getException().getMessage());
            task.getException().printStackTrace();
        });

        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    @FXML
    private void onFermer() {
        Stage stage = (Stage) tfCheminPdf.getScene().getWindow();
        stage.close();
    }
}