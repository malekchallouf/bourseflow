package Controller;

import Entities.Portefeuille;
import Services.ServiceActualites;
import Services.ServiceActualites.Actualite;
import Services.ServiceActualites.ResultatRecuperation;
import Services.ServiceActualites.Source;
import Services.ServicePortefeuille;
import Utils.BvmtDictionary;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.net.URI;
import java.text.Normalizer;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Page « Actualités » : articles des sites suivis (flux RSS ou pages HTML),
 * avec les titres cotés détectés, filtres « Mes valeurs / Tout le marché »,
 * par source et par mot-clé. La récupération tourne en arrière-plan ; elle se
 * relance d'elle-même si la dernière date de plus de 30 minutes.
 */
public class ActualitesController {

    private static final int RAFRAICHIR_APRES_MIN = 30;
    private static final String TOUTES_SOURCES = "Toutes les sources";
    private static final DateTimeFormatter FMT_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private static final String STYLE_FILTRE = "-fx-font-family:'Segoe UI';-fx-font-size:12px;-fx-font-weight:700;"
            + "-fx-padding:6 14;-fx-background-radius:8;-fx-cursor:hand;-fx-border-color:transparent;"
            + "-fx-focus-color:transparent;-fx-faint-focus-color:transparent;";
    private static final String FILTRE_ACTIF   = STYLE_FILTRE + "-fx-background-color:#1E2A78;-fx-text-fill:white;";
    private static final String FILTRE_INACTIF = STYLE_FILTRE + "-fx-background-color:transparent;-fx-text-fill:#5A6178;";

    @FXML private Label        lblInfo;
    @FXML private ToggleButton btnMesValeurs;
    @FXML private ToggleButton btnTout;
    @FXML private ComboBox<String> cbSource;
    @FXML private TextField    tfRecherche;
    @FXML private Button       btnActualiser;
    @FXML private VBox         boxListe;
    @FXML private VBox         boxSources;
    @FXML private Label        lblCompteur;

    private final ServiceActualites   service             = new ServiceActualites();
    private final ServicePortefeuille servicePortefeuille = new ServicePortefeuille();

    private final ToggleGroup groupeFiltre = new ToggleGroup();
    private List<Actualite> actualites = List.of();
    private Set<String> mesValeurs = Set.of();
    private boolean recuperationEnCours;

    // ── Pagination ─────────────────────────────────
    private static final int ARTICLES_PAR_PAGE = 10;
    private int pageCourante = 1;

    // ══════════════════════════════════════════════
    // Cycle de vie
    // ══════════════════════════════════════════════

