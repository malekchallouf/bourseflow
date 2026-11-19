package Controller;

import Components.AnalysePerformance;
import Components.CourbeComparaison;
import Export.ExportUtil;
import Export.RapportExport;
import Export.RapportExport.Format;
import Entities.Portefeuille;
import Entities.Transaction;
import Services.ServiceDividende;
import Services.ServicePerformance;
import Services.ServicePerformance.PlJour;
import Services.ServicePerformance.SerieComparaison;
import Services.ServicePortefeuille;
import Services.ServicePrixMarche;
import Services.ServiceTransaction;
import Utils.FormatUtil;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.chart.PieChart;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

/**
 * Vue globale du portefeuille (le dashboard historique de BourseFlow) :
 * KPI, courbe vs Tunindex + analyse, répartitions, Top 10, dernières transactions.
 *
 * Chargée par la coquille DashboardController (onglet « Vue globale ») ;
 * rafraichir() est appelée quand la vue redevient visible ou après une clôture.
 */
public class DashboardGlobalController implements VueDashboard {

    // ── KPI ───────────────────────────────────────
    @FXML private Label lblKpiValeur;
    @FXML private Label lblKpiValeurVar;
    @FXML private Label lblKpiValeurPeriode;
    @FXML private Label lblKpiPlLatente;
    @FXML private Label lblKpiPlLatentePct;
    @FXML private Label lblKpiPlRealisee;
    @FXML private Label lblKpiPlRealiseeDetail;
    @FXML private Label lblKpiTwr;
    @FXML private Label lblKpiTwrDetail;
    @FXML private Label lblKpiBenchmark;
    @FXML private Label lblKpiBenchmarkEcart;

    // ── Courbe + analyse ──────────────────────────
    @FXML private CourbeComparaison  courbeComparaison;
    @FXML private AnalysePerformance analysePerformance;

    // ── Répartitions ──────────────────────────────
    @FXML private StackPane donutContainer;
    @FXML private VBox      boxLegendeSecteurs;
    @FXML private StackPane donutValeurContainer;
    @FXML private VBox      boxLegendeValeurs;

    // ── Tableaux ──────────────────────────────────
    @FXML private VBox boxTop10;
    @FXML private VBox boxDernieresTransactions;
    @FXML private VBox boxPerfPeriodes;

    // ── Services ──────────────────────────────────
    private final ServicePortefeuille servicePortefeuille = new ServicePortefeuille();
    private final ServiceTransaction  serviceTransaction  = new ServiceTransaction();
    private final ServicePrixMarche   servicePrixMarche   = new ServicePrixMarche();
    private final ServicePerformance  servicePerformance  =
            new ServicePerformance(servicePortefeuille, serviceTransaction);

    // Dernières données affichées — réutilisées par l'export
    private List<Portefeuille> dernieresPositions = List.of();
    private Map<String, Double> dernierCoursMap   = Map.of();
    private SerieComparaison   derniereSerie      = SerieComparaison.vide();

    /** Une ligne du tableau « Performance par période ». */
    private record LignePerf(String libelle, LocalDate debutDemande, SerieComparaison serie) {}
    private final List<LignePerf> dernieresPerfs = new ArrayList<>();

    /** Action « ouvrir la vue Période sur ces dates », fournie par la coquille du Dashboard. */
    private BiConsumer<LocalDate, LocalDate> ouvrirPeriode;

    public void setOuvrirPeriode(BiConsumer<LocalDate, LocalDate> action) {
        this.ouvrirPeriode = action;
    }

    // Plus grosse position — calculée par le Top 10, utilisée par l'analyse
    private String titrePrincipal;
    private double poidsPrincipal;

    private static final DateTimeFormatter FMT_JJMM = DateTimeFormatter.ofPattern("dd/MM");

    // ══════════════════════════════════════════════
    // Cycle de vie
    // ══════════════════════════════════════════════

    @FXML
    private void initialize() {
        rafraichir();
    }

    /** Recharge toutes les données du dashboard. */
    @Override
    public void rafraichir() {
        List<Portefeuille> positions;
        try {
            positions = servicePortefeuille.getPositionsOuvertes();
        } catch (Exception e) {
            e.printStackTrace();
            return;
        }
        Map<String, Double> coursMap = servicePrixMarche.getTousLesCours();

        SerieComparaison serie;
        try {
            serie = servicePerformance.calculerSerieYtd();
        } catch (Exception e) {
            e.printStackTrace();
            serie = SerieComparaison.vide();
        }

        dernieresPositions = positions;
        dernierCoursMap    = coursMap;
        derniereSerie      = serie;

        chargerKpis(positions, coursMap, serie);
        buildSecteurDonut(positions);
        buildValeurDonut(positions, coursMap);
        buildTop10Positions(positions, coursMap);   // remplit titrePrincipal / poidsPrincipal
        buildDernieresTransactions();
        buildPerformanceParPeriode(serie);

        courbeComparaison.afficher(serie);
        analysePerformance.afficher(serie, titrePrincipal, poidsPrincipal);
    }

