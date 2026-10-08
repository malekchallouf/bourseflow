package Services;

import Utils.MyDatabase;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Détecte automatiquement le secteur d'activité d'une action BVMT
 * en utilisant l'API Groq (llama3-8b-instruct).
 *
 * - Détection en français, secteurs BVMT officiels uniquement
 * - Sauvegarde en BDD une seule fois (idempotent)
 * - Fonctionne en parallèle pour toutes les actions sans secteur
 *
 * Setup :
 *   1. Créer un compte gratuit sur https://console.groq.com
 *   2. Générer une clé API
 *   3. Remplacer GROQ_API_KEY ci-dessous
 */
public class ServiceSecteurIA {

    // ── CONFIG ────────────────────────────────────────────────────────────
    private static final String GROQ_API_KEY = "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";
    private static final String GROQ_URL     = "https://api.groq.com/openai/v1/chat/completions";
    private static final String MODEL        = "llama-3.1-8b-instant";

    // Secteurs officiels BVMT — le modèle doit choisir parmi cette liste
    private static final List<String> SECTEURS_BVMT = List.of(
            "Banques",
            "Assurances",
            "Leasing",
            "Services Financiers",
            "Agroalimentaire",
            "Distribution",
            "Industrie",
            "Immobilier",
            "Technologies",
            "Télécommunications",
            "Transport",
            "Tourisme",
            "Santé",
            "Matières Premières",
            "Energie",
            "Autres"
    );

    Connection cnx;

    public ServiceSecteurIA() {
        cnx = MyDatabase.getInstance().getCnx();
    }

    // ── Résultat ──────────────────────────────────────────────────────────

    public static class DetectionResult {
        public final int    actionId;
        public final String nom;
        public final String secteur;
        public final boolean succes;
        public final String erreur;

        public DetectionResult(int actionId, String nom, String secteur) {
            this.actionId = actionId;
            this.nom      = nom;
            this.secteur  = secteur;
            this.succes   = true;
            this.erreur   = null;
        }

        public DetectionResult(int actionId, String nom, String erreur, boolean echec) {
            this.actionId = actionId;
            this.nom      = nom;
            this.secteur  = null;
            this.succes   = false;
            this.erreur   = erreur;
        }
    }

    // ── API publique ──────────────────────────────────────────────────────

    /**
     * Détecte et sauvegarde le secteur d'une action si pas encore renseigné.
     * Idempotent — ne fait rien si le secteur est déjà renseigné.
     */
    public DetectionResult detecterEtSauvegarder(int actionId, String nomAction, String isin) {
        try {
            String secteur = detecterSecteur(nomAction, isin);
            if (secteur != null) {
                sauvegarderSecteur(actionId, secteur);
                System.out.println("[ServiceSecteurIA] " + nomAction + " → " + secteur);
                return new DetectionResult(actionId, nomAction, secteur);
            } else {
                return new DetectionResult(actionId, nomAction, "Réponse vide du modèle", false);
            }
        } catch (Exception e) {
            System.err.println("[ServiceSecteurIA] Erreur pour " + nomAction + " : " + e.getMessage());
            return new DetectionResult(actionId, nomAction, e.getMessage(), false);
        }
    }

    /**
     * Détecte et sauvegarde le secteur pour toutes les actions sans secteur.
     * À appeler en arrière-plan (Thread daemon).
     *
     * @return liste des résultats
     */
    public List<DetectionResult> detecterTousLesSecteurs() throws SQLException {
        List<DetectionResult> resultats = new ArrayList<>();
        List<int[]> actions = getActionsSansSecteur();

        System.out.println("[ServiceSecteurIA] " + actions.size()
                + " action(s) sans secteur à traiter");

        for (int[] a : actions) {
            int    id   = a[0];
            String nom  = getNom(id);
            String isin = getIsin(id);

            DetectionResult r = detecterEtSauvegarder(id, nom, isin);
            resultats.add(r);

            // Pause entre les appels pour respecter le rate limit Groq
            try { Thread.sleep(300); } catch (InterruptedException ignored) {}
        }

        return resultats;
    }

    // ── Appel Groq API ────────────────────────────────────────────────────

