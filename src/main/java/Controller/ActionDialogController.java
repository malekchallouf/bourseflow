package Controller;

import Entities.Action;
import Services.ServiceAction;
import Utils.BvmtDictionary;
import Utils.BvmtDictionary.TitreBVMT;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.stage.Stage;

import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;

public class ActionDialogController {

    @FXML private Label            lblTitre;
    @FXML private ComboBox<String> cbRecherche;
    @FXML private TextField        tfSymbole;
    @FXML private TextField        tfIsin;
    @FXML private TextField        tfNom;
    @FXML private ComboBox<String> cbSecteur;
    @FXML private ComboBox<String> cbCompartiment;
    @FXML private ComboBox<String> cbGroupe;
    @FXML private ComboBox<String> cbMode;
    @FXML private TextField        tfNominal;
    @FXML private TextField        tfFlottant;
    @FXML private TextField        tfNombreTitres;
    @FXML private TextField        tfNomIlboursa;
    @FXML private TextField        tfDepositaire;
    @FXML private TextField        tfCoursManuel;
    @FXML private CheckBox         cbModeManuel;
    @FXML private CheckBox         cbActif;
    @FXML private Label            lblErreur;
    @FXML private Button           btnValider;
    private boolean autoRemplissageActif = true;
    private javafx.scene.layout.StackPane contentArea;
    private final ServiceAction serviceAction = new ServiceAction();
    private Action   actionEnEdition = null;
    private Runnable onSuccess;

    // ── Init ─────────────────────────────────────────────────────────────

    @FXML
    private void initialize() {
        // ComboBox fixes
        cbCompartiment.setItems(FXCollections.observableArrayList("A", "B"));
        cbGroupe.setItems(FXCollections.observableArrayList("11", "12", "99"));
        cbMode.setItems(FXCollections.observableArrayList("Continu", "Fixing"));
        cbSecteur.setItems(FXCollections.observableArrayList(
                "AGRO ALIMENTAIRE ET BOISSONS", "ASSURANCE",
                "AUTOMOBILES ET EQUIPEMENTIERS", "BANQUES",
                "BATIMENT ET MATERIAUX DE CONSTRUCTION",
                "BIENS ET SERVICES INDUSTRIELS", "CHIMIE",
                "DISTRIBUTION", "MATIERES PREMIERES", "PETROLE ET GAZ",
                "PRODUITS MENAGERS ET DE SOIN PERSONNEL", "SANTE",
                "SERVICES FINANCIERS", "TECHNOLOGIE",
                "TELECOMMUNICATIONS", "VOYAGE ET LOISIRS", "AUTRES"
        ));

        // Liste de recherche depuis BvmtDictionary
        List<String> suggestions = BvmtDictionary.getAllTitres().stream()
                .map(t -> t.mnemo + " — " + t.nomBvmt)
                .sorted()
                .collect(Collectors.toList());

        cbRecherche.setItems(FXCollections.observableArrayList(suggestions));

        // Sélection → auto-remplir SEULEMENT si autoRemplissageActif
        cbRecherche.setOnAction(e -> {
            if (autoRemplissageActif) {
                autoRemplir(cbRecherche.getValue());
                // Après le premier remplissage, désactiver
                autoRemplissageActif = false;
            }
        });

// Frappe → filtrer les suggestions
        cbRecherche.getEditor().textProperty().addListener((obs, old, val) -> {
            if (val == null || val.length() < 1) return;
            // Réactiver si l'utilisateur retape dans la recherche
            autoRemplissageActif = true;
            String upper = val.toUpperCase();
            List<String> filtered = suggestions.stream()
                    .filter(s -> s.toUpperCase().contains(upper))
                    .limit(15)
                    .collect(Collectors.toList());
            cbRecherche.setItems(FXCollections.observableArrayList(filtered));
            if (!filtered.isEmpty()) cbRecherche.show();
        });
    }

    // ── Auto-remplissage ──────────────────────────────────────────────────

