package Services;

import Utils.BvmtDictionary;
import Utils.MyDatabase;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Récupération des actualités du marché (page « Actualités ») :
 *   - lit chaque source active (flux RSS / Atom, ou page HTML avec sélecteurs CSS) ;
 *   - pour les sources généralistes, ne garde que les articles liés à la bourse ;
 *   - détecte les titres cotés cités (référentiel BvmtDictionary) ;
 *   - enregistre sans doublon (empreinte SHA-256 du lien) et purge après 90 jours.
 *
 * Ne stocke que le titre, le lien et un court extrait : l'article complet reste sur le site d'origine.
 */
public class ServiceActualites {

    // ══════════════════════════════════════════════
    // Modèle
    // ══════════════════════════════════════════════

    public record Source(int id, String nom, String url, String type, boolean filtrer, boolean actif,
                         String selItem, String selTitre, String selLien, String selDate,
                         LocalDateTime derniereRecup, String dernierStatut) {}

    public record Actualite(long id, String source, String titre, String url,
                            LocalDateTime datePublication, String extrait, List<String> symboles) {}

    public record ResultatRecuperation(int nouveaux, int sourcesOk, List<String> erreurs) {}

    private record ArticleBrut(String titre, String url, LocalDateTime date, String extrait) {}

    /** surTexteNormalise : cherché dans le texte sans casse ni accents ; sinon dans le texte en respectant les majuscules. */
    private record Detecteur(String mnemo, Pattern motif, boolean surTexteNormalise) {}

    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Safari/537.36";
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final int JOURS_CONSERVATION = 90;

    /** Mots qui rendent un article « boursier » pour une source généraliste (texte normalisé, sans accents). */
    private static final List<Pattern> MOTS_CLES = Arrays.stream(new String[]{
            "BOURSE", "TUNINDEX", "BVMT", "CMF", "DIVIDENDE", "DIVIDENDES", "ASSEMBLEE GENERALE", "AGO", "AGE",
            "RESULTATS", "INDICATEURS D'ACTIVITE", "CHIFFRE D'AFFAIRES", "PRODUIT NET BANCAIRE", "PNB",
            "INTRODUCTION EN BOURSE", "AUGMENTATION DE CAPITAL", "EMPRUNT OBLIGATAIRE", "OBLIGATAIRE",
            "TMM", "TAUX DIRECTEUR", "BCT", "SICAV", "OPCVM", "ACTIONNAIRES", "COTATION"
    }).map(ServiceActualites::motEntier).toList();

    /** Mnémoniques trop ambigus pour être détectés seuls dans un texte. */
    private static final Set<String> MNEMOS_AMBIGUS = Set.of("STA", "MAG", "SAM", "SMD", "TRE", "CITY", "CELL", "ICF");

    private final Connection cnx = MyDatabase.getInstance().getCnx();
    private final List<Detecteur> detecteurs = construireDetecteurs();

    // ══════════════════════════════════════════════
    // Lecture (base)
    // ══════════════════════════════════════════════

    public List<Source> sources() throws SQLException {
        List<Source> liste = new ArrayList<>();
        try (Statement st = cnx.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM source_actualite ORDER BY actif DESC, nom")) {
            while (rs.next()) {
                Timestamp t = rs.getTimestamp("derniere_recup");
                liste.add(new Source(rs.getInt("id"), rs.getString("nom"), rs.getString("url"), rs.getString("type"),
                        rs.getBoolean("filtrer"), rs.getBoolean("actif"),
                        rs.getString("selecteur_item"), rs.getString("selecteur_titre"),
                        rs.getString("selecteur_lien"), rs.getString("selecteur_date"),
                        t == null ? null : t.toLocalDateTime(), rs.getString("dernier_statut")));
            }
        }
        return liste;
    }

    /** Les articles les plus récents, du plus récent au plus ancien. */
    public List<Actualite> dernieres(int limite) throws SQLException {
        List<Actualite> liste = new ArrayList<>();
        String sql = "SELECT a.id, s.nom, a.titre, a.url, a.date_publication, a.extrait, a.symboles "
                + "FROM actualite a JOIN source_actualite s ON s.id = a.source_id "
                + "WHERE s.actif = 1 "
                + "ORDER BY COALESCE(a.date_publication, a.recupere_le) DESC LIMIT ?";
        try (PreparedStatement pst = cnx.prepareStatement(sql)) {
            pst.setInt(1, limite);
            try (ResultSet rs = pst.executeQuery()) {
                while (rs.next()) {
                    Timestamp t = rs.getTimestamp("date_publication");
                    String sym = rs.getString("symboles");
                    liste.add(new Actualite(rs.getLong("id"), rs.getString("nom"), rs.getString("titre"),
                            rs.getString("url"), t == null ? null : t.toLocalDateTime(), rs.getString("extrait"),
                            sym == null || sym.isBlank() ? List.of() : List.of(sym.split(","))));
                }
            }
        }
        return liste;
    }

