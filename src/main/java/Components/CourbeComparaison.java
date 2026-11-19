package Components;

import Services.ServicePerformance.SerieComparaison;
import javafx.application.Platform;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Courbe Portefeuille vs Tunindex (base 100), dessinée sur Canvas :
 *   - axe X proportionnel aux dates (repère au 1er de chaque mois) ;
 *   - interpolation cubique monotone (aucun dépassement entre deux points) ;
 *   - ligne de référence 100, pastilles de performance en bout de courbe ;
 *   - survol : ligne verticale, points, bulle d'explication ;
 *   - état vide si moins de 2 clôtures exploitables.
 *
 * Utilisable directement en FXML : <CourbeComparaison fx:id="..."/>
 */
public class CourbeComparaison extends StackPane {

    private static final Color COULEUR_PF     = Color.web("#1E2A78");
    private static final Color COULEUR_INDICE = Color.web("#3B4BC8");
    private static final Color COULEUR_TEXTE  = Color.web("#B0B6C9");
    private static final Color COULEUR_GRILLE = Color.web("#F0F2F9");

    private static final DateTimeFormatter FMT_MOIS   = DateTimeFormatter.ofPattern("MMM", Locale.FRENCH);
    private static final DateTimeFormatter FMT_JJMM   = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter FMT_JJMMAA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final Canvas canvas = new Canvas();
    private final VBox   boxVide;
    private final Label  lblVideDetail = new Label();
    private final VBox   bulle = new VBox(3);

    private List<Double>    seriePf     = List.of();
    private List<Double>    serieIndice = List.of();
    private List<LocalDate> dates       = List.of();

    private List<Point2D> ptsPf     = List.of();
    private List<Point2D> ptsIndice = List.of();
    private int indexSurvol = -1;

    public CourbeComparaison() {
        setMinHeight(200);

        // Canvas hors mise en page : sa taille suit le conteneur, sans boucle
        // de dimensionnement (un canvas géré ne pourrait que grandir).
        canvas.setManaged(false);
        canvas.widthProperty().bind(widthProperty());
        canvas.heightProperty().bind(heightProperty());
        canvas.widthProperty().addListener((o, a, b) -> redessiner());
        canvas.heightProperty().addListener((o, a, b) -> redessiner());

        // Un Canvas dessine sans limite : le clip empêche tout débordement.
        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(widthProperty());
        clip.heightProperty().bind(heightProperty());
        setClip(clip);

        // ── État vide ────────────────────────────────
        Label icone = new Label("📈");
        icone.setStyle("-fx-font-size:28px;");
        Label titre = new Label("Historique en cours de constitution");
        titre.setStyle("-fx-text-fill:#1E2A78;-fx-font-size:11px;-fx-font-weight:700;-fx-font-family:'Segoe UI';");
        lblVideDetail.setWrapText(true);
        lblVideDetail.setMaxWidth(240);
        lblVideDetail.setTextAlignment(TextAlignment.CENTER);
        lblVideDetail.setStyle("-fx-text-fill:#8B92AB;-fx-font-size:10px;-fx-font-family:'Segoe UI';");
        boxVide = new VBox(8, icone, titre, lblVideDetail);
        boxVide.setAlignment(Pos.CENTER);
        boxVide.setVisible(false);

        // ── Bulle de survol ──────────────────────────
        bulle.setManaged(false);
        bulle.setMouseTransparent(true);
        bulle.setVisible(false);
        bulle.setPrefWidth(250);
        bulle.setStyle("-fx-background-color:white;-fx-background-radius:8;"
                + "-fx-border-color:#E5E8F2;-fx-border-radius:8;-fx-padding:10 12;"
                + "-fx-effect:dropshadow(gaussian,rgba(30,42,120,0.18),12,0,0,3);");

        getChildren().addAll(canvas, boxVide, bulle);

        canvas.setOnMouseMoved(e -> gererSurvol(e.getX()));
        canvas.setOnMouseExited(e -> masquerSurvol());
    }

