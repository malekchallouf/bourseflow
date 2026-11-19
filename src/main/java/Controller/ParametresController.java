package Controller;

import Entities.Utilisateur;
import Services.ServiceDonnees;
import Services.ServiceDonnees.Sauvegarde;
import Services.ServiceProfil;
import Services.ServiceProfil.Profil;
import Utils.SessionManager;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Page « Paramètres » : une barre d'onglets en haut, un panneau par onglet.
 *   - Mon profil   : prénom, nom, identifiant de connexion
 *   - Mot de passe : changement avec vérification de l'actuel
 *   - Données et sauvegarde (admin) : sauvegarde, restauration, purge
 *   - À propos : version, base connectée, état de la base et d'ilboursa
 * Les prochains onglets (société, seuils d'alertes, sources…) s'ajoutent
 * dans le FXML et dans ouvrirOnglet().
 */
public class ParametresController {

    // ── Styles ─────────────────────────────────────
    private static final String POLICE = "-fx-font-family:'Segoe UI';";
    private static final String ONGLET = POLICE + "-fx-font-size:12px;-fx-font-weight:700;-fx-padding:7 16;"
            + "-fx-background-radius:8;-fx-cursor:hand;-fx-border-color:transparent;"
            + "-fx-focus-color:transparent;-fx-faint-focus-color:transparent;";
    private static final String ONGLET_ACTIF   = ONGLET + "-fx-background-color:#1E2A78;-fx-text-fill:white;";
    private static final String ONGLET_INACTIF = ONGLET + "-fx-background-color:transparent;-fx-text-fill:#5A6178;";
    private static final String CHAMP = POLICE + "-fx-font-size:12.5px;-fx-background-color:white;"
            + "-fx-background-radius:8;-fx-border-color:#DDE1EE;-fx-border-radius:8;-fx-padding:7 10;";
    private static final String CHAMP_LECTURE = POLICE + "-fx-font-size:12.5px;-fx-background-color:#F7F8FC;"
            + "-fx-background-radius:8;-fx-border-color:#EDEFF7;-fx-border-radius:8;-fx-padding:7 10;-fx-text-fill:#8B92AB;";
    private static final String CHAMP_ERREUR = CHAMP + "-fx-border-color:#DC2626;";
    private static final String BTN_PRINCIPAL = POLICE + "-fx-background-color:#1E2A78;-fx-text-fill:white;"
            + "-fx-font-size:12px;-fx-font-weight:700;-fx-background-radius:8;-fx-padding:8 16;-fx-cursor:hand;";
    private static final String BTN_SECONDAIRE = POLICE + "-fx-background-color:white;-fx-text-fill:#5A6178;"
            + "-fx-font-size:12px;-fx-font-weight:700;-fx-background-radius:8;-fx-padding:8 16;-fx-cursor:hand;"
            + "-fx-border-color:#DDE1EE;-fx-border-radius:8;";
    private static final DateTimeFormatter FMT_JOUR  = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);
    private static final DateTimeFormatter FMT_HEURE = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm");

    // ── Onglets ────────────────────────────────────
    @FXML private ToggleButton ongletProfil;
    @FXML private ToggleButton ongletMotDePasse;
    @FXML private VBox paneProfil;
    @FXML private VBox paneMotDePasse;
    @FXML private ToggleButton ongletDonnees;
    @FXML private VBox paneDonnees;
    @FXML private ToggleButton ongletAPropos;
    @FXML private VBox paneAPropos;

    // ── À propos ───────────────────────────────────
    /** À mettre à jour à chaque livraison. */
    public static final String VERSION = "1.0.0";
    @FXML private Label    lblVersion;
    @FXML private Button   btnVerifier;
    @FXML private javafx.scene.layout.GridPane grilleEtat;
    @FXML private javafx.scene.layout.GridPane grilleEnvironnement;
    private boolean verificationEnCours;

    // ── Mon profil ─────────────────────────────────
    @FXML private Label     lblInitiales;
    @FXML private Label     lblNomComplet;
    @FXML private Label     lblRoleBadge;
    @FXML private Label     lblDates;
    @FXML private TextField tfPrenom;
    @FXML private TextField tfNom;
    @FXML private TextField tfIdentifiant;
    @FXML private TextField tfRole;
    @FXML private Label     lblMessageProfil;
    @FXML private Button    btnAnnulerProfil;
    @FXML private Button    btnEnregistrerProfil;

    // ── Mot de passe ───────────────────────────────
    @FXML private PasswordField pfActuel;
    @FXML private PasswordField pfNouveau;
    @FXML private PasswordField pfConfirmation;
    @FXML private HBox   barreForce;
    @FXML private Label  lblForce;
    @FXML private VBox   boxRegles;
    @FXML private Label  lblMessageMdp;
    @FXML private Button btnEnregistrerMdp;

    // ── Données et sauvegarde ──────────────────────
    @FXML private Label  lblDerniere;
    @FXML private Label  lblDossier;
    @FXML private HBox   boxOutils;
    @FXML private Button btnSauvegarder;
    @FXML private Button btnRestaurer;
    @FXML private Label  lblMessageSauvegarde;
    @FXML private Label  lblNbActualites;
    @FXML private Button btnPurger;
    @FXML private Label  lblMessagePurge;

    private static final int JOURS_ACTUALITES = 90;
    private final ServiceDonnees serviceDonnees = new ServiceDonnees();
    private boolean operationEnCours;

    private final ServiceProfil service = new ServiceProfil();
    private final ToggleGroup groupeOnglets = new ToggleGroup();
    private Profil profil;
    private Runnable surProfilModifie = () -> {};

    /** Appelé par la coquille pour mettre à jour le nom affiché dans la barre latérale. */
    public void setSurProfilModifie(Runnable action) {
        surProfilModifie = action == null ? () -> {} : action;
    }

    // ══════════════════════════════════════════════
    // Cycle de vie
    // ══════════════════════════════════════════════

    @FXML
    private void initialize() {
        // Onglets
        for (ToggleButton t : new ToggleButton[]{ongletProfil, ongletMotDePasse, ongletDonnees, ongletAPropos}) {
            t.setToggleGroup(groupeOnglets);
        }
        if (!SessionManager.isAdmin()) afficher(ongletDonnees, false);   // réservé aux administrateurs
        groupeOnglets.selectedToggleProperty().addListener((o, ancien, nouveau) -> {
            if (nouveau == null) { groupeOnglets.selectToggle(ancien); return; }
            ouvrirOnglet((ToggleButton) nouveau);
        });

        // Styles des champs et libellés
        for (TextInputControl c : new TextInputControl[]{tfPrenom, tfNom, tfIdentifiant, pfActuel, pfNouveau, pfConfirmation}) {
            c.setStyle(CHAMP);
        }
        tfRole.setStyle(CHAMP_LECTURE);
        for (Node n : new Node[]{paneProfil, paneMotDePasse, paneDonnees, paneAPropos}) {
            n.lookupAll(".libelle-champ").forEach(l ->
                    l.setStyle(POLICE + "-fx-text-fill:#5A6178;-fx-font-size:11px;-fx-font-weight:700;"));
            n.lookupAll(".titre-carte").forEach(l ->
                    l.setStyle(POLICE + "-fx-text-fill:#1E2A78;-fx-font-size:13px;-fx-font-weight:800;"));
            n.lookupAll(".sous-titre-carte").forEach(l ->
                    l.setStyle(POLICE + "-fx-text-fill:#8B92AB;-fx-font-size:10.5px;"));
            n.lookupAll(".valeur").forEach(l ->
                    l.setStyle(POLICE + "-fx-text-fill:#1E2A78;-fx-font-size:11.5px;"));
            n.lookupAll(".lien").forEach(l ->
                    l.setStyle(POLICE + "-fx-text-fill:#3B4BC8;-fx-font-size:11px;-fx-font-weight:700;"
                            + "-fx-border-color:transparent;-fx-padding:0;"));
            n.lookupAll(".btn-principal").forEach(b -> b.setStyle(BTN_PRINCIPAL));
            n.lookupAll(".btn-secondaire").forEach(b -> b.setStyle(BTN_SECONDAIRE));
        }
        btnEnregistrerProfil.setStyle(BTN_PRINCIPAL);
        btnAnnulerProfil.setStyle(BTN_SECONDAIRE);
        btnEnregistrerMdp.setStyle(BTN_PRINCIPAL);

        // Profil : le bouton Enregistrer ne s'active que s'il y a une modification
        for (TextField c : new TextField[]{tfPrenom, tfNom, tfIdentifiant}) {
            c.textProperty().addListener((o, a, b) -> { c.setStyle(CHAMP); majBoutonsProfil(); });
        }

        // Mot de passe : force et règles mises à jour à chaque frappe
        for (int i = 0; i < 4; i++) {
            Region segment = new Region();
            segment.setPrefHeight(5);
            segment.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(segment, Priority.ALWAYS);
            barreForce.getChildren().add(segment);
        }
        pfActuel.textProperty().addListener((o, a, b) -> { pfActuel.setStyle(CHAMP); majMotDePasse(); });
        pfNouveau.textProperty().addListener((o, a, b) -> majMotDePasse());
        pfConfirmation.textProperty().addListener((o, a, b) -> majMotDePasse());
        pfConfirmation.setOnAction(e -> changerMotDePasse());

        chargerProfil();
        majMotDePasse();
        groupeOnglets.selectToggle(ongletProfil);
    }

    private void ouvrirOnglet(ToggleButton onglet) {
        ongletProfil.setStyle(onglet == ongletProfil ? ONGLET_ACTIF : ONGLET_INACTIF);
        ongletMotDePasse.setStyle(onglet == ongletMotDePasse ? ONGLET_ACTIF : ONGLET_INACTIF);
        ongletDonnees.setStyle(onglet == ongletDonnees ? ONGLET_ACTIF : ONGLET_INACTIF);
        afficher(paneProfil, onglet == ongletProfil);
        afficher(paneMotDePasse, onglet == ongletMotDePasse);
        ongletAPropos.setStyle(onglet == ongletAPropos ? ONGLET_ACTIF : ONGLET_INACTIF);
        afficher(paneDonnees, onglet == ongletDonnees);
        afficher(paneAPropos, onglet == ongletAPropos);
        if (onglet == ongletDonnees) rafraichirDonnees();
        if (onglet == ongletAPropos) afficherAPropos();
    }

    // ══════════════════════════════════════════════
    // Mon profil
    // ══════════════════════════════════════════════

    private void chargerProfil() {
        Utilisateur u = SessionManager.getUtilisateurConnecte();
        if (u == null) {
            message(lblMessageProfil, "Aucun utilisateur connecté.", false);
            paneProfil.setDisable(true);
            paneMotDePasse.setDisable(true);
            return;
        }
        try {
            profil = service.charger(u.getId());
            remplirProfil();
        } catch (Exception e) {
            e.printStackTrace();
            message(lblMessageProfil, "Impossible de charger le profil : " + e.getMessage(), false);
            paneProfil.setDisable(true);
        }
    }

    private void remplirProfil() {
        tfPrenom.setText(profil.prenom());
        tfNom.setText(profil.nom());
        tfIdentifiant.setText(profil.nomUtilisateur());
        tfRole.setText(libelleRole(profil.role()));
        majEnTete(profil.prenom(), profil.nom());
        lblRoleBadge.setText(libelleRole(profil.role()).toUpperCase(Locale.FRENCH));

        StringBuilder dates = new StringBuilder("@" + profil.nomUtilisateur());
        if (profil.dateCreation() != null) dates.append("  ·  Compte créé le ").append(profil.dateCreation().format(FMT_JOUR));
        if (profil.derniereConnexion() != null)
            dates.append("  ·  Dernière connexion le ").append(profil.derniereConnexion().format(FMT_HEURE));
        lblDates.setText(dates.toString());
        majBoutonsProfil();
    }

    private void majEnTete(String prenom, String nom) {
        String p = prenom == null ? "" : prenom.trim();
        String n = nom == null ? "" : nom.trim();
        lblNomComplet.setText(capitaliser(p) + " " + capitaliser(n));
        lblInitiales.setText(((p.isEmpty() ? "" : p.substring(0, 1)) + (n.isEmpty() ? "" : n.substring(0, 1)))
                .toUpperCase(Locale.FRENCH));
    }

    private boolean profilModifie() {
        return profil != null && (!tfPrenom.getText().trim().equals(profil.prenom())
                || !tfNom.getText().trim().equals(profil.nom())
                || !tfIdentifiant.getText().trim().equals(profil.nomUtilisateur()));
    }

    private void majBoutonsProfil() {
        boolean modifie = profilModifie();
        btnEnregistrerProfil.setDisable(!modifie);
        btnAnnulerProfil.setDisable(!modifie);
        if (profil != null) majEnTete(tfPrenom.getText(), tfNom.getText());
    }

    @FXML
    private void annulerProfil() {
        if (profil == null) return;
        remplirProfil();
        cacher(lblMessageProfil);
    }

    @FXML
    private void enregistrerProfil() {
        if (profil == null || !profilModifie()) return;
        String prenom = tfPrenom.getText().trim();
        String nom = tfNom.getText().trim();
        String identifiant = tfIdentifiant.getText().trim();
        try {
            List<String> erreurs = service.verifierInfos(profil.id(), identifiant, prenom, nom);
            if (!erreurs.isEmpty()) {
                if (prenom.isEmpty()) tfPrenom.setStyle(CHAMP_ERREUR);
                if (nom.isEmpty()) tfNom.setStyle(CHAMP_ERREUR);
                if (erreurs.stream().anyMatch(m -> m.contains("identifiant"))) tfIdentifiant.setStyle(CHAMP_ERREUR);
                message(lblMessageProfil, String.join("\n", erreurs), false);
                return;
            }
            boolean identifiantChange = !identifiant.equals(profil.nomUtilisateur());
            service.enregistrerInfos(profil.id(), identifiant, prenom, nom);
            profil = service.charger(profil.id());
            mettreAJourSession(profil);
            remplirProfil();
            surProfilModifie.run();
            message(lblMessageProfil, "✓  Profil enregistré."
                            + (identifiantChange ? " Utilisez désormais l'identifiant « " + identifiant + " » pour vous connecter." : ""),
                    true);
        } catch (Exception e) {
            e.printStackTrace();
            message(lblMessageProfil, "L'enregistrement a échoué : " + e.getMessage(), false);
        }
    }

    /** Recopie les nouvelles valeurs dans l'utilisateur de la session (nom affiché, etc.). */
    private static void mettreAJourSession(Profil p) {
        Utilisateur u = SessionManager.getUtilisateurConnecte();
        if (u == null) return;
        u.setPrenom(p.prenom());
        u.setNom(p.nom());
        u.setNomUtilisateur(p.nomUtilisateur());
    }

    // ══════════════════════════════════════════════
    // Mot de passe
    // ══════════════════════════════════════════════

    private void majMotDePasse() {
        String nouveau = pfNouveau.getText();
        int force = ServiceProfil.force(nouveau);
        String[] couleurs = {"#E5E7EB", "#DC2626", "#F59E0B", "#22C55E", "#16A34A"};
        String[] libelles = {"", "Faible", "Moyen", "Bon", "Excellent"};
        for (int i = 0; i < barreForce.getChildren().size(); i++) {
            barreForce.getChildren().get(i).setStyle("-fx-background-radius:3;-fx-background-color:"
                    + (i < force ? couleurs[force] : "#E5E7EB") + ";");
        }
        lblForce.setText(nouveau.isEmpty() ? "" : libelles[force]);
        lblForce.setStyle(POLICE + "-fx-font-size:10.5px;-fx-font-weight:700;-fx-text-fill:"
                + (force == 0 ? "#8B92AB" : couleurs[force]) + ";");

        boxRegles.getChildren().setAll(
                regle("Au moins " + ServiceProfil.LONGUEUR_MIN_MDP + " caractères",
                        nouveau.length() >= ServiceProfil.LONGUEUR_MIN_MDP),
                regle("Au moins une lettre et un chiffre",
                        nouveau.matches(".*[A-Za-z].*") && nouveau.matches(".*\\d.*")),
                regle("Différent du mot de passe actuel",
                        !nouveau.isEmpty() && !nouveau.equals(pfActuel.getText())),
                regle("Confirmation identique",
                        !nouveau.isEmpty() && nouveau.equals(pfConfirmation.getText())));

        btnEnregistrerMdp.setDisable(pfActuel.getText().isEmpty()
                || !ServiceProfil.verifierNouveauMotDePasse(pfActuel.getText(), nouveau, pfConfirmation.getText()).isEmpty());
    }

    private static Label regle(String texte, boolean ok) {
        Label l = new Label((ok ? "✓  " : "○  ") + texte);
        l.setStyle(POLICE + "-fx-font-size:11px;-fx-text-fill:" + (ok ? "#16A34A" : "#8B92AB") + ";"
                + (ok ? "-fx-font-weight:700;" : ""));
        return l;
    }

    @FXML
    private void changerMotDePasse() {
        if (profil == null || btnEnregistrerMdp.isDisabled()) return;
        String actuel = pfActuel.getText();
        String nouveau = pfNouveau.getText();
        List<String> erreurs = ServiceProfil.verifierNouveauMotDePasse(actuel, nouveau, pfConfirmation.getText());
        if (!erreurs.isEmpty()) {
            message(lblMessageMdp, String.join("\n", erreurs), false);
            return;
        }
        try {
            if (!service.changerMotDePasse(profil.id(), actuel, nouveau)) {
                pfActuel.setStyle(CHAMP_ERREUR);
                pfActuel.requestFocus();
                pfActuel.selectAll();
                message(lblMessageMdp, "Le mot de passe actuel est incorrect.", false);
                return;
            }
            pfActuel.clear();
            pfNouveau.clear();
            pfConfirmation.clear();
            pfActuel.setStyle(CHAMP);
            message(lblMessageMdp, "✓  Mot de passe modifié. Il sera demandé à votre prochaine connexion.", true);
        } catch (Exception e) {
            e.printStackTrace();
            message(lblMessageMdp, "Le changement a échoué : " + e.getMessage(), false);
        }
    }


    // ══════════════════════════════════════════════
    // Données et sauvegarde
    // ══════════════════════════════════════════════

    private static final String STYLE_DERNIERE = POLICE + "-fx-font-size:12.5px;-fx-font-weight:700;"
            + "-fx-background-radius:8;-fx-padding:10 12;";

    private void rafraichirDonnees() {
        Sauvegarde d = serviceDonnees.derniere();
        if (d == null) {
            lblDerniere.setText("Aucune sauvegarde pour l'instant.");
            lblDerniere.setStyle(STYLE_DERNIERE + "-fx-background-color:#FFFBEB;-fx-text-fill:#92400E;");
        } else {
            lblDerniere.setText("✓  Dernière sauvegarde : " + d.date().format(FMT_HEURE)
                    + "  ·  " + ServiceDonnees.taille(d.taille()));
            lblDerniere.setStyle(STYLE_DERNIERE + "-fx-background-color:#F0FDF4;-fx-text-fill:#166534;");
        }
        lblDossier.setText("Enregistrées dans " + serviceDonnees.dossierSauvegardes().getAbsolutePath()
                + " (les " + ServiceDonnees.SAUVEGARDES_GARDEES + " dernières sont gardées)");

        boolean outils = serviceDonnees.dossierOutils() != null;
        afficher(boxOutils, !outils);
        btnSauvegarder.setDisable(!outils || operationEnCours);
        btnRestaurer.setDisable(!outils || operationEnCours);

        try {
            int nb = serviceDonnees.compterActualites(JOURS_ACTUALITES);
            lblNbActualites.setText(nb == 0 ? "Rien à nettoyer." : nb + " actualité(s) de plus de " + JOURS_ACTUALITES + " jours");
            btnPurger.setDisable(nb == 0 || operationEnCours);
        } catch (Exception e) {
            lblNbActualites.setText("");
            btnPurger.setDisable(true);
        }
    }

    @FXML
    private void sauvegarder() {
        lancer("Sauvegarde en cours…", lblMessageSauvegarde, serviceDonnees::sauvegarder, s ->
                message(lblMessageSauvegarde, "✓  Sauvegarde créée : " + s.fichier().getName(), true));
    }

    @FXML
    private void restaurer() {
        FileChooser fc = new FileChooser();
        fc.setTitle("Choisir la sauvegarde à restaurer");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Sauvegarde (*.sql)", "*.sql"));
        File dossier = serviceDonnees.dossierSauvegardes();
        if (dossier.isDirectory()) fc.setInitialDirectory(dossier);
        File fichier = fc.showOpenDialog(fenetre());
        if (fichier == null) return;

        String probleme = serviceDonnees.verifierFichier(fichier);
        if (probleme != null) {
            message(lblMessageSauvegarde, "Restauration impossible : " + probleme, false);
            return;
        }
        Alert alerte = new Alert(Alert.AlertType.WARNING);
        alerte.setTitle("Restaurer une sauvegarde");
        alerte.setHeaderText("Remplacer les données actuelles par « " + fichier.getName() + " » ?");
        alerte.setContentText("Les données saisies depuis cette sauvegarde seront remplacées.\n"
                + "Une copie de l'état actuel est faite juste avant, pour pouvoir revenir en arrière.");
        ButtonType oui = new ButtonType("Restaurer", ButtonBar.ButtonData.OK_DONE);
        ButtonType non = new ButtonType("Annuler", ButtonBar.ButtonData.CANCEL_CLOSE);
        alerte.getButtonTypes().setAll(oui, non);
        ((Button) alerte.getDialogPane().lookupButton(oui)).setDefaultButton(false);
        ((Button) alerte.getDialogPane().lookupButton(non)).setDefaultButton(true);
        alerte.initOwner(fenetre());
        if (alerte.showAndWait().orElse(non) != oui) return;

        lancer("Restauration en cours…", lblMessageSauvegarde, () -> serviceDonnees.restaurer(fichier), securite -> {
            message(lblMessageSauvegarde, "✓  Données restaurées.", true);
            Alert fin = new Alert(Alert.AlertType.INFORMATION);
            fin.setTitle("Restauration terminée");
            fin.setHeaderText("Les données ont été restaurées.");
            fin.setContentText("Redémarrez BourseFlow pour afficher les données restaurées.");
            ButtonType quitter = new ButtonType("Quitter BourseFlow", ButtonBar.ButtonData.OK_DONE);
            ButtonType plusTard = new ButtonType("Plus tard", ButtonBar.ButtonData.CANCEL_CLOSE);
            fin.getButtonTypes().setAll(quitter, plusTard);
            fin.initOwner(fenetre());
            if (fin.showAndWait().orElse(plusTard) == quitter) Platform.exit();
        });
    }

    @FXML
    private void changerDossier() {
        DirectoryChooser dc = new DirectoryChooser();
        dc.setTitle("Dossier des sauvegardes");
        File actuel = serviceDonnees.dossierSauvegardes();
        if (actuel.isDirectory()) dc.setInitialDirectory(actuel);
        File choix = dc.showDialog(fenetre());
        if (choix == null) return;
        serviceDonnees.setDossierSauvegardes(choix);
        rafraichirDonnees();
    }

    @FXML
    private void choisirOutils() {
        DirectoryChooser dc = new DirectoryChooser();
        dc.setTitle("Dossier « bin » de MySQL (ex. C:\\xampp\\mysql\\bin)");
        File choix = dc.showDialog(fenetre());
        if (choix == null) return;
        if (!serviceDonnees.setDossierOutils(choix)) {
            message(lblMessageSauvegarde, "Ce dossier ne contient pas mysqldump. Dans XAMPP, c'est C:\\xampp\\mysql\\bin.", false);
        } else {
            cacher(lblMessageSauvegarde);
        }
        rafraichirDonnees();
    }

    @FXML
    private void purger() {
        Alert alerte = new Alert(Alert.AlertType.CONFIRMATION);
        alerte.setTitle("Nettoyage");
        alerte.setHeaderText("Supprimer " + lblNbActualites.getText() + " ?");
        alerte.setContentText("Cette opération ne peut pas être annulée.");
        ButtonType oui = new ButtonType("Supprimer", ButtonBar.ButtonData.OK_DONE);
        ButtonType non = new ButtonType("Annuler", ButtonBar.ButtonData.CANCEL_CLOSE);
        alerte.getButtonTypes().setAll(oui, non);
        alerte.initOwner(fenetre());
        if (alerte.showAndWait().orElse(non) != oui) return;

        lancer("Nettoyage en cours…", lblMessagePurge, () -> serviceDonnees.purgerActualites(JOURS_ACTUALITES),
                nb -> message(lblMessagePurge, "✓  " + nb + " actualité(s) supprimée(s).", true));
    }

    /** Lance une opération longue hors du thread JavaFX, en bloquant les boutons pendant ce temps. */
    private <T> void lancer(String enCours, Label zoneMessage, java.util.concurrent.Callable<T> action,
                            java.util.function.Consumer<T> succes) {
        if (operationEnCours) return;
        operationEnCours = true;
        message(zoneMessage, enCours, true);
        for (Button b : new Button[]{btnSauvegarder, btnRestaurer, btnPurger}) b.setDisable(true);

        Task<T> task = new Task<>() {
            @Override protected T call() throws Exception {
                return action.call();
            }
        };
        task.setOnSucceeded(e -> {
            operationEnCours = false;
            rafraichirDonnees();
            succes.accept(task.getValue());
        });
        task.setOnFailed(e -> {
            operationEnCours = false;
            rafraichirDonnees();
            Throwable t = task.getException();
            t.printStackTrace();
            message(zoneMessage, t.getMessage() == null ? t.toString() : t.getMessage(), false);
        });
        Thread t = new Thread(task, "parametres-donnees");
        t.setDaemon(true);
        t.start();
    }

    private Window fenetre() {
        return paneDonnees.getScene() == null ? null : paneDonnees.getScene().getWindow();
    }

    // ══════════════════════════════════════════════
    // À propos
    // ══════════════════════════════════════════════

    private record EtatApp(String serveur, String base, String versionMysql, Long msBase, String erreurBase,
                           Integer nbCours, Long msCours, String erreurCours) {}

    private void afficherAPropos() {
        String implVersion = getClass().getPackage() == null ? null : getClass().getPackage().getImplementationVersion();
        lblVersion.setText("BourseFlow  ·  version " + (implVersion != null ? implVersion : VERSION));

        grilleEnvironnement.getChildren().clear();
        ligne(grilleEnvironnement, 0, "Java", System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")", null);
        String fx = System.getProperty("javafx.runtime.version", System.getProperty("javafx.version"));
        ligne(grilleEnvironnement, 1, "JavaFX", fx != null ? fx : "—", null);
        ligne(grilleEnvironnement, 2, "Système", System.getProperty("os.name") + " " + System.getProperty("os.version"), null);
        Utilisateur u = SessionManager.getUtilisateurConnecte();
        ligne(grilleEnvironnement, 3, "Session", u == null ? "—" : u.getNomComplet() + " (" + libelleRole(u.getRole()) + ")", null);

        verifierEtat();
    }

    @FXML
    private void verifierEtat() {
        if (verificationEnCours) return;
        verificationEnCours = true;
        btnVerifier.setDisable(true);
        grilleEtat.getChildren().clear();
        ligne(grilleEtat, 0, "Base de données", "Vérification…", null);
        ligne(grilleEtat, 1, "Cours ilboursa.com", "Vérification…", null);

        Task<EtatApp> task = new Task<>() {
            @Override protected EtatApp call() {
                String serveur = "—", base = "—", version = null, errBase = null, errCours = null;
                Long msBase = null, msCours = null;
                Integer nb = null;
                try {
                    ServiceDonnees.ParametresBase p = serviceDonnees.parametresBase();
                    serveur = p.hote() + ":" + p.port();
                    base = p.base();
                } catch (Exception ignored) {}
                try {
                    long t0 = System.nanoTime();
                    java.sql.Connection c = Utils.MyDatabase.getInstance().getCnx();
                    if (c == null || !c.isValid(3)) throw new java.sql.SQLException("pas de réponse");
                    version = c.getMetaData().getDatabaseProductName() + " " + c.getMetaData().getDatabaseProductVersion();
                    msBase = (System.nanoTime() - t0) / 1_000_000;
                } catch (Exception e) {
                    errBase = "MySQL ne répond pas : vérifiez qu'il est démarré dans XAMPP.";
                }
                try {
                    long t0 = System.nanoTime();
                    java.util.Map<String, Double> cours = new Services.ServicePrixMarche().getTousLesCours();
                    msCours = (System.nanoTime() - t0) / 1_000_000;
                    nb = cours == null ? 0 : cours.size();
                    if (nb == 0) errCours = "aucun cours reçu (site injoignable ou page modifiée).";
                } catch (Exception e) {
                    errCours = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                }
                return new EtatApp(serveur, base, version, msBase, errBase, nb, msCours, errCours);
            }
        };
        task.setOnSucceeded(e -> {
            verificationEnCours = false;
            btnVerifier.setDisable(false);
            EtatApp r = task.getValue();
            grilleEtat.getChildren().clear();
            ligne(grilleEtat, 0, "Base de données", r.erreurBase() == null
                    ? "Connectée  ·  réponse en " + r.msBase() + " ms" : r.erreurBase(), r.erreurBase() == null);
            ligne(grilleEtat, 1, "Serveur", r.serveur(), null);
            ligne(grilleEtat, 2, "Base", r.base(), null);
            ligne(grilleEtat, 3, "Version MySQL", r.versionMysql() == null ? "—" : r.versionMysql(), null);
            ligne(grilleEtat, 4, "Cours ilboursa.com", r.erreurCours() == null
                    ? r.nbCours() + " cours reçus" + (r.msCours() > 50 ? "  ·  en " + r.msCours() + " ms" : "  ·  depuis le cache (moins de 5 min)")
                    : "Indisponibles : " + r.erreurCours(), r.erreurCours() == null);
            ligne(grilleEtat, 5, "Vérifié à", LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")), null);
        });
        task.setOnFailed(e -> {
            verificationEnCours = false;
            btnVerifier.setDisable(false);
            task.getException().printStackTrace();
        });
        Thread t = new Thread(task, "parametres-apropos");
        t.setDaemon(true);
        t.start();
    }

    /** Ajoute une ligne « libellé : valeur » ; ok = true (vert), false (rouge), null (neutre). */
    private static void ligne(javafx.scene.layout.GridPane grille, int rang, String libelle, String valeur, Boolean ok) {
        Label l = new Label(libelle);
        l.setStyle(POLICE + "-fx-text-fill:#5A6178;-fx-font-size:11.5px;-fx-font-weight:700;");
        Label v = new Label((ok == null ? "" : ok ? "●  " : "●  ") + valeur);
        v.setWrapText(true);
        v.setStyle(POLICE + "-fx-font-size:11.5px;-fx-text-fill:"
                + (ok == null ? "#1E2A78" : ok ? "#166534" : "#B91C1C") + ";"
                + (ok == null ? "" : "-fx-font-weight:700;"));
        grille.add(l, 0, rang);
        grille.add(v, 1, rang);
    }

    // ══════════════════════════════════════════════
    // Utilitaires
    // ══════════════════════════════════════════════

    private static void message(Label l, String texte, boolean succes) {
        l.setText(texte);
        l.setStyle(POLICE + "-fx-font-size:11.5px;-fx-font-weight:600;-fx-background-radius:8;-fx-padding:9 12;"
                + (succes ? "-fx-background-color:#F0FDF4;-fx-text-fill:#166534;"
                : "-fx-background-color:#FEF2F2;-fx-text-fill:#991B1B;"));
        afficher(l, true);
    }

    private static void cacher(Node n) {
        afficher(n, false);
    }

    private static void afficher(Node n, boolean visible) {
        n.setVisible(visible);
        n.setManaged(visible);
    }

    private static String libelleRole(String role) {
        if (role == null) return "";
        return switch (role.toLowerCase(Locale.ROOT)) {
            case "admin" -> "Administrateur";
            case "superviseur" -> "Superviseur";
            case "agent" -> "Agent";
            default -> capitaliser(role);
        };
    }

    private static String capitaliser(String s) {
        if (s == null || s.isBlank()) return "";
        String t = s.trim();
        return t.substring(0, 1).toUpperCase(Locale.FRENCH) + t.substring(1);
    }
}
