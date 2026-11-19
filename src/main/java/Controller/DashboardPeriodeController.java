package Controller;

import Components.AnalysePerformance;
import Components.CourbeComparaison;
import Export.ExportUtil;
import Export.RapportExport;
import Export.RapportExport.Format;
import Services.ServicePeriode;
import Services.ServicePeriode.Contribution;
import Services.ServicePeriode.DividendePercu;
import Services.ServicePeriode.Operation;
import Services.ServicePeriode.Rapport;
import Services.ServicePerformance.SerieComparaison;
import Utils.FormatUtil;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.DateCell;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Vue « Période » — rapport de performance entre deux dates clôturées :
 * sélection des dates (ou raccourcis 1M / 3M / YTD / Tout), KPI de la période,
 * courbe + analyse, contribution de chaque titre et mouvements du portefeuille.
 * L'export (Excel / PDF) est géré par la coquille du Dashboard via construireRapport().
 */
public class DashboardPeriodeController implements VueDashboard {

    private static final DateTimeFormatter FMT_JJMM   = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter FMT_JJMMAA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String VERT = "#16A34A", ROUGE = "#DC2626", GRIS = "#8B92AB", BLEU = "#1E2A78";

    private static final String STYLE_RACCOURCI =
            "-fx-font-family:'Segoe UI';-fx-font-size:11px;-fx-font-weight:700;-fx-padding:6 12;"
                    + "-fx-background-radius:8;-fx-cursor:hand;";
    private static final String RACCOURCI_ACTIF   = STYLE_RACCOURCI + "-fx-background-color:#1E2A78;-fx-text-fill:white;";
    private static final String RACCOURCI_INACTIF = STYLE_RACCOURCI + "-fx-background-color:#E8EBFA;-fx-text-fill:#1E2A78;";

    // ── Sélection ─────────────────────────────────
    @FXML private DatePicker dpDebut;
    @FXML private DatePicker dpFin;
    @FXML private Button     btn1M;
    @FXML private Button     btn3M;
    @FXML private Button     btnYtd;
    @FXML private Button     btnTout;
    @FXML private Label      lblInfoPeriode;

    // ── KPI ───────────────────────────────────────
    @FXML private Label lblPerfPf;
    @FXML private Label lblPerfPfDetail;
    @FXML private Label lblPerfIndice;
    @FXML private Label lblPerfIndiceDetail;
    @FXML private Label lblEcart;
    @FXML private Label lblEcartDetail;
    @FXML private Label lblGain;
    @FXML private Label lblGainDetail;
    @FXML private Label lblPv;
    @FXML private Label lblPvDetail;

    // ── Blocs ─────────────────────────────────────
    @FXML private CourbeComparaison  courbePeriode;
    @FXML private AnalysePerformance analysePeriode;
    @FXML private VBox               boxContributions;
    @FXML private VBox               boxMouvementsPortefeuille;

    private final ServicePeriode servicePeriode = new ServicePeriode();

    // Ensemble réutilisé (jamais réaffecté) : les DateCell le consultent à chaque affichage
    private final Set<LocalDate> datesDisponibles = new HashSet<>();
    private final List<LocalDate> datesTriees     = new ArrayList<>();

    private boolean majEnCours;     // évite de relancer l'analyse pendant un changement programmé des dates
    private Button  raccourciActif;
    private Rapport dernierRapport;

    // ══════════════════════════════════════════════
    // Cycle de vie
    // ══════════════════════════════════════════════

    @FXML
    private void initialize() {
        for (DatePicker dp : new DatePicker[]{dpDebut, dpFin}) {
            dp.setEditable(false);
            dp.setDayCellFactory(p -> new DateCell() {
                @Override
                public void updateItem(LocalDate date, boolean empty) {
                    super.updateItem(date, empty);
                    boolean ok = !empty && date != null && datesDisponibles.contains(date);
                    setDisable(!ok);
                    if (!ok) setStyle("-fx-text-fill:#C9CEE0;");
                }
            });
            dp.valueProperty().addListener((obs, a, b) -> {
                if (majEnCours) return;
                selectionnerRaccourci(null);    // choix manuel : plus de raccourci actif
                analyser();
            });
        }
        rafraichir();
    }