    // ══════════════════════════════════════════════
    // Export
    // ══════════════════════════════════════════════

    @Override
    public RapportExport construireRapport() {
        if (dernieresPositions.isEmpty()) return null;
        LocalDate aujourdhui = LocalDate.now();

        RapportExport r = new RapportExport("Vue globale du portefeuille",
                "Situation au " + aujourdhui.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                        + " · cours ilboursa · " + dernieresPositions.size() + " positions",
                "BourseFlow_VueGlobale_" + aujourdhui.format(DateTimeFormatter.ofPattern("yyyyMMdd")));

        // Cartes : reprises telles qu'affichées à l'écran
        r.kpi("Valeur du portefeuille", lblKpiValeur.getText(),
                lblKpiValeurVar.getText() + " " + lblKpiValeurPeriode.getText());
        r.kpi("Plus-value latente", lblKpiPlLatente.getText(), lblKpiPlLatentePct.getText() + " vs coût d'achat");
        r.kpi("Plus-value réalisée", lblKpiPlRealisee.getText(), lblKpiPlRealiseeDetail.getText());
        r.kpi("Rendement (TWR)", lblKpiTwr.getText(), lblKpiTwrDetail.getText());
        r.kpi("Benchmark (Tunindex)", lblKpiBenchmark.getText(), lblKpiBenchmarkEcart.getText());

        if (courbeComparaison.aDesDonnees()) {
            r.graphique(ExportUtil.capturer(courbeComparaison, 2), "Performance du portefeuille vs Tunindex (base 100)");
        }
        r.section("Analyse de performance", analysePerformance.lignes());

        // ── Performance par période ─────────────────
        RapportExport.Tableau tPerf = r.tableau("Performance par période",
                RapportExport.col("Période", Format.TEXTE, 1.4f),
                RapportExport.col("Du", Format.TEXTE, 1f),
                RapportExport.col("Au", Format.TEXTE, 1f),
                RapportExport.col("Portefeuille (TWR)", Format.PCT, 1.2f),
                RapportExport.col("Tunindex", Format.PCT, 1f),
                RapportExport.col("Écart (pts)", Format.POINTS, 1f));
        DateTimeFormatter fp = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        for (LignePerf lp : dernieresPerfs) {
            SerieComparaison s = lp.serie();
            if (s != null && s.exploitable()) {
                tPerf.ligne(lp.libelle(), s.debut().format(fp), s.fin().format(fp), s.perfPf(), s.perfIndice(), s.ecart());
            } else {
                tPerf.ligne(lp.libelle(), "historique insuffisant", null, null, null, null);
            }
        }

        // ── Positions ───────────────────────────────
        record Pos(String symbole, String secteur, int qte, double pma, double cours) {
            double valo()   { return qte * cours; }
            double latent() { return qte * (cours - pma); }
        }
        List<Pos> lignes = new ArrayList<>();
        for (Portefeuille p : dernieresPositions) {
            String secteur = p.getAction() != null && p.getAction().getSecteur() != null ? p.getAction().getSecteur() : "Non classé";
            lignes.add(new Pos(p.getAction() != null ? p.getAction().getSymbole() : "?", secteur,
                    p.getQuantite(), p.getPrixMoyenAchat(), ServicePerformance.coursMarche(p, dernierCoursMap)));
        }
        lignes.sort(Comparator.comparingDouble(Pos::valo).reversed());
        double total = lignes.stream().mapToDouble(Pos::valo).sum();
        double totalInvesti = lignes.stream().mapToDouble(l -> l.qte() * l.pma()).sum();

        RapportExport.Tableau tPos = r.tableau("Positions",
                RapportExport.col("Titre", Format.TEXTE, 0.9f),
                RapportExport.col("Secteur", Format.TEXTE, 2.0f),
                RapportExport.col("Quantité", Format.ENTIER, 0.9f),
                RapportExport.col("PMA", Format.MONTANT, 0.9f),
                RapportExport.col("Cours", Format.MONTANT, 0.9f),
                RapportExport.col("Valorisation", Format.MONTANT, 1.3f),
                RapportExport.col("Latent (TND)", Format.MONTANT_SIGNE, 1.2f),
                RapportExport.col("Latent %", Format.PCT, 0.85f),
                RapportExport.col("Poids", Format.POIDS, 0.7f));
        for (Pos l : lignes) {
            double investi = l.qte() * l.pma();
            tPos.ligne(l.symbole(), l.secteur(), l.qte(), l.pma(), l.cours(), l.valo(), l.latent(),
                    investi > 0 ? l.latent() / investi * 100 : null, total > 0 ? l.valo() / total * 100 : null);
        }
        tPos.ligne("TOTAL", null, null, null, null, total, total - totalInvesti,
                totalInvesti > 0 ? (total - totalInvesti) / totalInvesti * 100 : null, 100.0);

        // ── Répartition sectorielle (valeur de marché) ──
        Map<String, Double> parSecteur = new TreeMap<>();
        for (Pos l : lignes) parSecteur.merge(l.secteur(), l.valo(), Double::sum);
        RapportExport.Tableau tSect = r.tableau("Répartition sectorielle (valeur de marché)",
                RapportExport.col("Secteur", Format.TEXTE, 3f),
                RapportExport.col("Valorisation", Format.MONTANT, 1.5f),
                RapportExport.col("Poids", Format.POIDS, 1f));
        parSecteur.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .forEach(e -> tSect.ligne(e.getKey(), e.getValue(), total > 0 ? e.getValue() / total * 100 : null));

        // ── Série base 100 ──────────────────────────
        if (derniereSerie.exploitable()) {
            RapportExport.Tableau tSerie = r.tableau("Série base 100",
                    RapportExport.col("Date", Format.TEXTE, 1f),
                    RapportExport.col("Portefeuille (TWR)", Format.INDICE, 1f),
                    RapportExport.col("Tunindex", Format.INDICE, 1f),
                    RapportExport.col("Écart (pts)", Format.POINTS, 1f));
            DateTimeFormatter f = DateTimeFormatter.ofPattern("dd/MM/yyyy");
            for (int i = 0; i < derniereSerie.taille(); i++) {
                double pf = derniereSerie.indexPf().get(i), idx = derniereSerie.indexIndice().get(i);
                tSerie.ligne(derniereSerie.dates().get(i).format(f), pf, idx, pf - idx);
            }
        }
        return r;
    }

