package com.pps.parapente.model;

/**
 * Sponsor affiché sur l'écran de connexion
 */
public class Sponsor {

    private final String nom;
    /** Nom du fichier image, vide si le sponsor n'a pas de logo */
    private final String logo;

    public Sponsor(String nom, String logo) {
        this.nom = nom == null ? "" : nom.trim();
        this.logo = logo == null ? "" : logo.trim();
    }

    public String getNom() { return nom; }

    public String getLogo() { return logo; }

    public boolean aUnLogo() { return !logo.isEmpty(); }

    @Override
    public String toString() { return nom; }
}