    @Override
    public void rafraichir() {
        try {
            List<LocalDate> dates = servicePeriode.datesCloturees();
            datesDisponibles.clear();
            datesDisponibles.addAll(dates);
            datesTriees.clear();
            datesTriees.addAll(dates);
        } catch (Exception e) {
            e.printStackTrace();
            info("Impossible de charger les dates clôturées : " + e.getMessage(), ROUGE);
            return;
        }

        if (datesTriees.size() < 2) {
            info("Il faut au moins 2 journées clôturées pour analyser une période ("
                    + datesTriees.size() + " disponible).", GRIS);
            return;
        }

        boolean selectionValide = dpDebut.getValue() != null && dpFin.getValue() != null
                && datesDisponibles.contains(dpDebut.getValue()) && datesDisponibles.contains(dpFin.getValue());
        if (raccourciActif != null)  raccourciActif.fire();      // recalcule le raccourci avec les nouvelles clôtures
        else if (selectionValide)    analyser();
        else                         periodeTout();
    }

    // ══════════════════════════════════════════════
    // Raccourcis de période
    // ══════════════════════════════════════════════

    @FXML private void periode1M()   { appliquerRaccourci(btn1M,   derniere().minusMonths(1)); }
    @FXML private void periode3M()   { appliquerRaccourci(btn3M,   derniere().minusMonths(3)); }
    @FXML private void periodeYtd()  { appliquerRaccourci(btnYtd,  LocalDate.of(derniere().getYear(), 1, 1)); }
    @FXML private void periodeTout() { appliquerRaccourci(btnTout, datesTriees.isEmpty() ? null : datesTriees.get(0)); }

    /**
     * Affiche la période demandée (appelé depuis la Vue globale) : les dates
     * sont ramenées aux clôtures disponibles les plus proches à l'intérieur.
     */
    public void afficherPeriode(LocalDate debut, LocalDate fin) {
        if (datesTriees.size() < 2) return;
        LocalDate d = datesTriees.stream().filter(x -> !x.isBefore(debut)).findFirst().orElse(datesTriees.get(0));
        LocalDate f = datesTriees.stream().filter(x -> !x.isAfter(fin)).reduce((a, b) -> b)
                .orElse(datesTriees.get(datesTriees.size() - 1));
        if (!d.isBefore(f)) return;

        majEnCours = true;
        dpDebut.setValue(d);
        dpFin.setValue(f);
        majEnCours = false;
        selectionnerRaccourci(null);
        analyser();
    }

    private LocalDate derniere() {
        return datesTriees.isEmpty() ? LocalDate.now() : datesTriees.get(datesTriees.size() - 1);
    }

    /** Fin = dernière clôture ; début = première clôture à partir de la date souhaitée. */
    private void appliquerRaccourci(Button bouton, LocalDate debutSouhaite) {
        if (datesTriees.size() < 2 || debutSouhaite == null) return;
        LocalDate fin = derniere();
        LocalDate debut = datesTriees.stream()
                .filter(d -> !d.isBefore(debutSouhaite) && d.isBefore(fin))
                .findFirst()
                .orElse(datesTriees.get(datesTriees.size() - 2));

        majEnCours = true;
        dpDebut.setValue(debut);
        dpFin.setValue(fin);
        majEnCours = false;

        selectionnerRaccourci(bouton);
        analyser();

        if (debutSouhaite.isBefore(datesTriees.get(0)) && bouton != btnTout) {
            info(lblInfoPeriode.getText() + "  ·  L'historique ne remonte qu'au "
                    + datesTriees.get(0).format(FMT_JJMMAA) + ".", GRIS);
        }
    }

