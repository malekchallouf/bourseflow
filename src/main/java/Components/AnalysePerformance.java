package Components;

import Services.ServicePerformance.SerieComparaison;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Bloc « Analyse de performance » affiché sous la courbe : verdict, résumé
 * chiffré et points d'interprétation générés par des règles simples.
 *
 * Utilisable directement en FXML : <AnalysePerformance fx:id="..."/>
 */
public class AnalysePerformance extends VBox {

    private static final DateTimeFormatter FMT_JJMM = DateTimeFormatter.ofPattern("dd/MM");

    private final Label lblVerdict = new Label();
    private final Label lblResume  = new Label();
    private final VBox  boxPoints  = new VBox(3);
    private final List<String> derniereAnalyse = new ArrayList<>();

    public AnalysePerformance() {
        setSpacing(6);
        setStyle("-fx-background-color:#F7F8FC;-fx-background-radius:10;-fx-padding:12 14;");

        Label titre = new Label("ANALYSE DE PERFORMANCE");
        titre.setStyle("-fx-text-fill:#8B92AB;-fx-font-size:9px;-fx-font-weight:700;"
                + "-fx-font-family:'Segoe UI';-fx-letter-spacing:1px;");

        lblVerdict.setWrapText(true);
        lblResume.setWrapText(true);
        lblResume.setStyle("-fx-text-fill:#3D4560;-fx-font-size:11px;-fx-font-family:'Segoe UI';");

        Label avertissement = new Label("Analyse indicative basée sur les performances affichées, "
                + "et non une recommandation d'achat ou de vente.");
        avertissement.setWrapText(true);
        avertissement.setStyle("-fx-text-fill:#B0B6C9;-fx-font-size:9px;-fx-font-style:italic;-fx-font-family:'Segoe UI';");

        getChildren().addAll(titre, lblVerdict, lblResume, boxPoints, avertissement);
    }

    /** Verdict, résumé et points de l'analyse affichée (vide si le bloc est masqué). */
    public List<String> lignes() {
        return List.copyOf(derniereAnalyse);
    }

    /**
     * @param serie          série de la courbe (le bloc est masqué si elle n'est pas exploitable)
     * @param titrePrincipal symbole de la plus grosse position (peut être null)
     * @param poidsPrincipal poids de cette position en % du portefeuille
     */
    public void afficher(SerieComparaison serie, String titrePrincipal, double poidsPrincipal) {
        boolean ok = serie != null && serie.exploitable();
        setVisible(ok);
        setManaged(ok);
        derniereAnalyse.clear();
        if (!ok) return;

        double pf = serie.perfPf(), idx = serie.perfIndice(), ecart = serie.ecart();
        String depuis = serie.debut().format(FMT_JJMM);

        // ── Verdict ─────────────────────────────────
        String verdict, couleur;
        if (Math.abs(ecart) < 0.5) { verdict = "Performance en ligne avec le marché";   couleur = "#1E2A78"; }
        else if (ecart > 0)        { verdict = "Meilleure performance que le marché";   couleur = "#16A34A"; }
        else                       { verdict = "Moins bonne performance que le marché"; couleur = "#DC2626"; }
        lblVerdict.setText(verdict);
        lblVerdict.setStyle("-fx-font-size:13px;-fx-font-weight:800;-fx-font-family:'Segoe UI';-fx-text-fill:" + couleur + ";");

        lblResume.setText(String.format(
                "Depuis le %s, votre portefeuille affiche %s de %.1f %%, contre %s de %.1f %% pour le TUNINDEX.",
                depuis, pf >= 0 ? "une hausse" : "une baisse", Math.abs(pf),
                idx >= 0 ? "une hausse" : "une baisse", Math.abs(idx)));

        // ── Ce que cela signifie ────────────────────
        List<String> points = new ArrayList<>();

        if (pf < 0 && idx < 0) {
            points.add(ecart > 0 ? "Votre portefeuille résiste mieux à la baisse générale du marché."
                    : "Votre portefeuille baisse davantage que le marché.");
        } else if (pf >= 0 && idx >= 0) {
            points.add(ecart > 0 ? "Votre portefeuille progresse plus vite que le marché."
                    : "Votre portefeuille progresse, mais moins vite que le marché.");
        } else if (pf >= 0) {
            points.add("Votre portefeuille progresse alors que le marché recule.");
        } else {
            points.add("Votre portefeuille recule alors que le marché progresse : "
                    + "la baisse vient des titres détenus, pas du marché.");
        }

        if (Math.abs(ecart) >= 0.5) {
            points.add(String.format("%s de %.1f points par rapport au TUNINDEX.",
                    ecart > 0 ? "Surperformance" : "Sous-performance", Math.abs(ecart)));
        }
        if (pf < 0 && ecart > 0) {
            points.add("Malgré cette résistance relative, le portefeuille reste en territoire négatif.");
        }

        // Plus forte baisse depuis un sommet (max drawdown)
        List<Double> v = serie.indexPf();
        double sommet = v.get(0), pire = 0;
        int iSommet = 0, iDebut = 0, iFin = 0;
        for (int i = 0; i < v.size(); i++) {
            if (v.get(i) > sommet) { sommet = v.get(i); iSommet = i; }
            double dd = v.get(i) / sommet - 1;
            if (dd < pire) { pire = dd; iDebut = iSommet; iFin = i; }
        }
        if (pire < -0.01) {
            points.add(String.format("Plus forte baisse depuis un sommet : %.1f %% (du %s au %s).",
                    pire * 100, serie.dates().get(iDebut).format(FMT_JJMM), serie.dates().get(iFin).format(FMT_JJMM)));
        }

        // Concentration
        if (titrePrincipal != null && poidsPrincipal >= 30) {
            points.add(String.format("%s représente %.0f %% du portefeuille : la performance dépend largement de ce titre.",
                    titrePrincipal, poidsPrincipal));
        }

        // Fiabilité
        if (v.size() < 10) {
            points.add(String.format("Analyse fondée sur %d clôtures seulement : à confirmer avec plus d'historique.", v.size()));
        }
        points.add("Le TUNINDEX réinvestit les dividendes, la courbe du portefeuille ne les inclut pas encore : "
                + "l'écart réel est légèrement plus favorable au portefeuille.");

        derniereAnalyse.add(verdict);
        derniereAnalyse.add(lblResume.getText());
        derniereAnalyse.addAll(points);

        // ── Liste à puces ───────────────────────────
        boxPoints.getChildren().clear();
        for (String p : points) {
            Label puce = new Label("•");
            puce.setStyle("-fx-text-fill:#3B4BC8;-fx-font-size:11px;-fx-font-weight:800;");
            Label texte = new Label(p);
            texte.setWrapText(true);
            texte.setMaxWidth(Double.MAX_VALUE);
            texte.setStyle("-fx-text-fill:#3D4560;-fx-font-size:11px;-fx-font-family:'Segoe UI';");
            HBox.setHgrow(texte, Priority.ALWAYS);
            boxPoints.getChildren().add(new HBox(6, puce, texte));
        }
    }
}