    // ══════════════════════════════════════════════
    // KPI
    // ══════════════════════════════════════════════

    private void chargerKpis(List<Portefeuille> positions, Map<String, Double> coursMap, SerieComparaison serie) {
        // ── 1. Valeur du portefeuille ───────────────
        double valeurActuelle = positions.stream()
                .mapToDouble(p -> p.getQuantite() * ServicePerformance.coursMarche(p, coursMap))
                .sum();
        lblKpiValeur.setText(FormatUtil.montant(valeurActuelle) + " TND");

        // ── 1 bis. P/L du jour (isolé : une erreur ici ne bloque pas les autres KPI)
        try {
            PlJour plJour = servicePerformance.calculerPlJour(valeurActuelle);
            if (plJour == null) {
                lblKpiValeurVar.setText("");
                lblKpiValeurPeriode.setText("Aucune clôture de référence");
            } else {
                String fleche = plJour.montant() >= 0 ? "▲ " : "▼ ";
                lblKpiValeurVar.setText(fleche + FormatUtil.montantSigne(plJour.montant())
                        + " TND (" + String.format("%+.2f%%", plJour.pct()) + ")");
                lblKpiValeurVar.setStyle(styleVariation(plJour.montant()));
                lblKpiValeurPeriode.setText("vs clôture du " + plJour.dateRef().format(FMT_JJMM));
            }
        } catch (Exception e) {
            System.err.println("[P/L jour] échec du calcul :");
            e.printStackTrace();
            lblKpiValeurVar.setText("");
            lblKpiValeurPeriode.setText("P/L indisponible");
        }

        // ── 2. Plus-value latente ───────────────────
        double totalInvesti = positions.stream().mapToDouble(Portefeuille::getValeurTotaleInvestie).sum();
        double plLatente    = valeurActuelle - totalInvesti;
        double plLatentePct = totalInvesti > 0 ? (plLatente / totalInvesti) * 100 : 0;
        lblKpiPlLatente.setText(FormatUtil.montantSigne(plLatente) + " TND");
        lblKpiPlLatentePct.setText(formatVariation(plLatentePct));
        lblKpiPlLatentePct.setStyle(styleVariation(plLatentePct));

        // ── 3. Plus-value réalisée (+ dividendes encaissés) ──
        try {
            double gainRealise = serviceTransaction.getTotalGainRealise();
            double totalDividendes = 0;
            ServiceDividende serviceDiv = new ServiceDividende();
            for (Portefeuille p : positions) {
                totalDividendes += serviceDiv.getDividendeRecuParAction(p.getActionId());
            }
            lblKpiPlRealisee.setText(FormatUtil.montantSigne(gainRealise + totalDividendes) + " TND");
            lblKpiPlRealiseeDetail.setText("dont " + FormatUtil.montant(totalDividendes) + " TND de dividendes");
        } catch (Exception e) {
            e.printStackTrace();
            lblKpiPlRealisee.setText("—");
            lblKpiPlRealiseeDetail.setText("");
        }

        // ── 4 & 5. TWR et Benchmark (même série que la courbe) ──
        if (serie == null || !serie.exploitable()) {
            lblKpiTwr.setText("—");
            lblKpiTwrDetail.setText("Historique insuffisant");
            lblKpiBenchmark.setText("—");
            lblKpiBenchmarkEcart.setText("");
            return;
        }

        double twr        = serie.perfPf();
        double perfIndice = serie.perfIndice();
        String depuis     = "depuis le " + serie.debut().format(FMT_JJMM);

        lblKpiTwr.setText(String.format("%+.1f%%", twr));
        lblKpiTwr.setStyle(styleGrosChiffre(twr));
        lblKpiTwrDetail.setText(depuis);

        lblKpiBenchmark.setText(String.format("%+.1f%%", perfIndice));
        lblKpiBenchmark.setStyle(styleGrosChiffre(perfIndice));
        double ecart = serie.ecart();
        lblKpiBenchmarkEcart.setText(formatVariation(ecart) + " vs benchmark");
        lblKpiBenchmarkEcart.setStyle(styleVariation(ecart));
    }