    private void selectionnerRaccourci(Button bouton) {
        raccourciActif = bouton;
        for (Button b : new Button[]{btn1M, btn3M, btnYtd, btnTout}) {
            b.setStyle(b == bouton ? RACCOURCI_ACTIF : RACCOURCI_INACTIF);
        }
    }

    // ══════════════════════════════════════════════
    // Analyse
    // ══════════════════════════════════════════════

    private void analyser() {
        LocalDate debut = dpDebut.getValue(), fin = dpFin.getValue();
        if (debut == null || fin == null) return;
        if (!debut.isBefore(fin)) {
            info("La date de début doit précéder la date de fin.", ROUGE);
            dernierRapport = null;
            return;
        }

        Rapport r;
        try {
            r = servicePeriode.rapport(debut, fin);
        } catch (Exception e) {
            e.printStackTrace();
            info("Erreur lors du calcul : " + e.getMessage(), ROUGE);
            return;
        }
        dernierRapport = r;

        long nbClotures = datesTriees.stream().filter(d -> !d.isBefore(debut) && !d.isAfter(fin)).count();
        info(nbClotures + " clôtures du " + debut.format(FMT_JJMMAA) + " au " + fin.format(FMT_JJMMAA)
                + " · " + (r.nbAchats() + r.nbVentes()) + " opération(s)", GRIS);

        afficherKpis(r);

        // Courbe + analyse (titre le plus lourd à la fin de la période)
        courbePeriode.afficher(r.serie());
        Contribution principale = r.contributions().stream()
                .max((a, b) -> Double.compare(a.valeurFin(), b.valeurFin())).orElse(null);
        double poids = principale != null && r.valeurFin() > 0 ? principale.valeurFin() / r.valeurFin() * 100 : 0;
        analysePeriode.afficher(r.serie(), principale != null ? principale.symbole() : null, poids);

        afficherContributions(r);
        afficherMouvementsPortefeuille(r);
    }

    private void afficherKpis(Rapport r) {
        SerieComparaison s = r.serie();
        if (s != null && s.exploitable()) {
            String periode = "du " + s.debut().format(FMT_JJMM) + " au " + s.fin().format(FMT_JJMM);
            gros(lblPerfPf, String.format("%+.2f%%", s.perfPf()), couleur(s.perfPf()));
            petit(lblPerfPfDetail, "TWR " + periode, GRIS);
            gros(lblPerfIndice, String.format("%+.2f%%", s.perfIndice()), couleur(s.perfIndice()));
            petit(lblPerfIndiceDetail, "même période", GRIS);

            double e = s.ecart();
            gros(lblEcart, String.format("%+.2f pts", e), couleur(e));
            petit(lblEcartDetail, Math.abs(e) < 0.5 ? "en ligne avec le marché"
                    : e > 0 ? "surperformance" : "sous-performance", couleur(e));
        } else {
            for (Label l : new Label[]{lblPerfPf, lblPerfIndice, lblEcart}) gros(l, "—", BLEU);
            petit(lblPerfPfDetail, "historique insuffisant", GRIS);
            petit(lblPerfIndiceDetail, "", GRIS);
            petit(lblEcartDetail, "", GRIS);
        }

        gros(lblGain, FormatUtil.montantSigne(r.resultatTotal()) + " TND", couleur(r.resultatTotal()));
        petit(lblGainDetail, FormatUtil.montant(r.valeurDebut()) + " → " + FormatUtil.montant(r.valeurFin())
                + " · flux " + FormatUtil.montantSigne(r.fluxNet())
                + (r.totalDividendes() > 0 ? " · div. " + FormatUtil.montant(r.totalDividendes()) : ""), GRIS);

        gros(lblPv, FormatUtil.montantSigne(r.pvRealisee()) + " TND", r.nbVentes() == 0 ? BLEU : couleur(r.pvRealisee()));
        petit(lblPvDetail, r.nbVentes() == 0 ? "aucune vente sur la période"
                : "sur " + FormatUtil.entier(r.nbVentes()) + " vente(s)", GRIS);
    }

