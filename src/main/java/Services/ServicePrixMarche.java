package Services;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Service de scraping des cours BVMT en temps réel via ilboursa.com.
 *
 * Utilisation :
 *   ServicePrixMarche spm = new ServicePrixMarche();
 *   double prix = spm.getPrix("BIAT");        // → 167.00
 *   Map<String,Double> tous = spm.getTousLesCours(); // → tous les titres BVMT
 */
public class ServicePrixMarche {

    private static final String URL =
            "https://www.ilboursa.com/marches/aaz";

    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "Chrome/120.0.0.0 Safari/537.36";

    private static final int TIMEOUT_MS = 10_000;

    // ── Cache en mémoire — rechargé à chaque appel de getTousLesCours() ──
    private Map<String, Double> cache = new HashMap<>();
    private long lastFetchTime = 0;
    // Rafraîchir toutes les 5 minutes max
    private static final long CACHE_DURATION_MS = 5 * 60 * 1000;
    // Corrections manuelles — titres dont le nom en base ≠ nom ilboursa
    private static final Map<String, String> CORRECTIONS_ILBOURSA = new HashMap<>() {{
        put("ATB",              "ARAB TUNISIAN BANK");
        put("ARAB TUNISIAN BANK", "ARAB TUNISIAN BANK");
        put("ATL",              "ARAB TUNISIAN LEASE");
        put("ARAB TUNISIAN LEASE", "ARAB TUNISIAN LEASE");
        put("BNA",              "BANQUE NATIONALE AGRICOLE");
        put("BANQUE NATIONALE AGRICOLE", "BANQUE NATIONALE AGRICOLE");
        put("POULINA",          "POULINA GROUP HOLDING");
        put("PGH",              "POULINA GROUP HOLDING");
        put("POULINA GP HOLDING", "POULINA GROUP HOLDING");
    }};
    // ─────────────────────────────────────────────────────────────────────
    // API publique
    // ─────────────────────────────────────────────────────────────────────

    /**
     * Retourne le cours actuel d'un titre BVMT par son nom exact
     * tel qu'affiché sur ilboursa (ex: "BIAT", "AMEN BANK", "BANQUE DE TUNISIE").
     *
     * @param nomTitre  nom du titre en majuscules (insensible à la casse)
     * @return          cours en TND, ou -1.0 si non trouvé / erreur réseau
     */
    public double getPrix(String nomTitre) {
        Map<String, Double> cours = getTousLesCours();
        return cours.getOrDefault(nomTitre.trim().toUpperCase(), -1.0);
    }

    /**
     * Retourne tous les cours BVMT sous forme Map<NomTitre, Cours>.
     * Utilise un cache de 5 minutes pour éviter de surcharger le site.
     *
     * @return  Map vide si erreur réseau
     */
    public Map<String, Double> getTousLesCours() {
        long now = System.currentTimeMillis();
        if (!cache.isEmpty() && (now - lastFetchTime) < CACHE_DURATION_MS) {
            return Collections.unmodifiableMap(cache);
        }
        try {
            cache = scraper();
            lastFetchTime = now;
            System.out.println("[ServicePrixMarche] " + cache.size()
                    + " cours chargés depuis ilboursa.com");
        } catch (IOException e) {
            System.err.println("[ServicePrixMarche] Erreur réseau : " + e.getMessage());
            // On garde l'ancien cache s'il existe
        }
        return Collections.unmodifiableMap(cache);
    }

    /**
     * Force un rechargement immédiat (ignore le cache).
     */
    public Map<String, Double> forceRefresh() {
        lastFetchTime = 0;
        return getTousLesCours();
    }

    // ─────────────────────────────────────────────────────────────────────
    // Scraper interne
    // ─────────────────────────────────────────────────────────────────────

    private Map<String, Double> scraper() throws IOException {
        Map<String, Double> result = new HashMap<>();

        Document doc = Jsoup.connect(URL)
                .userAgent(USER_AGENT)
                .timeout(TIMEOUT_MS)
                .get();

        // Le tableau principal sur la page
        Elements rows = doc.select("table tr");

        for (Element row : rows) {
            Elements cells = row.select("td");
            if (cells.size() < 7) continue;

            // td[0] = nom du titre (contient un <a>)
            String nom = cells.get(0).text().trim().toUpperCase();
            if (nom.isEmpty()) continue;

            // td[6] = colonne "Dernier" = cours de clôture actuel
            String raw = cells.get(6).text().trim()
                    .replace("\u00a0", "")  // espace insécable
                    .replace(" ", "")
                    .replace(",", ".");

            try {
                double cours = Double.parseDouble(raw);
                result.put(nom, cours);
            } catch (NumberFormatException ignored) {
                // ligne d'en-tête ou ligne vide
            }
        }

        return result;
    }
    // ── Nouvelle structure : cours + variation ──────────────────────────
    public static class CoursInfo {
        public final double cours;
        public final double variationPct; // ex: -2.33 ou 9.20

