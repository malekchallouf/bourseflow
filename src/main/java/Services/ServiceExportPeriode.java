package Services;

import Services.ServicePeriode.Contribution;
import Services.ServicePeriode.DividendePercu;
import Services.ServicePeriode.Operation;
import Services.ServicePeriode.Rapport;
import Services.ServicePerformance.SerieComparaison;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.format.DateTimeFormatter;

/**
 * Export Excel (.xlsx) du rapport de période : Synthèse, Contributions,
 * Série base 100 et Opérations, un onglet chacun.
 */
public class ServiceExportPeriode {

    private static final DateTimeFormatter FMT_DATE  = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FMT_HEURE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private Workbook wb;
    private CellStyle styleEntete, styleTitre, styleMontant, styleQuantite, stylePct, styleIndice;

    public void exporter(Rapport r, File fichier) throws IOException {
        wb = new XSSFWorkbook();
        creerStyles();

        feuilleSynthese(r);
        feuilleContributions(r);
        feuilleSerie(r.serie());
        feuilleOperations(r);

        try (FileOutputStream out = new FileOutputStream(fichier)) {
            wb.write(out);
        } finally {
            wb.close();
        }
    }

    // ══════════════════════════════════════════════
    // Onglets
    // ══════════════════════════════════════════════

    private void feuilleSynthese(Rapport r) {
        Sheet s = wb.createSheet("Synthèse");
        int i = 0;
        Row titre = s.createRow(i++);
        texte(titre, 0, "Rapport de performance du " + r.debut().format(FMT_DATE) + " au " + r.fin().format(FMT_DATE), styleTitre);
        i++;

        SerieComparaison serie = r.serie();
        if (serie != null && serie.exploitable()) {
            i = ligneSynthese(s, i, "Performance du portefeuille (TWR)", serie.perfPf() / 100, stylePct);
            i = ligneSynthese(s, i, "Performance du Tunindex", serie.perfIndice() / 100, stylePct);
            i = ligneSynthese(s, i, "Écart vs Tunindex (points)", serie.ecart(), styleIndice);
            i = ligneTexte(s, i, "Période effective de la courbe",
                    serie.debut().format(FMT_DATE) + " → " + serie.fin().format(FMT_DATE) + " (" + serie.taille() + " clôtures)");
        } else {
            i = ligneTexte(s, i, "Performance (TWR)", "Historique insuffisant sur la période");
        }
        i++;
        i = ligneSynthese(s, i, "Valeur du portefeuille au début", r.valeurDebut(), styleMontant);
        i = ligneSynthese(s, i, "Valeur du portefeuille à la fin", r.valeurFin(), styleMontant);
        i = ligneSynthese(s, i, "Achats de la période", r.montantAchats(), styleMontant);
        i = ligneSynthese(s, i, "Ventes de la période", r.montantVentes(), styleMontant);
        i = ligneSynthese(s, i, "Flux net (achats − ventes)", r.fluxNet(), styleMontant);
        i = ligneSynthese(s, i, "Gain de marché (flux neutralisés)", r.gainMarche(), styleMontant);
        i = ligneSynthese(s, i, "Dividendes détachés", r.totalDividendes(), styleMontant);
        i = ligneSynthese(s, i, "Résultat total de la période", r.resultatTotal(), styleMontant);
        i = ligneSynthese(s, i, "Plus-value réalisée sur ventes", r.pvRealisee(), styleMontant);
        i++;
        i = ligneTexte(s, i, "Nombre d'opérations", r.nbAchats() + " achat(s), " + r.nbVentes() + " vente(s)");
        i = ligneTexte(s, i, "Entrées en portefeuille", r.entrees().isEmpty() ? "—" : String.join(", ", r.entrees()));
        ligneTexte(s, i, "Sorties du portefeuille", r.sorties().isEmpty() ? "—" : String.join(", ", r.sorties()));

        s.setColumnWidth(0, 42 * 256);
        s.setColumnWidth(1, 30 * 256);
    }

    private void feuilleContributions(Rapport r) {
        Sheet s = wb.createSheet("Contributions");
        entetes(s, "Titre", "Valeur début", "Valeur fin", "Flux net", "Dividendes", "Gain (TND)", "Contribution (pts)");
        int i = 1;
        for (Contribution c : r.contributions()) {
            Row row = s.createRow(i++);
            texte(row, 0, c.symbole(), null);
            nombre(row, 1, c.valeurDebut(), styleMontant);
            nombre(row, 2, c.valeurFin(), styleMontant);
            nombre(row, 3, c.flux(), styleMontant);
            nombre(row, 4, c.dividendes(), styleMontant);
            nombre(row, 5, c.gain(), styleMontant);
            nombre(row, 6, r.valeurDebut() > 0 ? c.gain() / r.valeurDebut() * 100 : 0, styleIndice);
        }
        if (!r.dividendes().isEmpty()) {
            i++;
            Row t = s.createRow(i++);
            texte(t, 0, "Détail des dividendes", styleEntete);
            for (DividendePercu d : r.dividendes()) {
                Row row = s.createRow(i++);
                texte(row, 0, d.symbole(), null);
                texte(row, 1, d.dateDetachement().format(FMT_DATE), null);
                nombre(row, 2, d.montantParAction(), styleMontant);
                nombre(row, 3, d.quantite(), styleQuantite);
                nombre(row, 4, d.total(), styleMontant);
            }
        }
        largeurs(s, 7);
    }

