package Services;

import Utils.MyDatabase;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.prefs.Preferences;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Données et sauvegarde : copie de la base dans un fichier .sql (mysqldump),
 * restauration d'un fichier (mysql), purge des données anciennes.
 *
 * La sauvegarde ne modifie pas la base : c'est une copie.
 * Les méthodes lancent des programmes externes : à appeler hors du thread JavaFX.
 */
public class ServiceDonnees {

    public record Sauvegarde(File fichier, LocalDateTime date, long taille) {}

    /** Paramètres de connexion, lus depuis MyDatabase. */
    public record ParametresBase(String hote, int port, String base, String utilisateur, String motDePasse) {}

    private static final Preferences PREFS = Preferences.userNodeForPackage(ServiceDonnees.class);
    private static final String PREF_DOSSIER = "sauvegarde.dossier";
    private static final String PREF_BIN = "mysql.bin";
    private static final DateTimeFormatter FMT_FICHIER = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH'h'mm");
    private static final String FIN_DUMP = "-- Dump completed";
    /** Préfixe des fichiers créés par BourseFlow : seuls ceux-là sont listés et nettoyés. */
    private static final String PREFIXE = "bourseflow_";
    /** Nombre de sauvegardes gardées ; au-delà, les plus anciennes sont supprimées. */
    public static final int SAUVEGARDES_GARDEES = 30;

    /** Emplacements habituels des outils MySQL / MariaDB (XAMPP en premier). */
    private static final String[] DOSSIERS_BIN = {
            "C:\\xampp\\mysql\\bin", "D:\\xampp\\mysql\\bin",
            "C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin", "C:\\Program Files\\MySQL\\MySQL Server 8.4\\bin",
            "C:\\Program Files\\MariaDB 10.11\\bin", "C:\\Program Files\\MariaDB 11.4\\bin",
            "/usr/bin", "/usr/local/bin", "/opt/lampp/bin", "/Applications/XAMPP/xamppfiles/bin"};

    // ══════════════════════════════════════════════
    // Réglages (mémorisés sur ce poste)
    // ══════════════════════════════════════════════

    public File dossierSauvegardes() {
        String d = PREFS.get(PREF_DOSSIER, null);
        return d != null ? new File(d) : new File(System.getProperty("user.home"), "BourseFlow" + File.separator + "Sauvegardes");
    }

    public void setDossierSauvegardes(File dossier) {
        PREFS.put(PREF_DOSSIER, dossier.getAbsolutePath());
    }

    /** Dossier contenant mysqldump (et mysql), ou null s'il est introuvable. */
    public File dossierOutils() {
        String perso = PREFS.get(PREF_BIN, null);
        if (perso != null && outilPresent(new File(perso), "mysqldump")) return new File(perso);
        for (String d : DOSSIERS_BIN) if (outilPresent(new File(d), "mysqldump")) return new File(d);
        String path = System.getenv("PATH");
        if (path != null) {
            for (String d : path.split(File.pathSeparator)) if (outilPresent(new File(d), "mysqldump")) return new File(d);
        }
        return null;
    }

    /** Enregistre le dossier choisi à la main ; accepte aussi le fichier mysqldump.exe lui-même. */
    public boolean setDossierOutils(File choix) {
        File d = choix.isFile() ? choix.getParentFile() : choix;
        if (!outilPresent(d, "mysqldump")) return false;
        PREFS.put(PREF_BIN, d.getAbsolutePath());
        return true;
    }

    // ══════════════════════════════════════════════
    // Sauvegarde
    // ══════════════════════════════════════════════

    /** Crée un fichier « base_AAAA-MM-JJ_HHhMM.sql » dans le dossier des sauvegardes. */
    public Sauvegarde sauvegarder() throws Exception {
        return sauvegarder("");
    }

    private Sauvegarde sauvegarder(String suffixe) throws Exception {
        ParametresBase p = parametresBase();
        File dossier = dossierSauvegardes();
        Files.createDirectories(dossier.toPath());
        File fichier = new File(dossier, PREFIXE + p.base() + "_" + LocalDateTime.now().format(FMT_FICHIER) + suffixe + ".sql");

        List<String> cmd = new ArrayList<>(List.of(outil("mysqldump"),
                "--host=" + p.hote(), "--port=" + p.port(), "--user=" + p.utilisateur(),
                "--single-transaction", "--routines", "--triggers", "--events",
                "--default-character-set=utf8mb4", "--add-drop-table",
                "--result-file=" + fichier.getAbsolutePath(), p.base()));
        try {
            executer(cmd, p, null, 10);
        } catch (IOException e) {
            Files.deleteIfExists(fichier.toPath());
            throw new IOException("La sauvegarde a échoué : " + e.getMessage(), e);
        }
        if (!fichier.isFile() || fichier.length() == 0 || !finitPar(fichier, FIN_DUMP)) {
            Files.deleteIfExists(fichier.toPath());
            throw new IOException("La sauvegarde a échoué : le fichier produit est incomplet.");
        }
        nettoyer();
        return new Sauvegarde(fichier, LocalDateTime.now(), fichier.length());
    }

