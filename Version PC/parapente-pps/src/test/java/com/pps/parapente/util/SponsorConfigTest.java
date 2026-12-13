package com.pps.parapente.util;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.pps.parapente.model.Sponsor;

@DisplayName("SponsorConfig — lecture du fichier sponsors.csv")
class SponsorConfigTest {

    @TempDir
    Path dossier;

    @Test
    @DisplayName("SPO-U01 : nom;logo, séparateur virgule, nom seul")
    void formats() {
        List<Sponsor> s = SponsorConfig.analyser(List.of("Acme;acme.png", "Beta,beta.png", "Gamma"));
        assertEquals(3, s.size());
        assertEquals("Acme", s.get(0).getNom());
        assertEquals("acme.png", s.get(0).getLogo());
        assertEquals("beta.png", s.get(1).getLogo());
        assertFalse(s.get(2).aUnLogo());
    }

    @Test
    @DisplayName("SPO-U02 : lignes vides, commentaires, en-tête et BOM ignorés")
    void lignes_ignorees() {
        List<Sponsor> s = SponsorConfig.analyser(List.of("﻿nom;logo", "", "   ", "# commentaire", "Acme;a.png"));
        assertEquals(1, s.size());
        assertEquals("Acme", s.get(0).getNom());
    }

    @Test
    @DisplayName("SPO-U03 : guillemets retirés, colonnes en trop ignorées")
    void guillemets_et_colonnes() {
        List<Sponsor> s = SponsorConfig.analyser(List.of("\"Acme \"\"Pro\"\"\";\"a.png\";autre;encore"));
        assertEquals("Acme \"Pro\"", s.get(0).getNom());
        assertEquals("a.png", s.get(0).getLogo());
    }

    @Test
    @DisplayName("SPO-U04 : liste nulle → liste vide")
    void liste_nulle() {
        assertTrue(SponsorConfig.analyser(null).isEmpty());
    }

    @Test
    @DisplayName("SPO-U05 : fichier absent → aucun sponsor")
    void fichier_absent() {
        assertTrue(SponsorConfig.charger(dossier.resolve("absent.csv")).isEmpty());
    }

    @Test
    @DisplayName("SPO-U06 : fichier UTF-8 lu avec ses accents")
    void fichier_utf8() throws Exception {
        Path f = dossier.resolve("s.csv");
        Files.writeString(f, "Société Générale;sg.png\n");
        assertEquals("Société Générale", SponsorConfig.charger(f).get(0).getNom());
    }

    @Test
    @DisplayName("SPO-U07 : fichier Windows-1252 (Excel) lu avec ses accents")
    void fichier_windows1252() throws Exception {
        Path f = dossier.resolve("s.csv");
        Files.write(f, "Crédit Agricole;ca.png\n".getBytes(Charset.forName("windows-1252")));
        assertEquals("Crédit Agricole", SponsorConfig.charger(f).get(0).getNom());
    }

    @Test
    @DisplayName("SPO-U08 : trouverLogo — fichier présent, absent, sponsor sans logo ou nul")
    void trouver_logo() throws Exception {
        Files.writeString(dossier.resolve("a.png"), "x");
        Optional<String> trouve = SponsorConfig.trouverLogo(new Sponsor("A", "a.png"), dossier);
        assertTrue(trouve.isPresent());
        assertTrue(trouve.get().startsWith("file:"));
        assertTrue(SponsorConfig.trouverLogo(new Sponsor("B", "inexistant-xyz.png"), dossier).isEmpty());
        assertTrue(SponsorConfig.trouverLogo(new Sponsor("C", ""), dossier).isEmpty());
        assertTrue(SponsorConfig.trouverLogo(null, dossier).isEmpty());
    }
}
