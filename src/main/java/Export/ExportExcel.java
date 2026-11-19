package Export;

import Export.RapportExport.Colonne;
import Export.RapportExport.Format;
import Export.RapportExport.Kpi;
import Export.RapportExport.SectionTexte;
import Export.RapportExport.Tableau;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.ClientAnchor;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.Drawing;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Picture;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import javax.imageio.ImageIO;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Écrit un RapportExport en classeur Excel (.xlsx) :
 *   - onglet « Synthèse » : titre, KPI, sections de texte, graphique ;
 *   - un onglet par tableau, avec en-tête figé et filtres.
 * Les montants restent des nombres (formats Excel), pas du texte.
 */
public class ExportExcel {

    private Workbook wb;
    private CellStyle styleTitre, styleSousTitre, styleEntete, styleGras, styleTexte;
    private final Map<Format, CellStyle> stylesNombre = new EnumMap<>(Format.class);

    public void ecrire(RapportExport r, File fichier) throws IOException {
        wb = new XSSFWorkbook();
        try {
            creerStyles();
            feuilleSynthese(r);
            Set<String> noms = new HashSet<>();
            noms.add("synthèse");
            for (Tableau t : r.tableaux()) feuilleTableau(t, nomUnique(t.titre(), noms));

            try (FileOutputStream out = new FileOutputStream(fichier)) {
                wb.write(out);
            }
        } finally {
            wb.close();
        }
    }

    // ══════════════════════════════════════════════
    // Onglets
    // ══════════════════════════════════════════════

    private void feuilleSynthese(RapportExport r) throws IOException {
        Sheet s = wb.createSheet("Synthèse");
        int i = 0;
        cellule(s.createRow(i++), 0, r.titre(), styleTitre);
        cellule(s.createRow(i++), 0, r.sousTitre(), styleSousTitre);
        cellule(s.createRow(i++), 0, "Généré le " + r.genereLe().format(DateTimeFormatter.ofPattern("dd/MM/yyyy à HH:mm")), styleSousTitre);
        i++;

        if (!r.kpis().isEmpty()) {
            Row h = s.createRow(i++);
            cellule(h, 0, "Indicateur", styleEntete);
            cellule(h, 1, "Valeur", styleEntete);
            cellule(h, 2, "Détail", styleEntete);
            for (Kpi k : r.kpis()) {
                Row row = s.createRow(i++);
                cellule(row, 0, k.libelle(), styleTexte);
                cellule(row, 1, nettoyer(k.valeur()), styleGras);
                cellule(row, 2, nettoyer(k.detail()), styleTexte);
            }
            i++;
        }

        for (SectionTexte sec : r.sections()) {
            cellule(s.createRow(i++), 0, sec.titre(), styleGras);
            for (String ligne : sec.lignes()) cellule(s.createRow(i++), 0, "• " + nettoyer(ligne), styleTexte);
            i++;
        }

        if (r.graphique() != null) {
            cellule(s.createRow(i++), 0, r.titreGraphique(), styleGras);
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(r.graphique(), "png", png);
            int idx = wb.addPicture(png.toByteArray(), Workbook.PICTURE_TYPE_PNG);
            CreationHelper helper = wb.getCreationHelper();
            Drawing drawing = s.createDrawingPatriarch();   // type brut : compatible POI 3.x à 5.x
            ClientAnchor ancre = helper.createClientAnchor();
            ancre.setCol1(0);
            ancre.setRow1(i);
            Picture image = drawing.createPicture(ancre, idx);
            image.resize(0.5);      // capture faite à l'échelle 2
        }

        s.setColumnWidth(0, 42 * 256);
        s.setColumnWidth(1, 26 * 256);
        s.setColumnWidth(2, 60 * 256);
    }