    @FXML
    private void initialize() {
        btnMesValeurs.setToggleGroup(groupeFiltre);
        btnTout.setToggleGroup(groupeFiltre);
        groupeFiltre.selectedToggleProperty().addListener((o, ancien, nouveau) -> {
            if (nouveau == null) { groupeFiltre.selectToggle(ancien); return; }
            btnMesValeurs.setStyle(btnMesValeurs.isSelected() ? FILTRE_ACTIF : FILTRE_INACTIF);
            btnTout.setStyle(btnTout.isSelected() ? FILTRE_ACTIF : FILTRE_INACTIF);
            pageCourante = 1;
            afficherListe();
        });
        groupeFiltre.selectToggle(btnTout);

        // Un changement de filtre ramène toujours à la première page
        cbSource.valueProperty().addListener((o, a, b) -> { pageCourante = 1; afficherListe(); });
        tfRecherche.textProperty().addListener((o, a, b) -> { pageCourante = 1; afficherListe(); });

        chargerDepuisBase();

        // Récupération automatique si les données ont plus de 30 minutes
        try {
            LocalDateTime derniere = service.derniereRecuperation();
            if (derniere == null || Duration.between(derniere, LocalDateTime.now()).toMinutes() >= RAFRAICHIR_APRES_MIN) {
                lancerRecuperation();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @FXML
    private void actualiser() {
        lancerRecuperation();
    }

    // ══════════════════════════════════════════════
    // Données
    // ══════════════════════════════════════════════

    private void chargerDepuisBase() {
        try {
            actualites = service.dernieres(300);
            List<Source> sources = service.sources();

            // Titres détenus (quantité > 0), ramenés au mnémonique BVMT utilisé par la détection
            Set<String> detenus = new HashSet<>();
            for (Portefeuille p : servicePortefeuille.getPositionsOuvertes()) {
                if (p.getAction() == null) continue;
                String mnemo = mnemoniqueDe(p.getAction().getSymbole(), p.getAction().getNom(), p.getAction().getNomIlboursa());
                if (mnemo != null) detenus.add(mnemo);
            }
            mesValeurs = detenus;

            String choix = cbSource.getValue();
            List<String> noms = new ArrayList<>();
            noms.add(TOUTES_SOURCES);
            sources.stream().filter(Source::actif).forEach(s -> noms.add(s.nom()));
            cbSource.getItems().setAll(noms);
            cbSource.setValue(choix != null && noms.contains(choix) ? choix : TOUTES_SOURCES);

            afficherSources(sources.stream().filter(Source::actif).toList());
            LocalDateTime derniere = service.derniereRecuperation();
            if (!recuperationEnCours) {
                info(derniere == null ? "Aucune récupération pour l'instant."
                        : "Dernière mise à jour : " + relatif(derniere));
            }
        } catch (Exception e) {
            e.printStackTrace();
            info("Impossible de lire les actualités : " + e.getMessage());
        }
        afficherListe();
    }

    private void lancerRecuperation() {
        if (recuperationEnCours) return;
        recuperationEnCours = true;
        btnActualiser.setDisable(true);
        btnActualiser.setText("Récupération…");
        info("Récupération des actualités en cours…");

        Task<ResultatRecuperation> task = new Task<>() {
            @Override protected ResultatRecuperation call() throws Exception {
                return service.recupererTout();
            }
        };
        task.setOnSucceeded(e -> {
            recuperationEnCours = false;
            btnActualiser.setDisable(false);
            btnActualiser.setText("↻ Actualiser");
            chargerDepuisBase();
            ResultatRecuperation r = task.getValue();
            info(r.nouveaux() + " nouvel(s) article(s) · " + r.sourcesOk() + " source(s) lue(s)"
                    + (r.erreurs().isEmpty() ? "" : " · " + r.erreurs().size() + " en erreur (voir « Sources »)")
                    + " · " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm")));
        });
        task.setOnFailed(e -> {
            recuperationEnCours = false;
            btnActualiser.setDisable(false);
            btnActualiser.setText("↻ Actualiser");
            task.getException().printStackTrace();
            info("La récupération a échoué : " + task.getException().getMessage());
        });
        Thread t = new Thread(task, "recuperation-actualites");
        t.setDaemon(true);
        t.start();
    }

    // ══════════════════════════════════════════════
    // Affichage
    // ══════════════════════════════════════════════

    private void afficherListe() {
        boxListe.getChildren().clear();
        boolean seulementMesValeurs = btnMesValeurs.isSelected();
        String source = cbSource.getValue();
        String recherche = normaliser(tfRecherche.getText());

        List<Actualite> filtrees = actualites.stream()
                .filter(a -> !seulementMesValeurs || a.symboles().stream().anyMatch(mesValeurs::contains))
                .filter(a -> source == null || TOUTES_SOURCES.equals(source) || source.equals(a.source()))
                .filter(a -> recherche.isEmpty()
                        || normaliser(a.titre() + " " + (a.extrait() == null ? "" : a.extrait())
                        + " " + String.join(" ", a.symboles())).contains(recherche))
                .toList();

        lblCompteur.setText(filtrees.size() + " article(s)");

        if (filtrees.isEmpty()) {
            Label vide = new Label(actualites.isEmpty()
                    ? "Aucune actualité pour l'instant. Cliquez sur « Actualiser » pour interroger les sources."
                    : seulementMesValeurs ? "Aucune actualité récente ne concerne les titres détenus."
                    : "Aucun article ne correspond aux filtres.");
            vide.setWrapText(true);
            vide.setStyle("-fx-text-fill:#8B92AB;-fx-font-size:12px;-fx-font-family:'Segoe UI';-fx-padding:20 0;");
            boxListe.getChildren().add(vide);
            return;
        }

        // Page à afficher (bornée si la liste a raccourci)
        int nbPages = (filtrees.size() + ARTICLES_PAR_PAGE - 1) / ARTICLES_PAR_PAGE;
        pageCourante = Math.max(1, Math.min(pageCourante, nbPages));
        int debut = (pageCourante - 1) * ARTICLES_PAR_PAGE;
        int fin = Math.min(debut + ARTICLES_PAR_PAGE, filtrees.size());

        for (Actualite a : filtrees.subList(debut, fin)) boxListe.getChildren().add(carte(a));
        if (nbPages > 1) boxListe.getChildren().add(barrePagination(nbPages, debut, fin, filtrees.size()));
    }

    // ══════════════════════════════════════════════
    // Pagination
    // ══════════════════════════════════════════════

    private static final String BTN_PAGE = "-fx-font-family:'Segoe UI';-fx-font-size:11.5px;-fx-font-weight:700;"
            + "-fx-background-radius:8;-fx-padding:5 11;-fx-cursor:hand;-fx-min-width:32;";
    private static final String BTN_PAGE_ACTIVE   = BTN_PAGE + "-fx-background-color:#1E2A78;-fx-text-fill:white;";
    private static final String BTN_PAGE_INACTIVE = BTN_PAGE + "-fx-background-color:#F7F8FC;-fx-text-fill:#1E2A78;"
            + "-fx-border-color:#EDEFF7;-fx-border-radius:8;";

    private HBox barrePagination(int nbPages, int debut, int fin, int total) {
        HBox barre = new HBox(6);
        barre.setAlignment(Pos.CENTER_LEFT);
        barre.setStyle("-fx-padding:16 0 4 0;");

        Label infos = new Label("Articles " + (debut + 1) + "–" + fin + " sur " + total);
        infos.setStyle("-fx-text-fill:#8B92AB;-fx-font-size:11px;-fx-font-family:'Segoe UI';");
        Region espace = new Region();
        HBox.setHgrow(espace, Priority.ALWAYS);
        barre.getChildren().addAll(infos, espace);

        barre.getChildren().add(boutonPage("‹ Précédent", pageCourante - 1, pageCourante == 1, false));
        int dernierAffiche = 0;
        for (int p = 1; p <= nbPages; p++) {
            // 1, dernière page, et les pages autour de la page courante ; « … » ailleurs
            boolean visible = p == 1 || p == nbPages || Math.abs(p - pageCourante) <= 1;
            if (!visible) continue;
            if (dernierAffiche > 0 && p - dernierAffiche > 1) {
                Label points = new Label("…");
                points.setStyle("-fx-text-fill:#8B92AB;-fx-font-size:12px;-fx-padding:0 2;");
                barre.getChildren().add(points);
            }
            barre.getChildren().add(boutonPage(String.valueOf(p), p, false, p == pageCourante));
            dernierAffiche = p;
        }
        barre.getChildren().add(boutonPage("Suivant ›", pageCourante + 1, pageCourante == nbPages, false));
        return barre;
    }

    private Button boutonPage(String texte, int page, boolean desactive, boolean active) {
        Button b = new Button(texte);
        b.setStyle(active ? BTN_PAGE_ACTIVE : BTN_PAGE_INACTIVE);
        b.setDisable(desactive);
        b.setFocusTraversable(false);
        b.setOnAction(e -> {
            pageCourante = page;
            afficherListe();
            remonterEnHaut();
        });
        return b;
    }

    /** Ramène le défilement en haut de la liste après un changement de page. */
    private void remonterEnHaut() {
        javafx.scene.Node n = boxListe;
        while (n != null && !(n instanceof ScrollPane)) n = n.getParent();
        if (n instanceof ScrollPane sp) sp.setVvalue(0);
    }

    private VBox carte(Actualite a) {
        // ── Ligne du haut : titres cités, source, date ──
        HBox badges = new HBox(4);
        for (String s : a.symboles()) {
            boolean detenu = mesValeurs.contains(s);
            Label b = new Label(s);
            b.setStyle(detenu
                    ? "-fx-background-color:#1E2A78;-fx-text-fill:white;-fx-background-radius:10;-fx-padding:2 8;-fx-font-size:9.5px;-fx-font-weight:800;"
                    : "-fx-background-color:#E8EBFA;-fx-text-fill:#3B4BC8;-fx-background-radius:10;-fx-padding:2 8;-fx-font-size:9.5px;-fx-font-weight:700;");
            if (detenu) Tooltip.install(b, new Tooltip("Titre détenu en portefeuille"));
            badges.getChildren().add(b);
        }
        Label source = new Label(a.source());
        source.setStyle("-fx-text-fill:#8B92AB;-fx-font-size:10px;-fx-font-weight:700;-fx-font-family:'Segoe UI';");
        Region espace = new Region();
        HBox.setHgrow(espace, Priority.ALWAYS);
        Label date = new Label(a.datePublication() == null ? "" : relatif(a.datePublication()));
        date.setStyle("-fx-text-fill:#B0B6C9;-fx-font-size:10px;-fx-font-family:'Segoe UI';");
        HBox haut = new HBox(8, badges, source, espace, date);
        haut.setAlignment(Pos.CENTER_LEFT);
        if (a.symboles().isEmpty()) haut.getChildren().remove(badges);

        // ── Titre cliquable ─────────────────────────
        Label titre = new Label(a.titre());
        titre.setWrapText(true);
        String styleTitre = "-fx-text-fill:#1E2A78;-fx-font-size:13px;-fx-font-weight:700;-fx-font-family:'Segoe UI';-fx-cursor:hand;";
        titre.setStyle(styleTitre);
        titre.setOnMouseEntered(e -> titre.setStyle(styleTitre + "-fx-underline:true;"));
        titre.setOnMouseExited(e -> titre.setStyle(styleTitre));
        titre.setOnMouseClicked(e -> ouvrir(a.url()));
        Tooltip.install(titre, new Tooltip("Ouvrir l'article sur " + a.source()));

        VBox carte = new VBox(5, haut, titre);
        if (a.extrait() != null && !a.extrait().isBlank()) {
            Label extrait = new Label(a.extrait().length() > 240 ? a.extrait().substring(0, 239) + "…" : a.extrait());
            extrait.setWrapText(true);
            extrait.setStyle("-fx-text-fill:#5A6178;-fx-font-size:11px;-fx-font-family:'Segoe UI';");
            carte.getChildren().add(extrait);
        }
        carte.setStyle("-fx-padding:12 4;-fx-border-color:transparent transparent #F0F2F9 transparent;-fx-border-width:0 0 1 0;");
        return carte;
    }

    private void afficherSources(List<Source> sources) {
        boxSources.getChildren().clear();
        for (Source s : sources) {
            boolean ok = s.dernierStatut() != null && s.dernierStatut().startsWith("OK");
            String couleur = !s.actif() ? "#B0B6C9" : s.dernierStatut() == null ? "#D97706" : ok ? "#16A34A" : "#DC2626";

            Label puce = new Label("●");
            puce.setStyle("-fx-text-fill:" + couleur + ";-fx-font-size:10px;");
            Label nom = new Label(s.nom() + (s.actif() ? "" : " (désactivée)"));
            nom.setStyle("-fx-text-fill:#1E2A78;-fx-font-size:11px;-fx-font-weight:700;-fx-font-family:'Segoe UI';");
            HBox ligne1 = new HBox(6, puce, nom);
            ligne1.setAlignment(Pos.CENTER_LEFT);

            String detail = !s.actif() ? "À activer dans la table source_actualite"
                    : s.dernierStatut() == null ? "Jamais interrogée"
                    : s.dernierStatut() + (s.derniereRecup() != null ? " · " + relatif(s.derniereRecup()) : "");
            Label statut = new Label(detail);
            statut.setWrapText(true);
            statut.setStyle("-fx-text-fill:#8B92AB;-fx-font-size:10px;-fx-font-family:'Segoe UI';-fx-padding:0 0 0 16;");

            VBox bloc = new VBox(2, ligne1, statut);
            bloc.setStyle("-fx-padding:6 0;");
            Tooltip.install(bloc, new Tooltip(s.url()));
            boxSources.getChildren().add(bloc);
        }
    }

    // ══════════════════════════════════════════════
    // Utilitaires
    // ══════════════════════════════════════════════

    /**
     * Le symbole saisi dans l'application peut être le mnémonique (« TJARI ») ou le nom
     * (« ATTIJARI BANK ») : on le ramène au mnémonique du dictionnaire pour pouvoir
     * le comparer aux titres détectés dans les articles.
     */
    private static String mnemoniqueDe(String... candidats) {
        for (String c : candidats) {
            if (c == null || c.isBlank()) continue;
            String v = c.trim();
            BvmtDictionary.TitreBVMT t = BvmtDictionary.getByMnemo(v.toUpperCase(Locale.ROOT));
            if (t == null) t = BvmtDictionary.getByNomIlboursa(v);
            if (t == null) t = BvmtDictionary.getByNomApprox(v);
            if (t != null) return t.mnemo;
        }
        for (String c : candidats) if (c != null && !c.isBlank()) return c.trim().toUpperCase(Locale.ROOT);
        return null;
    }

    private void info(String texte) {
        lblInfo.setText(texte);
    }

    /** « il y a 5 min », « il y a 3 h », « hier à 14:20 », sinon la date complète. */
    private static String relatif(LocalDateTime d) {
        LocalDateTime maintenant = LocalDateTime.now();
        long minutes = Duration.between(d, maintenant).toMinutes();
        if (minutes < 1)  return "à l'instant";
        if (minutes < 60) return "il y a " + minutes + " min";
        if (d.toLocalDate().equals(LocalDate.now()) && minutes < 24 * 60) return "il y a " + (minutes / 60) + " h";
        if (d.toLocalDate().equals(LocalDate.now().minusDays(1))) return "hier à " + d.format(DateTimeFormatter.ofPattern("HH:mm"));
        return d.format(FMT_DATE);
    }

    private static String normaliser(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).trim();
    }

    /** Ouvre le lien dans le navigateur par défaut (hors thread JavaFX). */
    private static void ouvrir(String url) {
        new Thread(() -> {
            try {
                if (java.awt.Desktop.isDesktopSupported()) java.awt.Desktop.getDesktop().browse(new URI(url));
            } catch (Exception e) {
                e.printStackTrace();
            }
        }, "ouvrir-lien").start();
    }
}