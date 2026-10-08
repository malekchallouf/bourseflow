package Entities;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Snapshot du PMA et de la quantite d'une position au 31/12 d'une annee.
 * Une ligne par (action, annee) — contrainte unique en base.
 *
 * Necessaire pour calculer correctement la provision pour moins-value :
 * le PMA courant change a chaque achat/vente, donc on ne peut pas s'y
 * fier pour reconstruire l'etat exact d'une position a une date passee.
 */
public class PmaHistorique {

    private int           id;
    private int            actionId;
    private Action          action;
    private int             annee;
    private double          pma;
    private int             quantite;
    private LocalDate      dateSnapshot;
    private LocalDateTime  createdAt;

    public PmaHistorique() {}

    public PmaHistorique(int actionId, int annee, double pma,
                         int quantite, LocalDate dateSnapshot) {
        this.actionId     = actionId;
        this.annee        = annee;
        this.pma          = pma;
        this.quantite     = quantite;
        this.dateSnapshot = dateSnapshot;
    }

    public PmaHistorique(int id, int actionId, int annee, double pma,
                         int quantite, LocalDate dateSnapshot, LocalDateTime createdAt) {
        this.id            = id;
        this.actionId      = actionId;
        this.annee         = annee;
        this.pma           = pma;
        this.quantite      = quantite;
        this.dateSnapshot  = dateSnapshot;
        this.createdAt     = createdAt;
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

    public int getAnnee() { return annee; }
    public void setAnnee(int annee) { this.annee = annee; }

    public double getPma() { return pma; }
    public void setPma(double pma) { this.pma = pma; }

    public int getQuantite() { return quantite; }
    public void setQuantite(int quantite) { this.quantite = quantite; }

    public LocalDate getDateSnapshot() { return dateSnapshot; }
    public void setDateSnapshot(LocalDate dateSnapshot) { this.dateSnapshot = dateSnapshot; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    @Override
    public String toString() {
        return "PmaHistorique{" +
                "actionId=" + actionId +
                ", annee=" + annee +
                ", pma=" + pma +
                ", quantite=" + quantite +
                '}';
    }
}