    private void autoRemplir(String selection) {
        if (selection == null || selection.isBlank()) return;

        String mnemo = selection.contains(" — ")
                ? selection.split(" — ")[0].trim()
                : selection.trim();

        TitreBVMT titre = BvmtDictionary.getByMnemo(mnemo);
        if (titre == null) titre = BvmtDictionary.getByNomApprox(mnemo);
        if (titre == null) return;

        tfSymbole.setText(titre.mnemo);
        tfIsin.setText(titre.isin);
        tfNom.setText(titre.nomBvmt);
        tfNomIlboursa.setText(titre.nomIlboursa);
        tfNominal.setText(titre.nominal);
        tfFlottant.setText(titre.flottant);
        tfNombreTitres.setText(titre.nombreTitres > 0
                ? String.valueOf(titre.nombreTitres) : "");

        // Fix visuel — sélectionner dans la liste existante
        selectionnerCombo(cbSecteur,      titre.secteurBvmt);
        selectionnerCombo(cbCompartiment, titre.compartiment);
        selectionnerCombo(cbGroupe,       titre.groupe);
        selectionnerCombo(cbMode,         titre.mode);

        lblErreur.setText("");
    }

    /**
     * Sélectionne la valeur dans une ComboBox en cherchant dans ses items.
     * Si la valeur n'existe pas dans la liste, l'ajoute et la sélectionne.
     */
    private void selectionnerCombo(ComboBox<String> combo, String valeur) {
        if (valeur == null || valeur.isBlank()) return;

        // Chercher dans les items existants
        for (String item : combo.getItems()) {
            if (item.equalsIgnoreCase(valeur)) {
                combo.setValue(item); // utiliser l'item exact de la liste
                return;
            }
        }

        // Pas trouvé → ajouter et sélectionner
        combo.getItems().add(valeur);
        combo.setValue(valeur);
    }
    // ── Mode édition ──────────────────────────────────────────────────────

    public void setActionEnEdition(Action a) {
        this.actionEnEdition = a;
        lblTitre.setText("Modifier le titre");
        btnValider.setText("✓  Mettre à jour");

        tfSymbole.setText(nvl(a.getSymbole()));
        tfIsin.setText(nvl(a.getIsin()));
        tfNom.setText(nvl(a.getNom()));
        tfNomIlboursa.setText(nvl(a.getNomIlboursa()));
        cbSecteur.setValue(a.getSecteur());
        cbCompartiment.setValue(a.getCompartiment());
        cbGroupe.setValue(a.getGroupe());
        cbMode.setValue(a.getModeCotation());
        tfNominal.setText(nvl(a.getNominal()));
        tfFlottant.setText(nvl(a.getFlottant()));
        tfNombreTitres.setText(a.getNombreTitres() != null
                ? String.valueOf(a.getNombreTitres()) : "");
        tfDepositaire.setText(nvl(a.getDepositaire()));
        tfCoursManuel.setText(a.getCoursManuel() != null
                ? String.valueOf(a.getCoursManuel()) : "");
        cbModeManuel.setSelected(a.isModeManuel());
        cbActif.setSelected(a.isActif());
    }

    public void setOnSuccess(Runnable r) { this.onSuccess = r; }

    // ── Valider ───────────────────────────────────────────────────────────

