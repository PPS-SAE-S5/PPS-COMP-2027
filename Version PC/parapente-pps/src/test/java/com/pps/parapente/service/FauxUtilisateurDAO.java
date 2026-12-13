package com.pps.parapente.service;

import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.pps.parapente.dao.UtilisateurDAO;
import com.pps.parapente.model.Role;
import com.pps.parapente.model.Utilisateur;

/**
 * Double de test de UtilisateurDAO gardé en mémoire : pas de base, pas de Mockito.
 * Sert aux tests des services de comptes (création, suppression, vérification).
 */
class FauxUtilisateurDAO extends UtilisateurDAO {

    final List<Utilisateur> crees = new ArrayList<>();
    final List<Integer> supprimes = new ArrayList<>();
    final List<String> creesEnLigne = new ArrayList<>();
    final List<Integer> misAJour = new ArrayList<>();
    final List<String> existants = new ArrayList<>();
    List<CompteLocal> aVerifier = new ArrayList<>();
    boolean echecSurCreer;

    FauxUtilisateurDAO avecExistant(String identifiant) {
        existants.add(identifiant);
        return this;
    }

    @Override
    public boolean existe(String identifiant) {
        return existants.stream().anyMatch(e -> e.toLowerCase(Locale.ROOT).equals(identifiant.trim().toLowerCase(Locale.ROOT)));
    }

    @Override
    public void creer(Utilisateur u) throws SQLException {
        if (echecSurCreer) throw new SQLException("échec simulé");
        crees.add(u);
        existants.add(u.getIdentifiant());
    }

    @Override
    public void supprimer(int id) {
        supprimes.add(id);
    }

    @Override
    public List<CompteLocal> listerPourVerification() {
        return aVerifier;
    }

    @Override
    public void creerDepuisEnLigne(String identifiant, String hache, Role role, boolean actif, Instant majLe) {
        creesEnLigne.add(identifiant);
        existants.add(identifiant);
    }

    @Override
    public void mettreAJourDepuisEnLigne(int id, String hache, Role role, boolean actif, Instant majLe) {
        misAJour.add(id);
    }
}
