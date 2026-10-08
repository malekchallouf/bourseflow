package Entities;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Représente un bulletin de dividende annoncé pour une action.
 * Saisi manuellement — date de détachement + montant par action.
 */
public class Dividende {

    private int            id;
    private int             actionId;
    private Action           action;   // joint, optionnel
    private LocalDate       dateDetachement;
    private LocalDate       dateReglement;
    private double           montantParAction;
    private String           note;
    private LocalDateTime   createdAt;

    public Dividende() {}

    public Dividende(int actionId, LocalDate dateDetachement, LocalDate dateReglement,
                     double montantParAction, String note) {
        this.actionId         = actionId;
        this.dateDetachement  = dateDetachement;
        this.dateReglement    = dateReglement;
        this.montantParAction = montantParAction;
        this.note             = note;
    }

    public Dividende(int id, int actionId, LocalDate dateDetachement, LocalDate dateReglement,
                     double montantParAction, String note, LocalDateTime createdAt) {
        this.id                = id;
        this.actionId          = actionId;
        this.dateDetachement   = dateDetachement;
        this.dateReglement     = dateReglement;
        this.montantParAction  = montantParAction;
        this.note              = note;
        this.createdAt         = createdAt;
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

    public LocalDate getDateDetachement() { return dateDetachement; }
    public void setDateDetachement(LocalDate dateDetachement) { this.dateDetachement = dateDetachement; }
    public LocalDate getDateReglement() { return dateReglement; }
    public void setDateReglement(LocalDate dateReglement) { this.dateReglement = dateReglement; }

    public double getMontantParAction() { return montantParAction; }
    public void setMontantParAction(double montantParAction) { this.montantParAction = montantParAction; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    @Override
    public String toString() {
        return "Dividende{" +
                "actionId=" + actionId +
                ", dateDetachement=" + dateDetachement +
                ", dateReglement=" + dateReglement +
                ", montantParAction=" + montantParAction +
                '}';
    }
}