package Entities;

import java.time.LocalDateTime;

public class Transaction {

    public enum Type { ACHAT, VENTE }

    private int id;
    private int actionId;
    private int utilisateurId;

    // Joined objects — not persisted directly, loaded via JOIN in DAO
    private Action      action;
    private Utilisateur utilisateur;

    private Type   type;
    private int    quantite;
    private double prixUnitaire;
    private double montantTotal;
    private double prixMoyenAvant;   // snapshot of PMA before this transaction
    private Double gainRealise;      // null for ACHAT, filled for VENTE
    private String note;
    private LocalDateTime dateTransaction;

    // -------------------------
    // Constructors
    // -------------------------

    public Transaction() {}

    /**
     * Constructor used when creating a new ACHAT transaction.
     */
    public Transaction(int actionId, int utilisateurId, Type type,
                       int quantite, double prixUnitaire, double prixMoyenAvant) {
        this.actionId       = actionId;
        this.utilisateurId  = utilisateurId;
        this.type           = type;
        this.quantite       = quantite;
        this.prixUnitaire   = prixUnitaire;
        this.montantTotal   = quantite * prixUnitaire;
        this.prixMoyenAvant = prixMoyenAvant;
        this.gainRealise    = null;
        this.dateTransaction = LocalDateTime.now();
    }

    /**
     * Constructor used when creating a new VENTE transaction.
     */
    public Transaction(int actionId, int utilisateurId, Type type,
                       int quantite, double prixUnitaire,
                       double prixMoyenAvant, double gainRealise) {
        this.actionId        = actionId;
        this.utilisateurId   = utilisateurId;
        this.type            = type;
        this.quantite        = quantite;
        this.prixUnitaire    = prixUnitaire;
        this.montantTotal    = quantite * prixUnitaire;
        this.prixMoyenAvant  = prixMoyenAvant;
        this.gainRealise     = gainRealise;
        this.dateTransaction = LocalDateTime.now();
    }

    // Full constructor (used when loading from DB)
    public Transaction(int id, int actionId, int utilisateurId,
                       Type type, int quantite, double prixUnitaire,
                       double montantTotal, double prixMoyenAvant,
                       Double gainRealise, String note,
                       LocalDateTime dateTransaction) {
        this.id              = id;
        this.actionId        = actionId;
        this.utilisateurId   = utilisateurId;
        this.type            = type;
        this.quantite        = quantite;
        this.prixUnitaire    = prixUnitaire;
        this.montantTotal    = montantTotal;
        this.prixMoyenAvant  = prixMoyenAvant;
        this.gainRealise     = gainRealise;
        this.note            = note;
        this.dateTransaction = dateTransaction;
    }

    // -------------------------
    // Helpers
    // -------------------------

    public boolean isAchat() { return type == Type.ACHAT; }
    public boolean isVente() { return type == Type.VENTE; }

    public boolean isGain() {
        return gainRealise != null && gainRealise > 0;
    }

    public boolean isPerte() {
        return gainRealise != null && gainRealise < 0;
    }

    // -------------------------
    // Getters & Setters
    // -------------------------

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public int getActionId() { return actionId; }
    public void setActionId(int actionId) { this.actionId = actionId; }

    public int getUtilisateurId() { return utilisateurId; }
    public void setUtilisateurId(int utilisateurId) { this.utilisateurId = utilisateurId; }

    public Action getAction() { return action; }
    public void setAction(Action action) {
        this.action   = action;
        this.actionId = action.getId();
    }

    public Utilisateur getUtilisateur() { return utilisateur; }
    public void setUtilisateur(Utilisateur utilisateur) {
        this.utilisateur   = utilisateur;
        this.utilisateurId = utilisateur.getId();
    }

    public Type getType() { return type; }
    public void setType(Type type) { this.type = type; }

    public int getQuantite() { return quantite; }
    public void setQuantite(int quantite) {
        this.quantite     = quantite;
        this.montantTotal = quantite * prixUnitaire;
    }

    public double getPrixUnitaire() { return prixUnitaire; }
    public void setPrixUnitaire(double prixUnitaire) {
        this.prixUnitaire = prixUnitaire;
        this.montantTotal = quantite * prixUnitaire;
    }

    public double getMontantTotal() { return montantTotal; }
    public void setMontantTotal(double montantTotal) { this.montantTotal = montantTotal; }

    public double getPrixMoyenAvant() { return prixMoyenAvant; }
    public void setPrixMoyenAvant(double prixMoyenAvant) { this.prixMoyenAvant = prixMoyenAvant; }

    public Double getGainRealise() { return gainRealise; }
    public void setGainRealise(Double gainRealise) { this.gainRealise = gainRealise; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }

    public LocalDateTime getDateTransaction() { return dateTransaction; }
    public void setDateTransaction(LocalDateTime dateTransaction) { this.dateTransaction = dateTransaction; }

    // -------------------------
    // toString
    // -------------------------

    @Override
    public String toString() {
        return "Transaction{" +
                "id=" + id +
                ", type=" + type +
                ", actionId=" + actionId +
                ", quantite=" + quantite +
                ", prixUnitaire=" + prixUnitaire +
                ", montantTotal=" + montantTotal +
                ", gainRealise=" + gainRealise +
                ", date=" + dateTransaction +
                '}';
    }
}