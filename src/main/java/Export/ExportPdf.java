package Export;

import Export.RapportExport.Colonne;
import Export.RapportExport.Format;
import Export.RapportExport.Kpi;
import Export.RapportExport.SectionTexte;
import Export.RapportExport.Tableau;
import Export.RapportExport.Ton;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Écrit un RapportExport en PDF A4 avec PDFBox : bandeau de titre, cartes KPI,
 * graphique, sections de texte, tableaux (en-tête répété à chaque page),
 * pied de page numéroté. Compatible PDFBox 2.x et 3.x.
 */
public class ExportPdf {

    private static final float LARGEUR = PDRectangle.A4.getWidth();
    private static final float HAUTEUR = PDRectangle.A4.getHeight();
    private static final float MARGE   = 40;
    private static final float UTILE   = LARGEUR - 2 * MARGE;
    private static final float BAS     = MARGE + 18;     // réserve pour le pied de page

    private static final int BLEU_FONCE = 0x1E2A78, BLEU = 0x3B4BC8, TEXTE = 0x3D4560, GRIS = 0x8B92AB;
    private static final int FOND_CARTE = 0xF7F8FC, BORDURE = 0xE5E8F2, VERT = 0x16A34A, ROUGE = 0xDC2626;

    /** Polices TrueType essayées dans l'ordre (régulière, grasse). */
    private static final String[][] POLICES = {
            {"C:/Windows/Fonts/segoeui.ttf", "C:/Windows/Fonts/segoeuib.ttf"},
            {"C:/Windows/Fonts/arial.ttf",   "C:/Windows/Fonts/arialbd.ttf"},
            {"/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"},
            {"/Library/Fonts/Arial.ttf", "/Library/Fonts/Arial Bold.ttf"},
            {"/System/Library/Fonts/Supplemental/Arial.ttf", "/System/Library/Fonts/Supplemental/Arial Bold.ttf"},
    };

    private PDDocument doc;
    private PDFont police, policeGras;
    private PDPageContentStream cs;
    private float y;
    private final Map<String, Boolean> glyphes = new HashMap<>();

    public void ecrire(RapportExport r, File fichier) throws IOException {
        doc = new PDDocument();
        try {
            chargerPolices();
            nouvellePage();
            entete(r);
            kpis(r.kpis());
            if (r.graphique() != null) graphique(r.graphique(), r.titreGraphique());
            for (SectionTexte s : r.sections()) sectionTexte(s);
            for (Tableau t : r.tableaux()) tableau(t);
            cs.close();
            cs = null;
            piedsDePage(r);
            doc.save(fichier);
        } finally {
            if (cs != null) cs.close();
            doc.close();
        }
    }

    // ══════════════════════════════════════════════
    // Blocs
    // ══════════════════════════════════════════════

    private void entete(RapportExport r) throws IOException {
        rectangle(0, HAUTEUR - 82, LARGEUR, 82, BLEU_FONCE);
        texte("BOURSEFLOW", policeGras, 8, MARGE, HAUTEUR - 26, 0xA9DBB8);
        texte(r.titre(), policeGras, 18, MARGE, HAUTEUR - 48, 0xFFFFFF);
        texte(r.sousTitre(), police, 9.5f, MARGE, HAUTEUR - 66, 0xC7CEF5);
        String genere = "Généré le " + r.genereLe().format(DateTimeFormatter.ofPattern("dd/MM/yyyy à HH:mm"));
        texte(genere, police, 8.5f, LARGEUR - MARGE - largeur(genere, police, 8.5f), HAUTEUR - 26, 0xC7CEF5);
        y = HAUTEUR - 82 - 22;
    }

    private void kpis(List<Kpi> kpis) throws IOException {
        if (kpis.isEmpty()) return;
        int parLigne = 3;
        float ecart = 10, hauteur = 60;
        float largeurCarte = (UTILE - (parLigne - 1) * ecart) / parLigne;

        for (int i = 0; i < kpis.size(); i += parLigne) {
            besoin(hauteur + 10);
            for (int j = 0; j < parLigne && i + j < kpis.size(); j++) {
                Kpi k = kpis.get(i + j);
                float x = MARGE + j * (largeurCarte + ecart);
                float haut = y;
                rectangle(x, haut - hauteur, largeurCarte, hauteur, FOND_CARTE);
                cadre(x, haut - hauteur, largeurCarte, hauteur, BORDURE);
                rectangle(x, haut - hauteur, 3, hauteur, BLEU);

                float pad = 11;
                texte(tronquer(k.libelle(), police, 8, largeurCarte - 2 * pad), police, 8, x + pad, haut - 15, GRIS);
                int couleur = k.ton() == Ton.POSITIF ? VERT : k.ton() == Ton.NEGATIF ? ROUGE : BLEU_FONCE;
                texte(tronquer(k.valeur(), policeGras, 14, largeurCarte - 2 * pad), policeGras, 14, x + pad, haut - 35, couleur);
                texte(tronquer(k.detail(), police, 7.5f, largeurCarte - 2 * pad), police, 7.5f, x + pad, haut - 50, GRIS);
            }
            y -= hauteur + 10;
        }
        y -= 4;
    }