    private String formatVariation(double pct) {
        return (pct >= 0 ? "▲" : "▼") + " " + String.format("%+.1f%%", pct);
    }

    private String styleVariation(double v) {
        return "-fx-font-size:11px;-fx-font-weight:700;-fx-font-family:'Segoe UI';-fx-text-fill:"
                + (v >= 0 ? "#16A34A" : "#DC2626") + ";";
    }

    private String styleGrosChiffre(double v) {
        return "-fx-font-size:22px;-fx-font-weight:800;-fx-font-family:'Segoe UI';-fx-text-fill:"
                + (v >= 0 ? "#16A34A" : "#DC2626") + ";";
    }

    // ══════════════════════════════════════════════
    // Répartition sectorielle
    // ══════════════════════════════════════════════

    private void buildSecteurDonut(List<Portefeuille> positions) {
        donutContainer.getChildren().clear();
        boxLegendeSecteurs.getChildren().clear();

        Map<String, Double> parSecteur = new LinkedHashMap<>();
        for (Portefeuille p : positions) {
            String secteur = (p.getAction() != null && p.getAction().getSecteur() != null
                    && !p.getAction().getSecteur().isBlank())
                    ? p.getAction().getSecteur() : "Non classé";
            parSecteur.merge(secteur, p.getValeurTotaleInvestie(), Double::sum);
        }

        if (parSecteur.isEmpty()) {
            boxLegendeSecteurs.getChildren().add(labelVide("Aucune position."));
            return;
        }

        double total = parSecteur.values().stream().mapToDouble(Double::doubleValue).sum();
        LinkedHashMap<String, Double> affichage = top5PlusAutres(parSecteur);

        PieChart pie = nouveauDonut(affichage);
        donutContainer.getChildren().add(avecTrou(pie));

        for (PieChart.Data d : pie.getData()) {
            String couleur = getSecteurColorFonce(d.getName().toUpperCase());
            double pct = (d.getPieValue() / total) * 100;

            if (d.getNode() != null) {
                Node node = d.getNode();
                node.setStyle("-fx-pie-color:" + couleur + ";");
                installerTooltip(node, d, pct);
                node.setOnMouseEntered(e -> {
                    node.setScaleX(1.05);
                    node.setScaleY(1.05);
                    node.setStyle("-fx-pie-color:" + couleur + ";-fx-effect:dropshadow(gaussian,rgba(0,0,0,0.25),8,0,0,2);");
                });
                node.setOnMouseExited(e -> {
                    node.setScaleX(1.0);
                    node.setScaleY(1.0);
                    node.setStyle("-fx-pie-color:" + couleur + ";");
                });
            }
            boxLegendeSecteurs.getChildren().add(ligneLegende(couleur, d.getName(), pct));
        }
    }

    /** Version saturée des couleurs sectorielles — pour le donut, où les pastels ne se distinguent pas. */
    private String getSecteurColorFonce(String secteur) {
        if (secteur == null || secteur.isBlank()) return "#6b7280";
        if (secteur.contains("BANQUE"))           return "#2563eb";
        if (secteur.contains("ASSURANCE"))        return "#db2777";
        if (secteur.contains("LEASING") || secteur.contains("SERVICES FINANCIERS")) return "#7c3aed";
        if (secteur.contains("AGRO") || secteur.contains("BOISSON"))                return "#16a34a";
        if (secteur.contains("DISTRIBUTION"))     return "#ca8a04";
        if (secteur.contains("PRODUITS MENAGERS") || secteur.contains("SOIN PERSONNEL")) return "#4f46e5";
        if (secteur.contains("BIENS") || secteur.contains("INDUSTRIE"))             return "#ea580c";
        if (secteur.contains("TECHNOLOGIE"))      return "#0284c7";
        if (secteur.contains("TELECOM"))          return "#0891b2";
        if (secteur.contains("BATIMENT") || secteur.contains("MATERIAUX DE CONSTRUCTION")) return "#059669";
        if (secteur.contains("CHIMIE"))           return "#65a30d";
        if (secteur.contains("AUTOMOBILE"))       return "#b45309";
        if (secteur.contains("SANTE"))            return "#9333ea";
        if (secteur.contains("VOYAGE") || secteur.contains("LOISIRS") || secteur.contains("TRANSPORT")) return "#0369a1";
        if (secteur.contains("IMMOBILIER"))       return "#57534e";
        if (secteur.contains("MATIERES"))         return "#15803d";
        if (secteur.contains("PETROLE") || secteur.contains("GAZ")) return "#a16207";
        if (secteur.contains("TEXTILE"))          return "#6d28d9";
        return "#6b7280";
    }

