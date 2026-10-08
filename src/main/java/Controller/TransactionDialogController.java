package Controller;
import Utils.FormatUtil;
import Entities.Action;
import Entities.Portefeuille;
import Services.ServiceAction;
import Services.ServicePortefeuille;
import Services.ServicePrixMarche;
import Services.ServiceTransaction;
import Utils.SessionManager;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.sql.SQLException;
import java.util.Comparator;
import java.util.List;

public class TransactionDialogController {

    // ── FXML injections ──────────────────────────────────────────────────
    @FXML private Label            lblTitle;
    @FXML private Button           btnModeAchat;
    @FXML private Button           btnModeVente;
    @FXML private ComboBox<Action> cbAction;
    @FXML private TextField        tfQuantite;
    @FXML private Label            lblQuantiteDispo;   // "Disponible : X titres" — vente seulement
    @FXML private TextField        tfPrix;
    @FXML private Label            lblPrixSource;      // "● Cours live" ou "● Saisi manuellement"
    @FXML private Label            lblControlePrix;    // alerte ±10% sous le champ prix
    @FXML private Label            lblTotal;
    @FXML private Label            lblError;
    @FXML private Button           btnConfirm;
    @FXML private VBox boxActionNonImportee;
    @FXML private Label  lblActionNonImportee;
    @FXML private Button btnAjouterAction;

    // ── Services ─────────────────────────────────────────────────────────
    private final ServiceAction       serviceAction       = new ServiceAction();
    private final ServicePortefeuille servicePortefeuille = new ServicePortefeuille();
    private final ServiceTransaction  serviceTransaction  = new ServiceTransaction();
    private final ServicePrixMarche   servicePrixMarche   = new ServicePrixMarche();

    // ── State ────────────────────────────────────────────────────────────
    private boolean   isBuy         = true;
    private int       preselectedId = -1;
    private String    origin        = "portefeuille";
    private StackPane contentArea;

    // Cours marché de référence pour le contrôle ±10% — distinct de tfPrix,
    // qui peut être modifié manuellement par l'utilisateur après le fetch.
    private double coursMarcheReference = -1;

    // Quantité détenue en portefeuille pour l'action sélectionnée (vente uniquement).
    private int quantiteDisponible = -1;
    private int fetchToken = 0;
    private double pmaPositionActuelle = -1;
    // ── Public setters ───────────────────────────────────────────────────
    public void setContentArea(StackPane contentArea) { this.contentArea = contentArea; }

    /**
     * Change le mode achat/vente. Comme initialize() a déjà tourné (via
     * FXMLLoader.load()) avant que ce setter soit appelé par l'écran
     * appelant, on doit relancer applyMode()/loadActions() ici — sinon
     * l'UI reste bloquée sur le mode par défaut (achat).
     */
    public void setMode(boolean isBuy) {
        this.isBuy = isBuy;
        applyMode();
        loadActions();
    }

    /**
     * Présélectionne une action dans le ComboBox. Doit être appelé APRÈS
     * setMode() (qui peuple cbAction via loadActions()) pour que la
     * sélection trouve bien l'action dans la liste.
     */
    public void setPreselectedActionId(int id) {
        this.preselectedId = id;
        if (id > 0 && cbAction.getItems() != null) {
            cbAction.getItems().stream()
                    .filter(a -> a.getId() == id)
                    .findFirst()
                    .ifPresent(cbAction::setValue);
        }
    }

    public void setOrigin(String origin) { this.origin = origin; }

