package com.pps.parapente.util;

import com.pps.parapente.model.Sponsor;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Liste des sponsors
 *
 * 1. Si sponsors.csv existe dans le dossier de données, c'est lui qui compte (vide : aucun sponsor)
 * 2. Sinon, la liste livrée dans le .jar est utilisée (même règle que la version mobile)
 */
public final class SponsorConfig {

    public static final Path FICHIER = DossierDonnees.fichier("sponsors.csv");
    public static final Path DOSSIER_LOGOS = DossierDonnees.fichier("sponsors");

    /** Logos livrés dans le .jar, utilisés quand le dossier sponsors/ des données ne contient pas le fichier */
    private static final String RESSOURCES_LOGOS = "/com/pps/parapente/sponsors/";

    /** Liste livrée dans le .jar, utilisée quand le dossier de données n'a pas de sponsors.csv */
    private static final String LISTE_LIVREE = RESSOURCES_LOGOS + "sponsors.csv";

    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");

    private SponsorConfig() {}

    /** Sponsors */
    public static List<Sponsor> charger() {
        return Files.exists(FICHIER) ? charger(FICHIER) : chargerListeLivree();
    }

    /** Sponsors livrés avec l'application */
    static List<Sponsor> chargerListeLivree() {
        try (InputStream flux = SponsorConfig.class.getResourceAsStream(LISTE_LIVREE)) {
            if (flux == null) return new ArrayList<>();
            return analyser(new String(flux.readAllBytes(), StandardCharsets.UTF_8).lines().toList());
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    /** Lit le fichier donné et si fichier absent alors ça veut dire aucun sponsor */
    static List<Sponsor> charger(Path fichier) {
        try {
            if (!Files.exists(fichier)) return new ArrayList<>();
            return analyser(lireLignes(fichier));
        } catch (IOException | RuntimeException e) {
            return new ArrayList<>();
        }
    }

    /** check UTF-8 puis Windows-1252 */
    private static List<String> lireLignes(Path fichier) throws IOException {
        try {
            return Files.readAllLines(fichier, StandardCharsets.UTF_8);
        } catch (CharacterCodingException e) {
            return Files.readAllLines(fichier, WINDOWS_1252);
        }
    }

    /** Analyse des lignes du CSV */
    static List<Sponsor> analyser(List<String> lignes) {
        List<Sponsor> sponsors = new ArrayList<>();
        if (lignes == null) return sponsors;
        for (String brute : lignes) {
            if (brute == null) continue;
            String ligne = brute.replace("﻿", "").trim();   // BOM ajouté par Excel
            if (ligne.isEmpty() || ligne.startsWith("#")) continue;

            int separateur = ligne.indexOf(';');
            if (separateur < 0) separateur = ligne.indexOf(',');
            String nom = separateur < 0 ? ligne : ligne.substring(0, separateur);
            String logo = separateur < 0 ? "" : ligne.substring(separateur + 1);
            int finLogo = logo.indexOf(';');                     // colonnes en trop ignorées
            if (finLogo >= 0) logo = logo.substring(0, finLogo);

            nom = sansGuillemets(nom);
            logo = sansGuillemets(logo);
            if (nom.isEmpty() || estEnTete(nom, logo)) continue;
            sponsors.add(new Sponsor(nom, logo));
        }
        return sponsors;
    }

    private static boolean estEnTete(String nom, String logo) {
        return nom.equalsIgnoreCase("nom") && (logo.isEmpty() || logo.equalsIgnoreCase("logo"));
    }

    private static String sansGuillemets(String valeur) {
        String v = valeur.trim();
        if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) {
            v = v.substring(1, v.length() - 1).replace("\"\"", "\"").trim();
        }
        return v;
    }

    /** Adresse du logo du sponsor */
    public static Optional<String> trouverLogo(Sponsor sponsor) {
        return trouverLogo(sponsor, DOSSIER_LOGOS);
    }

    static Optional<String> trouverLogo(Sponsor sponsor, Path dossierLogos) {
        if (sponsor == null || !sponsor.aUnLogo()) return Optional.empty();
        try {
            Path fichier = dossierLogos.resolve(sponsor.getLogo());
            if (Files.isRegularFile(fichier)) return Optional.of(fichier.toUri().toString());

            String nomSimple = fichier.getFileName().toString();
            URL ressource = SponsorConfig.class.getResource(RESSOURCES_LOGOS + nomSimple);
            return ressource == null ? Optional.empty() : Optional.of(ressource.toExternalForm());
        } catch (RuntimeException e) {
            return Optional.empty();   // nom de fichier invalide pour le système
        }
    }
}