    // ══════════════════════════════════════════════
    // Répartition par valeur
    // ══════════════════════════════════════════════

    private void buildValeurDonut(List<Portefeuille> positions, Map<String, Double> coursMap) {
        donutValeurContainer.getChildren().clear();
        boxLegendeValeurs.getChildren().clear();

        if (positions.isEmpty()) {
            boxLegendeValeurs.getChildren().add(labelVide("Aucune position."));
            return;
        }

        Map<String, Double> parValeur = new LinkedHashMap<>();
        for (Portefeuille p : positions) {
            String symbole = p.getAction() != null ? p.getAction().getSymbole() : "?";
            parValeur.merge(symbole, p.getQuantite() * ServicePerformance.coursMarche(p, coursMap), Double::sum);
        }
        double total = parValeur.values().stream().mapToDouble(Double::doubleValue).sum();
        if (total <= 0) return;

        PieChart pie = nouveauDonut(top5PlusAutres(parValeur));
        donutValeurContainer.getChildren().add(avecTrou(pie));

        String[] nuances = {"#1E2A78", "#2E3D9E", "#3B4BC8", "#5C6BD9", "#8792E5", "#B8BFF0"};
        int idx = 0;
        for (PieChart.Data d : pie.getData()) {
            String couleur = nuances[idx++ % nuances.length];
            double pct = (d.getPieValue() / total) * 100;
            if (d.getNode() != null) {
                d.getNode().setStyle("-fx-pie-color:" + couleur + ";");
                installerTooltip(d.getNode(), d, pct);
            }
            boxLegendeValeurs.getChildren().add(ligneLegende(couleur, d.getName(), pct));
        }
    }

    // ── Utilitaires communs aux deux donuts ─────────

    private LinkedHashMap<String, Double> top5PlusAutres(Map<String, Double> valeurs) {
        List<Map.Entry<String, Double>> trie = valeurs.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .collect(Collectors.toList());
        LinkedHashMap<String, Double> affichage = new LinkedHashMap<>();
        double autres = 0;
        for (int i = 0; i < trie.size(); i++) {
            if (i < 5) affichage.put(trie.get(i).getKey(), trie.get(i).getValue());
            else       autres += trie.get(i).getValue();
        }
        if (autres > 0) affichage.put("Autres", autres);
        return affichage;
    }

    private PieChart nouveauDonut(Map<String, Double> affichage) {
        PieChart pie = new PieChart();
        pie.setLabelsVisible(false);
        pie.setLegendVisible(false);
        pie.setPrefSize(150, 150);
        pie.setStartAngle(90);
        pie.setAnimated(false);
        List<PieChart.Data> slices = new ArrayList<>();
        for (Map.Entry<String, Double> e : affichage.entrySet()) {
            slices.add(new PieChart.Data(e.getKey(), e.getValue()));
        }
        pie.setData(FXCollections.observableArrayList(slices));
        return pie;
    }

    private StackPane avecTrou(PieChart pie) {
        Circle trou = new Circle(38);
        trou.setFill(Color.WHITE);
        return new StackPane(pie, trou);
    }

    private void installerTooltip(Node node, PieChart.Data d, double pct) {
        Tooltip tooltip = new Tooltip(String.format("%s%n%s TND (%.1f%%)",
                d.getName(), FormatUtil.montant(d.getPieValue()), pct));
        tooltip.setShowDelay(Duration.millis(100));
        Tooltip.install(node, tooltip);
    }

    private HBox ligneLegende(String couleur, String nom, double pct) {
        Region swatch = new Region();
        swatch.setPrefSize(8, 8);
        swatch.setStyle("-fx-background-color:" + couleur + ";-fx-background-radius:2;");
        Label lblNom = new Label(nom);
        lblNom.setStyle("-fx-font-size:10px;-fx-text-fill:#5A6178;-fx-font-weight:600;-fx-font-family:'Segoe UI';");
        lblNom.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(lblNom, Priority.ALWAYS);
        Label lblPct = new Label(String.format("%.0f%%", pct));
        lblPct.setStyle("-fx-font-size:10px;-fx-text-fill:#1E2A78;-fx-font-weight:700;-fx-font-family:'Segoe UI';");
        lblPct.setMinWidth(32);
        lblPct.setAlignment(Pos.CENTER_RIGHT);
        HBox ligne = new HBox(6, swatch, lblNom, lblPct);
        ligne.setAlignment(Pos.CENTER_LEFT);
        return ligne;
    }

