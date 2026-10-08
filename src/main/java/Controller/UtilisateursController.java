package Controller;

import Entities.Utilisateur;
import Services.ServiceUtilisateur;
import Utils.PasswordUtil;
import Utils.SessionManager;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.time.format.DateTimeFormatter;
import java.util.List;

public class UtilisateursController {

    @FXML private TextField                    searchField;
    @FXML private ComboBox<String>              cbRoleFilter;
    @FXML private TableView<Utilisateur>        utilisateursTable;
    @FXML private TableColumn<Utilisateur, Void>   colNomComplet;
    @FXML private TableColumn<Utilisateur, String> colNomUtilisateur;
    @FXML private TableColumn<Utilisateur, Void>   colRole;
    @FXML private TableColumn<Utilisateur, Void>   colStatut;
    @FXML private TableColumn<Utilisateur, Void>   colDerniereConnexion;
    @FXML private TableColumn<Utilisateur, Void>   colActions;
    @FXML private Label                         lblStatus;

    private final ServiceUtilisateur serviceUtilisateur = new ServiceUtilisateur();
    private ObservableList<Utilisateur> allUsers = FXCollections.observableArrayList();

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    @FXML
    private void initialize() {
        cbRoleFilter.setItems(FXCollections.observableArrayList("Tous", "admin", "agent", "visiteur"));
        cbRoleFilter.setValue("Tous");
        cbRoleFilter.setOnAction(e -> applyFilter());

        setupColumns();
        loadUsers();
    }

