package Entities;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Snapshot quotidien d'une position : cours du marche, quantite detenue
 * et PMA a une date donnee. Une ligne par (action, jour) — contrainte
 * unique en base.
 *
 * Le PMA est capture chaque jour (en plus du snapshot annuel de
 * pma_historique) pour permettre de reconstituer integralement le
 * portefeuille a n'importe quelle date cloturee, avec le P/L latent
 * tel qu'il etait ce jour-la.
 */
public class CoursHistorique {

    public enum Source { ILBOURSA, MANUEL }

    private int           id;
    private int            actionId;
    private Action          action;
    private LocalDate      dateCours;
    private double          cours;
    private int             quantite;
    private double          pma;
    private Source          source;
    private LocalDateTime  createdAt;

    public CoursHistorique() {}

    public CoursHistorique(int actionId, LocalDate dateCours, double cours,
                           int quantite, double pma, Source source) {
        this.actionId  = actionId;
        this.dateCours = dateCours;
        this.cours     = cours;
        this.quantite  = quantite;
        this.pma       = pma;
        this.source    = source;
    }

    public CoursHistorique(int id, int actionId, LocalDate dateCours,
                           double cours, int quantite, double pma,
                           Source source, LocalDateTime createdAt) {
        this.id        = id;
        this.actionId  = actionId;
        this.dateCours = dateCours;
        this.cours     = cours;
        this.quantite  = quantite;
        this.pma       = pma;
        this.source    = source;
        this.createdAt = createdAt;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public int getActionId() { return actionId; }
    public void setActionId(int actionId) { this.actionId = actionId; }

    public Action getAction() { return action; }
    public void setAction(Action action) {
        this.action   = action;
        this.actionId = action.getId();
    }

    public LocalDate getDateCours() { return dateCours; }
    public void setDateCours(LocalDate dateCours) { this.dateCours = dateCours; }

    public double getCours() { return cours; }
    public void setCours(double cours) { this.cours = cours; }

    public int getQuantite() { return quantite; }
    public void setQuantite(int quantite) { this.quantite = quantite; }

    public double getPma() { return pma; }
    public void setPma(double pma) { this.pma = pma; }

    public Source getSource() { return source; }
    public void setSource(Source source) { this.source = source; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    // ── Calculs derives ───────────────────────────────────────────────

    public double getValorisation()    { return quantite * cours; }
    public double getSoldeComptable()  { return quantite * pma; }
    public double getPlusValueLatente(){ return (cours - pma) * quantite; }

    public double getPlusValuePct() {
        double solde = getSoldeComptable();
        return solde > 0 ? (getPlusValueLatente() / solde) * 100 : 0;
    }

    @Override
    public String toString() {
        return "CoursHistorique{actionId=" + actionId + ", dateCours=" + dateCours
                + ", cours=" + cours + ", quantite=" + quantite + ", pma=" + pma + "}";
    }
}