    // ══════════════════════════════════════════════
    // Contributions par titre
    // ══════════════════════════════════════════════

    private void afficherContributions(Rapport r) {
        boxContributions.getChildren().clear();
        if (r.contributions().isEmpty()) {
            boxContributions.getChildren().add(vide("Aucune position sur la période."));
            return;
        }

        boxContributions.getChildren().add(ligne(true,
                cellule("Titre", 80, false), cellule("Valeur début", 115, true), cellule("Valeur fin", 115, true),
                cellule("Flux net", 105, true), cellule("Gain (TND)", 110, true),
                cellule("", 20, false), cellule("Contribution", 150, false), cellule("pts", 55, true)));

        double maxAbs = r.contributions().stream().mapToDouble(c -> Math.abs(c.gain())).max().orElse(1);
        for (Contribution c : r.contributions()) {
            double pts = r.valeurDebut() > 0 ? c.gain() / r.valeurDebut() * 100 : 0;

            Label titre = cellule(c.symbole(), 80, false);
            titre.setStyle(styleCellule(false) + "-fx-text-fill:#1E2A78;-fx-font-weight:700;");
            Label gain = cellule(FormatUtil.montantSigne(c.gain()), 110, true);
            gain.setStyle(styleCellule(false) + "-fx-font-weight:700;-fx-text-fill:" + couleur(c.gain()) + ";");
            Label lPts = cellule(String.format("%+.2f", pts), 55, true);
            lPts.setStyle(styleCellule(false) + "-fx-text-fill:" + couleur(pts) + ";");

            // Barre proportionnelle au gain du titre
            Region barre = new Region();
            barre.setPrefHeight(8);
            barre.setPrefWidth(Math.max(2, Math.abs(c.gain()) / maxAbs * 150));
            barre.setMaxWidth(Region.USE_PREF_SIZE);
            barre.setStyle("-fx-background-color:" + couleur(c.gain()) + ";-fx-background-radius:3;-fx-opacity:0.75;");
            StackPane zoneBarre = new StackPane(barre);
            zoneBarre.setAlignment(Pos.CENTER_LEFT);
            zoneBarre.setPrefWidth(150);
            zoneBarre.setMinWidth(150);

            boxContributions.getChildren().add(ligne(false, titre,
                    cellule(c.valeurDebut() > 0 ? FormatUtil.montant(c.valeurDebut()) : "—", 115, true),
                    cellule(c.valeurFin() > 0 ? FormatUtil.montant(c.valeurFin()) : "—", 115, true),
                    cellule(c.flux() != 0 ? FormatUtil.montantSigne(c.flux()) : "—", 105, true),
                    gain, cellule("", 20, false), zoneBarre, lPts));
        }
    }

    // ══════════════════════════════════════════════
    // Mouvements du portefeuille
    // ══════════════════════════════════════════════

    private void afficherMouvementsPortefeuille(Rapport r) {
        VBox b = boxMouvementsPortefeuille;
        b.getChildren().clear();

        b.getChildren().add(sousTitre("Opérations"));
        b.getChildren().add(texte(FormatUtil.entier(r.nbAchats()) + " achat(s) · " + FormatUtil.montant(r.montantAchats()) + " TND"));
        b.getChildren().add(texte(FormatUtil.entier(r.nbVentes()) + " vente(s) · " + FormatUtil.montant(r.montantVentes()) + " TND"));
        b.getChildren().add(texte("Flux net : " + FormatUtil.montantSigne(r.fluxNet()) + " TND"));

        b.getChildren().add(sousTitre("Entrées en portefeuille"));
        b.getChildren().add(r.entrees().isEmpty() ? vide("Aucune") : texte(String.join(", ", r.entrees())));

        b.getChildren().add(sousTitre("Sorties du portefeuille"));
        b.getChildren().add(r.sorties().isEmpty() ? vide("Aucune") : texte(String.join(", ", r.sorties())));

        b.getChildren().add(sousTitre("Dividendes détachés"));
        if (r.dividendes().isEmpty()) {
            b.getChildren().add(vide("Aucun sur la période"));
        } else {
            for (DividendePercu d : r.dividendes()) {
                b.getChildren().add(texte(d.symbole() + " · " + d.dateDetachement().format(FMT_JJMM) + " · "
                        + FormatUtil.montant(d.total()) + " TND"));
            }
        }
    }

