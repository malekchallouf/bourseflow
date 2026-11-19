package Controller;

import Export.RapportExport;
import Export.RapportExport.Format;
import Services.ServiceCoursHistorique;
import Services.ServiceJournee;
import Services.ServiceJournee.Bilan;
import Services.ServiceJournee.Dividende;
import Services.ServiceJournee.Evenement;
import Services.ServiceJournee.TypeEvenement;
import Services.ServiceJournee.Mouvement;
import Services.ServiceJournee.Operation;
import Services.ServiceJournee.PositionModifiee;
import Services.ServicePrixMarche;
import Utils.FormatUtil;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Vue « Aujourd'hui » — journal de la journée de l'entreprise :
 * état de la séance, KPI du jour, journal des opérations, positions modifiées,
 * mouvements du jour (contributions au P/L) et alertes.
 */
public class DashboardJourController implements VueDashboard {

    private static final LocalTime OUVERTURE = LocalTime.of(9, 0);
    private static final LocalTime CLOTURE   = LocalTime.of(14, 10);
    private static final DateTimeFormatter FMT_JJMM  = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter FMT_HEURE = DateTimeFormatter.ofPattern("HH:mm");

    private static final String VERT   = "#16A34A";
    private static final String ROUGE  = "#DC2626";
    private static final String ORANGE = "#D97706";
    private static final String GRIS   = "#8B92AB";

    // ── Bandeau ───────────────────────────────────
    @FXML private Label lblDateJour;
    @FXML private Label lblPastilleMarche;
    @FXML private Label lblEtatMarche;
    @FXML private Label lblEtatCloture;
    @FXML private Label lblReference;

    // ── KPI ───────────────────────────────────────
    @FXML private Label lblPlJour;
    @FXML private Label lblPlJourDetail;
    @FXML private Label lblIndice;
    @FXML private Label lblIndiceDetail;
    @FXML private Label lblNbOps;
    @FXML private Label lblNbOpsDetail;
    @FXML private Label lblFlux;
    @FXML private Label lblFluxDetail;
    @FXML private Label lblPvJour;
    @FXML private Label lblPvJourDetail;

    // ── Blocs ─────────────────────────────────────
    @FXML private VBox boxJournal;
    @FXML private VBox boxPositions;
    @FXML private VBox boxMouvements;
    @FXML private VBox boxAlertes;

    private final ServiceJournee         serviceJournee    = new ServiceJournee();
    private final ServicePrixMarche      servicePrixMarche = new ServicePrixMarche();
    private final ServiceCoursHistorique serviceCoursHist  = new ServiceCoursHistorique();

    // Dernières données affichées — réutilisées par l'export
    private Bilan        dernierBilan;
    private final List<String> dernieresAlertes = new ArrayList<>();

    // ══════════════════════════════════════════════
    // Cycle de vie
    // ══════════════════════════════════════════════

    @FXML
    private void initialize() {
        rafraichir();
    }

    @FXML
    private void actualiser() {
        rafraichir();
    }

