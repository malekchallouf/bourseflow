package Entities;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Snapshot quotidien de la valeur du Tunindex — capture chaque jour
 * ouvre en meme temps que cours_historique, pour permettre la courbe
 * de comparaison Portefeuille vs Tunindex sur le dashboard.
 */
public class IndiceHistorique {

    private int           id;
    private LocalDate     dateCours;
    private double         valeur;
    private LocalDateTime createdAt;

    public IndiceHistorique() {}

    public IndiceHistorique(LocalDate dateCours, double valeur) {
        this.dateCours = dateCours;
        this.valeur    = valeur;
    }

    public IndiceHistorique(int id, LocalDate dateCours, double valeur, LocalDateTime createdAt) {
        this.id        = id;
        this.dateCours = dateCours;
        this.valeur    = valeur;
        this.createdAt = createdAt;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public LocalDate getDateCours() { return dateCours; }
    public void setDateCours(LocalDate dateCours) { this.dateCours = dateCours; }

    public double getValeur() { return valeur; }
    public void setValeur(double valeur) { this.valeur = valeur; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}