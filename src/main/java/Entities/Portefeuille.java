package Entities;

import java.time.LocalDateTime;

public class Portefeuille {

    private int id;
    private int actionId;
    private Action action;           // joined object — not persisted directly
    private int quantite;
    private double prixMoyenAchat;
    private double valeurTotaleInvestie;
    private LocalDateTime derniereMaj;
    private double provisionAnneePrecedente;
    // -------------------------
    // Constructors
    // -------------------------

    public Portefeuille() {}

    public Portefeuille(int actionId, int quantite,
                        double prixMoyenAchat, double valeurTotaleInvestie) {
        this.actionId             = actionId;
        this.quantite             = quantite;
        this.prixMoyenAchat       = prixMoyenAchat;
        this.valeurTotaleInvestie = valeurTotaleInvestie;
        this.derniereMaj          = LocalDateTime.now();
    }

    // Full constructor (used when loading from DB)
    public Portefeuille(int id, int actionId, int quantite,
                        double prixMoyenAchat, double valeurTotaleInvestie,
                        LocalDateTime derniereMaj) {
        this.id                   = id;
        this.actionId             = actionId;
        this.quantite             = quantite;
        this.prixMoyenAchat       = prixMoyenAchat;
        this.valeurTotaleInvestie = valeurTotaleInvestie;
        this.derniereMaj          = derniereMaj;
    }

    // -------------------------
    // Core business methods
    // -------------------------

    /**
     * Updates the position after an ACHAT (buy).
     *
     * new_PMA = (valeurTotaleInvestie + qty * price) / (quantite + qty)
     */
    public void appliquerAchat(int quantiteAchetee, double prixUnitaire) {
        if (quantiteAchetee <= 0) {
            throw new IllegalArgumentException("La quantité achetée doit être positive.");
        }
        // Recalcul depuis quantite × prixMoyenAchat plutôt que depuis
        // valeurTotaleInvestie stocké — évite qu'une désynchronisation
        // passée (import, edit manuel...) ne se propage indéfiniment.
        double valeurActuelle   = this.quantite * this.prixMoyenAchat;
        double nouvelleValeur   = valeurActuelle + (quantiteAchetee * prixUnitaire);
        int    nouvelleQuantite = this.quantite + quantiteAchetee;

        this.prixMoyenAchat       = nouvelleValeur / nouvelleQuantite;
        this.valeurTotaleInvestie = nouvelleValeur; // se re-synchronise au passage
        this.quantite             = nouvelleQuantite;
        this.derniereMaj          = LocalDateTime.now();
    }

    /**
     * Updates the position after a VENTE (sell).
     * Returns the gain/loss realised on this sale.
     *
     * gain = (prixVente - prixMoyenAchat) * quantiteVendue
     */
    public double appliquerVente(int quantiteVendue, double prixVente) {
        double gain = (prixVente - this.prixMoyenAchat) * quantiteVendue;
        this.valeurTotaleInvestie -= this.prixMoyenAchat * quantiteVendue;
        this.quantite             -= quantiteVendue;
        if (this.quantite == 0) {
            this.prixMoyenAchat       = 0.0;
            this.valeurTotaleInvestie = 0.0;
        }
        this.derniereMaj = LocalDateTime.now();
        return gain;
    }

    /**
     * Calculates the current market value of the position.
     */
    public double getValeurMarcheActuelle(double prixActuel) {
        return this.quantite * prixActuel;
    }

    /**
     * Calculates the unrealised gain/loss at a given market price.
     * (Plus-value latente)
     */
    public double getPlusValueLatente(double prixActuel) {
        return (prixActuel - this.prixMoyenAchat) * this.quantite;
    }

    // -------------------------
    // Getters & Setters
    // -------------------------

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public int getActionId() { return actionId; }
    public void setActionId(int actionId) { this.actionId = actionId; }

    public Action getAction() { return action; }
    public void setAction(Action action) {
        this.action   = action;
        this.actionId = action.getId();
    }

    public int getQuantite() { return quantite; }
    public void setQuantite(int quantite) { this.quantite = quantite; }

    public double getPrixMoyenAchat() { return prixMoyenAchat; }
    public void setPrixMoyenAchat(double prixMoyenAchat) { this.prixMoyenAchat = prixMoyenAchat; }

    public double getValeurTotaleInvestie() { return valeurTotaleInvestie; }
    public void setValeurTotaleInvestie(double valeurTotaleInvestie) { this.valeurTotaleInvestie = valeurTotaleInvestie; }

    public LocalDateTime getDerniereMaj() { return derniereMaj; }
    public void setDerniereMaj(LocalDateTime derniereMaj) { this.derniereMaj = derniereMaj; }


    public double getProvisionAnneePrecedente() { return provisionAnneePrecedente; }
    public void setProvisionAnneePrecedente(double v) { this.provisionAnneePrecedente = v; }
    // -------------------------
    // toString
    // -------------------------

    @Override
    public String toString() {
        return "Portefeuille{" +
                "id=" + id +
                ", actionId=" + actionId +
                ", quantite=" + quantite +
                ", prixMoyenAchat=" + prixMoyenAchat +
                ", valeurTotaleInvestie=" + valeurTotaleInvestie +
                '}';
    }
}