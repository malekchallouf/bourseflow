package Entities;

import java.time.LocalDateTime;

public class Utilisateur {

    private int id;
    private String nomUtilisateur;
    private String motDePasseHash;
    private String nom;
    private String prenom;
    private String role;
    private boolean actif;
    private LocalDateTime derniereConnexion;
    private LocalDateTime dateCreation;

    // -------------------------
    // Constructors
    // -------------------------

    public Utilisateur() {}

    public Utilisateur(String nomUtilisateur, String motDePasseHash,
                       String nom, String prenom, String role) {
        this.nomUtilisateur   = nomUtilisateur;
        this.motDePasseHash   = motDePasseHash;
        this.nom              = nom;
        this.prenom           = prenom;
        this.role             = role;
        this.actif            = true;
        this.dateCreation     = LocalDateTime.now();
    }

    // Full constructor (used when loading from DB)
    public Utilisateur(int id, String nomUtilisateur, String motDePasseHash,
                       String nom, String prenom, String role,
                       boolean actif, LocalDateTime derniereConnexion,
                       LocalDateTime dateCreation) {
        this.id                 = id;
        this.nomUtilisateur     = nomUtilisateur;
        this.motDePasseHash     = motDePasseHash;
        this.nom                = nom;
        this.prenom             = prenom;
        this.role               = role;
        this.actif              = actif;
        this.derniereConnexion  = derniereConnexion;
        this.dateCreation       = dateCreation;
    }

    // -------------------------
    // Getters & Setters
    // -------------------------

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getNomUtilisateur() { return nomUtilisateur; }
    public void setNomUtilisateur(String nomUtilisateur) { this.nomUtilisateur = nomUtilisateur; }

    public String getMotDePasseHash() { return motDePasseHash; }
    public void setMotDePasseHash(String motDePasseHash) { this.motDePasseHash = motDePasseHash; }

    public String getNom() { return nom; }
    public void setNom(String nom) { this.nom = nom; }

    public String getPrenom() { return prenom; }
    public void setPrenom(String prenom) { this.prenom = prenom; }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }

    public boolean isActif() { return actif; }
    public void setActif(boolean actif) { this.actif = actif; }

    public LocalDateTime getDerniereConnexion() { return derniereConnexion; }
    public void setDerniereConnexion(LocalDateTime derniereConnexion) { this.derniereConnexion = derniereConnexion; }

    public LocalDateTime getDateCreation() { return dateCreation; }
    public void setDateCreation(LocalDateTime dateCreation) { this.dateCreation = dateCreation; }

    // -------------------------
    // Helpers
    // -------------------------

    public String getNomComplet() {
        return prenom + " " + nom;
    }

    @Override
    public String toString() {
        return "Utilisateur{" +
                "id=" + id +
                ", nomUtilisateur='" + nomUtilisateur + '\'' +
                ", nomComplet='" + getNomComplet() + '\'' +
                ", role='" + role + '\'' +
                ", actif=" + actif +
                '}';
    }
}