    private Label labelVide(String texte) {
        Label vide = new Label(texte);
        vide.setStyle("-fx-text-fill:#8B92AB;-fx-font-size:11px;-fx-font-family:'Segoe UI';");
        return vide;
    }

    // ══════════════════════════════════════════════
    // Top 10 positions
    // ══════════════════════════════════════════════

    private void buildTop10Positions(List<Portefeuille> positions, Map<String, Double> coursMap) {
        boxTop10.getChildren().clear();
        titrePrincipal = null;
        poidsPrincipal = 0;

        if (positions.isEmpty()) {
            boxTop10.getChildren().add(labelVide("Aucune position ouverte."));
            return;
        }

        record LignePosition(String symbole, int quantite, double cours, double valorisation, int actionId) {}

        List<LignePosition> lignes = new ArrayList<>();
        for (Portefeuille p : positions) {
            String symbole = p.getAction() != null ? p.getAction().getSymbole() : "?";
            double cours = ServicePerformance.coursMarche(p, coursMap);
            lignes.add(new LignePosition(symbole, p.getQuantite(), cours, p.getQuantite() * cours, p.getActionId()));
        }

        double totalValorisation = lignes.stream().mapToDouble(LignePosition::valorisation).sum();
        if (totalValorisation <= 0) return;

        lignes.sort(Comparator.comparingDouble(LignePosition::valorisation).reversed());
        titrePrincipal = lignes.get(0).symbole();
        poidsPrincipal = lignes.get(0).valorisation() / totalValorisation * 100;

        boxTop10.getChildren().add(construireLigneTop10(
                "Valeur", "Quantité", "Cours (TND)", "Valeur de marché", "Poids", "Perf. YTD",
                true, false, 0));

        Services.ServiceCoursHistorique serviceCoursHist = new Services.ServiceCoursHistorique();
        LocalDate debutAnnee = LocalDate.of(LocalDate.now().getYear(), 1, 1);
        int limite = Math.min(10, lignes.size());
        double valorisationAutres = 0;

        for (int i = 0; i < lignes.size(); i++) {
            LignePosition l = lignes.get(i);
            if (i >= limite) {
                valorisationAutres += l.valorisation();
                continue;
            }
            double poids = (l.valorisation() / totalValorisation) * 100;

            // Perf YTD : nécessite le cours au 1er janvier dans cours_historique
            String perfYtd = "—";
            double perfValeur = 0;
            try {
                Double coursDebut = serviceCoursHist.getCoursADate(l.actionId(), debutAnnee);
                if (coursDebut != null && coursDebut > 0) {
                    perfValeur = ((l.cours() - coursDebut) / coursDebut) * 100;
                    perfYtd = String.format("%+.1f%%", perfValeur);
                }
            } catch (Exception e) {
                e.printStackTrace();
            }

            boxTop10.getChildren().add(construireLigneTop10(
                    l.symbole(), FormatUtil.entier(l.quantite()), FormatUtil.montant(l.cours()),
                    FormatUtil.montant(l.valorisation()), String.format("%.1f%%", poids), perfYtd,
                    false, false, perfValeur));
        }

        if (valorisationAutres > 0) {
            boxTop10.getChildren().add(construireLigneTop10(
                    "AUTRES", "—", "—", FormatUtil.montant(valorisationAutres),
                    String.format("%.1f%%", valorisationAutres / totalValorisation * 100), "—",
                    false, false, 0));
        }

        boxTop10.getChildren().add(construireLigneTop10(
                "Total portefeuille", "", "", FormatUtil.montant(totalValorisation), "100.0%", "",
                false, true, 0));
    }

