package Export;

import Utils.FormatUtil;

import java.awt.image.BufferedImage;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Description d'un rapport, indépendante du format : chaque vue du Dashboard
 * remplit un RapportExport, puis ExportExcel / ExportPdf le mettent en forme.
 *
 * Contenu, dans l'ordre d'affichage : en-tête, cartes KPI, graphique,
 * sections de texte (analyse, alertes…), tableaux.
 */
public class RapportExport {

    public enum Ton { NEUTRE, POSITIF, NEGATIF }

    /** Format d'une colonne : pilote l'affichage PDF et le format numérique Excel. */
    public enum Format { TEXTE, MONTANT, MONTANT_SIGNE, ENTIER, PCT, POIDS, POINTS, INDICE }

    public record Kpi(String libelle, String valeur, String detail, Ton ton) {}
    public record SectionTexte(String titre, List<String> lignes) {}
    public record Colonne(String titre, Format format, float poids) {}
    public record Tableau(String titre, List<Colonne> colonnes, List<List<Object>> lignes) {
        /** Ajoute une ligne ; une cellule null s'affiche « — » (PDF) ou reste vide (Excel). */
        public Tableau ligne(Object... cellules) {
            lignes.add(Arrays.asList(cellules));
            return this;
        }
    }

    private final String titre;
    private final String sousTitre;
    private final String nomFichier;
    private final LocalDateTime genereLe = LocalDateTime.now();

    private final List<Kpi>          kpis     = new ArrayList<>();
    private final List<SectionTexte> sections = new ArrayList<>();
    private final List<Tableau>      tableaux = new ArrayList<>();
    private BufferedImage graphique;
    private String        titreGraphique;

    /**
     * @param nomFichier nom proposé à l'enregistrement, sans extension
     */
    public RapportExport(String titre, String sousTitre, String nomFichier) {
        this.titre = titre;
        this.sousTitre = sousTitre;
        this.nomFichier = nomFichier;
    }

    // ── Construction ────────────────────────────

    /** Carte KPI ; la tonalité (vert / rouge) est déduite du signe de la valeur affichée. */
    public RapportExport kpi(String libelle, String valeur, String detail) {
        kpis.add(new Kpi(libelle, valeur, detail == null ? "" : detail.trim(), tonDepuisTexte(valeur)));
        return this;
    }

    public RapportExport section(String titre, List<String> lignes) {
        if (lignes != null && !lignes.isEmpty()) sections.add(new SectionTexte(titre, List.copyOf(lignes)));
        return this;
    }

    public RapportExport graphique(BufferedImage image, String titre) {
        this.graphique = image;
        this.titreGraphique = titre;
        return this;
    }

    public Tableau tableau(String titre, Colonne... colonnes) {
        Tableau t = new Tableau(titre, List.of(colonnes), new ArrayList<>());
        tableaux.add(t);
        return t;
    }

    public static Colonne col(String titre, Format format, float poids) {
        return new Colonne(titre, format, poids);
    }

    // ── Lecture ─────────────────────────────────

    public String titre()              { return titre; }
    public String sousTitre()          { return sousTitre; }
    public String nomFichier()         { return nomFichier; }
    public LocalDateTime genereLe()    { return genereLe; }
    public List<Kpi> kpis()            { return kpis; }
    public List<SectionTexte> sections() { return sections; }
    public List<Tableau> tableaux()    { return tableaux; }
    public BufferedImage graphique()   { return graphique; }
    public String titreGraphique()     { return titreGraphique; }

    // ── Utilitaires ─────────────────────────────

    static Ton tonDepuisTexte(String valeur) {
        if (valeur == null) return Ton.NEUTRE;
        String v = valeur.replace("▲", "").replace("▼", "").trim();
        if (v.startsWith("+")) return Ton.POSITIF;
        if (v.startsWith("-") || v.startsWith("−")) return Ton.NEGATIF;
        return Ton.NEUTRE;
    }

    /** Texte affiché d'une cellule (PDF). */
    static String formater(Object v, Format f) {
        if (v == null) return "—";
        if (!(v instanceof Number n)) return v.toString();
        double d = n.doubleValue();
        return switch (f) {
            case TEXTE         -> v.toString();
            case MONTANT       -> FormatUtil.montant(d);
            case MONTANT_SIGNE -> FormatUtil.montantSigne(d);
            case ENTIER        -> FormatUtil.entier(Math.round(d));
            case PCT           -> String.format("%+.2f %%", d);
            case POIDS         -> String.format("%.1f %%", d);
            case POINTS        -> String.format("%+.2f", d);
            case INDICE        -> String.format("%.2f", d);
        };
    }
}