    /**
     * Appelle le modèle Groq pour détecter le secteur d'une société.
     * Le prompt est très contraint — le modèle doit répondre avec un seul mot
     * parmi les secteurs officiels BVMT.
     */
    private String detecterSecteur(String nomAction, String isin) throws IOException {
        String prompt = "Tu es un expert de la Bourse des Valeurs Mobilières de Tunis (BVMT).\n\n" +
                "Identifie le secteur d'activité de la société suivante cotée à la BVMT :\n" +
                "- Nom : " + nomAction + "\n" +
                (isin != null && !isin.isBlank() ? "- ISIN : " + isin + "\n" : "") +
                "\nTu DOIS répondre avec EXACTEMENT un seul secteur parmi cette liste :\n" +
                String.join(", ", SECTEURS_BVMT) + "\n\n" +
                "Réponds avec UNIQUEMENT le nom du secteur, sans explication, sans ponctuation.";

        String body = "{"
                + "\"model\":\"" + MODEL + "\","
                + "\"messages\":[{\"role\":\"user\",\"content\":"
                + escapeJson(prompt) + "}],"
                + "\"temperature\":0.0,"
                + "\"max_tokens\":20"
                + "}";

        HttpURLConnection conn = (HttpURLConnection) new URL(GROQ_URL).openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("Authorization", "Bearer " + GROQ_API_KEY);
        conn.setDoOutput(true);
        conn.setConnectTimeout(10_000);
        conn.setReadTimeout(15_000);

        try (OutputStream os = conn.getOutputStream()) {
            os.write(body.getBytes(StandardCharsets.UTF_8));
        }

        int code = conn.getResponseCode();
        if (code != 200) {
            String err = new String(conn.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
            throw new IOException("Groq API HTTP " + code + " : " + err);
        }

        String response = new String(conn.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return extraireContenu(response);
    }

    /**
     * Extrait le contenu text du JSON de réponse Groq.
     * Format : {"choices":[{"message":{"content":"Banques"}}]}
     */
    private String extraireContenu(String json) {
        // Extraction simple sans dépendance JSON externe
        int idx = json.indexOf("\"content\"");
        if (idx < 0) return null;

        idx = json.indexOf(":", idx) + 1;
        // Sauter les espaces
        while (idx < json.length() && (json.charAt(idx) == ' ' || json.charAt(idx) == '"')) idx++;
        int end = json.indexOf("\"", idx);
        if (end < 0) return null;

        String content = json.substring(idx, end).trim();

        // Vérifier que la réponse correspond à un secteur connu
        for (String s : SECTEURS_BVMT) {
            if (s.equalsIgnoreCase(content)
                    || content.toLowerCase().contains(s.toLowerCase())) {
                return s;
            }
        }

        // Fallback — retourner "Autres" si rien ne matche
        System.out.println("[ServiceSecteurIA] Réponse non reconnue : '" + content + "' → Autres");
        return "Autres";
    }

    // ── BDD ───────────────────────────────────────────────────────────────

    private void sauvegarderSecteur(int actionId, String secteur) throws SQLException {
        String req = "UPDATE action SET secteur = ? WHERE id = ? AND (secteur IS NULL OR secteur = '')";
        PreparedStatement pst = cnx.prepareStatement(req);
        pst.setString(1, secteur);
        pst.setInt(2, actionId);
        pst.executeUpdate();
    }

    private List<int[]> getActionsSansSecteur() throws SQLException {
        List<int[]> list = new ArrayList<>();
        String req = "SELECT id FROM action WHERE (secteur IS NULL OR secteur = '') AND actif = 1";
        Statement st = cnx.createStatement();
        ResultSet rs = st.executeQuery(req);
        while (rs.next()) list.add(new int[]{rs.getInt("id")});
        return list;
    }

    private String getNom(int id) throws SQLException {
        PreparedStatement pst = cnx.prepareStatement("SELECT nom FROM action WHERE id = ?");
        pst.setInt(1, id);
        ResultSet rs = pst.executeQuery();
        return rs.next() ? rs.getString("nom") : "";
    }

    private String getIsin(int id) throws SQLException {
        PreparedStatement pst = cnx.prepareStatement("SELECT isin FROM action WHERE id = ?");
        pst.setInt(1, id);
        ResultSet rs = pst.executeQuery();
        return rs.next() ? rs.getString("isin") : "";
    }

    private String escapeJson(String s) {
        return "\"" + s
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                + "\"";
    }
}