        public CoursInfo(double cours, double variationPct) {
            this.cours = cours;
            this.variationPct = variationPct;
        }
    }

    // Cache enrichi — remplace/complète le cache actuel
    private Map<String, CoursInfo> cacheInfo = new HashMap<>();

    /**
     * Retourne tous les cours ET leur variation % par rapport à hier.
     */
    public Map<String, CoursInfo> getTousLesCoursAvecVariation() {
        long now = System.currentTimeMillis();
        if (!cacheInfo.isEmpty() && (now - lastFetchTime) < CACHE_DURATION_MS) {
            return Collections.unmodifiableMap(cacheInfo);
        }
        try {
            cacheInfo = scraperAvecVariation();
            lastFetchTime = now;
            // On garde aussi l'ancien cache "cours seul" synchronisé,
            // pour ne rien casser dans le code existant
            cache = new HashMap<>();
            cacheInfo.forEach((k, v) -> cache.put(k, v.cours));
            System.out.println("[ServicePrixMarche] " + cacheInfo.size()
                    + " cours + variations chargés depuis ilboursa.com");
        } catch (IOException e) {
            System.err.println("[ServicePrixMarche] Erreur réseau : " + e.getMessage());
        }
        return Collections.unmodifiableMap(cacheInfo);
    }

    public double getVariation(String nomTitre) {
        Map<String, CoursInfo> infos = getTousLesCoursAvecVariation();
        CoursInfo info = infos.get(nomTitre.trim().toUpperCase());
        return info != null ? info.variationPct : 0.0;
    }

    private Map<String, CoursInfo> scraperAvecVariation() throws IOException {
        Map<String, CoursInfo> result = new HashMap<>();

        Document doc = Jsoup.connect(URL)
                .userAgent(USER_AGENT)
                .timeout(TIMEOUT_MS)
                .get();

        Elements rows = doc.select("table tr");

        for (Element row : rows) {
            Elements cells = row.select("td");
            if (cells.size() < 8) continue; // il faut aussi la colonne Variation

            String nom = cells.get(0).text().trim().toUpperCase();
            if (nom.isEmpty()) continue;

            String rawCours = cells.get(6).text().trim()
                    .replace("\u00a0", "")
                    .replace(" ", "")
                    .replace(",", ".");

            String rawVar = cells.get(7).text().trim()
                    .replace("\u00a0", "")
                    .replace(" ", "")
                    .replace(",", ".")
                    .replace("%", "");

            try {
                double cours = Double.parseDouble(rawCours);
                double variation = rawVar.isEmpty() ? 0.0 : Double.parseDouble(rawVar);
                result.put(nom, new CoursInfo(cours, variation));
            } catch (NumberFormatException ignored) {
                // ligne d'en-tête ou ligne vide
            }
        }

        return result;
    }
    /**
     * Force un rechargement immédiat (ignore le cache) — version avec variation.
     */
    public Map<String, CoursInfo> forceRefreshAvecVariation() {
        lastFetchTime = 0;
        return getTousLesCoursAvecVariation();
    }
    // ─────────────────────────────────────────────────────────────────────
    // Programme de test autonome — lancez main() pour vérifier
    // ─────────────────────────────────────────────────────────────────────

    public static void main(String[] args) {
        System.out.println("=== Test ServicePrixMarche — BVMT ===\n");

        ServicePrixMarche spm = new ServicePrixMarche();

        // 1. Charger tous les cours
        Map<String, Double> tous = spm.getTousLesCours();
        System.out.println("Nombre de titres chargés : " + tous.size());

        // 2. Afficher tous les cours triés
        System.out.println("\nTous les cours :");
        tous.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> System.out.printf("  %-35s → %10.3f TND%n",
                        e.getKey(), e.getValue()));

        // 3. Tester getPrix() sur quelques titres connus
        System.out.println("\n=== Test getPrix() ===");
        String[] titres = {
                "BIAT",
                "AMEN BANK",
                "BANQUE DE TUNISIE",
                "ATTIJARI BANK",
                "POULINA GROUP HOLDING",
                "DELICE HOLDING",
                "SFBT",
                "TITRE_INEXISTANT"
        };

        for (String titre : titres) {
            double prix = spm.getPrix(titre);
            if (prix >= 0) {
                System.out.printf("  %-30s → %.3f TND%n", titre, prix);
            } else {
                System.out.printf("  %-30s → ❌ NON TROUVÉ%n", titre);
            }
        }

        // 4. Test cache — deuxième appel doit être instantané
        System.out.println("\n=== Test cache (2ème appel) ===");
        long t1 = System.currentTimeMillis();
        spm.getTousLesCours();
        long t2 = System.currentTimeMillis();
        System.out.println("Durée 2ème appel : " + (t2 - t1) + " ms (doit être < 5 ms)");
    }
}