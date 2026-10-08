package Controller;

import Services.ServiceImportJournalTransactions;
import Utils.SessionManager;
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

public class ImportJournalTransactionsController {
    private StackPane contentArea;
    @FXML private TextField   tfCheminFichier;
    @FXML private Button      btnImporter;
    @FXML private ProgressBar progressBar;
    @FXML private VBox        boxResultat;
    @FXML private Label       lblResultat;
    @FXML private TextArea    taDetails;
    @FXML private Label       lblErreur;

    private File fichier;
    private final ServiceImportJournalTransactions serviceImport = new ServiceImportJournalTransactions();

    public void setContentArea(StackPane contentArea) {
        this.contentArea = contentArea;
    }

    @FXML
    private void onRetour() {
        retourTransactions();
    }

    private void retourTransactions() {
        try {
            FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/Transactions.fxml"));
            Node page = loader.load();
            TransactionsController ctrl = loader.getController();
            ctrl.setContentArea(contentArea);
            if (contentArea != null) contentArea.getChildren().setAll(page);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @FXML
    private void onParcourir() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Sélectionner le journal de transactions (Avis d'Opéré)");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Fichiers Excel", "*.xls", "*.xlsx"));

        Stage stage = (Stage) tfCheminFichier.getScene().getWindow();
        File selected = chooser.showOpenDialog(stage);

        if (selected != null) {
            fichier = selected;
            tfCheminFichier.setText(selected.getAbsolutePath());
            lblErreur.setText("");
            boxResultat.setVisible(false);
        }
    }

    @FXML
    private void onImporter() {
        lblErreur.setText("");
        boxResultat.setVisible(false);

        if (fichier == null || !fichier.exists()) {
            lblErreur.setText("Veuillez sélectionner un fichier.");
            return;
        }

        btnImporter.setDisable(true);
        progressBar.setVisible(true);
        progressBar.setProgress(-1);

        int userId = SessionManager.getUtilisateurConnecte().getId();

        Task<ServiceImportJournalTransactions.ImportResult> task = new Task<>() {
            @Override
            protected ServiceImportJournalTransactions.ImportResult call() throws Exception {
                return serviceImport.importerJournal(fichier, userId);
            }
        };

        task.setOnSucceeded(e -> {
            progressBar.setVisible(false);
            btnImporter.setDisable(false);

            ServiceImportJournalTransactions.ImportResult result = task.getValue();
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
        Stage stage = (Stage) tfCheminFichier.getScene().getWindow();
        stage.close();
    }

    @FXML
    private void onDiagnostiquer() {
        if (fichier == null || !fichier.exists()) {
            lblErreur.setText("Sélectionnez d'abord un fichier.");
            return;
        }
        StringBuilder diagnostic = new StringBuilder();
        try {
            String[] cellules;
            try (org.apache.poi.hssf.extractor.OldExcelExtractor extractor =
                         new org.apache.poi.hssf.extractor.OldExcelExtractor(fichier)) {
                String texte = extractor.getText();
                cellules = texte.split("\r?\n");

                diagnostic.append("Nombre total de cellules (lignes) : ").append(cellules.length).append("\n\n");

                // Compte les blocs d'en-tete detectes
                java.util.regex.Pattern blocPattern = java.util.regex.Pattern.compile(
                        "en bourse du\\s+(\\d{1,2}/\\d{1,2}/\\d{4}).*Op[ée]rations\\s+d[e']\\s*(achat|vente)",
                        java.util.regex.Pattern.CASE_INSENSITIVE);
                int nbBlocsDetectes = 0;
                for (String c : cellules) {
                    if (blocPattern.matcher(c).find()) nbBlocsDetectes++;
                }
                diagnostic.append("Blocs en-tete detectes (avec pattern actuel) : ").append(nbBlocsDetectes).append("\n");

                // Compte les cellules "candidates titre" (non numeriques, non vides)
                int candidatsTitre = 0;
                int candidatsAvecQteCoursValides = 0;
                for (int i = 0; i < cellules.length; i++) {
                    String cell = cellules[i].trim();
                    if (cell.isBlank()) continue;
                    boolean estNum = false;
                    try {
                        Double.parseDouble(cell.replace(',', '.'));
                        estNum = true;
                    } catch (Exception ignored) {
                    }
                    if (estNum) continue;
                    candidatsTitre++;
                    if (i + 2 < cellules.length) {
                        try {
                            Double.parseDouble(cellules[i + 1].trim().replace(',', '.'));
                            Double.parseDouble(cellules[i + 2].trim().replace(',', '.'));
                            candidatsAvecQteCoursValides++;
                        } catch (Exception ignored) {
                        }
                    }
                }
                diagnostic.append("Cellules candidates 'titre' (non numeriques) : ").append(candidatsTitre).append("\n");
                diagnostic.append("...dont suivies de 2 nombres valides : ").append(candidatsAvecQteCoursValides).append("\n\n");

                // Affiche la LONGUEUR de chaque cellule des 20 premieres (pas le contenu)
                diagnostic.append("Longueurs des 20 premieres cellules : ");
                for (int i = 0; i < Math.min(20, cellules.length); i++) {
                    diagnostic.append(cellules[i].trim().length()).append(" ");
                }
                diagnostic.append("\n\n");

                // Position des cellules contenant une date (sans afficher la date)
                java.util.regex.Pattern datePattern = java.util.regex.Pattern.compile("\\d{1,2}/\\d{1,2}/\\d{4}");
                diagnostic.append("Index des cellules contenant une date : ");
                for (int i = 0; i < cellules.length; i++) {
                    if (datePattern.matcher(cellules[i]).find()) diagnostic.append(i).append(" ");
                }
                diagnostic.append("\n");

            }
            // Cellules qui semblent numeriques (chiffres + separateurs) mais qui
// echouent au parse — on identifie UNIQUEMENT les caracteres de
// separation utilises (espace, espace insecable, virgule...), jamais
// les chiffres eux-memes, pour ne pas exposer de montants reels.
            java.util.Set<Character> separateursTrouves = new java.util.TreeSet<>();
            int cellulesNumeriquesAvecSeparateur = 0;
            for (String c : cellules) {
                String t = c.trim();
                if (t.isBlank()) continue;
                if (t.matches("^[\\d\\s.,'\u00A0\u202F]+$") && !t.matches("^\\d+$")) {
                    cellulesNumeriquesAvecSeparateur++;
                    for (char ch : t.toCharArray()) {
                        if (!Character.isDigit(ch)) separateursTrouves.add(ch);
                    }
                }
            }
            diagnostic.append("Cellules numeriques avec separateur non-standard : ")
                    .append(cellulesNumeriquesAvecSeparateur).append("\n");
            diagnostic.append("Caracteres separateurs trouves (codes Unicode) : ");
            for (char ch : separateursTrouves) {
                diagnostic.append("[U+").append(String.format("%04X", (int) ch)).append("] ");
            }
            diagnostic.append("\n\n");

// Pour les cellules qui echouent MEME apres avoir enleve tous les
// caracteres non-numeriques evidents — verifie s'il reste un probleme
// structurel (ex: plusieurs points, notation scientifique...)
            int echecsMemeApresNettoyage = 0;
            for (String c : cellules) {
                String t = c.trim();
                if (t.isBlank() || t.matches("^\\d+$")) continue; // deja des entiers purs, ignore
                String nettoye = t.replaceAll("[\\s\u00A0\u202F]", "").replace(',', '.');
                try {
                    Double.parseDouble(nettoye);
                } catch (Exception e) {
                    echecsMemeApresNettoyage++;
                }
            }
            diagnostic.append("Cellules non-vides echouant meme apres nettoyage espaces/virgule : ")
                    .append(echecsMemeApresNettoyage).append(" sur ").append(cellules.length).append("\n");
            taDetails.setText(diagnostic.toString());
            boxResultat.setVisible(true);
            System.out.println("[DIAGNOSTIC]\n" + diagnostic);
        } catch (Exception e) {
            lblErreur.setText("Erreur diagnostic : " + e.getMessage());
            e.printStackTrace();
        }
    }
}