    private void feuilleTableau(Tableau t, String nom) {
        Sheet s = wb.createSheet(nom);
        List<Colonne> cols = t.colonnes();

        Row h = s.createRow(0);
        for (int c = 0; c < cols.size(); c++) cellule(h, c, cols.get(c).titre(), styleEntete);

        int[] largeurs = new int[cols.size()];
        for (int c = 0; c < cols.size(); c++) largeurs[c] = cols.get(c).titre().length();

        int i = 1;
        for (List<Object> ligne : t.lignes()) {
            Row row = s.createRow(i++);
            for (int c = 0; c < cols.size() && c < ligne.size(); c++) {
                Object v = ligne.get(c);
                if (v == null) continue;
                Format f = cols.get(c).format();
                Cell cell = row.createCell(c);
                if (v instanceof Number n && f != Format.TEXTE) {
                    // Excel attend 0,0525 pour afficher 5,25 % : les pourcentages sont divisés par 100
                    double d = n.doubleValue();
                    cell.setCellValue(f == Format.PCT || f == Format.POIDS ? d / 100 : d);
                    cell.setCellStyle(stylesNombre.get(f));
                } else {
                    cell.setCellValue(nettoyer(v.toString()));
                    cell.setCellStyle(styleTexte);
                }
                largeurs[c] = Math.max(largeurs[c], RapportExport.formater(v, f).length());
            }
        }

        for (int c = 0; c < cols.size(); c++) s.setColumnWidth(c, Math.min(50, largeurs[c] + 3) * 256);
        s.createFreezePane(0, 1);
        if (i > 1) s.setAutoFilter(new CellRangeAddress(0, i - 1, 0, cols.size() - 1));
    }

    // ══════════════════════════════════════════════
    // Styles
    // ══════════════════════════════════════════════

    private void creerStyles() {
        DataFormat df = wb.createDataFormat();

        Font grand = wb.createFont();
        grand.setBold(true);
        grand.setFontHeightInPoints((short) 16);
        Font gras = wb.createFont();
        gras.setBold(true);
        Font grasBlanc = wb.createFont();
        grasBlanc.setBold(true);
        grasBlanc.setColor(IndexedColors.WHITE.getIndex());
        Font gris = wb.createFont();
        gris.setColor(IndexedColors.GREY_50_PERCENT.getIndex());

        styleTitre = wb.createCellStyle();
        styleTitre.setFont(grand);
        styleSousTitre = wb.createCellStyle();
        styleSousTitre.setFont(gris);
        styleGras = wb.createCellStyle();
        styleGras.setFont(gras);
        styleTexte = wb.createCellStyle();

        styleEntete = wb.createCellStyle();
        styleEntete.setFont(grasBlanc);
        styleEntete.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
        styleEntete.setFillPattern(FillPatternType.SOLID_FOREGROUND);

        stylesNombre.put(Format.MONTANT,       format(df, "#,##0.000"));
        stylesNombre.put(Format.MONTANT_SIGNE, format(df, "+#,##0.000;-#,##0.000;0.000"));
        stylesNombre.put(Format.ENTIER,        format(df, "#,##0"));
        stylesNombre.put(Format.PCT,           format(df, "+0.00%;-0.00%;0.00%"));
        stylesNombre.put(Format.POIDS,         format(df, "0.0%"));
        stylesNombre.put(Format.POINTS,        format(df, "+0.00;-0.00;0.00"));
        stylesNombre.put(Format.INDICE,        format(df, "0.00"));
    }

    private CellStyle format(DataFormat df, String motif) {
        CellStyle st = wb.createCellStyle();
        st.setDataFormat(df.getFormat(motif));
        return st;
    }

    // ══════════════════════════════════════════════
    // Utilitaires
    // ══════════════════════════════════════════════

    private static void cellule(Row row, int col, String texte, CellStyle style) {
        Cell c = row.createCell(col);
        c.setCellValue(texte == null ? "" : texte);
        if (style != null) c.setCellStyle(style);
    }

    /** Retire les symboles d'interface (▲ ▼ ✓ …) qui n'ont pas de sens dans un tableur. */
    private static String nettoyer(String s) {
        if (s == null) return "";
        return s.replace("▲", "").replace("▼", "").replace("✓", "").replace("●", "").trim();
    }

    /** Nom d'onglet Excel valide (31 caractères max, sans []:*?/\) et unique. */
    private static String nomUnique(String titre, Set<String> pris) {
        String base = titre.replaceAll("[\\[\\]:*?/\\\\]", " ").trim();
        if (base.isEmpty()) base = "Tableau";
        if (base.length() > 28) base = base.substring(0, 28).trim();
        String nom = base;
        int n = 2;
        while (pris.contains(nom.toLowerCase())) nom = base + " " + n++;
        pris.add(nom.toLowerCase());
        return nom;
    }
}