    @FXML
    private void onValider() {
        lblErreur.setText("");

        String symbole = tfSymbole.getText().trim();
        String nom     = tfNom.getText().trim();
        if (symbole.isBlank()) { lblErreur.setText("Le mnemo est obligatoire."); return; }
        if (nom.isBlank())     { lblErreur.setText("Le nom est obligatoire."); return; }

        Action a = actionEnEdition != null ? actionEnEdition : new Action();
        a.setSymbole(symbole);
        a.setNom(nom);
        a.setIsin(tfIsin.getText().trim());
        a.setNomIlboursa(tfNomIlboursa.getText().trim());
        a.setSecteur(cbSecteur.getValue());
        a.setCompartiment(cbCompartiment.getValue());
        a.setGroupe(cbGroupe.getValue());
        a.setModeCotation(cbMode.getValue());
        a.setNominal(tfNominal.getText().trim());
        a.setFlottant(tfFlottant.getText().trim());
        a.setDepositaire(tfDepositaire.getText().trim());
        a.setMarche("BVMT");
        a.setDevise("TND");
        a.setActif(cbActif.isSelected());
        a.setModeManuel(cbModeManuel.isSelected());

        // Nombre de titres
        String nbStr = tfNombreTitres.getText().trim().replace(" ", "");
        if (!nbStr.isBlank()) {
            try { a.setNombreTitres(Long.parseLong(nbStr)); }
            catch (NumberFormatException e) {
                lblErreur.setText("Nombre de titres invalide."); return;
            }
        }

        // Cours manuel
        String coursStr = tfCoursManuel.getText().trim().replace(",", ".");
        if (!coursStr.isBlank()) {
            try { a.setCoursManuel(Double.parseDouble(coursStr)); }
            catch (NumberFormatException e) {
                lblErreur.setText("Cours manuel invalide."); return;
            }
        } else {
            a.setCoursManuel(null);
        }

        try {
            if (actionEnEdition != null) serviceAction.update(a);
            else                         serviceAction.add(a);
            if (onSuccess != null) onSuccess.run();
            fermer(); // ← retourne à la page Actions
        } catch (SQLException e) {
            e.printStackTrace();
            lblErreur.setText("Erreur BDD : " + e.getMessage());
        }
    }

    @FXML
    private void onAnnuler() { fermer(); }
    private void fermer() {
        // Si on est dans le contentArea (pas une fenêtre séparée)
        if (contentArea != null) {
            try {
                javafx.fxml.FXMLLoader loader = new javafx.fxml.FXMLLoader(
                        getClass().getResource("/Actions.fxml"));
                javafx.scene.Node page = loader.load();
                contentArea.getChildren().setAll(page);
            } catch (Exception e) {
                e.printStackTrace();
            }
        } else {
            // Mode fenêtre séparée (Stage)
            try {
                ((Stage) tfNom.getScene().getWindow()).close();
            } catch (Exception ignored) {}
        }
    }
    // Compatibilité avec ActionsController
    public void setAction(Action a) {
        if (a != null && a.getId() > 0) {
            setActionEnEdition(a);
        } else if (a != null) {
            // Ghost row — auto-remplir depuis le dictionnaire
            autoRemplirDepuisAction(a);
        }
    }

    public void setContentArea(javafx.scene.layout.StackPane contentArea) {
        // Gardé pour compatibilité — le dialog s'ouvre dans contentArea
        this.contentArea = contentArea;
    }

    public void prefillFromIlboursa(String nomIlboursa) {
        if (nomIlboursa == null || nomIlboursa.isBlank()) return;
        // Chercher dans le dictionnaire par nomIlboursa
        TitreBVMT titre = BvmtDictionary.getByNomIlboursa(nomIlboursa);
        if (titre == null) titre = BvmtDictionary.getByNomApprox(nomIlboursa);
        if (titre != null) {
            autoRemplir(titre.mnemo + " — " + titre.nomBvmt);
        } else {
            // Fallback — juste le nom ilboursa
            tfNomIlboursa.setText(nomIlboursa);
            tfNom.setText(nomIlboursa);
        }
    }

    private void autoRemplirDepuisAction(Action a) {
        tfSymbole.setText(nvl(a.getSymbole()));
        tfIsin.setText(nvl(a.getIsin()));
        tfNom.setText(nvl(a.getNom()));
        tfNomIlboursa.setText(nvl(a.getNomIlboursa()));
        if (a.getSecteur() != null) cbSecteur.setValue(a.getSecteur());
        if (a.getCompartiment() != null) cbCompartiment.setValue(a.getCompartiment());
        if (a.getGroupe() != null) cbGroupe.setValue(a.getGroupe());
        if (a.getModeCotation() != null) cbMode.setValue(a.getModeCotation());
        tfFlottant.setText(nvl(a.getFlottant()));
        tfNombreTitres.setText(a.getNombreTitres() != null
                ? String.valueOf(a.getNombreTitres()) : "");
    }

    private String nvl(String s) { return s != null ? s : ""; }
}