package Controller;

import Entities.CoursHistorique;
import Services.ServiceCoursHistorique;
import Utils.FormatUtil;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.StackPane;
import javafx.util.StringConverter;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Consultation du portefeuille tel qu'il était à une date clôturée.
 *
 * Toutes les valeurs affichées (cours, quantité, PMA) proviennent des
 * snapshots de cours_historique enregistrés lors de la clôture de la
 * journée — rien n'est recalculé depuis l'état actuel du portefeuille.
 * La page est en lecture seule : ni édition, ni transaction.
 */
public class PortefeuilleHistoriqueController {

    @FXML private DatePicker                              datePicker;
    @FXML private Label                                   lblInfoDate;
    @FXML private Label                                   lblValorisation;
    @FXML private Label                                   lblSoldeComptable;
    @FXML private Label                                   lblPlLatent;
    @FXML private Label                                   lblNbPositions;
    @FXML private Label                                   lblPlaceholder;
    @FXML private Label                                   lblStatus;
    @FXML private TableView<CoursHistorique>              tableHistorique;
    @FXML private TableColumn<CoursHistorique, String>    colIsin;
    @FXML private TableColumn<CoursHistorique, String>    colNom;
    @FXML private TableColumn<CoursHistorique, String>    colSecteur;
    @FXML private TableColumn<CoursHistorique, Void>      colQuantite;
    @FXML private TableColumn<CoursHistorique, Void>      colPma;
    @FXML private TableColumn<CoursHistorique, Void>      colCours;
    @FXML private TableColumn<CoursHistorique, Void>      colValorisation;
    @FXML private TableColumn<CoursHistorique, Void>      colSoldeComptable;
    @FXML private TableColumn<CoursHistorique, Void>      colPL;
    @FXML private TableColumn<CoursHistorique, Void>      colPLPct;
    @FXML private TableColumn<CoursHistorique, Void>      colPoids;

    private final ServiceCoursHistorique service = new ServiceCoursHistorique();
    private Set<LocalDate>  setDatesCloturees = new HashSet<>();
    private StackPane      contentArea;
    private List<LocalDate> datesCloturees;
    private double          totalValorisation = 0;

