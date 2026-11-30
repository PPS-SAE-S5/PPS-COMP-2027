package com.pps.parapente.dao;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pps.parapente.model.Categorie;
import com.pps.parapente.model.Creneau;
import com.pps.parapente.model.FiltreCategorie;
import com.pps.parapente.model.FiltreGenre;
import com.pps.parapente.model.Pilote;
import com.pps.parapente.model.Role;
import com.pps.parapente.model.TypeActionPoints;

import static org.junit.jupiter.api.Assertions.*;

/** Tests des énumérations du modèle : lecture des codes de la base, libellés et filtres de classement. */
class EnumsModelTest {

    private Pilote pilote(String genre, Categorie categorie) {
        Pilote p = new Pilote();
        p.setGenre(genre);
        p.setCategorie(categorie);
        return p;
    }

    // ---------- Categorie ----------

    @Test
    @DisplayName("Categorie.depuisCode : OPEN reconnu sans tenir compte de la casse ni des espaces")
    void categorie_open() {
        assertEquals(Categorie.OPEN, Categorie.depuisCode("OPEN"));
        assertEquals(Categorie.OPEN, Categorie.depuisCode(" open "));
    }

    @Test
    @DisplayName("Categorie.depuisCode : null, vide ou inconnu => POMPIER")
    void categorie_parDefaut() {
        assertEquals(Categorie.POMPIER, Categorie.depuisCode(null));
        assertEquals(Categorie.POMPIER, Categorie.depuisCode(""));
        assertEquals(Categorie.POMPIER, Categorie.depuisCode("POMPIER"));
        assertEquals(Categorie.POMPIER, Categorie.depuisCode("autre"));
    }

    @Test
    @DisplayName("Categorie : libellés et toString")
    void categorie_libelles() {
        assertEquals("Pompier", Categorie.POMPIER.getLibelle());
        assertEquals("Open", Categorie.OPEN.toString());
    }

    // ---------- TypeActionPoints ----------

    @Test
    @DisplayName("TypeActionPoints.depuisCode : chaque nom est retrouvé, casse et espaces ignorés")
    void typeAction_codes() {
        for (TypeActionPoints t : TypeActionPoints.values()) {
            assertEquals(t, TypeActionPoints.depuisCode(t.name()));
        }
        assertEquals(TypeActionPoints.SUPPRESSION, TypeActionPoints.depuisCode("  suppression "));
    }

    @Test
    @DisplayName("TypeActionPoints.depuisCode : null ou inconnu => MODIFICATION")
    void typeAction_parDefaut() {
        assertEquals(TypeActionPoints.MODIFICATION, TypeActionPoints.depuisCode(null));
        assertEquals(TypeActionPoints.MODIFICATION, TypeActionPoints.depuisCode("???"));
    }

    @Test
    @DisplayName("TypeActionPoints : libellés affichés")
    void typeAction_libelles() {
        assertEquals("Recalcul du barème", TypeActionPoints.RECALCUL_BAREME.getLibelle());
        assertEquals("Disqualification", TypeActionPoints.DISQUALIFICATION.toString());
    }

    // ---------- FiltreGenre ----------

    @Test
    @DisplayName("FiltreGenre.GENERAL : accepte tout le monde, même sans genre ou sans pilote")
    void filtreGenre_general() {
        assertTrue(FiltreGenre.GENERAL.accepte(pilote("Homme", Categorie.POMPIER)));
        assertTrue(FiltreGenre.GENERAL.accepte(pilote(null, Categorie.POMPIER)));
        assertTrue(FiltreGenre.GENERAL.accepte(null));
    }

    @Test
    @DisplayName("FiltreGenre.HOMMES / FEMMES : comparaison sans casse ni espaces")
    void filtreGenre_hommesFemmes() {
        assertTrue(FiltreGenre.HOMMES.accepte(pilote("Homme", Categorie.POMPIER)));
        assertTrue(FiltreGenre.HOMMES.accepte(pilote(" homme ", Categorie.POMPIER)));
        assertFalse(FiltreGenre.HOMMES.accepte(pilote("Femme", Categorie.POMPIER)));
        assertTrue(FiltreGenre.FEMMES.accepte(pilote("FEMME", Categorie.POMPIER)));
        assertFalse(FiltreGenre.FEMMES.accepte(pilote("Homme", Categorie.POMPIER)));
    }

    @Test
    @DisplayName("FiltreGenre.HOMMES / FEMMES : pilote null ou sans genre refusé")
    void filtreGenre_sansGenre() {
        assertFalse(FiltreGenre.HOMMES.accepte(pilote(null, Categorie.POMPIER)));
        assertFalse(FiltreGenre.FEMMES.accepte(null));
    }

    @Test
    @DisplayName("FiltreGenre : toString = libellé")
    void filtreGenre_libelle() {
        assertEquals("Hommes", FiltreGenre.HOMMES.toString());
        assertEquals("Général (hommes + femmes)", FiltreGenre.GENERAL.getLibelle());
    }

    // ---------- FiltreCategorie ----------

    @Test
    @DisplayName("FiltreCategorie.TOUTES : accepte tout, y compris null")
    void filtreCategorie_toutes() {
        assertTrue(FiltreCategorie.TOUTES.accepte(pilote(null, Categorie.OPEN)));
        assertTrue(FiltreCategorie.TOUTES.accepte(pilote(null, Categorie.POMPIER)));
        assertTrue(FiltreCategorie.TOUTES.accepte(null));
    }

    @Test
    @DisplayName("FiltreCategorie.POMPIER / OPEN : ne garde que leur catégorie, refuse null")
    void filtreCategorie_pompierOpen() {
        assertTrue(FiltreCategorie.POMPIER.accepte(pilote(null, Categorie.POMPIER)));
        assertFalse(FiltreCategorie.POMPIER.accepte(pilote(null, Categorie.OPEN)));
        assertFalse(FiltreCategorie.POMPIER.accepte(null));
        assertTrue(FiltreCategorie.OPEN.accepte(pilote(null, Categorie.OPEN)));
        assertFalse(FiltreCategorie.OPEN.accepte(pilote(null, Categorie.POMPIER)));
        assertFalse(FiltreCategorie.OPEN.accepte(null));
    }

    // ---------- Role / Creneau ----------

    @Test
    @DisplayName("Role et Creneau : libellés affichés")
    void libellesRoleEtCreneau() {
        assertEquals("Responsable de l'épreuve", Role.RESPONSABLE_EPREUVE.getLibelle());
        assertEquals("Comité des pilotes", Role.COMITE_PILOTES.toString());
        assertEquals("Après-midi", Creneau.APRES_MIDI.getLibelle());
        assertEquals("Matin", Creneau.MATIN.toString());
    }
}