    // ══════════════════════════════════════════════
    // API publique
    // ══════════════════════════════════════════════

    /** Affiche une série ; si elle n'est pas exploitable, affiche l'état vide. */
    public void afficher(SerieComparaison serie) {
        indexSurvol = -1;
        bulle.setVisible(false);

        if (serie == null || !serie.exploitable()) {
            seriePf = List.of();
            serieIndice = List.of();
            dates = List.of();
            canvas.getGraphicsContext2D().clearRect(0, 0, canvas.getWidth(), canvas.getHeight());
            canvas.setVisible(false);
            boxVide.setVisible(true);
            int n = serie == null ? 0 : serie.taille();
            lblVideDetail.setText(n + " journée(s) exploitable(s) — il en faut au moins 2 "
                    + "avec positions historisées et Tunindex.");
            return;
        }

        seriePf     = serie.indexPf();
        serieIndice = serie.indexIndice();
        dates       = serie.dates();
        canvas.setVisible(true);
        boxVide.setVisible(false);

        // Après la mise en page : au premier affichage le canvas fait encore 0×0.
        Platform.runLater(this::redessiner);
    }

    /** Vrai si une courbe est tracée (au moins 2 points) — utilisé par l'export. */
    public boolean aDesDonnees() {
        return seriePf.size() >= 2 && canvas.isVisible();
    }

    // ══════════════════════════════════════════════
    // Dessin
    // ══════════════════════════════════════════════

    private void redessiner() {
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        if (w <= 0 || h <= 0) return;

        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.clearRect(0, 0, w, h);

        int n = seriePf.size();
        if (n < 2 || serieIndice.size() != n || dates.size() != n) {
            ptsPf = List.of();
            ptsIndice = List.of();
            return;
        }

        double margeGauche = 40, margeHaut = 14, margeBas = 28;
        double margeDroite = Math.max(56, w * 0.06);
        double largeurUtile = w - margeGauche - margeDroite;
        double hauteurUtile = h - margeHaut - margeBas;
        if (largeurUtile <= 20 || hauteurUtile <= 20) return;

        double minVal = Math.min(min(seriePf), min(serieIndice));
        double maxVal = Math.max(max(seriePf), max(serieIndice));
        double marge = Math.max((maxVal - minVal) * 0.18, 1.0);
        minVal -= marge;
        maxVal += marge;
        double amplitude = Math.max(maxVal - minVal, 0.001);

        // ── Grille horizontale ───────────────────────
        gc.setStroke(COULEUR_GRILLE);
        gc.setLineWidth(1);
        for (int i = 0; i <= 4; i++) {
            double y = margeHaut + hauteurUtile * i / 4.0;
            gc.strokeLine(margeGauche, y, w - margeDroite, y);
        }

        // ── Ligne de référence 100 ───────────────────
        if (100 > minVal && 100 < maxVal) {
            double y100 = margeHaut + hauteurUtile * (1 - (100 - minVal) / amplitude);
            gc.setStroke(Color.web("#C9CEE0"));
            gc.setLineDashes(4, 4);
            gc.strokeLine(margeGauche, y100, w - margeDroite, y100);
            gc.setLineDashes(null);
        }

        // ── Libellés Y ───────────────────────────────
        gc.setTextAlign(TextAlignment.LEFT);
        gc.setFill(COULEUR_TEXTE);
        gc.setFont(Font.font("Segoe UI", 10));
        for (int i = 0; i <= 4; i++) {
            double valeur = maxVal - (amplitude * i / 4.0);
            double y = margeHaut + hauteurUtile * i / 4.0;
            gc.fillText(String.format("%.0f", valeur), 4, y + 3.5);
        }

        // ── Axe X temporel : repère au 1er de chaque mois ──
        LocalDate debut = dates.get(0);
        LocalDate fin   = dates.get(n - 1);
        long totalJours = ChronoUnit.DAYS.between(debut, fin);

        gc.setTextAlign(TextAlignment.CENTER);
        boolean auMoinsUnMois = false;
        for (LocalDate m = debut.withDayOfMonth(1).plusMonths(1); !m.isAfter(fin); m = m.plusMonths(1)) {
            double x = xPourDate(m, debut, totalJours, margeGauche, largeurUtile);
            gc.setStroke(COULEUR_GRILLE);
            gc.setLineWidth(1);
            gc.strokeLine(x, margeHaut, x, h - margeBas);

            String txt = m.format(FMT_MOIS);
            gc.setFill(COULEUR_TEXTE);
            gc.fillText(txt.substring(0, 1).toUpperCase() + txt.substring(1), x, h - 8);
            auMoinsUnMois = true;
        }
        if (!auMoinsUnMois) {
            gc.setFill(COULEUR_TEXTE);
            gc.fillText(debut.format(FMT_JJMM), margeGauche, h - 8);
            gc.fillText(fin.format(FMT_JJMM), margeGauche + largeurUtile, h - 8);
        }
        gc.setTextAlign(TextAlignment.LEFT);

        // ── Courbes ──────────────────────────────────
        ptsPf     = convertirEnPoints(seriePf, debut, totalJours, margeGauche, margeHaut,
                largeurUtile, hauteurUtile, minVal, amplitude);
        ptsIndice = convertirEnPoints(serieIndice, debut, totalJours, margeGauche, margeHaut,
                largeurUtile, hauteurUtile, minVal, amplitude);

        dessinerCourbeLisse(gc, ptsIndice, COULEUR_INDICE, 2.2);
        dessinerCourbeLisse(gc, ptsPf, COULEUR_PF, 2.6);

        // ── Pastilles de performance ─────────────────
        dessinerPastillePerf(gc, ptsPf.get(n - 1), seriePf.get(n - 1) - 100, COULEUR_PF);
        dessinerPastillePerf(gc, ptsIndice.get(n - 1), serieIndice.get(n - 1) - 100, COULEUR_INDICE);

        // ── Repère de survol ─────────────────────────
        if (indexSurvol >= 0 && indexSurvol < n) {
            Point2D a = ptsPf.get(indexSurvol);
            Point2D b = ptsIndice.get(indexSurvol);
            gc.setStroke(Color.web("#C9CEE0"));
            gc.setLineWidth(1);
            gc.setLineDashes(3, 3);
            gc.strokeLine(a.getX(), margeHaut, a.getX(), h - margeBas);
            gc.setLineDashes(null);
            dessinerPointSurvol(gc, b, COULEUR_INDICE);
            dessinerPointSurvol(gc, a, COULEUR_PF);
        }
    }