    private static final DateTimeFormatter FMT_LONG =
            DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH);
    private static final DateTimeFormatter FMT_COURT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public void setContentArea(StackPane contentArea) { this.contentArea = contentArea; }

    // ══════════════════════════════════════════════
    // Lifecycle
    // ══════════════════════════════════════════════

    @FXML
    private void initialize() {
        setupColumns();
        chargerDatesDisponibles();

        datePicker.setConverter(new StringConverter<>() {
            @Override public String toString(LocalDate d) {
                return d == null ? "" : d.format(FMT_COURT);
            }
            @Override public LocalDate fromString(String s) {
                return (s == null || s.isBlank()) ? null : LocalDate.parse(s, FMT_COURT);
            }
        });

        // Seules les dates effectivement clôturées sont sélectionnables —
        // les autres n'ont aucun snapshot à afficher.
        datePicker.setDayCellFactory(dp -> new DateCell() {
            @Override public void updateItem(LocalDate date, boolean empty) {
                super.updateItem(date, empty);
                boolean dispo = date != null && setDatesCloturees.contains(date);
                setDisable(empty || !dispo);
                if (!dispo && !empty) {
                    setStyle("-fx-background-color:#F7F8FC;-fx-text-fill:#C7CBD9;");
                }
            }
        });

        datePicker.valueProperty().addListener((obs, ancienne, nouvelle) -> {
            if (nouvelle != null) chargerPortefeuille(nouvelle);
        });

        // Ouvre sur la dernière clôture disponible
        if (!datesCloturees.isEmpty()) {
            datePicker.setValue(datesCloturees.get(0));
        } else {
            lblPlaceholder.setText("Aucune journée clôturée pour le moment.\n"
                    + "Utilisez « Clôture de la journée » pour enregistrer un premier snapshot.");
            lblInfoDate.setText("Aucune donnée historique");
        }
    }


    private void chargerDatesDisponibles() {
        try {
            datesCloturees = service.getDatesCloturees();
            // Vide et remplit le MEME Set au lieu de reaffecter la reference —
            // la lambda du dayCellFactory capture cette reference une seule
            // fois, donc une reaffectation la laisserait pointer sur l'ancien
            // Set vide et griserait toutes les dates.
            setDatesCloturees.clear();
            setDatesCloturees.addAll(datesCloturees);

            System.out.println("[Historique] " + datesCloturees.size()
                    + " dates clôturées chargées : " + datesCloturees);

            lblStatus.setText(FormatUtil.entier(datesCloturees.size())
                    + " journée(s) clôturée(s) disponible(s)");
        } catch (SQLException e) {
            e.printStackTrace();
            datesCloturees = List.of();
            setDatesCloturees.clear();
            lblStatus.setText("Erreur de chargement des dates.");
        }
    }

    // ══════════════════════════════════════════════
    // Navigation entre dates
    // ══════════════════════════════════════════════

    @FXML
    private void jourPrecedent() {
        deplacerDate(1);   // la liste est triée du plus récent au plus ancien
    }

    @FXML
    private void jourSuivant() {
        deplacerDate(-1);
    }

    private void deplacerDate(int decalage) {
        LocalDate courante = datePicker.getValue();
        if (courante == null || datesCloturees.isEmpty()) return;
        int index = datesCloturees.indexOf(courante);
        if (index < 0) return;
        int cible = index + decalage;
        if (cible >= 0 && cible < datesCloturees.size()) {
            datePicker.setValue(datesCloturees.get(cible));
        }
    }

    // ══════════════════════════════════════════════
    // Chargement des données
    // ══════════════════════════════════════════════

    private void chargerPortefeuille(LocalDate date) {
        try {
            List<CoursHistorique> lignes = service.getPortefeuilleADate(date);

            totalValorisation = lignes.stream()
                    .mapToDouble(CoursHistorique::getValorisation).sum();
            double totalSolde = lignes.stream()
                    .mapToDouble(CoursHistorique::getSoldeComptable).sum();
            double totalPl = totalValorisation - totalSolde;

            ObservableList<CoursHistorique> items = FXCollections.observableArrayList(lignes);
            tableHistorique.setItems(items);

            lblValorisation.setText(FormatUtil.montant(totalValorisation) + " TND");
            lblSoldeComptable.setText(FormatUtil.montant(totalSolde) + " TND");
            lblNbPositions.setText(FormatUtil.entier(lignes.size()));

            lblPlLatent.setText(FormatUtil.montantSigne(totalPl) + " TND");
            lblPlLatent.setStyle("-fx-font-size:18px;-fx-font-weight:800;-fx-font-family:'Segoe UI';"
                    + "-fx-text-fill:" + (totalPl >= 0 ? "#16A34A" : "#DC2626") + ";");

            String libelle = date.format(FMT_LONG);
            lblInfoDate.setText("Portefeuille au "
                    + libelle.substring(0, 1).toUpperCase() + libelle.substring(1));

            lblStatus.setText(FormatUtil.entier(lignes.size()) + " position(s) au "
                    + date.format(FMT_COURT) + "  —  "
                    + FormatUtil.entier(datesCloturees.size()) + " journée(s) disponible(s)");

            if (lignes.isEmpty()) {
                lblPlaceholder.setText("Aucune position détenue à cette date.");
            }

        } catch (SQLException e) {
            e.printStackTrace();
            lblStatus.setText("Erreur de chargement : " + e.getMessage());
        }
    }

    // ══════════════════════════════════════════════
    // Colonnes
    // ══════════════════════════════════════════════

    private void setupColumns() {
        tableHistorique.setRowFactory(tv -> new TableRow<>() {
            @Override protected void updateItem(CoursHistorique item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setStyle(""); return; }
                String secteur = (item.getAction() != null && item.getAction().getSecteur() != null)
                        ? item.getAction().getSecteur().toUpperCase() : "";
                setStyle("-fx-background-color:" + getSecteurColor(secteur) + ";");
            }
        });

        colIsin.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getAction() != null && d.getValue().getAction().getIsin() != null
                        ? d.getValue().getAction().getIsin() : "—"));
        colIsin.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                setText(empty ? null : v);
                setStyle("-fx-font-family:monospace;-fx-font-size:11px;-fx-text-fill:#5A6178;");
            }
        });

        colNom.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getAction() != null ? d.getValue().getAction().getNom() : "—"));
        colNom.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                setText(empty ? null : v);
                setStyle("-fx-font-weight:700;-fx-font-size:12px;-fx-text-fill:#1E2A78;");
            }
        });

        colSecteur.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getAction() != null && d.getValue().getAction().getSecteur() != null
                        ? d.getValue().getAction().getSecteur() : "—"));
        colSecteur.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                setText(empty ? null : v);
                setStyle("-fx-font-size:11px;-fx-text-fill:#3B4BC8;-fx-font-weight:600;");
            }
        });

        cellulePersonnalisee(colQuantite,
                ch -> FormatUtil.entier(ch.getQuantite()), Pos.CENTER, false);
        cellulePersonnalisee(colPma,
                ch -> FormatUtil.montant(ch.getPma()), Pos.CENTER_RIGHT, false);
        cellulePersonnalisee(colCours,
                ch -> FormatUtil.montant(ch.getCours()), Pos.CENTER_RIGHT, true);
        cellulePersonnalisee(colValorisation,
                ch -> FormatUtil.montant(ch.getValorisation()), Pos.CENTER_RIGHT, false);
        cellulePersonnalisee(colSoldeComptable,
                ch -> FormatUtil.montant(ch.getSoldeComptable()), Pos.CENTER_RIGHT, false);

        colPL.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setText(null); return; }
                CoursHistorique ch = getTableView().getItems().get(getIndex());
                double pl = ch.getPlusValueLatente();
                setText(FormatUtil.montantSigne(pl));
                setStyle("-fx-font-size:12px;-fx-font-weight:700;-fx-text-fill:"
                        + (pl >= 0 ? "#16A34A" : "#DC2626") + ";");
                setAlignment(Pos.CENTER_RIGHT);
            }
        });

        colPLPct.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setText(null); return; }
                CoursHistorique ch = getTableView().getItems().get(getIndex());
                double pct = ch.getPlusValuePct();
                setText(String.format("%+.2f%%", pct));
                setStyle("-fx-font-size:11px;-fx-font-weight:700;-fx-text-fill:"
                        + (pct >= 0 ? "#16A34A" : "#DC2626") + ";");
                setAlignment(Pos.CENTER);
            }
        });

        colPoids.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setText(null); return; }
                CoursHistorique ch = getTableView().getItems().get(getIndex());
                double poids = totalValorisation > 0
                        ? (ch.getValorisation() / totalValorisation) * 100 : 0;
                setText(String.format("%.1f%%", poids));
                setStyle("-fx-font-size:11px;-fx-font-weight:700;-fx-text-fill:#5A6178;");
                setAlignment(Pos.CENTER);
            }
        });
    }

    /** Fabrique une colonne texte simple à partir d'un extracteur. */
    private void cellulePersonnalisee(TableColumn<CoursHistorique, Void> colonne,
                                      java.util.function.Function<CoursHistorique, String> extracteur,
                                      Pos alignement, boolean gras) {
        colonne.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) { setText(null); return; }
                CoursHistorique ch = getTableView().getItems().get(getIndex());
                setText(extracteur.apply(ch));
                setStyle("-fx-font-size:12px;-fx-text-fill:#3D4560;"
                        + (gras ? "-fx-font-weight:700;" : "-fx-font-weight:600;"));
                setAlignment(alignement);
            }
        });
    }

    // ══════════════════════════════════════════════
    // Couleurs sectorielles
    // ══════════════════════════════════════════════

    private String getSecteurColor(String secteur) {
        if (secteur == null || secteur.isBlank()) return "#f3f4f6";

        if (secteur.contains("BANQUE"))           return "#dbeafe";
        if (secteur.contains("ASSURANCE"))        return "#fce7f3";
        if (secteur.contains("LEASING") || secteur.contains("SERVICES FINANCIERS"))
            return "#ede9fe";
        if (secteur.contains("AGRO") || secteur.contains("BOISSON"))
            return "#dcfce7";
        if (secteur.contains("DISTRIBUTION"))     return "#fef9c3";
        if (secteur.contains("PRODUITS MENAGERS") || secteur.contains("SOIN PERSONNEL"))
            return "#f5f3ff";
        if (secteur.contains("BIENS") || secteur.contains("INDUSTRIE"))
            return "#ffedd5";
        if (secteur.contains("TECHNOLOGIE"))      return "#e0f2fe";
        if (secteur.contains("TELECOM"))          return "#cffafe";
        if (secteur.contains("BATIMENT") || secteur.contains("MATERIAUX DE CONSTRUCTION"))
            return "#f0fdf4";
        if (secteur.contains("CHIMIE"))           return "#ecfccb";
        if (secteur.contains("AUTOMOBILE"))       return "#fff7ed";
        if (secteur.contains("SANTE"))            return "#fdf4ff";
        if (secteur.contains("VOYAGE") || secteur.contains("LOISIRS") || secteur.contains("TRANSPORT"))
            return "#f0f9ff";
        if (secteur.contains("IMMOBILIER"))       return "#fafaf9";
        if (secteur.contains("MATIERES"))         return "#C7EABB";
        if (secteur.contains("PETROLE") || secteur.contains("GAZ"))
            return "#fef3c7";
        if (secteur.contains("TEXTILE"))          return "#ede0fe";

        return "#f3f4f6";
    }
}