    private void setupColumns() {
        colNomComplet.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setText(null); return; }
                Utilisateur u = getTableView().getItems().get(getIndex());
                setText(u.getNomComplet());
                setStyle("-fx-font-weight:700;-fx-text-fill:#111827;");
            }
        });

        colNomUtilisateur.setCellValueFactory(new PropertyValueFactory<>("nomUtilisateur"));
        colNomUtilisateur.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                setText(empty ? null : v);
                setStyle("-fx-font-family:monospace;-fx-font-size:12px;-fx-text-fill:#6b7280;");
            }
        });

        colRole.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); return; }
                Utilisateur u = getTableView().getItems().get(getIndex());
                Label badge = new Label(capitalize(u.getRole()));
                String style = switch (u.getRole() == null ? "" : u.getRole().toLowerCase()) {
                    case "admin"    -> "-fx-background-color:#fee2e2;-fx-text-fill:#991b1b;";
                    case "agent"    -> "-fx-background-color:#dbeafe;-fx-text-fill:#1e40af;";
                    case "visiteur" -> "-fx-background-color:#f3f4f6;-fx-text-fill:#374151;";
                    default -> "-fx-background-color:#f3f4f6;-fx-text-fill:#374151;";
                };
                badge.setStyle(style + "-fx-background-radius:20;-fx-padding:3 10;-fx-font-size:11px;-fx-font-weight:700;");
                setGraphic(badge);
                setAlignment(Pos.CENTER);
            }
        });

        colStatut.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); return; }
                Utilisateur u = getTableView().getItems().get(getIndex());
                Label badge = new Label(u.isActif() ? "● Actif" : "Inactif");
                badge.setStyle(u.isActif()
                        ? "-fx-background-color:#dcfce7;-fx-text-fill:#166534;-fx-background-radius:20;-fx-padding:3 10;-fx-font-size:11px;-fx-font-weight:700;"
                        : "-fx-background-color:#f3f4f6;-fx-text-fill:#9ca3af;-fx-background-radius:20;-fx-padding:3 10;-fx-font-size:11px;-fx-font-weight:700;");
                setGraphic(badge);
                setAlignment(Pos.CENTER);
            }
        });

        colDerniereConnexion.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setText(null); return; }
                Utilisateur u = getTableView().getItems().get(getIndex());
                setText(u.getDerniereConnexion() != null
                        ? u.getDerniereConnexion().format(FMT) : "Jamais connecté");
                setStyle("-fx-font-size:12px;-fx-text-fill:#9ca3af;");
            }
        });

        colActions.setCellFactory(col -> new TableCell<>() {
            private final Button btnEdit       = new Button("Modifier");
            private final Button btnDesactiver = new Button();
            private final Button btnDelete     = new Button("🗑 Supprimer");
            private final HBox   box           = new HBox(6, btnEdit, btnDesactiver, btnDelete);
            {
                box.setAlignment(Pos.CENTER);
                btnEdit.setStyle("-fx-background-color:#dbeafe;-fx-text-fill:#1e40af;-fx-font-size:11px;-fx-font-weight:700;-fx-background-radius:6;-fx-cursor:hand;-fx-padding:4 10;");
                btnDelete.setStyle("-fx-background-color:#fee2e2;-fx-text-fill:#991b1b;-fx-font-size:11px;-fx-font-weight:700;-fx-background-radius:6;-fx-cursor:hand;-fx-padding:4 10;");

                btnEdit.setOnAction(e -> openEditDialog(getTableView().getItems().get(getIndex())));
                btnDesactiver.setOnAction(e -> toggleActif(getTableView().getItems().get(getIndex())));
                btnDelete.setOnAction(e -> confirmDelete(getTableView().getItems().get(getIndex())));
            }
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setGraphic(null); return; }
                Utilisateur u = getTableView().getItems().get(getIndex());

                boolean estSoiMeme = SessionManager.getUtilisateurConnecte() != null
                        && SessionManager.getUtilisateurConnecte().getId() == u.getId();

                if (u.isActif()) {
                    btnDesactiver.setText("⏸ Désactiver");
                    btnDesactiver.setStyle("-fx-background-color:#fef9c3;-fx-text-fill:#854d0e;-fx-font-size:11px;-fx-font-weight:700;-fx-background-radius:6;-fx-cursor:hand;-fx-padding:4 8;");
                } else {
                    btnDesactiver.setText("▶ Activer");
                    btnDesactiver.setStyle("-fx-background-color:#dcfce7;-fx-text-fill:#166534;-fx-font-size:11px;-fx-font-weight:700;-fx-background-radius:6;-fx-cursor:hand;-fx-padding:4 8;");
                }

                // Un admin ne peut pas se désactiver/supprimer lui-même —
                // évite de se retrouver bloqué hors de l'app sans autre admin.
                btnDesactiver.setDisable(estSoiMeme);
                btnDelete.setDisable(estSoiMeme);

                setGraphic(box);
            }
        });
    }

    private void loadUsers() {
        try {
            List<Utilisateur> liste = serviceUtilisateur.getAll();
            allUsers = FXCollections.observableArrayList(liste);
            utilisateursTable.setItems(allUsers);
            lblStatus.setText(liste.size() + " utilisateur(s)");
        } catch (SQLException e) {
            e.printStackTrace();
            lblStatus.setText("Erreur lors du chargement.");
        }
    }

    @FXML
    private void onSearch() { applyFilter(); }

    private void applyFilter() {
        String keyword = searchField.getText().trim().toLowerCase();
        String role = cbRoleFilter.getValue();

        List<Utilisateur> filtered = allUsers.stream().filter(u -> {
            if (!keyword.isBlank()) {
                String nom = u.getNomComplet().toLowerCase();
                String login = u.getNomUtilisateur() != null ? u.getNomUtilisateur().toLowerCase() : "";
                if (!nom.contains(keyword) && !login.contains(keyword)) return false;
            }
            if (role != null && !role.equals("Tous")) {
                if (u.getRole() == null || !u.getRole().equalsIgnoreCase(role)) return false;
            }
            return true;
        }).toList();

        utilisateursTable.setItems(FXCollections.observableArrayList(filtered));
        lblStatus.setText(filtered.size() + " utilisateur(s)");
    }

    private void toggleActif(Utilisateur u) {
        try {
            u.setActif(!u.isActif());
            serviceUtilisateur.update(u);
            utilisateursTable.refresh();
            lblStatus.setText(u.getNomComplet() + (u.isActif() ? " activé." : " désactivé."));
        } catch (SQLException e) {
            e.printStackTrace();
            lblStatus.setText("Erreur : " + e.getMessage());
        }
    }

    private void confirmDelete(Utilisateur u) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Confirmer la suppression");
        alert.setHeaderText("Supprimer " + u.getNomComplet() + " (" + u.getNomUtilisateur() + ") ?");
        alert.setContentText("Cette action est définitive. Les transactions déjà enregistrées "
                + "par cet utilisateur resteront tracées, mais son compte ne sera plus accessible.");

        ButtonType btnSupprimer = new ButtonType("Supprimer définitivement", ButtonBar.ButtonData.OK_DONE);
        ButtonType btnAnnuler = new ButtonType("Annuler", ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().setAll(btnSupprimer, btnAnnuler);

        alert.showAndWait().ifPresent(result -> {
            if (result == btnSupprimer) {
                try {
                    serviceUtilisateur.delete(u);
                    loadUsers();
                    lblStatus.setText(u.getNomComplet() + " supprimé.");
                } catch (SQLException e) {
                    e.printStackTrace();
                    lblStatus.setText("Erreur suppression : " + e.getMessage()
                            + " (probablement des transactions liées à cet utilisateur — "
                            + "désactivez-le plutôt que de le supprimer).");
                }
            }
        });
    }

    // ── Édition ───────────────────────────────────────────────────────────

    private void openEditDialog(Utilisateur u) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("Modifier — " + u.getNomComplet());
        dialog.initOwner(utilisateursTable.getScene().getWindow());

        DialogPane pane = dialog.getDialogPane();
        pane.getButtonTypes().add(ButtonType.CANCEL);
        pane.setStyle("-fx-background-color:white;");

        VBox content = new VBox(14);
        content.setStyle("-fx-padding:10 4 4 4;");
        content.setPrefWidth(360);

        TextField tfPrenom = new TextField(u.getPrenom());
        TextField tfNom    = new TextField(u.getNom());
        TextField tfLogin  = new TextField(u.getNomUtilisateur());
        PasswordField tfNouveauMdp = new PasswordField();
        tfNouveauMdp.setPromptText("Laisser vide pour ne pas changer");
        ComboBox<String> cbRole = new ComboBox<>(FXCollections.observableArrayList("admin", "agent", "visiteur"));
        cbRole.setValue(u.getRole());

        String champStyle = "-fx-background-color:#f9fafb;-fx-border-color:#e5e7eb;" +
                "-fx-border-radius:8;-fx-background-radius:8;-fx-padding:0 10;-fx-font-size:13px;";
        for (TextField tf : new TextField[]{tfPrenom, tfNom, tfLogin}) {
            tf.setPrefHeight(38);
            tf.setStyle(champStyle);
        }
        tfNouveauMdp.setPrefHeight(38);
        tfNouveauMdp.setStyle(champStyle);
        cbRole.setPrefHeight(38);
        cbRole.setMaxWidth(Double.MAX_VALUE);

        Label lblErr = new Label("");
        lblErr.setStyle("-fx-text-fill:#dc2626;-fx-font-size:11px;");
        lblErr.setWrapText(true);

        Button btnEnregistrer = new Button("Enregistrer");
        btnEnregistrer.setStyle("-fx-background-color:#1b5e20;-fx-text-fill:white;-fx-font-size:12px;" +
                "-fx-font-weight:700;-fx-background-radius:8;-fx-cursor:hand;-fx-padding:8 16;");

        btnEnregistrer.setOnAction(e -> {
            String prenom = tfPrenom.getText().trim();
            String nom    = tfNom.getText().trim();
            String login  = tfLogin.getText().trim();
            String role   = cbRole.getValue();

            if (prenom.isBlank() || nom.isBlank() || login.isBlank() || role == null) {
                lblErr.setText("Tous les champs (sauf mot de passe) sont obligatoires.");
                return;
            }

            u.setPrenom(prenom);
            u.setNom(nom);
            u.setNomUtilisateur(login);
            u.setRole(role);
            if (!tfNouveauMdp.getText().isBlank()) {
                u.setMotDePasseHash(PasswordUtil.hash(tfNouveauMdp.getText()));
            }

            try {
                serviceUtilisateur.update(u);
                utilisateursTable.refresh();
                dialog.close();
                lblStatus.setText(u.getNomComplet() + " mis à jour.");
            } catch (SQLException ex) {
                if (ex.getMessage() != null && ex.getMessage().contains("Duplicate")) {
                    lblErr.setText("Ce nom d'utilisateur est déjà pris.");
                } else {
                    lblErr.setText("Erreur : " + ex.getMessage());
                }
            }
        });

        content.getChildren().addAll(
                labelPour("Prénom"), tfPrenom,
                labelPour("Nom"), tfNom,
                labelPour("Identifiant"), tfLogin,
                labelPour("Nouveau mot de passe"), tfNouveauMdp,
                labelPour("Rôle"), cbRole,
                lblErr, btnEnregistrer
        );
        pane.setContent(content);
        dialog.showAndWait();
    }

    private Label labelPour(String texte) {
        Label l = new Label(texte);
        l.setStyle("-fx-font-weight:700;-fx-font-size:12px;-fx-text-fill:#374151;");
        return l;
    }

    private String capitalize(String s) {
        if (s == null || s.isBlank()) return "";
        return s.substring(0, 1).toUpperCase() + s.substring(1).toLowerCase();
    }
}