    /** Date de la dernière récupération toutes sources confondues (null si jamais). */
    public LocalDateTime derniereRecuperation() throws SQLException {
        try (Statement st = cnx.createStatement();
             ResultSet rs = st.executeQuery("SELECT MAX(derniere_recup) FROM source_actualite WHERE actif = 1")) {
            if (rs.next() && rs.getTimestamp(1) != null) return rs.getTimestamp(1).toLocalDateTime();
        }
        return null;
    }

    // ══════════════════════════════════════════════
    // Récupération (réseau) — à appeler hors du thread JavaFX
    // ══════════════════════════════════════════════

    public ResultatRecuperation recupererTout() throws SQLException {
        int nouveaux = 0, ok = 0;
        List<String> erreurs = new ArrayList<>();

        for (Source s : sources()) {
            if (!s.actif()) continue;
            try {
                List<ArticleBrut> articles = "HTML".equalsIgnoreCase(s.type()) ? lireHtml(s) : lireRss(s);
                LocalDateTime limite = LocalDate.now().minusDays(JOURS_CONSERVATION).atStartOfDay();
                int ajoutes = 0, retenus = 0, anciens = 0;
                for (ArticleBrut a : articles) {
                    // Plus vieux que la durée de conservation : la purge le supprimerait aussitôt
                    if (a.date() != null && a.date().isBefore(limite)) { anciens++; continue; }
                    List<String> symboles = detecter(a.titre() + " " + (a.extrait() == null ? "" : a.extrait()));
                    if (s.filtrer() && symboles.isEmpty() && !estBoursier(a.titre() + " " + a.extrait())) continue;
                    retenus++;
                    ajoutes += enregistrer(s.id(), a, symboles);
                }
                nouveaux += ajoutes;
                ok++;
                majStatut(s.id(), "OK · " + articles.size() + " lus, " + retenus + " retenus, " + ajoutes + " nouveaux"
                        + (anciens > 0 ? ", " + anciens + " trop anciens (> " + JOURS_CONSERVATION + " j)" : ""));
            } catch (Exception e) {
                String msg = e instanceof IllegalStateException ? e.getMessage()
                        : e.getClass().getSimpleName() + (e.getMessage() != null ? " : " + e.getMessage() : "");
                if (msg.length() > 240) msg = msg.substring(0, 240);
                erreurs.add(s.nom() + " — " + msg);
                majStatut(s.id(), "Erreur · " + msg);
            }
        }
        purger();
        return new ResultatRecuperation(nouveaux, ok, erreurs);
    }

    private List<ArticleBrut> lireRss(Source s) throws Exception {
        org.jsoup.Connection.Response rep = Jsoup.connect(s.url()).userAgent(USER_AGENT).timeout(15000)
                .header("Accept", "application/rss+xml, application/atom+xml, application/xml;q=0.9, text/xml;q=0.8, */*;q=0.5")
                .header("Accept-Language", "fr-FR,fr;q=0.9")
                .ignoreContentType(true).followRedirects(true).execute();
        Document doc = Jsoup.parse(rep.body(), s.url(), Parser.xmlParser());

        boolean atom = doc.select("item").isEmpty();
        if (doc.select("item").isEmpty() && doc.select("entry").isEmpty()) {
            // Pas un flux : le plus souvent une page de protection anti-robots ou une adresse qui a changé
            String type = rep.contentType() == null ? "?" : rep.contentType();
            Element titrePage = Jsoup.parse(rep.body()).selectFirst("title");
            throw new IllegalStateException("la réponse n'est pas un flux RSS (HTTP " + rep.statusCode() + ", " + type
                    + (titrePage != null && !titrePage.text().isBlank() ? ", page « " + nettoyerTexte(titrePage.text(), 80) + " »" : "")
                    + ")");
        }

        List<ArticleBrut> liste = new ArrayList<>();
        for (Element it : doc.select(atom ? "entry" : "item")) {
            String titre = texte(it, "title");
            String lien;
            if (atom) {
                Element l = it.selectFirst("link[rel=alternate], link");
                lien = l == null ? "" : l.attr("href");
            } else {
                lien = texte(it, "link");
            }
            if (titre.isBlank() || lien.isBlank()) continue;

            String date = premierTexte(it, "pubDate", "published", "updated", "dc|date");
            String desc = premierTexte(it, "description", "summary", "content");
            liste.add(new ArticleBrut(nettoyerTexte(titre, 500), lien.trim(), parserDate(date),
                    nettoyerTexte(Jsoup.parse(desc).text(), 380)));
        }
        return liste;
    }