    // ══════════════════════════════════════════════
    // Export
    // ══════════════════════════════════════════════

    @Override
    public RapportExport construireRapport() {
        Rapport r = dernierRapport;
        if (r == null) return null;
        DateTimeFormatter compact = DateTimeFormatter.ofPattern("yyyyMMdd");

        RapportExport e = new RapportExport(
                "Performance du " + r.debut().format(FMT_JJMMAA) + " au " + r.fin().format(FMT_JJMMAA),
                lblInfoPeriode.getText(),
                "BourseFlow_Periode_" + r.debut().format(compact) + "_" + r.fin().format(compact));

        e.kpi("Performance portefeuille", lblPerfPf.getText(), lblPerfPfDetail.getText());
        e.kpi("Performance Tunindex", lblPerfIndice.getText(), lblPerfIndiceDetail.getText());
        e.kpi("Écart vs marché", lblEcart.getText(), lblEcartDetail.getText());
        e.kpi("Résultat de la période", lblGain.getText(), lblGainDetail.getText());
        e.kpi("Plus-value réalisée", lblPv.getText(), lblPvDetail.getText());

        if (courbePeriode.aDesDonnees()) {
            e.graphique(ExportUtil.capturer(courbePeriode, 2), "Performance du portefeuille vs Tunindex (base 100)");
        }
        e.section("Analyse de performance", analysePeriode.lignes());
        e.section("Mouvements du portefeuille", List.of(
                FormatUtil.entier(r.nbAchats()) + " achat(s) pour " + FormatUtil.montant(r.montantAchats()) + " TND, "
                        + FormatUtil.entier(r.nbVentes()) + " vente(s) pour " + FormatUtil.montant(r.montantVentes()) + " TND",
                "Flux net : " + FormatUtil.montantSigne(r.fluxNet()) + " TND",
                "Entrées en portefeuille : " + (r.entrees().isEmpty() ? "aucune" : String.join(", ", r.entrees())),
                "Sorties du portefeuille : " + (r.sorties().isEmpty() ? "aucune" : String.join(", ", r.sorties()))));

        // ── Contributions ───────────────────────────
        RapportExport.Tableau tC = e.tableau("Contributions par titre",
                RapportExport.col("Titre", Format.TEXTE, 0.9f),
                RapportExport.col("Valeur début", Format.MONTANT, 1.3f),
                RapportExport.col("Valeur fin", Format.MONTANT, 1.3f),
                RapportExport.col("Flux net", Format.MONTANT_SIGNE, 1.2f),
                RapportExport.col("Dividendes", Format.MONTANT, 1f),
                RapportExport.col("Gain (TND)", Format.MONTANT_SIGNE, 1.2f),
                RapportExport.col("Contribution (pts)", Format.POINTS, 1f));
        for (Contribution c : r.contributions()) {
            tC.ligne(c.symbole(), c.valeurDebut(), c.valeurFin(), c.flux(), c.dividendes(), c.gain(),
                    r.valeurDebut() > 0 ? c.gain() / r.valeurDebut() * 100 : null);
        }
        tC.ligne("TOTAL", r.valeurDebut(), r.valeurFin(), r.fluxNet(), r.totalDividendes(), r.resultatTotal(),
                r.valeurDebut() > 0 ? r.resultatTotal() / r.valeurDebut() * 100 : null);

        // ── Série base 100 ──────────────────────────
        SerieComparaison s = r.serie();
        if (s != null && s.exploitable()) {
            RapportExport.Tableau tS = e.tableau("Série base 100",
                    RapportExport.col("Date", Format.TEXTE, 1f),
                    RapportExport.col("Portefeuille (TWR)", Format.INDICE, 1f),
                    RapportExport.col("Tunindex", Format.INDICE, 1f),
                    RapportExport.col("Écart (pts)", Format.POINTS, 1f));
            for (int i = 0; i < s.taille(); i++) {
                double pf = s.indexPf().get(i), idx = s.indexIndice().get(i);
                tS.ligne(s.dates().get(i).format(FMT_JJMMAA), pf, idx, pf - idx);
            }
        }

        // ── Opérations ──────────────────────────────
        RapportExport.Tableau tO = e.tableau("Opérations de la période",
                RapportExport.col("Date", Format.TEXTE, 1.3f),
                RapportExport.col("Sens", Format.TEXTE, 0.7f),
                RapportExport.col("Titre", Format.TEXTE, 0.9f),
                RapportExport.col("Quantité", Format.ENTIER, 0.9f),
                RapportExport.col("Prix", Format.MONTANT, 0.9f),
                RapportExport.col("Montant", Format.MONTANT, 1.3f),
                RapportExport.col("Gain réalisé", Format.MONTANT_SIGNE, 1.2f));
        DateTimeFormatter fh = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        for (Operation o : r.operations()) {
            tO.ligne(o.horodatage().format(fh), o.achat() ? "Achat" : "Vente", o.symbole(),
                    o.quantite(), o.prix(), o.montant(), o.gain());
        }

        // ── Dividendes ──────────────────────────────
        if (!r.dividendes().isEmpty()) {
            RapportExport.Tableau tD = e.tableau("Dividendes détachés",
                    RapportExport.col("Titre", Format.TEXTE, 1f),
                    RapportExport.col("Détachement", Format.TEXTE, 1f),
                    RapportExport.col("Par action", Format.MONTANT, 1f),
                    RapportExport.col("Quantité", Format.ENTIER, 1f),
                    RapportExport.col("Total", Format.MONTANT, 1.2f));
            for (DividendePercu d : r.dividendes()) {
                tD.ligne(d.symbole(), d.dateDetachement().format(FMT_JJMMAA), d.montantParAction(), d.quantite(), d.total());
            }
        }
        return e;
    }

