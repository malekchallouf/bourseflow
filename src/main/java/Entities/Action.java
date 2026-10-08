package Entities;

public class Action {

    private int id;
    private String symbole;
    private String nom;
    private String secteur;
    private String marche;
    private String devise;
    private boolean actif;
    private String nomIlboursa;
    private String isin;
    // ── Nouveaux champs BVMT ─────────────────────────────────
    private String compartiment;   // A ou B
    private String groupe;         // 11, 12 ou 99
    private String modeCotation;   // Continu ou Fixing
    private String nominal;        // valeur nominale
    private Long   nombreTitres;   // depuis PDF BVMT
    private String flottant;       // depuis PDF BVMT
    private String depositaire;    // saisi manuellement

    private Double  coursManuel;
    private boolean modeManuel;
    // -------------------------
    // Constructors
    // -------------------------

    public Action() {}

    public Action(String symbole, String nom, String secteur,
                  String marche, String devise) {
        this.symbole = symbole;
        this.nom     = nom;
        this.secteur = secteur;
        this.marche  = marche;
        this.devise  = devise;
        this.actif   = true;
    }
    public Action(int id, String symbole, String nom, String secteur,
                  String marche, String devise, boolean actif) {
        this.id      = id;
        this.symbole = symbole;
        this.nom     = nom;
        this.secteur = secteur;
        this.marche  = marche;
        this.devise  = devise;
        this.actif   = actif;
    }

    public Action(int id, String symbole, String nom, String secteur,
                  String marche, String devise, boolean actif,
                  String nomIlboursa, String isin,
                  Double coursManuel, boolean modeManuel,
                  String compartiment, String groupe, String modeCotation,
                  String nominal, Long nombreTitres, String flottant,
                  String depositaire) {
        this.id            = id;
        this.symbole       = symbole;
        this.nom           = nom;
        this.secteur       = secteur;
        this.marche        = marche;
        this.devise        = devise;
        this.actif         = actif;
        this.nomIlboursa   = nomIlboursa;
        this.isin          = isin;
        this.coursManuel   = coursManuel;
        this.modeManuel    = modeManuel;
        this.compartiment  = compartiment;
        this.groupe        = groupe;
        this.modeCotation  = modeCotation;
        this.nominal       = nominal;
        this.nombreTitres  = nombreTitres;
        this.flottant      = flottant;
        this.depositaire   = depositaire;
    }

    // -------------------------
    // Getters & Setters
    // -------------------------

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getIsin() { return isin; }

    public void setIsin(String isin) { this.isin = isin; }
    public String getNomIlboursa() { return nomIlboursa; }
    public void setNomIlboursa(String n) { this.nomIlboursa = n; }
    public String getSymbole() { return symbole; }
    public void setSymbole(String symbole) { this.symbole = symbole; }

    public String getNom() { return nom; }
    public void setNom(String nom) { this.nom = nom; }

    public String getSecteur() { return secteur; }
    public void setSecteur(String secteur) { this.secteur = secteur; }

    public String getMarche() { return marche; }
    public void setMarche(String marche) { this.marche = marche; }

    public String getDevise() { return devise; }
    public void setDevise(String devise) { this.devise = devise; }

    public boolean isActif() { return actif; }
    public void setActif(boolean actif) { this.actif = actif; }


    public Double getCoursManuel() { return coursManuel; }
    public void setCoursManuel(Double coursManuel) { this.coursManuel = coursManuel; }

    public boolean isModeManuel() { return modeManuel; }
    public void setModeManuel(boolean modeManuel) { this.modeManuel = modeManuel; }

    public String getCompartiment()  { return compartiment; }
    public void   setCompartiment(String compartiment) { this.compartiment = compartiment; }

    public String getGroupe()        { return groupe; }
    public void   setGroupe(String groupe) { this.groupe = groupe; }

    public String getModeCotation()  { return modeCotation; }
    public void   setModeCotation(String modeCotation) { this.modeCotation = modeCotation; }

    public String getNominal()       { return nominal; }
    public void   setNominal(String nominal) { this.nominal = nominal; }

    public Long   getNombreTitres()  { return nombreTitres; }
    public void   setNombreTitres(Long nombreTitres) { this.nombreTitres = nombreTitres; }

    public String getFlottant()      { return flottant; }
    public void   setFlottant(String flottant) { this.flottant = flottant; }

    public String getDepositaire()   { return depositaire; }
    public void   setDepositaire(String depositaire) { this.depositaire = depositaire; }
    // -------------------------
    // Helpers
    // -------------------------

    /**
     * Display label used in ComboBoxes and TableViews.
     * Example: "DLICE — Délice Holding"
     */
    public String getLabel() {
        return symbole + " — " + nom;
    }

    @Override
    public String toString() {
        return "Action{" +
                "id=" + id +
                ", symbole='" + symbole + '\'' +
                ", nom='" + nom + '\'' +
                ", secteur='" + secteur + '\'' +
                ", marche='" + marche + '\'' +
                ", devise='" + devise + '\'' +
                ", actif=" + actif +
                '}';
    }
}