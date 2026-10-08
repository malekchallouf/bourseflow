package Services;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Récupère le code ISIN depuis ilboursa.com.
 *
 * PROBLÈME RÉSOLU : les URLs de cotation ilboursa n'utilisent PAS le nom
 * du titre tel qu'affiché, mais un slug interne différent :
 *   "AMEN BANK"          → /marches/cotation_AB
 *   "ARAB TUNISIAN BANK" → /marches/cotation_ATB
 *   "ATTIJARI BANK"      → /marches/cotation_TJARI
 *   "BH BANK"            → /marches/cotation_BH
 *
 * Deviner le slug en retirant les espaces du nom donne une URL invalide
 * (404). La solution fiable est de scraper /marches/aaz, qui contient
 * les vrais liens <a href="cotation_XXX">NOM AFFICHÉ</a> pour chaque
 * titre, puis d'utiliser ce slug réel pour l'URL ISIN.
 *
 * Usage :
 *   ServiceIsin s = new ServiceIsin();
 *   String isin = s.getIsin("AMEN BANK");  // résout AB en interne → ISIN correct
 */
public class ServiceIsin {

    private static final String AAZ_URL =
            "https://www.ilboursa.com/marches/aaz";

    private static final String COTATION_URL =
            "https://www.ilboursa.com/marches/cotation_";

    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "Chrome/120.0.0.0 Safari/537.36";

    private static final Pattern ISIN_PATTERN =
            Pattern.compile("ISIN\\s*:\\s*([A-Z]{2}[A-Z0-9]{10})");

    // Corrections manuelles — slugs où le scraping de la page A-Z échoue
    private static final Map<String, String> SLUG_CORRECTIONS = Map.of(
            "CARTHAGE CEMENT", "CC",
            "SMART TUNISIE",   "SMART"
    );

    // nom affiché (UPPERCASE) → slug réel ilboursa (ex: "AMEN BANK" → "AB")
    private Map<String, String> slugMap = new HashMap<>();
    private long lastSlugFetch = 0;
    private static final long SLUG_CACHE_DURATION_MS = 30 * 60 * 1000; // 30 min

    // Cache ISIN — nom affiché → ISIN
    private final Map<String, String> isinCache = new HashMap<>();

    // ── API publique ──────────────────────────────────────────────────────

    /**
     * Retourne le code ISIN pour un nom de titre tel qu'affiché sur
     * ilboursa (le même nom que celui utilisé par ServicePrixMarche).
     *
     * @param nomAffiche  ex: "AMEN BANK", "BH BANK", "ATTIJARI BANK"
     * @return            ISIN ex: "TN0003400058", ou null si non trouvé
     */
    public String getIsin(String nomAffiche) {
        if (nomAffiche == null || nomAffiche.isBlank() || nomAffiche.equals("—")) return null;
        String key = nomAffiche.trim().toUpperCase();

        if (isinCache.containsKey(key)) return isinCache.get(key);

        ensureSlugMapLoaded();

        String slug = slugMap.get(key);
        if (slug == null) {
            // Fallback de dernier recours si le nom n'est pas dans la table A-Z
            slug = key.replace(" ", "").replace("'", "").replace("-", "");
        }

        String isin = fetchIsinFromSlug(slug);
        isinCache.put(key, isin);
        return isin;
    }

    /** Force le rechargement du mapping nom→slug. */
    public void refreshSlugMap() {
        lastSlugFetch = 0;
        ensureSlugMapLoaded();
    }

    // ── Chargement du mapping nom → slug ────────────────────────────────────

    private synchronized void ensureSlugMapLoaded() {
        long now = System.currentTimeMillis();
        if (!slugMap.isEmpty() && (now - lastSlugFetch) < SLUG_CACHE_DURATION_MS) {
            return;
        }
        try {
            Map<String, String> newMap = scrapeSlugMap();
            if (!newMap.isEmpty()) {
                slugMap = newMap;
                lastSlugFetch = now;
                System.out.println("[ServiceIsin] " + slugMap.size()
                        + " slugs ilboursa chargés depuis /marches/aaz");
            }
        } catch (IOException e) {
            System.err.println("[ServiceIsin] Erreur chargement slugs : " + e.getMessage());
        }
    }

    /**
     * Scrape /marches/aaz et extrait les liens <a href="cotation_XXX">NOM</a>
     * pour construire le mapping nom affiché → slug réel.
     */
    private Map<String, String> scrapeSlugMap() throws IOException {
        Map<String, String> result = new HashMap<>();

        Document doc = Jsoup.connect(AAZ_URL)
                .userAgent(USER_AGENT)
                .timeout(15_000)
                .get();

        Elements links = doc.select("a[href*=cotation_]");
        Pattern slugPattern = Pattern.compile("cotation_([A-Za-z0-9_-]+)");

        for (Element link : links) {
            String href = link.attr("href");
            String text = link.text().trim();
            if (text.isEmpty()) continue;

            Matcher m = slugPattern.matcher(href);
            if (m.find()) {
                String slug = m.group(1);
                result.put(text.toUpperCase(), slug);
            }
        }

        return result;
    }

    // ── Fetch ISIN depuis un slug connu ─────────────────────────────────────

    private String fetchIsinFromSlug(String slug) {
        try {
            String url = COTATION_URL + slug;
            Document doc = Jsoup.connect(url)
                    .userAgent(USER_AGENT)
                    .timeout(10_000)
                    .get();

            String text = doc.text();
            Matcher m = ISIN_PATTERN.matcher(text);

            if (m.find()) {
                String isin = m.group(1);
                System.out.println("[ServiceIsin] " + slug + " -> " + isin);
                return isin;
            } else {
                System.out.println("[ServiceIsin] ISIN non trouve pour slug=" + slug);
                return null;
            }
        } catch (IOException e) {
            System.err.println("[ServiceIsin] Erreur reseau pour slug=" + slug
                    + " : " + e.getMessage());
            return null;
        }
    }

    public void clearCache() {
        isinCache.clear();
    }
}