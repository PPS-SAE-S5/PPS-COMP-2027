package com.pps.parapente.service;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pps.parapente.model.Role;
import com.pps.parapente.sync.SourceComptesDistants;
import com.pps.parapente.util.SecuriteUtil;

@DisplayName("CreationCompteService — création d'un compte (local + vérification en ligne)")
class CreationCompteServiceTest {

    private FauxUtilisateurDAO dao;
    private FausseSource enLigne;

    @BeforeEach
    void preparer() {
        dao = new FauxUtilisateurDAO();
        enLigne = new FausseSource();
    }

    private CreationCompteService service(boolean configure) {
        return new CreationCompteService(dao, () -> configure ? Optional.<SourceComptesDistants>of(enLigne) : Optional.empty());
    }

    @Test
    @DisplayName("CC-U01 : création réussie, mot de passe haché et identifiant sans espaces")
    void creation_ok() throws Exception {
        var r = service(true).creer("  marie  ", "secret123", Role.BENEVOLE);

        assertEquals(CreationCompteService.Etat.CREE, r.getEtat());
        assertEquals(1, dao.crees.size());
        assertEquals("marie", dao.crees.get(0).getIdentifiant());
        assertEquals(Role.BENEVOLE, dao.crees.get(0).getRole());
        assertNotEquals("secret123", dao.crees.get(0).getMotDePasseHache());
        assertEquals(SecuriteUtil.hacher("secret123"), dao.crees.get(0).getMotDePasseHache());
        assertTrue(r.getMessage().contains("Envoyez-le en ligne"));
    }

    @Test
    @DisplayName("CC-U02 : identifiant déjà présent en local (casse ignorée) → refusé sans appeler la base en ligne")
    void deja_local() throws Exception {
        dao.avecExistant("Marie");
        enLigne.panne = new RuntimeException("ne doit pas être appelé");

        var r = service(true).creer("marie", "x", Role.PILOTE);

        assertEquals(CreationCompteService.Etat.IDENTIFIANT_PRIS, r.getEtat());
        assertTrue(dao.crees.isEmpty());
    }

    @Test
    @DisplayName("CC-U03 : identifiant déjà présent en ligne (casse ignorée) → refusé")
    void deja_en_ligne() throws Exception {
        enLigne.avec("MARIE");

        var r = service(true).creer("marie", "x", Role.PILOTE);

        assertEquals(CreationCompteService.Etat.IDENTIFIANT_PRIS, r.getEtat());
        assertTrue(r.getMessage().contains("base en ligne"));
        assertTrue(dao.crees.isEmpty());
    }

    @Test
    @DisplayName("CC-U04 : base en ligne injoignable → HORS_LIGNE, rien n'est créé")
    void hors_ligne() throws Exception {
        enLigne.panne = new java.net.ConnectException("refusé");

        var r = service(true).creer("marie", "x", Role.PILOTE);

        assertEquals(CreationCompteService.Etat.HORS_LIGNE, r.getEtat());
        assertTrue(r.getMessage().contains("connexion Internet"));
        assertTrue(dao.crees.isEmpty());
    }

    @Test
    @DisplayName("CC-U05 : synchronisation non configurée → compte créé en local uniquement")
    void non_configure() throws Exception {
        var r = service(false).creer("marie", "x", Role.PILOTE);

        assertEquals(CreationCompteService.Etat.CREE, r.getEtat());
        assertTrue(r.getMessage().contains("non configurée"));
        assertEquals(1, dao.crees.size());
    }

    @Test
    @DisplayName("CC-U06 : erreur de base locale → SQLException propagée")
    void erreur_base() {
        dao.echecSurCreer = true;
        assertThrows(java.sql.SQLException.class, () -> service(false).creer("marie", "x", Role.PILOTE));
    }
}
