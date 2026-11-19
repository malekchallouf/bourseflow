package Services;

import Entities.IndiceHistorique;
import Entities.Portefeuille;
import Entities.Transaction;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Calculs de performance du portefeuille, partagés par tous les dashboards
 * (Vue globale, Période, Aujourd'hui) :
 *   - courbe Portefeuille (TWR chaîné) vs Tunindex, base 100 ;
 *   - P/L depuis la dernière clôture ;
 *   - résolution du cours de marché d'une position.
 *
 * Aucune dépendance JavaFX : ce service ne fait que lire la base et calculer.
 */
public class ServicePerformance {

    // ══════════════════════════════════════════════
    // Résultats
    // ══════════════════════════════════════════════

    /**
     * Deux séries base 100 alignées sur les mêmes dates de clôture.
     * indexPf = TWR chaîné (achats/ventes neutralisés), indexIndice = Tunindex rebasé.
     */
    public record SerieComparaison(List<Double> indexPf,
                                   List<Double> indexIndice,
                                   List<LocalDate> dates) {

        public static SerieComparaison vide() {
            return new SerieComparaison(List.of(), List.of(), List.of());
        }

        public boolean exploitable() { return indexPf.size() >= 2; }
        public int     taille()      { return indexPf.size(); }
        public double  perfPf()      { return indexPf.get(indexPf.size() - 1) - 100; }
        public double  perfIndice()  { return indexIndice.get(indexIndice.size() - 1) - 100; }
        public double  ecart()       { return perfPf() - perfIndice(); }
        public LocalDate debut()     { return dates.get(0); }
        public LocalDate fin()       { return dates.get(dates.size() - 1); }
    }

    /** P/L depuis la clôture de référence (la dernière avant aujourd'hui). */
    public record PlJour(double montant, double pct, LocalDate dateRef) {}

    // ══════════════════════════════════════════════
    // Dépendances
    // ══════════════════════════════════════════════

    private final ServicePortefeuille     servicePortefeuille;
    private final ServiceTransaction      serviceTransaction;
    private final ServiceCoursHistorique  serviceCoursHist = new ServiceCoursHistorique();
    private final ServiceIndiceHistorique serviceIndice    = new ServiceIndiceHistorique();

    public ServicePerformance() {
        this(new ServicePortefeuille(), new ServiceTransaction());
    }

    public ServicePerformance(ServicePortefeuille servicePortefeuille,
                              ServiceTransaction serviceTransaction) {
        this.servicePortefeuille = servicePortefeuille;
        this.serviceTransaction  = serviceTransaction;
    }

    // ══════════════════════════════════════════════
    // Utilitaires
    // ══════════════════════════════════════════════

    /**
     * Cours de marché d'une position : cours manuel si le titre est en mode
     * manuel, sinon cours ilboursa (par nom ilboursa puis par nom), sinon PMA.
     */
    public static double coursMarche(Portefeuille p, Map<String, Double> coursMap) {
        if (p.getAction() == null) return p.getPrixMoyenAchat();

        if (p.getAction().isModeManuel() && p.getAction().getCoursManuel() != null) {
            return p.getAction().getCoursManuel();
        }
        String nomIlboursa = p.getAction().getNomIlboursa();
        if (nomIlboursa != null && !nomIlboursa.isBlank()) {
            Double c = coursMap.get(nomIlboursa.trim().toUpperCase());
            if (c != null) return c;
        }
        String nom = p.getAction().getNom();
        if (nom != null) {
            Double c = coursMap.get(nom.trim().toUpperCase());
            if (c != null) return c;
        }
        return p.getPrixMoyenAchat();
    }

    /** Date (sans heure) d'une transaction, que le champ soit LocalDate ou LocalDateTime. */
    public static LocalDate dateDe(Transaction t) {
        Object d = t.getDateTransaction();
        if (d == null) return null;
        return (d instanceof LocalDateTime ldt) ? ldt.toLocalDate() : (LocalDate) d;
    }

    /** Flux nets par jour : achat = argent entré (+), vente = argent sorti (−). */
    private TreeMap<LocalDate, Double> fluxParJour() throws SQLException {
        TreeMap<LocalDate, Double> flux = new TreeMap<>();
        for (Transaction t : serviceTransaction.getAll()) {
            LocalDate jour = dateDe(t);
            if (jour == null) continue;
            double montant = t.getMontantTotal();
            flux.merge(jour, t.isAchat() ? montant : -montant, Double::sum);
        }
        return flux;
    }

    // ══════════════════════════════════════════════
    // Courbe Portefeuille vs Tunindex
    // ══════════════════════════════════════════════

    /** Fenêtre « depuis le 1er janvier » utilisée par la Vue globale. */
    public SerieComparaison calculerSerieYtd() throws SQLException {
        LocalDate aujourdhui = LocalDate.now();
        return calculerSerieComparaison(LocalDate.of(aujourdhui.getYear(), 1, 1), aujourdhui);
    }

    /**
     * TWR chaîné du portefeuille et Tunindex, base 100 au premier jour où les
     * deux valeurs existent, entre debut et fin (incluses).
     *
     *   rendement[j] = (Valeur[j] − fluxNet) / Valeur[j−1]
     *   fluxNet      = achats − ventes entre la clôture précédente (exclue) et j (incluse)
     *
     * Un rendement hors de ]0,8 ; 1,2[ signale une rupture de données
     * (positions entrées sans transaction, snapshot incomplet) : on repart
     * alors d'une nouvelle base commune à 100.
     */
    public SerieComparaison calculerSerieComparaison(LocalDate debut, LocalDate fin) throws SQLException {
        List<IndiceHistorique> histo = serviceIndice.getHistoriqueDepuis(debut);
        TreeMap<LocalDate, Double> flux = fluxParJour();

        List<Double>    indexPf     = new ArrayList<>();
        List<Double>    indexIndice = new ArrayList<>();
        List<LocalDate> dates       = new ArrayList<>();

        double    niveauPf     = 100;
        double    baseIndice   = 0;
        double    valeurVeille = 0;
        LocalDate dateVeille   = null;

        for (IndiceHistorique ih : histo) {
            LocalDate date = ih.getDateCours();
            if (date == null || date.isBefore(debut) || date.isAfter(fin)) continue;

            double valeurIndice = ih.getValeur();
            double valeurPf     = serviceCoursHist.getValeurPortefeuilleADate(date, servicePortefeuille);

            if (valeurIndice <= 0 || valeurPf <= 0) {
                System.out.println("[Performance] jour ignoré " + date
                        + " (indice=" + valeurIndice + ", pf=" + valeurPf + ")");
                continue;   // ses flux seront rattachés au prochain jour valide
            }

            if (dateVeille == null) {
                baseIndice = valeurIndice;
            } else {
                double fluxNet = flux.subMap(dateVeille, false, date, true)
                        .values().stream().mapToDouble(Double::doubleValue).sum();
                double rendement = (valeurPf - fluxNet) / valeurVeille;

                if (rendement > 0.8 && rendement < 1.2) {
                    niveauPf *= rendement;
                } else {
                    System.out.printf("[Performance] rupture le %s (rendement %.4f) → nouvelle base%n",
                            date, rendement);
                    indexPf.clear();
                    indexIndice.clear();
                    dates.clear();
                    niveauPf   = 100;
                    baseIndice = valeurIndice;
                }
            }

            indexPf.add(niveauPf);
            indexIndice.add(valeurIndice / baseIndice * 100);
            dates.add(date);

            valeurVeille = valeurPf;
            dateVeille   = date;
        }

        System.out.println("[Performance] " + histo.size() + " jours Tunindex → " + indexPf.size() + " points");
        return new SerieComparaison(List.copyOf(indexPf), List.copyOf(indexIndice), List.copyOf(dates));
    }

    // ══════════════════════════════════════════════
    // P/L du jour
    // ══════════════════════════════════════════════

    /**
     * P/L depuis la dernière clôture antérieure à aujourd'hui, flux neutralisés :
     * acheter ou vendre dans la journée ne crée ni faux gain ni fausse perte.
     * Retourne null s'il n'existe aucune clôture de référence exploitable.
     */
    public PlJour calculerPlJour(double valeurActuelle) throws SQLException {
        LocalDate aujourdhui = LocalDate.now();

        LocalDate dateRef = serviceCoursHist.getDatesCloturees().stream()
                .filter(Objects::nonNull)
                .filter(d -> d.isBefore(aujourdhui))
                .max(Comparator.naturalOrder())
                .orElse(null);
        if (dateRef == null) return null;

        double valeurRef = serviceCoursHist.getValeurPortefeuilleADate(dateRef, servicePortefeuille);
        if (valeurRef <= 0) return null;

        double fluxNet = 0;
        for (Transaction t : serviceTransaction.getAll()) {
            LocalDate jour = dateDe(t);
            if (jour != null && jour.isAfter(dateRef)) {
                fluxNet += t.isAchat() ? t.getMontantTotal() : -t.getMontantTotal();
            }
        }

        double pl = valeurActuelle - fluxNet - valeurRef;
        return new PlJour(pl, pl / valeurRef * 100, dateRef);
    }
}