    private List<ArticleBrut> lireHtml(Source s) throws Exception {
        if (s.selItem() == null || s.selTitre() == null) {
            throw new IllegalStateException("sélecteurs CSS non renseignés pour cette source HTML");
        }
        Document doc = Jsoup.connect(s.url()).userAgent(USER_AGENT).timeout(15000).get();

        List<ArticleBrut> liste = new ArrayList<>();
        var items = doc.select(s.selItem());
        if (items.isEmpty()) {
            throw new IllegalStateException("aucun élément « " + s.selItem() + " » sur la page (structure changée "
                    + "ou contenu chargé en JavaScript)");
        }
        for (Element it : items) {
            Element t = it.selectFirst(s.selTitre());
            if (t == null) continue;
            Element l = s.selLien() != null ? it.selectFirst(s.selLien()) : t.selectFirst("a[href]");
            if (l == null && "a".equalsIgnoreCase(t.tagName())) l = t;
            String lien = l == null ? "" : l.absUrl("href");
            if (lien.isBlank()) continue;

            String date = null;
            if (s.selDate() != null) {
                Element d = it.selectFirst(s.selDate());
                if (d != null) date = d.hasAttr("datetime") ? d.attr("datetime") : d.text();
            }
            LocalDateTime quand = parserDate(date);
            // Pas de sélecteur de date, ou date illisible : on la cherche dans le
            // bloc de l'article (balise <time>, « 22 nov. 2026 », « 20/11/2026 - 18:17 »…)
            if (quand == null) quand = dateDansBloc(it, s.selItem());
            liste.add(new ArticleBrut(nettoyerTexte(t.text(), 500), lien, quand, null));
        }
        return liste;
    }

    // ══════════════════════════════════════════════
    // Écriture
    // ══════════════════════════════════════════════

