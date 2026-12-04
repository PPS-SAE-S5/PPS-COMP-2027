package com.pps.parapente.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class PiloteTest {

    @Test
    @DisplayName("Valeurs par défaut : catégorie POMPIER, rien d'autre renseigné")
    void valeursParDefaut() {
        Pilote p = new Pilote();

        assertEquals(Categorie.POMPIER, p.getCategorie());
        assertNull(p.getNumeroPilote());
        assertNull(p.getPoids());
        assertNull(p.getGenre());
    }

    @Test
    @DisplayName("setCategorie(null) retombe sur POMPIER")
    void categorieNull() {
        Pilote p = new Pilote();
        p.setCategorie(Categorie.OPEN);

        p.setCategorie(null);

        assertEquals(Categorie.POMPIER, p.getCategorie());
    }

    @Test
    @DisplayName("Âge : année en cours - année de naissance ; 0 si inconnue")
    void age() {
        Pilote p = new Pilote();
        assertEquals(0, p.getAge());

        p.setAnneeNaissance(1990);
        assertEquals(LocalDateTime.now().getYear() - 1990, p.getAge());
    }

    @Test
    @DisplayName("Nom complet : prénom puis nom ; une partie absente ne produit pas « null »")
    void nomComplet() {
        Pilote p = new Pilote();
        p.setPrenom("Jean");
        p.setNom("Dupont");
        assertEquals("Jean Dupont", p.getNomComplet());

        p.setPrenom(null);
        assertEquals("Dupont", p.getNomComplet().trim());
        assertFalse(p.getNomComplet().contains("null"));
    }

    @Test
    @DisplayName("toString : nom complet + numéro de licence s'il existe")
    void toStringAvecLicence() {
        Pilote p = new Pilote();
        p.setPrenom("Jean");
        p.setNom("Dupont");

        assertEquals("Jean Dupont", p.toString());

        p.setNumeroLicence("   ");
        assertEquals("Jean Dupont", p.toString());

        p.setNumeroLicence("LIC-001");
        assertEquals("Jean Dupont (n°LIC-001)", p.toString());
    }
}