    private void graphique(BufferedImage image, String titre) throws IOException {
        float w = UTILE;
        float h = w * image.getHeight() / image.getWidth();
        if (h > 270) { h = 270; w = h * image.getWidth() / image.getHeight(); }
        besoin(h + 34);
        titreSection(titre);
        PDImageXObject img = LosslessFactory.createFromImage(doc, image);
        cadre(MARGE, y - h - 6, UTILE, h + 12, BORDURE);
        cs.drawImage(img, MARGE + (UTILE - w) / 2, y - h, w, h);
        y -= h + 22;
    }

    private void sectionTexte(SectionTexte s) throws IOException {
        besoin(40);
        titreSection(s.titre());
        float taille = 9, interligne = 12.5f;
        for (String ligne : s.lignes()) {
            List<String> morceaux = couper(nettoyer(ligne), police, taille, UTILE - 12);
            besoin(morceaux.size() * interligne + 2);
            texte("•", policeGras, taille, MARGE, y - taille, BLEU);
            for (String m : morceaux) {
                texte(m, police, taille, MARGE + 12, y - taille, TEXTE);
                y -= interligne;
            }
            y -= 2;
        }
        y -= 10;
    }

    private void tableau(Tableau t) throws IOException {
        List<Colonne> cols = t.colonnes();
        float total = 0;
        for (Colonne c : cols) total += c.poids();
        float[] larg = new float[cols.size()];
        for (int c = 0; c < cols.size(); c++) larg[c] = UTILE * cols.get(c).poids() / total;

        float hEntete = 18, hLigne = 15, taille = 7.8f;
        besoin(30 + hEntete + hLigne * Math.min(3, Math.max(1, t.lignes().size())));
        titreSection(t.titre());
        enteteTableau(cols, larg, hEntete, taille);

        if (t.lignes().isEmpty()) {
            texte("Aucune donnée.", police, 8.5f, MARGE + 4, y - 11, GRIS);
            y -= hLigne + 12;
            return;
        }

        int n = 0;
        for (List<Object> ligne : t.lignes()) {
            if (y - hLigne < BAS) {
                nouvellePage();
                enteteTableau(cols, larg, hEntete, taille);
            }
            if (n++ % 2 == 1) rectangle(MARGE, y - hLigne, UTILE, hLigne, FOND_CARTE);
            float x = MARGE;
            for (int c = 0; c < cols.size(); c++) {
                Object v = c < ligne.size() ? ligne.get(c) : null;
                Format f = cols.get(c).format();
                String s = tronquer(RapportExport.formater(v, f), police, taille, larg[c] - 8);
                int couleur = TEXTE;
                if (v instanceof Number num && (f == Format.MONTANT_SIGNE || f == Format.PCT || f == Format.POINTS)) {
                    couleur = num.doubleValue() > 0 ? VERT : num.doubleValue() < 0 ? ROUGE : TEXTE;
                }
                boolean droite = f != Format.TEXTE;
                float tx = droite ? x + larg[c] - 4 - largeur(s, police, taille) : x + 4;
                texte(s, c == 0 ? policeGras : police, taille, tx, y - 10.5f, c == 0 ? BLEU_FONCE : couleur);
                x += larg[c];
            }
            y -= hLigne;
        }
        ligneHorizontale(MARGE, y, UTILE, BORDURE);
        y -= 18;
    }

    private void enteteTableau(List<Colonne> cols, float[] larg, float h, float taille) throws IOException {
        rectangle(MARGE, y - h, UTILE, h, BLEU_FONCE);
        float x = MARGE;
        for (int c = 0; c < cols.size(); c++) {
            String s = tronquer(cols.get(c).titre(), policeGras, taille, larg[c] - 8);
            boolean droite = cols.get(c).format() != Format.TEXTE;
            float tx = droite ? x + larg[c] - 4 - largeur(s, policeGras, taille) : x + 4;
            texte(s, policeGras, taille, tx, y - 12, 0xFFFFFF);
            x += larg[c];
        }
        y -= h;
    }

    private void titreSection(String titre) throws IOException {
        texte(titre, policeGras, 11, MARGE, y - 11, BLEU_FONCE);
        y -= 20;
    }

    private void piedsDePage(RapportExport r) throws IOException {
        int total = doc.getNumberOfPages();
        for (int i = 0; i < total; i++) {
            PDPage page = doc.getPage(i);
            try (PDPageContentStream pied = new PDPageContentStream(doc, page,
                    PDPageContentStream.AppendMode.APPEND, true, true)) {
                cs = pied;
                ligneHorizontale(MARGE, MARGE + 6, UTILE, BORDURE);
                texte("BourseFlow · " + r.titre(), police, 7.5f, MARGE, MARGE - 6, GRIS);
                String num = "Page " + (i + 1) + " / " + total;
                texte(num, police, 7.5f, LARGEUR - MARGE - largeur(num, police, 7.5f), MARGE - 6, GRIS);
            }
        }
        cs = null;
    }