    /** @return 1 si l'article est nouveau, 0 s'il existait déjà */
    private int enregistrer(int sourceId, ArticleBrut a, List<String> symboles) throws Exception {
        String sql = "INSERT IGNORE INTO actualite (source_id, titre, url, url_hash, date_publication, extrait, symboles) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement pst = cnx.prepareStatement(sql)) {
            pst.setInt(1, sourceId);
            pst.setString(2, a.titre());
            pst.setString(3, a.url().length() > 1000 ? a.url().substring(0, 1000) : a.url());
            pst.setString(4, sha256(a.url()));
            pst.setTimestamp(5, a.date() == null ? null : Timestamp.valueOf(a.date()));
            pst.setString(6, a.extrait());
            pst.setString(7, symboles.isEmpty() ? null : String.join(",", symboles));
            return pst.executeUpdate();
        }
    }

    private void majStatut(int sourceId, String statut) throws SQLException {
        try (PreparedStatement pst = cnx.prepareStatement(
                "UPDATE source_actualite SET derniere_recup = NOW(), dernier_statut = ? WHERE id = ?")) {
            pst.setString(1, statut.length() > 255 ? statut.substring(0, 255) : statut);
            pst.setInt(2, sourceId);
            pst.executeUpdate();
        }
    }

    private void purger() throws SQLException {
        try (PreparedStatement pst = cnx.prepareStatement(
                "DELETE FROM actualite WHERE COALESCE(date_publication, recupere_le) < ?")) {
            pst.setTimestamp(1, Timestamp.valueOf(LocalDate.now().minusDays(JOURS_CONSERVATION).atStartOfDay()));
            pst.executeUpdate();
        }
    }

    // ══════════════════════════════════════════════
    // Détection des titres cités
    // ══════════════════════════════════════════════

    /**
     * Noms de plusieurs mots (« DELICE HOLDING », « ARAB TUNISIAN BANK ») : cherchés
     * sans tenir compte de la casse ni des accents. Noms d'un seul mot (« STAR »,
     * « ARTES ») et mnémoniques (3 caractères ou plus, hors liste ambiguë) :
     * reconnus seulement écrits en majuscules — « une star du football » n'est
     * pas l'assureur STAR.
     */
    private static List<Detecteur> construireDetecteurs() {
        List<Detecteur> liste = new ArrayList<>();
        for (BvmtDictionary.TitreBVMT t : BvmtDictionary.getAllTitres()) {
            for (String nom : new String[]{t.nomBvmt, t.nomIlboursa}) {
                if (nom == null || nom.trim().length() < 4) continue;
                String n = normaliser(nom);
                boolean plusieursMots = n.contains(" ") || n.contains("-") || n.contains("'");
                liste.add(new Detecteur(t.mnemo, motEntier(n), plusieursMots));
            }
            if (t.mnemo.length() >= 3 && !MNEMOS_AMBIGUS.contains(t.mnemo)) {
                liste.add(new Detecteur(t.mnemo, Pattern.compile(
                        "(?<![\\p{L}\\d])" + Pattern.quote(t.mnemo) + "(?![\\p{L}\\d])"), false));
            }
        }
        return liste;
    }

    /** Mnémoniques des titres cités dans le texte, sans doublon. */
    public List<String> detecter(String texte) {
        if (texte == null || texte.isBlank()) return List.of();
        String norm = normaliser(texte);
        String sansAccents = sansAccents(texte);          // casse conservée
        Set<String> trouves = new LinkedHashSet<>();
        for (Detecteur d : detecteurs) {
            if (trouves.contains(d.mnemo())) continue;
            if (d.motif().matcher(d.surTexteNormalise() ? norm : sansAccents).find()) trouves.add(d.mnemo());
        }
        return new ArrayList<>(trouves);
    }

    private static boolean estBoursier(String texte) {
        String norm = normaliser(texte);
        for (Pattern p : MOTS_CLES) if (p.matcher(norm).find()) return true;
        return false;
    }

    // ══════════════════════════════════════════════
    // Utilitaires
    // ══════════════════════════════════════════════

    /** Majuscules, sans accents, apostrophes unifiées, espaces simples. */
    static String normaliser(String s) {
        return sansAccents(s).toUpperCase(Locale.ROOT);
    }

    /** Sans accents, apostrophes unifiées, espaces simples — casse conservée. */
    static String sansAccents(String s) {
        if (s == null) return "";
        String t = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return t.replace('’', '\'').replace('`', '\'').replaceAll("\\s+", " ").trim();
    }

    private static Pattern motEntier(String motNormalise) {
        return Pattern.compile("(?<![\\p{L}\\d])" + Pattern.quote(motNormalise) + "(?![\\p{L}\\d])");
    }

    private static String texte(Element parent, String selecteur) {
        Element e = parent.selectFirst(selecteur);
        return e == null ? "" : e.text();
    }

    private static String premierTexte(Element parent, String... selecteurs) {
        for (String s : selecteurs) {
            Element e = parent.selectFirst(s);
            if (e != null && !e.text().isBlank()) return e.text();
        }
        return "";
    }

    private static String nettoyerTexte(String s, int max) {
        if (s == null) return null;
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() > max ? t.substring(0, max - 1).trim() + "…" : t;
    }

    /** RSS (RFC 1123), Atom (ISO 8601) ou formats français courants ; null si illisible. */
    static LocalDateTime parserDate(String s) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim();
        try { return ZonedDateTime.parse(t, DateTimeFormatter.RFC_1123_DATE_TIME).withZoneSameInstant(TUNIS).toLocalDateTime(); }
        catch (Exception ignored) {}
        try { return OffsetDateTime.parse(t).atZoneSameInstant(TUNIS).toLocalDateTime(); }
        catch (Exception ignored) {}
        for (String motif : new String[]{"dd/MM/yyyy HH:mm", "dd/MM/yyyy HH:mm:ss", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss"}) {
            try { return LocalDateTime.parse(t, DateTimeFormatter.ofPattern(motif)); }
            catch (Exception ignored) {}
        }
        for (String motif : new String[]{"dd/MM/yyyy", "yyyy-MM-dd", "d MMMM yyyy"}) {
            try { return LocalDate.parse(t, DateTimeFormatter.ofPattern(motif, Locale.FRENCH)).atStartOfDay(); }
            catch (Exception ignored) {}
        }
        return null;
    }

    /**
     * Cherche la date d'un article autour de l'élément trouvé : l'élément lui-même,
     * puis ses parents (jusqu'à 4 niveaux), tant que le bloc ne contient qu'un seul
     * article — pour ne jamais prendre la date de l'article voisin.
     */
    static LocalDateTime dateDansBloc(Element item, String selecteurItem) {
        Element e = item;
        for (int niveau = 0; niveau < 5 && e != null; niveau++) {
            if (niveau > 0 && e.select(selecteurItem).size() > 1) break;
            Element time = e.selectFirst("time[datetime]");
            if (time != null) {
                LocalDateTime d = parserDate(time.attr("datetime"));
                if (d != null) return d;
            }
            LocalDateTime d = dateDansTexte(e.text());
            if (d != null) return d;
            e = e.parent();
        }
        return null;
    }

    private static final java.util.regex.Pattern DATE_NUMERIQUE = java.util.regex.Pattern.compile(
            "(?<!\\d)(\\d{1,2})/(\\d{1,2})/(\\d{4}|\\d{2})(?!\\d)(?:\\s*(?:-|à|,)?\\s*(\\d{1,2})[:h](\\d{2}))?");
    private static final java.util.regex.Pattern DATE_EN_LETTRES = java.util.regex.Pattern.compile(
            "(?<!\\d)(\\d{1,2})(?:er)?\\s+(janvier|janv|février|fevrier|févr|fevr|mars|avril|avr|mai|juin|juillet|juil|"
                    + "août|aout|septembre|sept|octobre|oct|novembre|nov|décembre|decembre|déc|dec)\\.?\\s+(\\d{4})"
                    + "(?:\\s*(?:-|à|,)?\\s*(\\d{1,2})[:h](\\d{2}))?",
            java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);
    private static final java.util.regex.Pattern DATE_RELATIVE = java.util.regex.Pattern.compile(
            "il y a\\s+(\\d+)\\s*(min|minutes?|h|heures?|j|jours?)\\b",
            java.util.regex.Pattern.CASE_INSENSITIVE);

    /** Première date reconnaissable dans un texte libre ; null si aucune (ou date dans le futur). */
    static LocalDateTime dateDansTexte(String texte) {
        if (texte == null || texte.isBlank()) return null;
        LocalDateTime resultat = null;
        try {
            java.util.regex.Matcher m = DATE_NUMERIQUE.matcher(texte);
            if (m.find()) {
                int an = Integer.parseInt(m.group(3));
                if (an < 100) an += 2000;
                resultat = LocalDateTime.of(an, Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)),
                        m.group(4) != null ? Integer.parseInt(m.group(4)) : 0,
                        m.group(5) != null ? Integer.parseInt(m.group(5)) : 0);
            }
            if (resultat == null) {
                m = DATE_EN_LETTRES.matcher(texte);
                if (m.find()) {
                    resultat = LocalDateTime.of(Integer.parseInt(m.group(3)), mois(m.group(2)),
                            Integer.parseInt(m.group(1)),
                            m.group(4) != null ? Integer.parseInt(m.group(4)) : 0,
                            m.group(5) != null ? Integer.parseInt(m.group(5)) : 0);
                }
            }
            if (resultat == null) {
                m = DATE_RELATIVE.matcher(texte);
                if (m.find()) {
                    long n = Long.parseLong(m.group(1));
                    char u = Character.toLowerCase(m.group(2).charAt(0));
                    resultat = u == 'm' ? LocalDateTime.now().minusMinutes(n)
                            : u == 'h' ? LocalDateTime.now().minusHours(n)
                            : LocalDateTime.now().minusDays(n);
                }
            }
        } catch (Exception ignored) {
            return null;   // jour ou mois impossible (ex. 31/02)
        }
        if (resultat != null && resultat.isAfter(LocalDateTime.now().plusDays(1))) return null;
        return resultat;
    }

    private static int mois(String m) {
        String k = Normalizer.normalize(m.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        if (k.startsWith("janv")) return 1;
        if (k.startsWith("fev")) return 2;
        if (k.startsWith("mars")) return 3;
        if (k.startsWith("avr")) return 4;
        if (k.startsWith("mai")) return 5;
        if (k.startsWith("juin")) return 6;
        if (k.startsWith("juil")) return 7;
        if (k.startsWith("aou")) return 8;
        if (k.startsWith("sep")) return 9;
        if (k.startsWith("oct")) return 10;
        if (k.startsWith("nov")) return 11;
        return 12;
    }

    private static String sha256(String s) throws Exception {
        byte[] h = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(64);
        for (byte b : h) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}