    // ── Lifecycle ────────────────────────────────────────────────────────
    @FXML
    private void initialize() {
        applyMode();
        loadActions();

        cbAction.valueProperty().addListener((obs, oldVal, newVal) -> {
            coursMarcheReference = -1;
            pmaPositionActuelle  = -1;
            if (lblControlePrix != null) lblControlePrix.setText("");

            boolean estGhost = newVal != null && newVal.getId() == 0;
            afficherAlerteActionNonImportee(estGhost, newVal);

            int myToken = ++fetchToken;

            if (newVal != null && !estGhost) {
                fetchLivePrix(newVal, myToken);
                if (!isBuy) {
                    fetchQuantiteDisponible(newVal);
                } else {
                    quantiteDisponible = -1;
                    if (lblQuantiteDispo != null) lblQuantiteDispo.setText("");
                }
            } else {
                quantiteDisponible = -1;
                if (lblQuantiteDispo != null) lblQuantiteDispo.setText("");
                if (estGhost) {
                    tfPrix.setText("");
                    setLivePrixLabel("", "#6b7280");
                }
            }
            recalculate();
        });
        tfPrix.textProperty().addListener((obs, oldVal, newVal) -> recalculate());
        tfPrix.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (!isFocused) {
                Double p = parsePrixSaisi(tfPrix.getText());
                if (p != null) {
                    tfPrix.setText(String.format("%.3f", p));
                }
            }
        });
        tfQuantite.textProperty().addListener((obs, oldVal, newVal) -> recalculate());
        tfQuantite.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (!isFocused) {
                Integer q = parseQuantiteSaisie(tfQuantite.getText());
                if (q != null) {
                    tfQuantite.setText(FormatUtil.entier(q));
                }
            }
        });
    }/**
     * Affiche l'alerte "action non importée" avec un bouton de redirection
     * vers la page d'ajout, et désactive le reste du formulaire tant que
     * l'utilisateur n'a pas importé le titre — impossible d'acheter une
     * action qui n'existe pas encore comme ligne dans la table `action`.
     */
    private void afficherAlerteActionNonImportee(boolean estGhost, Action ghost) {
        if (boxActionNonImportee == null) return;

        boxActionNonImportee.setVisible(estGhost);
        boxActionNonImportee.setManaged(estGhost);

        tfQuantite.setDisable(estGhost);
        tfPrix.setDisable(estGhost);
        btnConfirm.setDisable(estGhost);

        if (estGhost && ghost != null && lblActionNonImportee != null) {
            lblActionNonImportee.setText(
                    ghost.getSymbole() + " — " + ghost.getNom()
                            + " n'est pas encore importé dans la base. Importez-le d'abord pour pouvoir l'acheter.");
        }

        if (estGhost && btnAjouterAction != null) {
            btnAjouterAction.setOnAction(e -> openImportPage(ghost));
        }
    }

    /**
     * Redirige vers la page d'ajout d'action, pré-remplie avec les infos
     * du titre BVMT sélectionné (même logique que
     * ActionsController.openImportPage()).
     */
    private void openImportPage(Action ghost) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/ActionDialog.fxml"));
            Node page = loader.load();
            ActionDialogController ctrl = loader.getController();
            ctrl.prefillFromIlboursa(ghost.getNomIlboursa());
            ctrl.setContentArea(contentArea);
            if (contentArea != null) {
                contentArea.getChildren().clear();
                contentArea.getChildren().add(page);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // ── Toggle handlers ───────────────────────────────────────────────────
    @FXML private void selectAchat() { isBuy = true;  applyMode(); loadActions(); }
    @FXML private void selectVente() { isBuy = false; applyMode(); loadActions(); }

    // ── Mode visuals ──────────────────────────────────────────────────────
    private static final String STYLE_ACTIVE_GREEN =
            "-fx-background-color:#1b5e20;-fx-text-fill:white;-fx-font-weight:700;-fx-font-size:12px;-fx-cursor:hand;";
    private static final String STYLE_ACTIVE_RED =
            "-fx-background-color:#b71c1c;-fx-text-fill:white;-fx-font-weight:700;-fx-font-size:12px;-fx-cursor:hand;";
    private static final String STYLE_INACTIVE =
            "-fx-background-color:#f1f5f9;-fx-text-fill:#374151;-fx-font-weight:700;-fx-font-size:12px;-fx-cursor:hand;";

    private void applyMode() {
        if (isBuy) {
            btnModeAchat.setStyle(STYLE_ACTIVE_GREEN + "-fx-background-radius:8 0 0 8;");
            btnModeVente.setStyle(STYLE_INACTIVE     + "-fx-background-radius:0 8 8 0;");
            lblTitle.setText("Nouvel achat");
            btnConfirm.setText("Confirmer l'achat");
            btnConfirm.setStyle("-fx-background-color:#1b5e20;-fx-text-fill:white;-fx-font-size:13px;-fx-font-weight:700;-fx-background-radius:8;-fx-cursor:hand;");
            if (tfQuantite != null) tfQuantite.setPromptText("Ex: 10");
            if (lblQuantiteDispo != null) lblQuantiteDispo.setText("");
        } else {
            btnModeAchat.setStyle(STYLE_INACTIVE  + "-fx-background-radius:8 0 0 8;");
            btnModeVente.setStyle(STYLE_ACTIVE_RED + "-fx-background-radius:0 8 8 0;");
            lblTitle.setText("Nouvelle vente");
            btnConfirm.setText("Confirmer la vente");
            btnConfirm.setStyle("-fx-background-color:#b71c1c;-fx-text-fill:white;-fx-font-size:13px;-fx-font-weight:700;-fx-background-radius:8;-fx-cursor:hand;");
        }
    }

    private void loadActions() {
        try {
            List<Action> actions = isBuy
                    ? buildAllActionsForAchat()
                    : buildOwnedActionList();

            cbAction.setItems(FXCollections.observableArrayList(actions));
            cbAction.setConverter(new StringConverter<>() {
                @Override public String toString(Action a) {
                    if (a == null) return "";
                    String base = a.getSymbole() + "  —  " + a.getNom();
                    return a.getId() == 0 ? base + "  (non importé)" : base;
                }
                @Override public Action fromString(String s) { return null; }
            });

// Coloration des lignes de la liste déroulante — vert pour les actions
// déjà en base, jaune pour les titres BVMT référencés mais pas encore
// importés (ghost rows, id = 0).
            cbAction.setCellFactory(lv -> new ListCell<Action>() {
                @Override
                protected void updateItem(Action a, boolean empty) {
                    super.updateItem(a, empty);
                    if (empty || a == null) {
                        setText(null);
                        setStyle("");
                        return;
                    }
                    String label = a.getSymbole() + "  —  " + a.getNom();
                    if (a.getId() == 0) {
                        setText(label + "  (non importé)");
                        setStyle("-fx-background-color:#fef9c3;-fx-text-fill:#854d0e;-fx-font-weight:600;");
                    } else {
                        setText(label);
                        setStyle("-fx-background-color:#dcfce7;-fx-text-fill:#166534;-fx-font-weight:600;");
                    }
                }
            });

            if (preselectedId > 0) {
                actions.stream()
                        .filter(a -> a.getId() == preselectedId)
                        .findFirst()
                        .ifPresent(cbAction::setValue);
            }
        } catch (SQLException e) {
            e.printStackTrace();
            lblError.setText("Impossible de charger les actions.");
        }
    }

    /**
     * Pour le mode Achat : combine les actions déjà en base (id > 0) avec
     * les titres BVMT référencés dans BvmtDictionary mais pas encore
     * importés (id = 0, "ghost rows" — même logique que
     * ActionsController.mergeAndDisplay()). Permet à l'utilisateur de voir
     * et sélectionner n'importe quel titre BVMT, même non encore importé,
     * et d'être redirigé vers l'ajout si besoin.
     */
    private List<Action> buildAllActionsForAchat() throws SQLException {
        List<Action> reelles = serviceAction.getActives();

        java.util.Set<String> dejaEnBase = new java.util.HashSet<>();
        for (Action a : reelles) {
            if (a.getIsin() != null) dejaEnBase.add(a.getIsin().toUpperCase());
            if (a.getSymbole() != null) dejaEnBase.add(a.getSymbole().toUpperCase());
        }

        List<Action> merged = new java.util.ArrayList<>(reelles);

        for (Utils.BvmtDictionary.TitreBVMT titre : Utils.BvmtDictionary.getAllTitres()) {
            if (dejaEnBase.contains(titre.isin.toUpperCase())
                    || dejaEnBase.contains(titre.mnemo.toUpperCase())) continue;

            Action ghost = new Action();
            ghost.setId(0);
            ghost.setSymbole(titre.mnemo);
            ghost.setNom(titre.nomBvmt);
            ghost.setIsin(titre.isin);
            ghost.setSecteur(titre.secteurBvmt);
            ghost.setNomIlboursa(titre.nomIlboursa);
            ghost.setMarche("BVMT");
            ghost.setDevise("TND");
            ghost.setActif(true);
            merged.add(ghost);
        }

        merged.sort(Comparator
                .comparingInt((Action a) -> a.getId() > 0 ? 0 : 1)
                .thenComparing(a -> a.getNom() != null ? a.getNom() : ""));

        return merged;
    }

    private List<Action> buildOwnedActionList() throws SQLException {
        return servicePortefeuille.getPositionsOuvertes().stream()
                .map(Portefeuille::getAction)
                .filter(a -> a != null)
                .toList();
    }

    // ── Quantité détenue (vente) ─────────────────────────────────────────
    /**
     * Récupère la quantité actuellement détenue pour l'action sélectionnée
     * et pré-remplit le champ Quantité avec cette valeur — l'utilisateur
     * peut ensuite la réduire pour une vente partielle.
     */
    private void fetchQuantiteDisponible(Action action) {
        try {
            Portefeuille p = servicePortefeuille.getByActionId(action.getId());
            int qte = p != null ? p.getQuantite() : 0;
            quantiteDisponible = qte;
            pmaPositionActuelle = p != null ? p.getPrixMoyenAchat() : -1;
            tfQuantite.setText(String.valueOf(qte));
            if (lblQuantiteDispo != null) {
                lblQuantiteDispo.setText("Disponible : " + qte + " titres");
                lblQuantiteDispo.setStyle("-fx-text-fill:#6b7280;-fx-font-size:11px;-fx-font-weight:700;");
            }
        } catch (SQLException e) {
            e.printStackTrace();
            quantiteDisponible = -1;
            pmaPositionActuelle = -1;
        }
    }
    private void fetchLivePrix(Action action, int myToken) {
        setLivePrixLabel("⏳ Récupération du cours...", "#6b7280");
        tfPrix.setEditable(false);
        tfPrix.setStyle(tfPrix.getStyle() + "-fx-background-color:#f8fafc;");

        Task<Double> task = new Task<>() {
            @Override protected Double call() {
                double cours = -1;
                if (action.getNomIlboursa() != null && !action.getNomIlboursa().isBlank()) {
                    cours = servicePrixMarche.getPrix(action.getNomIlboursa());
                }
                if (cours < 0 && action.getNom() != null) {
                    cours = servicePrixMarche.getPrix(action.getNom());
                }
                if (cours < 0 && action.getSymbole() != null) {
                    cours = servicePrixMarche.getPrix(action.getSymbole());
                }
                return cours;
            }
        };

        task.setOnSucceeded(e -> {
            // Réponse obsolète — l'utilisateur a changé de sélection entre-temps.
            // On l'ignore pour ne pas écraser coursMarcheReference avec le
            // mauvais titre.
            if (myToken != fetchToken) return;

            double cours = task.getValue();
            if (cours >= 0) {
                coursMarcheReference = cours;
                tfPrix.setText(String.format("%.3f", cours));
                tfPrix.setEditable(true);
                tfPrix.setStyle("-fx-background-color:white;-fx-border-color:#e2e8f0;-fx-border-radius:8;-fx-background-radius:8;-fx-padding:0 12;-fx-font-size:13px;");
                setLivePrixLabel("● Cours live BVMT — modifiable", "#166534");
            } else {
                coursMarcheReference = -1;
                tfPrix.setText("");
                tfPrix.setEditable(true);
                tfPrix.setStyle("-fx-background-color:white;-fx-border-color:#e2e8f0;-fx-border-radius:8;-fx-background-radius:8;-fx-padding:0 12;-fx-font-size:13px;");
                setLivePrixLabel("Cours non disponible — saisir manuellement", "#dc2626");
            }
            recalculate();
        });

        task.setOnFailed(e -> {
            if (myToken != fetchToken) return;

            coursMarcheReference = -1;
            tfPrix.setText("");
            tfPrix.setEditable(true);
            setLivePrixLabel("⚠ Erreur réseau — saisir manuellement", "#dc2626");
            recalculate();
        });

        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }
    private void setLivePrixLabel(String text, String color) {
        if (lblPrixSource != null) {
            lblPrixSource.setText(text);
            lblPrixSource.setStyle("-fx-text-fill:" + color + ";-fx-font-size:11px;-fx-font-weight:700;");
        }
    }

    // ── Contrôle de saisie — prix dans ±10% du cours marché ────────────────
    private void validatePrixControle() {
        if (lblControlePrix == null) return;

        if (coursMarcheReference <= 0) {
            lblControlePrix.setText("");
            return;
        }

        Double prix = parsePrixSaisi(tfPrix.getText());
        if (prix == null) {
            lblControlePrix.setText("");
            return;
        }

        double min = coursMarcheReference * 0.9;
        double max = coursMarcheReference * 1.1;

        if (prix < min || prix > max) {
            lblControlePrix.setText(String.format(
                    "⚠ Prix hors zone autorisée (±10%%) : entre %.3f et %.3f TND — cours marché %.3f TND",
                    min, max, coursMarcheReference));
            lblControlePrix.setStyle("-fx-text-fill:#dc2626;-fx-font-size:11px;-fx-font-weight:700;");
        } else {
            lblControlePrix.setText("");
        }
    }
    /**
     * Parse la saisie du champ prix. Si l'utilisateur tape uniquement des
     * chiffres sans séparateur décimal :
     *  - 4 chiffres ou plus → les 3 derniers sont interprétés comme décimales
     *    (ex: "4300" → 4.300, "15880" → 15.880) — aucune action BVMT ne
     *    dépasse ~300 TND, donc un nombre à 4+ chiffres ne peut réalistement
     *    représenter qu'un prix avec décimales implicites.
     *  - 1 à 3 chiffres → traité comme un nombre entier tel quel
     *    (ex: "15" → 15.000, "150" → 150.000).
     * Si un "." ou "," est présent, le nombre est parsé normalement (le
     * cours live auto-rempli, ex: "3.910", reste inchangé).
     */
    private Double parsePrixSaisi(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;

        if (trimmed.contains(".") || trimmed.contains(",")) {
            try {
                return Double.parseDouble(trimmed.replace(',', '.'));
            } catch (NumberFormatException e) {
                return null;
            }
        }

        if (!trimmed.matches("\\d+")) return null;

        try {
            long brut = Long.parseLong(trimmed);
            if (trimmed.length() >= 4) {
                return brut / 1000.0;
            } else {
                return (double) brut;
            }
        } catch (NumberFormatException e) {
            return null;
        }
    }
    /**
     * Parse la saisie du champ quantite en retirant les separateurs de
     * milliers (espaces normales ou insecables) que le formatage au
     * focus-out y a introduits — sans ca, "161 243" ne peut plus etre relu
     * par Integer.parseInt.
     */
    private Integer parseQuantiteSaisie(String raw) {
        if (raw == null) return null;
        String nettoye = raw.trim()
                .replace(" ", "")
                .replace("\u00A0", "");
        if (nettoye.isEmpty()) return null;
        try {
            return Integer.parseInt(nettoye);
        } catch (NumberFormatException e) {
            return null;
        }
    }
    // ── Live total recalculation ───────────────────────────────────────────
    @FXML
    private void recalculate() {
        try {
            int    qty   = Integer.parseInt(tfQuantite.getText().trim());
            Double price = parsePrixSaisi(tfPrix.getText());
            if (price == null) throw new NumberFormatException();
            lblTotal.setText(String.format("%.2f", qty * price));
            lblError.setText("");
        } catch (NumberFormatException e) {
            lblTotal.setText("—");
        }
        validatePrixControle();
    }

    // ── Confirm transaction ───────────────────────────────────────────────
    // ── Confirm transaction ───────────────────────────────────────────────
    @FXML
    private void onConfirm() {
        lblError.setText("");

        Action action = cbAction.getValue();
        if (action == null) { lblError.setText("Veuillez sélectionner une action."); return; }

        int    qty;
        Double prix;
        try {
            qty  = Integer.parseInt(tfQuantite.getText().trim());
            prix = parsePrixSaisi(tfPrix.getText());
            if (prix == null) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            lblError.setText("Quantité et prix doivent être des nombres valides.");
            return;
        }

        if (qty  <= 0) { lblError.setText("La quantité doit être supérieure à 0.");  return; }
        if (prix <= 0) { lblError.setText("Le prix doit être supérieur à 0.");        return; }

        // Contrôle de saisie — prix dans la fourchette ±10% du cours marché
        if (coursMarcheReference > 0) {
            double min = coursMarcheReference * 0.9;
            double max = coursMarcheReference * 1.1;
            if (prix < min || prix > max) {
                lblError.setText(String.format(
                        "Le prix doit rester entre %.3f et %.3f TND (±10%% du cours marché %.3f TND).",
                        min, max, coursMarcheReference));
                return;
            }
        }

        // Vente — ne peut pas dépasser la quantité détenue
        if (!isBuy && quantiteDisponible >= 0 && qty > quantiteDisponible) {
            lblError.setText("Quantité supérieure à la position détenue (" + quantiteDisponible + " disponible).");
            return;
        }

        // Toutes les validations sont passées → demander confirmation à l'utilisateur
        if (demanderConfirmation(action, qty, prix)) {
            executerTransaction(action, qty, prix);
        }
    }

    /**
     * Affiche une popup récapitulative de l'opération et demande une
     * confirmation explicite avant toute écriture en base.
     *
     * @return true si l'utilisateur confirme, false s'il annule
     */
    private boolean demanderConfirmation(Action action, int qty, double prix) {
        double montantTotal = qty * prix;

        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(isBuy ? "Confirmer l'achat" : "Confirmer la vente");
        alert.setHeaderText((isBuy ? "Achat de " : "Vente de ") + action.getSymbole() + " — " + action.getNom());

        StringBuilder msg = new StringBuilder();
        msg.append(String.format("Type          : %s%n", isBuy ? "Achat" : "Vente"));
        msg.append(String.format("Action        : %s — %s%n", action.getSymbole(), action.getNom()));
        msg.append(String.format("Quantité      : %d titres%n", qty));
        msg.append(String.format("Prix unitaire : %.3f TND%n", prix));
        msg.append(String.format("Montant total : %.3f TND%n", montantTotal));

        if (!isBuy && pmaPositionActuelle > 0) {
            double gainEstime = (prix - pmaPositionActuelle) * qty;
            msg.append(String.format("%nPMA actuel      : %.3f TND%n", pmaPositionActuelle));
            msg.append(String.format("Gain/Perte estimé : %+.3f TND", gainEstime));
        }

        alert.setContentText(msg.toString());

        ButtonType btnConfirmer = new ButtonType(
                isBuy ? "Confirmer l'achat" : "Confirmer la vente", ButtonBar.ButtonData.OK_DONE);
        ButtonType btnAnnuler = new ButtonType("Annuler", ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().setAll(btnConfirmer, btnAnnuler);

        return alert.showAndWait().filter(b -> b == btnConfirmer).isPresent();
    }

    /**
     * Exécute réellement la transaction après confirmation de l'utilisateur.
     */
    private void executerTransaction(Action action, int qty, double prix) {
        try {
            int userId = SessionManager.getUtilisateurConnecte().getId();
            if (isBuy) {
                serviceTransaction.executerAchat(action.getId(), userId, qty, prix, null);
                showSuccess("Achat enregistré avec succès !");
            } else {
                serviceTransaction.executerVente(action.getId(), userId, qty, prix, null);
                showSuccess("Vente enregistrée avec succès !");
            }
            goBack();
        } catch (IllegalArgumentException e) {
            lblError.setText(e.getMessage());
        } catch (SQLException e) {
            e.printStackTrace();
            lblError.setText("Erreur base de données : " + e.getMessage());
        } catch (Exception e) {
            // Filet de securite temporaire — revele toute exception non
            // prevue (ex: NullPointerException) qui, avant ce changement,
            // s'imprimait silencieusement en console sans jamais informer
            // l'utilisateur ni bloquer proprement le dialogue.
            e.printStackTrace();
            lblError.setText("Erreur inattendue : " + e.getClass().getSimpleName() + " — " + e.getMessage());
        }
    }

    // ── Navigation ────────────────────────────────────────────────────────
    @FXML
    private void goBack() {
        try {
            String fxml = origin.equals("transactions")
                    ? "/Transactions.fxml" : "/Portefeuille.fxml";
            FXMLLoader loader = new FXMLLoader(getClass().getResource(fxml));
            Node page = loader.load();
            if (origin.equals("transactions")) {
                TransactionsController ctrl = loader.getController();
                ctrl.setContentArea(contentArea);
            } else {
                PortefeuilleController ctrl = loader.getController();
                ctrl.setContentArea(contentArea);
            }
            if (contentArea != null) {
                contentArea.getChildren().clear();
                contentArea.getChildren().add(page);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void showSuccess(String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("Succès");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}