package Controller;


import Entities.Utilisateur;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import Services.ServiceUtilisateur;
import Utils.PasswordUtil;
import Utils.SceneUtil;
import Utils.SessionManager;

import java.sql.SQLException;

public class LoginController {

    @FXML private TextField     nomUtilisateurTf;
    @FXML private PasswordField motDePasseTf;
    @FXML private Label         messageLabel;

    private final ServiceUtilisateur serviceUtilisateur = new ServiceUtilisateur();

    @FXML
    private void loginUser(ActionEvent event) {
        String nomUtilisateur = nomUtilisateurTf.getText() == null ? "" : nomUtilisateurTf.getText().trim();
        String motDePasse     = motDePasseTf.getText()     == null ? "" : motDePasseTf.getText();

        if (nomUtilisateur.isBlank() || motDePasse.isBlank()) {
            showError("Veuillez remplir tous les champs.");
            return;
        }

        try {
            String hash = PasswordUtil.hash(motDePasse);
            Utilisateur utilisateur = serviceUtilisateur.authenticate(nomUtilisateur, hash);

            if (utilisateur == null) {
                showError("Nom d'utilisateur ou mot de passe incorrect.");
                motDePasseTf.clear();
                return;
            }

            SessionManager.start(utilisateur);
            SceneUtil.switchScene(event, "/MainDashboard.fxml", "Rabih — Dashboard");

        } catch (SQLException e) {
            e.printStackTrace();
            showError("Erreur de base de données.");
        }
    }

    private void showError(String msg) {
        messageLabel.setText(msg);
        messageLabel.setVisible(true);
        messageLabel.setManaged(true);
    }
    @FXML
    private void navigateRegister(ActionEvent event) {
        SceneUtil.switchScene(event, "/auth/Register.fxml", "Rabih — Inscription");
    }
}