    private void feuilleSerie(SerieComparaison serie) {
        Sheet s = wb.createSheet("Série base 100");
        entetes(s, "Date", "Portefeuille (TWR)", "Tunindex", "Écart (pts)");
        if (serie == null) return;
        for (int i = 0; i < serie.taille(); i++) {
            Row row = s.createRow(i + 1);
            texte(row, 0, serie.dates().get(i).format(FMT_DATE), null);
            nombre(row, 1, serie.indexPf().get(i), styleIndice);
            nombre(row, 2, serie.indexIndice().get(i), styleIndice);
            nombre(row, 3, serie.indexPf().get(i) - serie.indexIndice().get(i), styleIndice);
        }
        largeurs(s, 4);
    }

    private void feuilleOperations(Rapport r) {
        Sheet s = wb.createSheet("Opérations");
        entetes(s, "Date", "Sens", "Titre", "Quantité", "Prix", "Montant", "Gain réalisé");
        int i = 1;
        for (Operation o : r.operations()) {
            Row row = s.createRow(i++);
            texte(row, 0, o.horodatage().format(FMT_HEURE), null);
            texte(row, 1, o.achat() ? "Achat" : "Vente", null);
            texte(row, 2, o.symbole(), null);
            nombre(row, 3, o.quantite(), styleQuantite);
            nombre(row, 4, o.prix(), styleMontant);
            nombre(row, 5, o.montant(), styleMontant);
            if (o.gain() != null) nombre(row, 6, o.gain(), styleMontant);
        }
        largeurs(s, 7);
    }

    // ══════════════════════════════════════════════
    // Utilitaires
    // ══════════════════════════════════════════════

    private void creerStyles() {
        DataFormat df = wb.createDataFormat();

        Font gras = wb.createFont();
        gras.setBold(true);
        Font grasBlanc = wb.createFont();
        grasBlanc.setBold(true);
        grasBlanc.setColor(IndexedColors.WHITE.getIndex());
        Font grand = wb.createFont();
        grand.setBold(true);
        grand.setFontHeightInPoints((short) 14);

        styleEntete = wb.createCellStyle();
        styleEntete.setFont(grasBlanc);
        styleEntete.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
        styleEntete.setFillPattern(FillPatternType.SOLID_FOREGROUND);

        styleTitre = wb.createCellStyle();
        styleTitre.setFont(grand);

        styleMontant = wb.createCellStyle();
        styleMontant.setDataFormat(df.getFormat("#,##0.000"));
        styleQuantite = wb.createCellStyle();
        styleQuantite.setDataFormat(df.getFormat("#,##0"));
        stylePct = wb.createCellStyle();
        stylePct.setDataFormat(df.getFormat("+0.00%;-0.00%"));
        styleIndice = wb.createCellStyle();
        styleIndice.setDataFormat(df.getFormat("0.00"));
    }

    private void entetes(Sheet s, String... titres) {
        Row row = s.createRow(0);
        for (int i = 0; i < titres.length; i++) texte(row, i, titres[i], styleEntete);
    }

    private int ligneSynthese(Sheet s, int i, String libelle, double valeur, CellStyle style) {
        Row row = s.createRow(i);
        texte(row, 0, libelle, null);
        nombre(row, 1, valeur, style);
        return i + 1;
    }

    private int ligneTexte(Sheet s, int i, String libelle, String valeur) {
        Row row = s.createRow(i);
        texte(row, 0, libelle, null);
        texte(row, 1, valeur, null);
        return i + 1;
    }

    private static void texte(Row row, int col, String valeur, CellStyle style) {
        Cell c = row.createCell(col);
        c.setCellValue(valeur);
        if (style != null) c.setCellStyle(style);
    }

    private static void nombre(Row row, int col, double valeur, CellStyle style) {
        Cell c = row.createCell(col);
        c.setCellValue(valeur);
        if (style != null) c.setCellStyle(style);
    }

    private static void largeurs(Sheet s, int nbColonnes) {
        for (int i = 0; i < nbColonnes; i++) s.setColumnWidth(i, (i == 0 ? 16 : 18) * 256);
    }
}
