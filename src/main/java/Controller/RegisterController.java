package Controller;



import Entities.Utilisateur;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import Services.ServiceUtilisateur;
import Utils.PasswordUtil;
import Utils.SceneUtil;

import java.sql.SQLException;

public class RegisterController {

    @FXML private TextField     prenomTf;
    @FXML private TextField     nomTf;
    @FXML private TextField     nomUtilisateurTf;
    @FXML private PasswordField motDePasseTf;
    @FXML private PasswordField confirmMotDePasseTf;
    @FXML private ComboBox<String> roleCombo;
    @FXML private Label         messageLabel;

    private final ServiceUtilisateur serviceUtilisateur = new ServiceUtilisateur();

    @FXML
    private void initialize() {
        roleCombo.setItems(FXCollections.observableArrayList(
                "agent", "superviseur", "admin"
        ));
        roleCombo.setValue("agent");
    }

    @FXML
    private void saveUser(ActionEvent event) {
        String prenom        = safe(prenomTf.getText());
        String nom           = safe(nomTf.getText());
        String nomUtilisateur = safe(nomUtilisateurTf.getText());
        String motDePasse    = safe(motDePasseTf.getText());
        String confirm       = safe(confirmMotDePasseTf.getText());
        String role          = roleCombo.getValue();

        if (prenom.isBlank() || nom.isBlank() ||
                nomUtilisateur.isBlank() || motDePasse.isBlank()) {
            messageLabel.setText("Veuillez remplir tous les champs.");
            messageLabel.setVisible(true);
            messageLabel.setManaged(true);
            return;
        }

        if (motDePasse.length() < 6) {
            messageLabel.setText("Le mot de passe doit contenir au moins 6 caractères.");
            messageLabel.setVisible(true);
            messageLabel.setManaged(true);
            return;
        }

        if (!motDePasse.equals(confirm)) {
            messageLabel.setText("Les mots de passe ne correspondent pas.");
            messageLabel.setVisible(true);
            messageLabel.setManaged(true);
            return;
        }

        try {
            Utilisateur utilisateur = new Utilisateur(
                    nomUtilisateur,
                    PasswordUtil.hash(motDePasse),
                    nom,
                    prenom,
                    role
            );

            long id = serviceUtilisateur.add(utilisateur);

            if (id > 0) {
                showAlert(Alert.AlertType.INFORMATION,
                        "Compte créé",
                        "Le compte « " + nomUtilisateur + " » a été créé avec succès.");
                SceneUtil.switchScene(event, "/auth/Login.fxml", "Rabih — Connexion");
            } else {
                messageLabel.setText("Erreur lors de la création du compte.");
                messageLabel.setVisible(true);
                messageLabel.setManaged(true);
            }

        } catch (SQLException e) {
            e.printStackTrace();
            if (e.getMessage() != null && e.getMessage().contains("Duplicate")) {
                messageLabel.setText("Ce nom d'utilisateur est déjà pris.");
            } else {
                messageLabel.setText("Erreur de base de données.");
            }
            messageLabel.setVisible(true);
            messageLabel.setManaged(true);
        } catch (Throwable t) {
            // Filet de securite temporaire — revele TOUTE erreur non prevue,
            // y compris les Error (NoClassDefFoundError, etc.) qui ne sont
            // meme pas des Exception et passeraient a travers un catch(Exception).
            t.printStackTrace();
            messageLabel.setText("Erreur inattendue : " + t.getClass().getSimpleName() + " — " + t.getMessage());
            messageLabel.setVisible(true);
            messageLabel.setManaged(true);
        }
    }

    @FXML
    private void navigateLogin(ActionEvent event) {
        SceneUtil.switchScene(event, "/auth/Login.fxml", "Rabih — Connexion");
    }

    // ── Helpers ──────────────────────────────────────────

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }

    private static void showAlert(Alert.AlertType type, String title, String msg) {
        Alert alert = new Alert(type);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(msg);
        alert.showAndWait();
    }
}
