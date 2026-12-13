package com.pps.parapente.service;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pps.parapente.model.Role;
import com.pps.parapente.model.Utilisateur;
import com.pps.parapente.sync.SourceComptesDistants;

@DisplayName("SuppressionCompteService — suppression d'un compte (en ligne puis local)")
class SuppressionCompteServiceTest {

    private FauxUtilisateurDAO dao;
    private FausseSource enLigne;

    @BeforeEach
    void preparer() {
        dao = new FauxUtilisateurDAO();
        enLigne = new FausseSource();
    }

    private SuppressionCompteService service(boolean configure) {
        return new SuppressionCompteService(dao, () -> configure ? Optional.<SourceComptesDistants>of(enLigne) : Optional.empty());
    }

    private Utilisateur compte(int id, String identifiant) {
        Utilisateur u = new Utilisateur(identifiant, "h", Role.PILOTE);
        u.setId(id);
        return u;
    }

    @Test
    @DisplayName("SC-U01 : suppression en ligne puis en local")
    void partout() throws Exception {
        enLigne.avec("marie");

        var r = service(true).supprimer(compte(7, "marie"));

        assertEquals(SuppressionCompteService.Etat.SUPPRIME_PARTOUT, r.getEtat());
        assertEquals(java.util.List.of("marie"), enLigne.supprimes);
        assertEquals(java.util.List.of(7), dao.supprimes);
    }

    @Test
    @DisplayName("SC-U02 : panne réseau → ECHEC_EN_LIGNE et le compte local est conservé")
    void echec_en_ligne() throws Exception {
        enLigne.panne = new java.net.ConnectException("refusé");

        var r = service(true).supprimer(compte(7, "marie"));

        assertEquals(SuppressionCompteService.Etat.ECHEC_EN_LIGNE, r.getEtat());
        assertTrue(dao.supprimes.isEmpty(), "le compte local ne doit pas être supprimé");
    }

    @Test
    @DisplayName("SC-U03 : synchronisation non configurée → suppression locale seulement")
    void local_seulement() throws Exception {
        var r = service(false).supprimer(compte(7, "marie"));

        assertEquals(SuppressionCompteService.Etat.SUPPRIME_ICI, r.getEtat());
        assertEquals(java.util.List.of(7), dao.supprimes);
    }

    @Test
    @DisplayName("SC-U04 : le compte invité ne peut jamais être supprimé (casse et espaces ignorés)")
    void invite_protege() {
        assertThrows(IllegalArgumentException.class, () -> service(false).supprimer(compte(1, "Invité")));
        assertThrows(IllegalArgumentException.class, () -> service(true).supprimer(compte(1, " invité ")));
        assertTrue(dao.supprimes.isEmpty());
    }

    @Test
    @DisplayName("SC-U05 : SourceComptesDistants.supprimer par défaut → UnsupportedOperationException")
    void supprimer_par_defaut() {
        SourceComptesDistants minimale = new SourceComptesDistants() {
            @Override public java.util.List<com.pps.parapente.sync.CompteDistant> lister() { return java.util.List.of(); }
            @Override public Optional<com.pps.parapente.sync.CompteDistant> trouver(String id) { return Optional.empty(); }
        };
        assertThrows(UnsupportedOperationException.class, () -> minimale.supprimer("x"));
        assertDoesNotThrow(() -> assertFalse(minimale.existe("x")));
    }
}
