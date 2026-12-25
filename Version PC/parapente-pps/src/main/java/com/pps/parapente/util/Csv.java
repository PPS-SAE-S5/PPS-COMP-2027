package com.pps.parapente.util;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Lecture de fichiers CSV (Google Sheets, Excel, LibreOffice), sans bibliothèque externe. */
public final class Csv {

    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");
    private static final long TAILLE_MAX = 20_000_000;

    private Csv() {}

    /**
     * Lit un fichier CSV
     * Le séparateur ( ; , ou tabulation) est détecté sur la première ligne
     *
     * @throws IllegalArgumentException si un guillemet n'est jamais refermé
     */
    public static List<List<String>> lire(Path fichier) throws IOException {
        if (Files.size(fichier) > TAILLE_MAX) throw new IOException("Fichier trop volumineux");
        String contenu;
        try {
            contenu = Files.readString(fichier, StandardCharsets.UTF_8);
        } catch (CharacterCodingException e) {
            contenu = Files.readString(fichier, WINDOWS_1252);
        }
        return analyser(contenu);
    }

    static List<List<String>> analyser(String contenu) {
        String texte = contenu.startsWith("\uFEFF") ? contenu.substring(1) : contenu;
        char separateur = separateur(texte);
        List<List<String>> lignes = new ArrayList<>();
        List<String> ligne = new ArrayList<>();
        StringBuilder cellule = new StringBuilder();
        boolean entreGuillemets = false;
        int ligneDuGuillemet = 0;

        for (int i = 0; i < texte.length(); i++) {
            char c = texte.charAt(i);
            if (entreGuillemets) {
                if (c != '"') cellule.append(c);
                else if (i + 1 < texte.length() && texte.charAt(i + 1) == '"') { cellule.append('"'); i++; }
                else entreGuillemets = false;
            } else if (c == '"' && cellule.isEmpty()) {
                entreGuillemets = true;
                ligneDuGuillemet = lignes.size() + 1;
            } else if (c == separateur) {
                ligne.add(cellule.toString());
                cellule.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < texte.length() && texte.charAt(i + 1) == '\n') i++;
                ligne.add(cellule.toString());
                cellule.setLength(0);
                lignes.add(ligne);
                ligne = new ArrayList<>();
            } else {
                cellule.append(c);
            }
        }
        if (entreGuillemets) {
            throw new IllegalArgumentException("Fichier CSV incorrect : un guillemet ouvert à la ligne "
                    + ligneDuGuillemet + " n'est jamais refermé.");
        }
        if (!cellule.isEmpty() || !ligne.isEmpty()) {   // dernière ligne sans retour à la ligne
            ligne.add(cellule.toString());
            lignes.add(ligne);
        }
        return lignes;
    }

    /** Séparateur le plus fréquent de la première ligne, hors guillemets ; « ; » par défaut. */
    private static char separateur(String texte) {
        int pointsVirgules = 0, virgules = 0, tabulations = 0;
        boolean entreGuillemets = false;
        for (int i = 0; i < texte.length(); i++) {
            char c = texte.charAt(i);
            if (c == '"') entreGuillemets = !entreGuillemets;
            else if (entreGuillemets) continue;
            else if (c == '\n' || c == '\r') break;
            else if (c == ';') pointsVirgules++;
            else if (c == ',') virgules++;
            else if (c == '\t') tabulations++;
        }
        if (virgules > pointsVirgules && virgules >= tabulations) return ',';
        return tabulations > pointsVirgules ? '\t' : ';';
    }
}