    /** Les sauvegardes créées par BourseFlow, de la plus récente à la plus ancienne. */
    public List<Sauvegarde> sauvegardes() {
        File[] fichiers = dossierSauvegardes().listFiles((d, n) ->
                n.startsWith(PREFIXE) && n.toLowerCase(Locale.ROOT).endsWith(".sql"));
        List<Sauvegarde> liste = new ArrayList<>();
        if (fichiers == null) return liste;
        for (File f : fichiers) {
            liste.add(new Sauvegarde(f, LocalDateTime.ofInstant(Instant.ofEpochMilli(f.lastModified()), ZoneId.systemDefault()),
                    f.length()));
        }
        liste.sort(Comparator.comparing(Sauvegarde::date).reversed());
        return liste;
    }

    // ══════════════════════════════════════════════
    // Restauration
    // ══════════════════════════════════════════════

    /** La plus récente, ou null s'il n'y en a pas encore. */
    public Sauvegarde derniere() {
        List<Sauvegarde> l = sauvegardes();
        return l.isEmpty() ? null : l.get(0);
    }

    /** Garde les SAUVEGARDES_GARDEES plus récentes et supprime les autres. */
    private void nettoyer() {
        List<Sauvegarde> l = sauvegardes();
        for (int i = SAUVEGARDES_GARDEES; i < l.size(); i++) l.get(i).fichier().delete();
    }

    /** Vérifie qu'un fichier ressemble à une sauvegarde complète ; message d'erreur, ou null si correct. */
    public String verifierFichier(File f) {
        if (f == null || !f.isFile()) return "Fichier introuvable.";
        if (f.length() == 0) return "Le fichier est vide.";
        try {
            String debut = lireDebut(f, 4000);
            if (!debut.contains("CREATE TABLE") && !debut.contains("-- MySQL dump") && !debut.contains("-- MariaDB dump")) {
                if (!contient(f, "CREATE TABLE")) return "Ce fichier ne contient pas de sauvegarde de base de données.";
            }
            if (!finitPar(f, FIN_DUMP)) return "Le fichier semble incomplet (sauvegarde interrompue ?).";
        } catch (IOException e) {
            return "Lecture impossible : " + e.getMessage();
        }
        return null;
    }

    /**
     * Remplace le contenu de la base par celui du fichier. Une sauvegarde de
     * sécurité de l'état actuel est faite juste avant ; elle est renvoyée.
     */
    public Sauvegarde restaurer(File fichier) throws Exception {
        String probleme = verifierFichier(fichier);
        if (probleme != null) throw new IOException(probleme);

        Sauvegarde securite = sauvegarder("_avant-restauration");

        ParametresBase p = parametresBase();
        List<String> cmd = List.of(outil("mysql"),
                "--host=" + p.hote(), "--port=" + p.port(), "--user=" + p.utilisateur(),
                "--default-character-set=utf8mb4", p.base());
        try {
            executer(cmd, p, fichier, 30);
        } catch (IOException e) {
            throw new IOException("La restauration a échoué : " + e.getMessage()
                    + "\nL'état d'avant est conservé dans « " + securite.fichier().getName() + " ».", e);
        }
        return securite;
    }

    // ══════════════════════════════════════════════
    // Purge
    // ══════════════════════════════════════════════

    /** Nombre d'actualités plus anciennes que le nombre de jours donné. */
    public int compterActualites(int jours) throws Exception {
        return compter(MyDatabase.getInstance().getCnx(),
                "SELECT COUNT(*) FROM actualite WHERE COALESCE(date_publication, recupere_le) < ?",
                LocalDate.now().minusDays(jours));
    }

    /** Supprime les actualités plus anciennes que le nombre de jours donné ; renvoie le nombre supprimé. */
    public int purgerActualites(int jours) throws Exception {
        try (PreparedStatement pst = MyDatabase.getInstance().getCnx().prepareStatement(
                "DELETE FROM actualite WHERE COALESCE(date_publication, recupere_le) < ?")) {
            pst.setTimestamp(1, Timestamp.valueOf(LocalDate.now().minusDays(jours).atStartOfDay()));
            return pst.executeUpdate();
        }
    }

    // ══════════════════════════════════════════════
    // Interne
    // ══════════════════════════════════════════════

    /**
     * Lit l'adresse, l'utilisateur et le mot de passe dans MyDatabase (constantes
     * URL, USER, PASSWORD), pour ne pas les recopier ici. À défaut, l'adresse et
     * l'utilisateur viennent de la connexion ouverte, avec un mot de passe vide.
     */
    public ParametresBase parametresBase() throws Exception {
        String url = constante("URL");
        String user = constante("USER");
        String pwd = constante("PASSWORD");
        if (url == null || user == null) {
            var meta = MyDatabase.getInstance().getCnx().getMetaData();
            if (url == null) url = meta.getURL();
            if (user == null) {
                user = meta.getUserName();
                if (user != null && user.contains("@")) user = user.substring(0, user.indexOf('@'));
            }
        }
        Matcher m = Pattern.compile("jdbc:(?:mysql|mariadb)://([^:/?]+)(?::(\\d+))?/([^?;]+)").matcher(url);
        if (!m.find()) throw new IllegalStateException("Adresse de base non reconnue : " + url);
        return new ParametresBase(m.group(1), m.group(2) == null ? 3306 : Integer.parseInt(m.group(2)),
                m.group(3), user, pwd == null ? "" : pwd);
    }