    // ══════════════════════════════════════════════
    // Pages et dessin
    // ══════════════════════════════════════════════

    private void chargerPolices() throws IOException {
        for (String[] paire : POLICES) {
            File reg = new File(paire[0]), gras = new File(paire[1]);
            if (reg.exists()) {
                police = PDType0Font.load(doc, reg);
                policeGras = gras.exists() ? PDType0Font.load(doc, gras) : police;
                return;
            }
        }
        throw new IOException("Aucune police TrueType trouvée (Segoe UI, Arial ou DejaVu Sans).");
    }

    private void nouvellePage() throws IOException {
        if (cs != null) cs.close();
        PDPage page = new PDPage(PDRectangle.A4);
        doc.addPage(page);
        cs = new PDPageContentStream(doc, page);
        y = HAUTEUR - MARGE;
    }

    private void besoin(float h) throws IOException {
        if (y - h < BAS) nouvellePage();
    }

    private void couleurRemplissage(int rgb) throws IOException {
        cs.setNonStrokingColor(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f);
    }

    private void couleurTrait(int rgb) throws IOException {
        cs.setStrokingColor(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f);
    }

    private void rectangle(float x, float yBas, float w, float h, int rgb) throws IOException {
        couleurRemplissage(rgb);
        cs.addRect(x, yBas, w, h);
        cs.fill();
    }

    private void cadre(float x, float yBas, float w, float h, int rgb) throws IOException {
        couleurTrait(rgb);
        cs.setLineWidth(0.7f);
        cs.addRect(x, yBas, w, h);
        cs.stroke();
    }

    private void ligneHorizontale(float x, float yy, float w, int rgb) throws IOException {
        couleurTrait(rgb);
        cs.setLineWidth(0.7f);
        cs.moveTo(x, yy);
        cs.lineTo(x + w, yy);
        cs.stroke();
    }

    private void texte(String s, PDFont f, float taille, float x, float yBase, int rgb) throws IOException {
        String propre = nettoyer(s);
        if (propre.isEmpty()) return;
        cs.beginText();
        cs.setFont(f, taille);
        couleurRemplissage(rgb);
        cs.newLineAtOffset(x, yBase);
        cs.showText(propre);
        cs.endText();
    }

    // ══════════════════════════════════════════════
    // Texte
    // ══════════════════════════════════════════════

    private float largeur(String s, PDFont f, float taille) throws IOException {
        return f.getStringWidth(nettoyer(s)) / 1000 * taille;
    }

    private String tronquer(String s, PDFont f, float taille, float max) throws IOException {
        String t = nettoyer(s);
        if (largeur(t, f, taille) <= max) return t;
        String suite = disponible("…") ? "…" : "...";
        while (t.length() > 1 && largeur(t + suite, f, taille) > max) t = t.substring(0, t.length() - 1);
        return t.trim() + suite;
    }

    private List<String> couper(String s, PDFont f, float taille, float max) throws IOException {
        List<String> lignes = new ArrayList<>();
        StringBuilder courante = new StringBuilder();
        for (String mot : s.split(" ")) {
            String essai = courante.length() == 0 ? mot : courante + " " + mot;
            if (largeur(essai, f, taille) <= max || courante.length() == 0) {
                courante.setLength(0);
                courante.append(essai);
            } else {
                lignes.add(courante.toString());
                courante.setLength(0);
                courante.append(mot);
            }
        }
        if (courante.length() > 0) lignes.add(courante.toString());
        return lignes;
    }

    /**
     * Remplace les symboles d'interface et retire tout caractère absent de la
     * police (sinon PDFBox lève une exception à l'écriture).
     */
    private String nettoyer(String s) {
        if (s == null) return "";
        String t = s.replace("▲", "").replace("▼", "").replace("✓", "").replace("●", "")
                .replace("↻", "").replace("⤓", "").replace("👋", "")
                .replace('\u202F', ' ').replace('\u00A0', ' ').replace('\t', ' ')
                .replace("\r", " ").replace("\n", " ").trim();
        StringBuilder sb = new StringBuilder(t.length());
        t.codePoints().forEach(cp -> {
            String c = new String(Character.toChars(cp));
            if (cp > 0xFFFF) return;                          // émojis (📅 💰 …) : retirés
            if (disponible(c)) sb.append(c);
            else if (cp == 0x2212) sb.append('-');          // signe moins typographique
            else if (cp == 0x2192) sb.append("->");         // flèche →
            else if (cp == 0x2014 || cp == 0x2013) sb.append('-');
            else sb.append('?');
        });
        return sb.toString();
    }

    private boolean disponible(String caractere) {
        return glyphes.computeIfAbsent(caractere, c -> {
            try {
                police.encode(c);
                policeGras.encode(c);
                return true;
            } catch (Exception e) {
                return false;
            }
        });
    }
}
