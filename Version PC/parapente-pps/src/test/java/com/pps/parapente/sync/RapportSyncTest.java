package com.pps.parapente.sync;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RapportSyncTest {

    @Test
    @DisplayName("ajouterAvertissement : le premier est enregistré tel quel, les suivants à la ligne")
    void avertissements() {
        RapportSync r = new RapportSync();
        assertNull(r.avertissement);

        r.ajouterAvertissement("premier");
        assertEquals("premier", r.avertissement);

        r.ajouterAvertissement("second");
        assertEquals("premier\nsecond", r.avertissement);
    }

    @Test
    @DisplayName("ajouterAvertissement : un avertissement existant vide est remplacé")
    void avertissementVideRemplace() {
        RapportSync r = new RapportSync();
        r.avertissement = "   ";

        r.ajouterAvertissement("réel");

        assertEquals("réel", r.avertissement);
    }

    @Test
    @DisplayName("resume : les compteurs reçus / envoyés apparaissent pour chaque type de données")
    void resume_compteurs() {
        RapportSync r = new RapportSync();
        r.utilisateursEnvoyes = 2;
        r.pilotesRecus = 3;
        r.pilotesEnvoyes = 4;
        r.epreuvesRecues = 5;
        r.epreuvesEnvoyees = 6;
        r.inscriptionsRecues = 7;
        r.inscriptionsEnvoyees = 8;
        r.planningRecu = 9;
        r.planningEnvoye = 10;
        r.resultatsRecus = 11;
        r.resultatsEnvoyes = 12;
        r.historiqueRecu = 13;
        r.historiqueEnvoye = 14;

        String texte = r.resume();

        // Les comptes ne sont plus reçus par la synchronisation : seulement envoyés
        assertTrue(texte.contains("Comptes utilisateurs : 2 envoyés"));
        assertTrue(texte.contains("Pilotes : 3 reçus, 4 envoyés"));
        assertTrue(texte.contains("Épreuves (+ variables/barèmes) : 5 reçues, 6 envoyées"));
        assertTrue(texte.contains("Inscriptions : 7 reçues, 8 envoyées"));
        assertTrue(texte.contains("Planning (journées + ateliers) : 9 reçus, 10 envoyés"));
        assertTrue(texte.contains("Résultats : 11 reçus, 12 envoyés"));
        assertTrue(texte.contains("Historique des points : 13 lignes reçues, 14 envoyées"));
    }

    @Test
    @DisplayName("resume : sans suppression ni avertissement, ni section « Suppressions » ni « ⚠ »")
    void resume_sansSuppression() {
        String texte = new RapportSync().resume();

        assertFalse(texte.contains("Suppressions"));
        assertFalse(texte.contains("⚠"));
    }

    @Test
    @DisplayName("resume : une seule suppression déclenche la section avec tous les compteurs")
    void resume_avecSuppression() {
        RapportSync r = new RapportSync();
        r.pilotesSupprimes = 2;
        r.epreuvesSupprimees = 1;
        r.inscriptionsSupprimees = 3;
        r.resultatsSupprimes = 4;
        r.planningSupprime = 6;

        String texte = r.resume();

        assertTrue(texte.contains("Suppressions"));
        // Aucun compte n'est supprimé par une synchronisation : pas de compteur "Comptes"
        assertTrue(texte.contains("Pilotes : 2, Épreuves : 1, Inscriptions : 3, Résultats : 4, Journées/ateliers : 6"));
        assertFalse(texte.contains("Comptes :"));
    }

    @Test
    @DisplayName("resume : seul le planning supprimé suffit à afficher la section")
    void resume_planningSeul() {
        RapportSync r = new RapportSync();
        r.planningSupprime = 1;

        assertTrue(r.resume().contains("Suppressions"));
    }

    @Test
    @DisplayName("resume : l'avertissement est ajouté à la fin, précédé de « ⚠ »")
    void resume_avertissement() {
        RapportSync r = new RapportSync();
        r.ajouterAvertissement("Suppression refusée par Supabase");

        String texte = r.resume();

        assertTrue(texte.endsWith("⚠ Suppression refusée par Supabase"));
    }
}