    @Override
    public void rafraichir() {
        LocalDate aujourdhui = LocalDate.now();
        String d = aujourdhui.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH));
        lblDateJour.setText(d.substring(0, 1).toUpperCase() + d.substring(1));

        boolean cloturee = serviceCoursHist.journeeEstCloturee(aujourdhui);
        afficherEtatJournee(aujourdhui, cloturee);

        Map<String, Double> coursMap = servicePrixMarche.getTousLesCours();
        Bilan b;
        try {
            b = serviceJournee.bilan(aujourdhui, coursMap);
        } catch (Exception e) {
            e.printStackTrace();
            lblReference.setText("Erreur de chargement : " + e.getMessage());
            return;
        }

        dernierBilan = b;
        afficherKpis(b);
        afficherJournal(b);
        afficherPositions(b);
        afficherMouvements(b);
        afficherAlertes(b, aujourdhui, cloturee);
    }

    // ══════════════════════════════════════════════
    // Bandeau d'état
    // ══════════════════════════════════════════════

    private static boolean estJourDeBourse(LocalDate d) {
        return d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY;
    }

    private void afficherEtatJournee(LocalDate jour, boolean cloturee) {
        LocalTime maintenant = LocalTime.now();
        boolean seance = estJourDeBourse(jour) && !maintenant.isBefore(OUVERTURE) && maintenant.isBefore(CLOTURE);

        if (!estJourDeBourse(jour)) {
            setTexte(lblEtatMarche, "Pas de séance aujourd'hui (week-end)", GRIS);
            lblPastilleMarche.setStyle("-fx-text-fill:" + GRIS + ";-fx-font-size:10px;");
        } else if (seance) {
            setTexte(lblEtatMarche, "Séance en cours · clôture à 14h10", VERT);
            lblPastilleMarche.setStyle("-fx-text-fill:" + VERT + ";-fx-font-size:10px;");
        } else {
            setTexte(lblEtatMarche, maintenant.isBefore(OUVERTURE)
                    ? "Marché fermé · ouverture à 9h00" : "Marché fermé · séance terminée", GRIS);
            lblPastilleMarche.setStyle("-fx-text-fill:" + GRIS + ";-fx-font-size:10px;");
        }

        if (cloturee) {
            setTexte(lblEtatCloture, "✓ Journée clôturée", VERT);
        } else if (estJourDeBourse(jour) && !maintenant.isBefore(CLOTURE)) {
            setTexte(lblEtatCloture, "Journée non clôturée — à faire maintenant", ORANGE);
        } else if (estJourDeBourse(jour)) {
            setTexte(lblEtatCloture, "Clôture possible après 14h10", GRIS);
        } else {
            setTexte(lblEtatCloture, "", GRIS);
        }
    }

    // ══════════════════════════════════════════════
    // KPI
    // ══════════════════════════════════════════════

    private void afficherKpis(Bilan b) {
        // P/L du jour
        if (b.aReference()) {
            lblPlJour.setText(FormatUtil.montantSigne(b.plJour()) + " TND");
            lblPlJour.setStyle(styleGros(couleur(b.plJour())));
            setTexte(lblPlJourDetail, String.format("%s %+.2f%%  vs clôture du %s",
                    b.plJour() >= 0 ? "▲" : "▼", b.plJourPct(), b.dateRef().format(FMT_JJMM)), couleur(b.plJour()));
            lblReference.setText("Référence : clôture du " + b.dateRef().format(FMT_JJMM)
                    + " · valeur " + FormatUtil.montant(b.valeurRef()) + " TND → "
                    + FormatUtil.montant(b.valeurActuelle()) + " TND maintenant");
        } else {
            lblPlJour.setText("—");
            lblPlJour.setStyle(styleGros("#1E2A78"));
            setTexte(lblPlJourDetail, "Aucune clôture de référence", GRIS);
            lblReference.setText("Aucune clôture antérieure : le P/L du jour sera disponible après la première clôture.");
        }

        // Tunindex
        Double varIndice = b.variationIndicePct();
        if (b.indiceLive() != null) {
            lblIndice.setText(FormatUtil.montant(b.indiceLive()));
            lblIndice.setStyle(styleGros("#1E2A78"));
            if (varIndice != null) {
                setTexte(lblIndiceDetail, String.format("%s %+.2f%%  vs clôture du %s",
                        varIndice >= 0 ? "▲" : "▼", varIndice, b.dateRef().format(FMT_JJMM)), couleur(varIndice));
            } else {
                setTexte(lblIndiceDetail, "Pas de valeur de référence", GRIS);
            }
        } else {
            lblIndice.setText("—");
            lblIndice.setStyle(styleGros("#1E2A78"));
            setTexte(lblIndiceDetail, "Non disponible sur ilboursa", GRIS);
        }

        // Opérations
        lblNbOps.setText(FormatUtil.entier(b.operations().size()));
        lblNbOps.setStyle(styleGros("#1E2A78"));
        setTexte(lblNbOpsDetail, FormatUtil.entier(b.nbAchats()) + " achat(s) · "
                + FormatUtil.entier(b.nbVentes()) + " vente(s)", GRIS);

        // Flux net
        lblFlux.setText(FormatUtil.montantSigne(b.fluxNet()) + " TND");
        lblFlux.setStyle(styleGros("#1E2A78"));
        setTexte(lblFluxDetail, "acheté " + FormatUtil.montant(b.montantAchats())
                + " · vendu " + FormatUtil.montant(b.montantVentes()), GRIS);

        // Plus-value réalisée du jour
        lblPvJour.setText(FormatUtil.montantSigne(b.pvRealiseeJour()) + " TND");
        lblPvJour.setStyle(styleGros(b.nbVentes() == 0 ? "#1E2A78" : couleur(b.pvRealiseeJour())));
        setTexte(lblPvJourDetail, b.nbVentes() == 0 ? "aucune vente aujourd'hui"
                : "sur " + FormatUtil.entier(b.nbVentes()) + " vente(s)", GRIS);
    }

    // ══════════════════════════════════════════════
    // Journal des opérations
    // ══════════════════════════════════════════════

    private void afficherJournal(Bilan b) {
        boxJournal.getChildren().clear();
        if (b.operations().isEmpty()) {
            boxJournal.getChildren().add(vide("Aucune opération enregistrée aujourd'hui."));
            return;
        }

        boxJournal.getChildren().add(ligne(true,
                cellule("Heure", 60, false), cellule("Sens", 70, false), cellule("Titre", 110, false),
                cellule("Quantité", 90, true), cellule("Prix", 90, true), cellule("Montant", 130, true),
                cellule("PMA avant", 100, true), cellule("Gain réalisé", 120, true)));

        for (Operation o : b.operations()) {
            Label sens = new Label(o.achat() ? "Achat" : "Vente");
            sens.setStyle(o.achat()
                    ? "-fx-background-color:#dcfce7;-fx-text-fill:#166534;-fx-background-radius:10;-fx-padding:2 8;-fx-font-size:9px;-fx-font-weight:700;"
                    : "-fx-background-color:#fee2e2;-fx-text-fill:#991b1b;-fx-background-radius:10;-fx-padding:2 8;-fx-font-size:9px;-fx-font-weight:700;");
            HBox boxSens = new HBox(sens);
            boxSens.setPrefWidth(70);
            boxSens.setMinWidth(70);
            boxSens.setAlignment(Pos.CENTER_LEFT);

            Label gain = cellule(o.gain() == null ? "—" : FormatUtil.montantSigne(o.gain()), 120, true);
            if (o.gain() != null) gain.setStyle(styleCellule(false) + "-fx-font-weight:700;-fx-text-fill:" + couleur(o.gain()) + ";");

            Label titre = cellule(o.symbole(), 110, false);
            titre.setStyle(styleCellule(false) + "-fx-text-fill:#1E2A78;-fx-font-weight:700;");

            boxJournal.getChildren().add(ligne(false,
                    cellule(o.horodatage().format(FMT_HEURE), 60, false), boxSens, titre,
                    cellule(FormatUtil.entier(o.quantite()), 90, true),
                    cellule(FormatUtil.montant(o.prix()), 90, true),
                    cellule(FormatUtil.montant(o.montant()), 130, true),
                    cellule(o.pmaAvant() > 0 ? FormatUtil.montant(o.pmaAvant()) : "—", 100, true),
                    gain));
        }
    }

    // ══════════════════════════════════════════════
    // Positions modifiées
    // ══════════════════════════════════════════════

    private void afficherPositions(Bilan b) {
        boxPositions.getChildren().clear();
        if (b.positionsModifiees().isEmpty()) {
            boxPositions.getChildren().add(vide("Aucune position modifiée aujourd'hui."));
            return;
        }
        for (PositionModifiee p : b.positionsModifiees()) {
            Label titre = new Label(p.symbole());
            titre.setStyle("-fx-font-family:'Segoe UI';-fx-font-size:12px;-fx-font-weight:800;-fx-text-fill:#1E2A78;");

            String evolution;
            if (p.qteAvant() == 0)      evolution = "Nouvelle ligne";
            else if (p.qteApres() == 0) evolution = "Sortie complète";
            else                        evolution = p.qteApres() > p.qteAvant() ? "Renforcement" : "Allègement";
            Label badge = new Label(evolution);
            badge.setStyle("-fx-background-color:#E8EBFA;-fx-text-fill:#3B4BC8;-fx-background-radius:10;"
                    + "-fx-padding:2 8;-fx-font-size:9px;-fx-font-weight:700;");
            HBox haut = new HBox(8, titre, badge);
            haut.setAlignment(Pos.CENTER_LEFT);

            Label qte = new Label("Quantité : " + FormatUtil.entier(p.qteAvant()) + "  →  " + FormatUtil.entier(p.qteApres()));
            qte.setStyle("-fx-font-family:'Segoe UI';-fx-font-size:10.5px;-fx-text-fill:#3D4560;");
            String pmaTexte = "PMA : " + (p.pmaAvant() > 0 ? FormatUtil.montant(p.pmaAvant()) : "—")
                    + "  →  " + (p.qteApres() > 0 ? FormatUtil.montant(p.pmaApres()) : "—");
            Label pma = new Label(pmaTexte);
            pma.setStyle("-fx-font-family:'Segoe UI';-fx-font-size:10.5px;-fx-text-fill:#8B92AB;");

            VBox carte = new VBox(3, haut, qte, pma);
            carte.setStyle("-fx-padding:8 2;-fx-border-color:transparent transparent #F4F6FB transparent;-fx-border-width:0 0 1 0;");
            boxPositions.getChildren().add(carte);
        }
    }

    // ══════════════════════════════════════════════
    // Mouvements du jour
    // ══════════════════════════════════════════════

    private void afficherMouvements(Bilan b) {
        boxMouvements.getChildren().clear();
        if (!b.aReference() || b.mouvements().isEmpty()) {
            boxMouvements.getChildren().add(vide("Disponible après la première clôture."));
            return;
        }

        List<Mouvement> hausses = b.mouvements().stream().filter(m -> m.contribution() > 0.5).limit(3).toList();
        List<Mouvement> baissesTriees = new ArrayList<>(b.mouvements().stream().filter(m -> m.contribution() < -0.5).toList());
        java.util.Collections.reverse(baissesTriees);
        List<Mouvement> baisses = baissesTriees.stream().limit(3).toList();

        boxMouvements.getChildren().add(sousTitre("▲  Plus fortes contributions", VERT));
        if (hausses.isEmpty()) boxMouvements.getChildren().add(vide("Aucune"));
        hausses.forEach(m -> boxMouvements.getChildren().add(ligneMouvement(m)));

        Label espace = sousTitre("▼  Plus forts reculs", ROUGE);
        espace.setStyle(espace.getStyle() + "-fx-padding:10 0 0 0;");
        boxMouvements.getChildren().add(espace);
        if (baisses.isEmpty()) boxMouvements.getChildren().add(vide("Aucun"));
        baisses.forEach(m -> boxMouvements.getChildren().add(ligneMouvement(m)));
    }

    private HBox ligneMouvement(Mouvement m) {
        Label titre = new Label(m.symbole());
        titre.setStyle("-fx-font-family:'Segoe UI';-fx-font-size:11px;-fx-font-weight:700;-fx-text-fill:#1E2A78;");
        titre.setMinWidth(70);
        Label variation = new Label(m.variationPct() == null ? "" : String.format("%+.2f%%", m.variationPct()));
        variation.setStyle("-fx-font-family:'Segoe UI';-fx-font-size:10px;-fx-text-fill:" + GRIS + ";");
        Label espace = new Label();
        espace.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(espace, Priority.ALWAYS);
        Label montant = new Label(FormatUtil.montantSigne(m.contribution()) + " TND");
        montant.setStyle("-fx-font-family:'Segoe UI';-fx-font-size:11px;-fx-font-weight:700;-fx-text-fill:" + couleur(m.contribution()) + ";");
        HBox l = new HBox(8, titre, variation, espace, montant);
        l.setAlignment(Pos.CENTER_LEFT);
        l.setStyle("-fx-padding:5 2;");
        return l;
    }

    // ══════════════════════════════════════════════
    // Alertes
    // ══════════════════════════════════════════════

    private void afficherAlertes(Bilan b, LocalDate jour, boolean cloturee) {
        boxAlertes.getChildren().clear();
        List<String[]> alertes = new ArrayList<>();   // {couleur, texte}

        if (estJourDeBourse(jour) && !cloturee && !LocalTime.now().isBefore(CLOTURE)) {
            alertes.add(new String[]{ORANGE, "La séance est terminée : pensez à clôturer la journée."});
        }

        // Référence trop ancienne : dernier jour ouvré avant aujourd'hui non clôturé
        if (b.dateRef() != null) {
            LocalDate veille = jour.minusDays(1);
            while (!estJourDeBourse(veille)) veille = veille.minusDays(1);
            if (b.dateRef().isBefore(veille)) {
                alertes.add(new String[]{ORANGE, "Aucune clôture depuis le " + b.dateRef().format(FMT_JJMM)
                        + " : le « P/L du jour » couvre plusieurs séances."});
            }
        }

        if (!b.titresEnRepli().isEmpty()) {
            alertes.add(new String[]{ROUGE, "Cours live introuvable pour " + String.join(", ", b.titresEnRepli())
                    + " : valorisé(s) au PMA, ce qui fausse le P/L."});
        }

        for (Mouvement m : b.mouvements()) {
            if (m.variationPct() != null && Math.abs(m.variationPct()) >= 4) {
                alertes.add(new String[]{m.variationPct() > 0 ? VERT : ROUGE,
                        String.format("%s varie de %+.2f%% depuis la dernière clôture.", m.symbole(), m.variationPct())});
            }
        }

        for (Dividende d : b.dividendesDuJour()) {
            alertes.add(new String[]{"#3B4BC8", String.format(
                    "Détachement du dividende %s aujourd'hui : %s TND × %s titres. "
                            + "Le cours baisse mécaniquement du montant du dividende.",
                    d.symbole(), FormatUtil.montant(d.montantParAction()), FormatUtil.entier(d.quantite()))});
        }

        // ── Événements à venir (dividendes) ─────────
        for (Evenement e : b.evenements()) {
            long jours = ChronoUnit.DAYS.between(jour, e.date());
            String quand = jours == 0 ? "aujourd'hui" : jours == 1 ? "demain"
                    : "dans " + jours + " jours (le " + e.date().format(FMT_JJMM) + ")";
            String texte = e.type() == TypeEvenement.DETACHEMENT
                    ? String.format("📅 Détachement du dividende %s %s : %s TND × %s titres ≈ %s TND. "
                            + "Le cours baissera mécaniquement du montant du dividende ce jour-là.",
                    e.symbole(), quand, FormatUtil.montant(e.montantParAction()),
                    FormatUtil.entier(e.quantite()), FormatUtil.montant(e.montantTotal()))
                    : String.format("💰 Mise en paiement du dividende %s %s : ≈ %s TND attendus (%s titres).",
                    e.symbole(), quand, FormatUtil.montant(e.montantTotal()), FormatUtil.entier(e.quantite()));
            alertes.add(new String[]{"#3B4BC8", texte});
        }

        dernieresAlertes.clear();
        alertes.forEach(a -> dernieresAlertes.add(a[1]));

        if (alertes.isEmpty()) {
            Label ok = new Label("✓  Rien à signaler.");
            ok.setStyle("-fx-font-family:'Segoe UI';-fx-font-size:11px;-fx-font-weight:700;-fx-text-fill:" + VERT + ";");
            boxAlertes.getChildren().add(ok);
            return;
        }
        for (String[] a : alertes) {
            Label puce = new Label("●");
            puce.setStyle("-fx-text-fill:" + a[0] + ";-fx-font-size:9px;");
            puce.setMinWidth(12);
            Label texte = new Label(a[1]);
            texte.setWrapText(true);
            texte.setMaxWidth(Double.MAX_VALUE);
            texte.setStyle("-fx-font-family:'Segoe UI';-fx-font-size:11px;-fx-text-fill:#3D4560;");
            HBox.setHgrow(texte, Priority.ALWAYS);
            HBox l = new HBox(6, puce, texte);
            l.setAlignment(Pos.TOP_LEFT);
            l.setStyle("-fx-padding:4 0;");
            boxAlertes.getChildren().add(l);
        }
    }

    // ══════════════════════════════════════════════
    // Export
    // ══════════════════════════════════════════════

    @Override
    public RapportExport construireRapport() {
        Bilan b = dernierBilan;
        if (b == null) return null;
        LocalDate jour = LocalDate.now();

        RapportExport r = new RapportExport("Journée du " + jour.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                b.aReference() ? "Référence : clôture du " + b.dateRef().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                        : "Aucune clôture de référence",
                "BourseFlow_Journee_" + jour.format(DateTimeFormatter.ofPattern("yyyyMMdd")));

        r.kpi("P/L du jour", lblPlJour.getText(), lblPlJourDetail.getText());
        r.kpi("Tunindex", lblIndice.getText(), lblIndiceDetail.getText());
        r.kpi("Opérations du jour", lblNbOps.getText(), lblNbOpsDetail.getText());
        r.kpi("Flux net (achats − ventes)", lblFlux.getText(), lblFluxDetail.getText());
        r.kpi("Plus-value réalisée du jour", lblPvJour.getText(), lblPvJourDetail.getText());

        r.section("État de la journée", List.of(lblEtatMarche.getText(), lblEtatCloture.getText(), lblReference.getText())
                .stream().filter(s -> s != null && !s.isBlank()).toList());
        r.section("Alertes", dernieresAlertes.isEmpty() ? List.of("Rien à signaler.") : dernieresAlertes);

        // ── Journal des opérations ──────────────────
        RapportExport.Tableau tJournal = r.tableau("Journal des opérations du jour",
                RapportExport.col("Heure", Format.TEXTE, 0.7f),
                RapportExport.col("Sens", Format.TEXTE, 0.7f),
                RapportExport.col("Titre", Format.TEXTE, 0.9f),
                RapportExport.col("Quantité", Format.ENTIER, 0.9f),
                RapportExport.col("Prix", Format.MONTANT, 0.9f),
                RapportExport.col("Montant", Format.MONTANT, 1.3f),
                RapportExport.col("PMA avant", Format.MONTANT, 1f),
                RapportExport.col("Gain réalisé", Format.MONTANT_SIGNE, 1.2f));
        for (Operation o : b.operations()) {
            tJournal.ligne(o.horodatage().format(FMT_HEURE), o.achat() ? "Achat" : "Vente", o.symbole(),
                    o.quantite(), o.prix(), o.montant(), o.pmaAvant() > 0 ? o.pmaAvant() : null, o.gain());
        }

        // ── Positions modifiées ─────────────────────
        RapportExport.Tableau tPos = r.tableau("Positions modifiées",
                RapportExport.col("Titre", Format.TEXTE, 1f),
                RapportExport.col("Évolution", Format.TEXTE, 1.3f),
                RapportExport.col("Qté avant", Format.ENTIER, 1f),
                RapportExport.col("Qté après", Format.ENTIER, 1f),
                RapportExport.col("PMA avant", Format.MONTANT, 1f),
                RapportExport.col("PMA après", Format.MONTANT, 1f));
        for (PositionModifiee p : b.positionsModifiees()) {
            String evolution = p.qteAvant() == 0 ? "Nouvelle ligne" : p.qteApres() == 0 ? "Sortie complète"
                    : p.qteApres() > p.qteAvant() ? "Renforcement" : "Allègement";
            tPos.ligne(p.symbole(), evolution, p.qteAvant(), p.qteApres(),
                    p.pmaAvant() > 0 ? p.pmaAvant() : null, p.qteApres() > 0 ? p.pmaApres() : null);
        }

        // ── Contributions au P/L ────────────────────
        if (b.aReference()) {
            RapportExport.Tableau tMvt = r.tableau("Contributions au P/L du jour",
                    RapportExport.col("Titre", Format.TEXTE, 1f),
                    RapportExport.col("Variation du cours", Format.PCT, 1f),
                    RapportExport.col("Contribution (TND)", Format.MONTANT_SIGNE, 1.3f));
            for (Mouvement m : b.mouvements()) tMvt.ligne(m.symbole(), m.variationPct(), m.contribution());
            tMvt.ligne("TOTAL", null, b.plJour());
        }
        return r;
    }

    // ══════════════════════════════════════════════
    // Utilitaires d'affichage
    // ══════════════════════════════════════════════

    private static String couleur(double v) { return v >= 0 ? VERT : ROUGE; }

    private static String styleGros(String couleur) {
        return "-fx-font-size:22px;-fx-font-weight:800;-fx-font-family:'Segoe UI';-fx-text-fill:" + couleur + ";";
    }

    private static void setTexte(Label l, String texte, String couleur) {
        l.setText(texte);
        l.setStyle("-fx-font-size:10px;-fx-font-weight:700;-fx-font-family:'Segoe UI';-fx-text-fill:" + couleur + ";");
    }

    private static String styleCellule(boolean entete) {
        return "-fx-font-family:'Segoe UI';-fx-font-size:10.5px;"
                + (entete ? "-fx-text-fill:#8B92AB;-fx-font-weight:700;" : "-fx-text-fill:#3D4560;-fx-font-weight:600;");
    }

    private static Label cellule(String texte, double largeur, boolean droite) {
        Label l = new Label(texte);
        l.setPrefWidth(largeur);
        l.setMinWidth(largeur);
        l.setAlignment(droite ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        l.setStyle(styleCellule(false));
        return l;
    }

    private static HBox ligne(boolean entete, javafx.scene.Node... cellules) {
        HBox l = new HBox(cellules);
        l.setAlignment(Pos.CENTER_LEFT);
        if (entete) {
            for (javafx.scene.Node n : cellules) if (n instanceof Label lb) lb.setStyle(styleCellule(true));
            l.setStyle("-fx-padding:7 2;-fx-border-color:transparent transparent #E5E8F2 transparent;-fx-border-width:0 0 1.5 0;");
        } else {
            l.setStyle("-fx-padding:7 2;-fx-border-color:transparent transparent #F4F6FB transparent;-fx-border-width:0 0 1 0;");
        }
        return l;
    }

    private static Label sousTitre(String texte, String couleur) {
        Label l = new Label(texte);
        l.setStyle("-fx-font-family:'Segoe UI';-fx-font-size:10px;-fx-font-weight:800;-fx-text-fill:" + couleur + ";");
        return l;
    }

    private static Label vide(String texte) {
        Label l = new Label(texte);
        l.setWrapText(true);
        l.setStyle("-fx-text-fill:#8B92AB;-fx-font-size:11px;-fx-font-family:'Segoe UI';");
        return l;
    }
}