    private HBox construireLigneTop10(String col1, String col2, String col3,
                                      String col4, String col5, String col6,
                                      boolean estEntete, boolean estTotal, double perfValeur) {
        HBox ligne = new HBox();
        ligne.setAlignment(Pos.CENTER_LEFT);

        String bordure = estEntete
                ? "-fx-border-color:transparent transparent #E5E8F2 transparent;-fx-border-width:0 0 1.5 0;"
                : estTotal
                ? "-fx-border-color:#E5E8F2 transparent transparent transparent;-fx-border-width:1.5 0 0 0;"
                : "-fx-border-color:transparent transparent #F4F6FB transparent;-fx-border-width:0 0 1 0;";
        ligne.setStyle("-fx-padding:7 2;" + bordure);

        String styleBase = "-fx-font-family:'Segoe UI';-fx-font-size:10.5px;";
        String styleTexte = estEntete
                ? styleBase + "-fx-text-fill:#8B92AB;-fx-font-weight:700;"
                : estTotal
                ? styleBase + "-fx-text-fill:#1E2A78;-fx-font-weight:800;"
                : styleBase + "-fx-text-fill:#3D4560;-fx-font-weight:600;";

        Label l1 = new Label(col1);
        l1.setStyle(estEntete || estTotal ? styleTexte : styleBase + "-fx-text-fill:#1E2A78;-fx-font-weight:700;");
        l1.setPrefWidth(150);
        l1.setMinWidth(150);

        Label l2 = labelColonne(col2, styleTexte, 110);
        Label l3 = labelColonne(col3, styleTexte, 100);
        Label l4 = labelColonne(col4, styleTexte, 140);
        Label l5 = labelColonne(col5, styleTexte, 70);

        Label l6 = new Label(col6);
        if (estEntete || estTotal || col6.equals("—") || col6.isEmpty()) {
            l6.setStyle(styleTexte);
        } else {
            l6.setStyle(styleBase + "-fx-font-weight:700;-fx-text-fill:"
                    + (perfValeur >= 0 ? "#16A34A" : "#DC2626") + ";");
        }
        l6.setPrefWidth(85);
        l6.setMinWidth(85);
        l6.setAlignment(Pos.CENTER_RIGHT);

        ligne.getChildren().addAll(l1, l2, l3, l4, l5, l6);
        return ligne;
    }

    private Label labelColonne(String texte, String style, double largeur) {
        Label l = new Label(texte);
        l.setStyle(style);
        l.setPrefWidth(largeur);
        l.setMinWidth(largeur);
        l.setAlignment(Pos.CENTER_RIGHT);
        return l;
    }

    // ══════════════════════════════════════════════
    // Performance par période
    // ══════════════════════════════════════════════

    /**
     * TWR du portefeuille et performance du Tunindex sur plusieurs horizons,
     * jusqu'à aujourd'hui. La série « Depuis janvier » est celle déjà calculée
     * pour la courbe ; les autres sont calculées ici.
     */
    private void buildPerformanceParPeriode(SerieComparaison serieYtd) {
        boxPerfPeriodes.getChildren().clear();
        dernieresPerfs.clear();

        LocalDate aujourdhui = LocalDate.now();
        LocalDate debutAnnee = LocalDate.of(aujourdhui.getYear(), 1, 1);
        Object[][] periodes = {
                {"1 mois",            aujourdhui.minusMonths(1)},
                {"3 mois",            aujourdhui.minusMonths(3)},
                {"6 mois",            aujourdhui.minusMonths(6)},
                {"Depuis janvier",    debutAnnee},
                {"1 an",              aujourdhui.minusYears(1)},
                {"Tout l'historique", LocalDate.of(2000, 1, 1)},
        };

        boxPerfPeriodes.getChildren().add(lignePerf("Période", null, "Portefeuille", "Tunindex", "Écart",
                null, null, null, true));

        for (Object[] p : periodes) {
            String libelle = (String) p[0];
            LocalDate debut = (LocalDate) p[1];
            SerieComparaison s;
            if (debut.equals(debutAnnee)) {
                s = serieYtd;
            } else {
                try {
                    s = servicePerformance.calculerSerieComparaison(debut, aujourdhui);
                } catch (Exception e) {
                    e.printStackTrace();
                    s = SerieComparaison.vide();
                }
            }
            dernieresPerfs.add(new LignePerf(libelle, debut, s));

            if (s == null || !s.exploitable()) {
                boxPerfPeriodes.getChildren().add(lignePerf(libelle, "historique insuffisant", "—", "—", "—",
                        null, null, null, false));
                continue;
            }

            // L'historique ne couvre pas tout l'horizon demandé : on le signale
            String sousTitre = null;
            if (!libelle.startsWith("Tout") && s.debut().isAfter(debut.plusDays(7))) {
                sousTitre = "historique depuis le " + s.debut().format(FMT_JJMM);
            } else if (libelle.startsWith("Tout")) {
                sousTitre = "depuis le " + s.debut().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
            }

            SerieComparaison serie = s;
            HBox ligne = lignePerf(libelle, sousTitre,
                    String.format("%+.2f%%", s.perfPf()), String.format("%+.2f%%", s.perfIndice()),
                    String.format("%+.2f", s.ecart()), s.perfPf(), s.perfIndice(), s.ecart(), false);

            {
                String styleBase = ligne.getStyle();
                ligne.setStyle(styleBase + "-fx-cursor:hand;");
                ligne.setOnMouseEntered(e -> ligne.setStyle(styleBase + "-fx-cursor:hand;-fx-background-color:#F7F8FC;-fx-background-radius:6;"));
                ligne.setOnMouseExited(e -> ligne.setStyle(styleBase + "-fx-cursor:hand;"));
                ligne.setOnMouseClicked(e -> {
                    if (ouvrirPeriode != null) ouvrirPeriode.accept(serie.debut(), serie.fin());
                });
                Tooltip.install(ligne, new Tooltip("Analyser du " + serie.debut().format(FMT_JJMM)
                        + " au " + serie.fin().format(FMT_JJMM) + " dans la vue Période"));
            }
            boxPerfPeriodes.getChildren().add(ligne);
        }
    }