    private static String constante(String nom) {
        try {
            Field f = MyDatabase.class.getDeclaredField(nom);
            f.setAccessible(true);
            Object v = f.get(null);
            return v == null ? null : v.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private String outil(String nom) throws IOException {
        File d = dossierOutils();
        if (d == null) throw new IOException("mysqldump est introuvable. Indiquez le dossier « mysql\\bin » "
                + "de XAMPP (par exemple C:\\xampp\\mysql\\bin) avec le bouton « Emplacement de MySQL… ».");
        File f = fichierOutil(d, nom);
        if (f == null) throw new IOException(nom + " est introuvable dans " + d.getAbsolutePath() + ".");
        return f.getAbsolutePath();
    }

    private static boolean outilPresent(File dossier, String nom) {
        return dossier != null && fichierOutil(dossier, nom) != null;
    }

    private static File fichierOutil(File dossier, String nom) {
        for (String n : new String[]{nom + ".exe", nom}) {
            File f = new File(dossier, n);
            if (f.isFile()) return f;
        }
        return null;
    }

    /**
     * Lance la commande ; le mot de passe passe par la variable MYSQL_PWD
     * (il n'apparaît ni dans la ligne de commande ni dans le fichier).
     * Renvoie ce que le programme a écrit sur la sortie d'erreur.
     */
    private static String executer(List<String> cmd, ParametresBase p, File entree, int minutesMax) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        if (p.motDePasse() != null && !p.motDePasse().isEmpty()) pb.environment().put("MYSQL_PWD", p.motDePasse());
        if (entree != null) pb.redirectInput(entree);
        File journal = File.createTempFile("bourseflow-sql", ".log");
        pb.redirectError(journal);
        pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        try {
            Process proc = pb.start();
            if (!proc.waitFor(minutesMax, TimeUnit.MINUTES)) {
                proc.destroyForcibly();
                throw new IOException("Opération interrompue : plus de " + minutesMax + " minutes.");
            }
            String err = Files.readString(journal.toPath(), StandardCharsets.UTF_8)
                    .replaceAll("(?m)^.*Using a password on the command line.*$\\R?", "");
            if (err.length() > 600) err = err.substring(0, 600) + "…";
            if (proc.exitValue() != 0) {
                throw new IOException(err.isBlank() ? "code de sortie " + proc.exitValue() : traduire(err.trim()));
            }
            return err;
        } finally {
            Files.deleteIfExists(journal.toPath());
        }
    }

    private static String traduire(String err) {
        String e = err.toLowerCase(Locale.ROOT);
        if (e.contains("can't connect") || e.contains("2002") || e.contains("2003"))
            return "MySQL ne répond pas : vérifiez qu'il est démarré dans XAMPP.";
        if (e.contains("access denied")) return "Accès refusé par MySQL (utilisateur ou mot de passe incorrect).";
        if (e.contains("unknown database")) return "La base indiquée n'existe pas sur le serveur.";
        return err;
    }

    private static int compter(Connection c, String sql, LocalDate avant) throws Exception {
        try (PreparedStatement pst = c.prepareStatement(sql)) {
            if (avant != null) pst.setTimestamp(1, Timestamp.valueOf(avant.atStartOfDay()));
            try (ResultSet rs = pst.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    private static boolean finitPar(File f, String marque) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            long n = Math.min(raf.length(), 2048);
            byte[] fin = new byte[(int) n];
            raf.seek(raf.length() - n);
            raf.readFully(fin);
            return new String(fin, StandardCharsets.UTF_8).contains(marque);
        }
    }

    private static String lireDebut(File f, int octets) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            byte[] b = new byte[(int) Math.min(raf.length(), octets)];
            raf.readFully(b);
            return new String(b, StandardCharsets.UTF_8);
        }
    }

    private static boolean contient(File f, String texte) throws IOException {
        try (var lignes = Files.lines(f.toPath(), StandardCharsets.UTF_8)) {
            return lignes.limit(2000).anyMatch(l -> l.contains(texte));
        } catch (java.io.UncheckedIOException e) {
            return false;
        }
    }

    /** « 1,2 Mo », « 850 Ko ». */
    public static String taille(long octets) {
        if (octets < 1024) return octets + " o";
        if (octets < 1024 * 1024) return String.format(Locale.FRENCH, "%.0f Ko", octets / 1024.0);
        return String.format(Locale.FRENCH, "%.1f Mo", octets / (1024.0 * 1024));
    }

    /** Ouvre le dossier dans l'explorateur de fichiers. */
    public void ouvrirDossier() throws IOException {
        Path d = dossierSauvegardes().toPath();
        Files.createDirectories(d);
        if (java.awt.Desktop.isDesktopSupported()) java.awt.Desktop.getDesktop().open(d.toFile());
    }
}