    private static double min(List<Double> l) {
        return l.stream().mapToDouble(Double::doubleValue).min().orElse(100);
    }

    private static double max(List<Double> l) {
        return l.stream().mapToDouble(Double::doubleValue).max().orElse(100);
    }

    private static double xPourDate(LocalDate d, LocalDate debut, long totalJours,
                                    double margeGauche, double largeurUtile) {
        if (totalJours <= 0) return margeGauche;
        return margeGauche + largeurUtile * ChronoUnit.DAYS.between(debut, d) / (double) totalJours;
    }

    private List<Point2D> convertirEnPoints(List<Double> serie, LocalDate debut, long totalJours,
                                            double margeGauche, double margeHaut,
                                            double largeurUtile, double hauteurUtile,
                                            double minVal, double amplitude) {
        List<Point2D> points = new ArrayList<>();
        for (int i = 0; i < serie.size(); i++) {
            double x = xPourDate(dates.get(i), debut, totalJours, margeGauche, largeurUtile);
            double yRatio = (serie.get(i) - minVal) / amplitude;
            double y = margeHaut + hauteurUtile * (1 - yRatio);
            points.add(new Point2D(x, y));
        }
        return points;
    }

    /**
     * Interpolation cubique monotone (Fritsch-Butland) : aucun dépassement
     * entre deux points, aucune boucle, même avec un espacement irrégulier.
     */
    private static void dessinerCourbeLisse(GraphicsContext gc, List<Point2D> pts, Color couleur, double epaisseur) {
        int n = pts.size();
        if (n < 2) return;

        gc.setStroke(couleur);
        gc.setLineWidth(epaisseur);
        gc.setLineCap(StrokeLineCap.ROUND);
        gc.setLineJoin(StrokeLineJoin.ROUND);

        double[] x = new double[n], y = new double[n];
        for (int i = 0; i < n; i++) { x[i] = pts.get(i).getX(); y[i] = pts.get(i).getY(); }

        double[] d = new double[n - 1];
        for (int i = 0; i < n - 1; i++) {
            double dx = x[i + 1] - x[i];
            d[i] = dx > 0 ? (y[i + 1] - y[i]) / dx : 0;
        }

        double[] m = new double[n];
        m[0] = d[0];
        m[n - 1] = d[n - 2];
        for (int i = 1; i < n - 1; i++) {
            if (d[i - 1] * d[i] <= 0) {
                m[i] = 0;
            } else {
                double dx0 = x[i] - x[i - 1], dx1 = x[i + 1] - x[i];
                double w1 = 2 * dx1 + dx0, w2 = dx1 + 2 * dx0;
                m[i] = (w1 + w2) / (w1 / d[i - 1] + w2 / d[i]);
            }
        }

        gc.beginPath();
        gc.moveTo(x[0], y[0]);
        for (int i = 0; i < n - 1; i++) {
            double dx = x[i + 1] - x[i];
            gc.bezierCurveTo(
                    x[i]     + dx / 3, y[i]     + m[i]     * dx / 3,
                    x[i + 1] - dx / 3, y[i + 1] - m[i + 1] * dx / 3,
                    x[i + 1], y[i + 1]);
        }
        gc.stroke();
    }