    // ══════════════════════════════════════════════
    // Utilitaires d'affichage
    // ══════════════════════════════════════════════

    private static String couleur(double v) { return v >= 0 ? VERT : ROUGE; }

    private void info(String texte, String couleur) {
        lblInfoPeriode.setText(texte);
        lblInfoPeriode.setStyle("-fx-font-family:'Segoe UI';-fx-font-size:10.5px;-fx-text-fill:" + couleur + ";");
    }

    private static void gros(Label l, String texte, String couleur) {
        l.setText(texte);
        l.setStyle("-fx-font-size:22px;-fx-font-weight:800;-fx-font-family:'Segoe UI';-fx-text-fill:" + couleur + ";");
    }

    private static void petit(Label l, String texte, String couleur) {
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
            l.setStyle("-fx-padding:6 2;-fx-border-color:transparent transparent #F4F6FB transparent;-fx-border-width:0 0 1 0;");
        }
        return l;
    }

    private static Label sousTitre(String texte) {
        Label l = new Label(texte);
        l.setStyle("-fx-font-family:'Segoe UI';-fx-font-size:10px;-fx-font-weight:800;-fx-text-fill:#8B92AB;-fx-padding:8 0 2 0;");
        return l;
    }

    private static Label texte(String texte) {
        Label l = new Label(texte);
        l.setWrapText(true);
        l.setStyle("-fx-font-family:'Segoe UI';-fx-font-size:11px;-fx-text-fill:#3D4560;");
        return l;
    }

    private static Label vide(String texte) {
        Label l = new Label(texte);
        l.setWrapText(true);
        l.setStyle("-fx-text-fill:#8B92AB;-fx-font-size:11px;-fx-font-family:'Segoe UI';");
        return l;
    }
}