    private HBox lignePerf(String libelle, String sousTitre, String pf, String idx, String ecart,
                           Double vPf, Double vIdx, Double vEcart, boolean entete) {
        String base = "-fx-font-family:'Segoe UI';-fx-font-size:" + (entete ? "10px" : "11px") + ";";
        String styleEntete = base + "-fx-text-fill:#8B92AB;-fx-font-weight:700;";

        Label lLib = new Label(libelle);
        lLib.setStyle(entete ? styleEntete : base + "-fx-text-fill:#1E2A78;-fx-font-weight:700;");
        VBox colLib = new VBox(1, lLib);
        if (sousTitre != null) {
            Label lSous = new Label(sousTitre);
            lSous.setStyle("-fx-font-family:'Segoe UI';-fx-font-size:9px;-fx-text-fill:#B0B6C9;");
            colLib.getChildren().add(lSous);
        }
        colLib.setMinWidth(120);
        colLib.setPrefWidth(120);
        colLib.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(colLib, Priority.ALWAYS);

        HBox ligne = new HBox(colLib,
                colonnePerf(pf, vPf, entete, styleEntete, base, 80),
                colonnePerf(idx, vIdx, entete, styleEntete, base, 80),
                colonnePerf(ecart, vEcart, entete, styleEntete, base, 60));
        ligne.setAlignment(Pos.CENTER_LEFT);
        ligne.setStyle(entete
                ? "-fx-padding:6 4;-fx-border-color:transparent transparent #E5E8F2 transparent;-fx-border-width:0 0 1.5 0;"
                : "-fx-padding:7 4;-fx-border-color:transparent transparent #F4F6FB transparent;-fx-border-width:0 0 1 0;");
        return ligne;
    }

    private Label colonnePerf(String texte, Double valeur, boolean entete, String styleEntete, String base, double largeur) {
        Label l = new Label(texte);
        l.setMinWidth(largeur);
        l.setPrefWidth(largeur);
        l.setAlignment(Pos.CENTER_RIGHT);
        if (entete) {
            l.setStyle(styleEntete);
        } else if (valeur == null) {
            l.setStyle(base + "-fx-text-fill:#B0B6C9;");
        } else {
            l.setStyle(base + "-fx-font-weight:700;-fx-text-fill:" + (valeur >= 0 ? "#16A34A" : "#DC2626") + ";");
        }
        return l;
    }

    // ══════════════════════════════════════════════
    // Dernières transactions
    // ══════════════════════════════════════════════

    private void buildDernieresTransactions() {
        boxDernieresTransactions.getChildren().clear();
        try {
            List<Transaction> recentes = serviceTransaction.getAll().stream()
                    .limit(5)
                    .collect(Collectors.toList());

            if (recentes.isEmpty()) {
                boxDernieresTransactions.getChildren().add(labelVide("Aucune transaction enregistrée."));
                return;
            }

            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yy");
            for (Transaction t : recentes) {
                VBox ligne = new VBox(3);
                ligne.setStyle("-fx-padding:6 2;-fx-border-color:transparent transparent #f3f4f6 transparent;-fx-border-width:0 0 1 0;");

                Label badge = new Label(t.isAchat() ? "Achat" : "Vente");
                badge.setStyle(t.isAchat()
                        ? "-fx-background-color:#dcfce7;-fx-text-fill:#166534;-fx-background-radius:10;-fx-padding:2 8;-fx-font-size:9px;-fx-font-weight:700;"
                        : "-fx-background-color:#fee2e2;-fx-text-fill:#991b1b;-fx-background-radius:10;-fx-padding:2 8;-fx-font-size:9px;-fx-font-weight:700;");
                Label lblAction = new Label(t.getAction() != null ? t.getAction().getSymbole() : "?");
                lblAction.setStyle("-fx-font-size:12px;-fx-font-weight:700;-fx-text-fill:#111827;");
                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);
                LocalDate jour = ServicePerformance.dateDe(t);
                Label lblDate = new Label(jour != null ? jour.format(fmt) : "");
                lblDate.setStyle("-fx-font-size:10px;-fx-text-fill:#9ca3af;");
                HBox haut = new HBox(6, badge, lblAction, spacer, lblDate);
                haut.setAlignment(Pos.CENTER_LEFT);

                Label lblQte = new Label(FormatUtil.entier(t.getQuantite()) + " titres");
                lblQte.setStyle("-fx-font-size:10px;-fx-text-fill:#9ca3af;");

                ligne.getChildren().addAll(haut, lblQte);
                boxDernieresTransactions.getChildren().add(ligne);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