    /** Pastille « +x,x % » dessinée à gauche du dernier point, toujours dans le cadre. */
    private static void dessinerPastillePerf(GraphicsContext gc, Point2D dernierPoint, double perf, Color couleur) {
        String texte = String.format("%+.1f%%", perf);
        double largeur = 46, hauteur = 18;

        double x = dernierPoint.getX() - largeur - 4;
        double y = dernierPoint.getY() - hauteur / 2;
        if (x < 0) x = 0;
        if (y < 0) y = 0;
        if (y + hauteur > gc.getCanvas().getHeight()) y = gc.getCanvas().getHeight() - hauteur;

        gc.setFill(couleur);
        gc.fillRoundRect(x, y, largeur, hauteur, 9, 9);
        gc.setFill(Color.WHITE);
        gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, 9.5));
        gc.fillText(texte, x + 6, y + 12.5);
    }

    private static void dessinerPointSurvol(GraphicsContext gc, Point2D p, Color couleur) {
        gc.setFill(Color.WHITE);
        gc.fillOval(p.getX() - 5, p.getY() - 5, 10, 10);
        gc.setStroke(couleur);
        gc.setLineWidth(2.5);
        gc.strokeOval(p.getX() - 5, p.getY() - 5, 10, 10);
    }

    // ══════════════════════════════════════════════
    // Survol
    // ══════════════════════════════════════════════

    /** Accroche le survol à la clôture la plus proche horizontalement du curseur. */
    private void gererSurvol(double mx) {
        if (ptsPf.size() < 2) return;

        int meilleur = -1;
        double distMin = Double.MAX_VALUE;
        for (int i = 0; i < ptsPf.size(); i++) {
            double d = Math.abs(ptsPf.get(i).getX() - mx);
            if (d < distMin) { distMin = d; meilleur = i; }
        }
        if (distMin > 40) { masquerSurvol(); return; }

        if (meilleur != indexSurvol) {
            indexSurvol = meilleur;
            redessiner();
            remplirBulle(meilleur);
            positionnerBulle(meilleur);
        }
    }

    private void masquerSurvol() {
        if (indexSurvol == -1) return;
        indexSurvol = -1;
        bulle.setVisible(false);
        redessiner();
    }

    private void positionnerBulle(int i) {
        bulle.applyCss();
        bulle.autosize();
        double bw = bulle.getWidth(), bh = bulle.getHeight();
        double w = canvas.getWidth(), h = canvas.getHeight();

        Point2D p = ptsPf.get(i);
        double x = p.getX() > w / 2 ? p.getX() - bw - 14 : p.getX() + 14;
        double y = Math.min(ptsPf.get(i).getY(), ptsIndice.get(i).getY()) - bh / 2;
        x = Math.max(4, Math.min(w - bw - 4, x));
        y = Math.max(4, Math.min(h - bh - 4, y));

        bulle.relocate(x, y);
        bulle.setVisible(true);
    }

    private static Label ligneBulle(String texte, String style) {
        Label l = new Label(texte);
        l.setWrapText(true);
        l.setMaxWidth(226);
        l.setStyle("-fx-font-family:'Segoe UI';" + style);
        return l;
    }

    /** Valeurs à la date survolée + explication en clair. */
    private void remplirBulle(int i) {
        bulle.getChildren().clear();

        LocalDate date  = dates.get(i);
        LocalDate debut = dates.get(0);
        double pf  = seriePf.get(i);
        double idx = serieIndice.get(i);
        double ecart = (pf - 100) - (idx - 100);

        bulle.getChildren().add(ligneBulle(date.format(FMT_JJMMAA),
                "-fx-font-size:11px;-fx-font-weight:800;-fx-text-fill:#1E2A78;"));
        bulle.getChildren().add(ligneBulle(String.format("Portefeuille : %.1f  (%+.1f%% depuis le %s)",
                        pf, pf - 100, debut.format(FMT_JJMM)),
                "-fx-font-size:10px;-fx-font-weight:700;-fx-text-fill:#1E2A78;"));
        bulle.getChildren().add(ligneBulle(String.format("Tunindex : %.1f  (%+.1f%%)", idx, idx - 100),
                "-fx-font-size:10px;-fx-font-weight:700;-fx-text-fill:#3B4BC8;"));
        bulle.getChildren().add(ligneBulle(String.format("Écart : %+.1f pts", ecart),
                "-fx-font-size:10px;-fx-font-weight:700;-fx-text-fill:"
                        + (ecart >= 0 ? "#16A34A" : "#DC2626") + ";"));

        String explication;
        if (i == 0) {
            explication = "Point de départ : les deux séries sont fixées à 100 pour être comparables.";
        } else {
            LocalDate prec = dates.get(i - 1);
            double vPf  = (pf  / seriePf.get(i - 1)     - 1) * 100;
            double vIdx = (idx / serieIndice.get(i - 1) - 1) * 100;
            explication = String.format("Depuis la clôture du %s, le portefeuille a %s de %.1f%% et le Tunindex de %.1f%%.",
                    prec.format(FMT_JJMM), vPf >= 0 ? "progressé" : "reculé", Math.abs(vPf), vIdx);
            explication += vPf > vIdx ? " Meilleure évolution que le marché sur cet intervalle."
                    : " Moins bonne évolution que le marché sur cet intervalle.";

            long jours = ChronoUnit.DAYS.between(prec, date);
            if (jours > 7) {
                explication += " Aucune clôture pendant " + jours
                        + " jours : le tracé entre ces deux dates relie simplement les deux points.";
            }
        }
        String situation = Math.abs(ecart) < 0.5 ? "À cette date, le portefeuille est en ligne avec le marché."
                : ecart > 0 ? "À cette date, le portefeuille fait mieux que le marché."
                : "À cette date, le portefeuille fait moins bien que le marché.";

        Region sep = new Region();
        sep.setPrefHeight(1);
        sep.setStyle("-fx-background-color:#EDEFF7;");
        bulle.getChildren().addAll(sep,
                ligneBulle(explication, "-fx-font-size:10px;-fx-text-fill:#5A6178;"),
                ligneBulle(situation,   "-fx-font-size:10px;-fx-font-weight:700;-fx-text-fill:#3D4560;"));
    }
}
