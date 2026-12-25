package com.pps.parapente.service;

import com.pps.parapente.model.Categorie;
import com.pps.parapente.model.Pilote;
import com.pps.parapente.util.CategorieConfig;
import com.pps.parapente.util.Csv;
import com.pps.parapente.util.MessageErreurUtil;
import com.pps.parapente.util.Xlsx;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Import des pilotes depuis les réponses au Google Form d'inscription, en .xlsx ou en .csv
 * Les pilotes déjà enregistrés (même numéro de licence) ne sont jamais modifiés.
 */
public class ImportPilotesService {

    /** Bilan d'un import : nombre de pilotes ajoutés, lignes ignorées (doublons) et lignes refusées. */
    public record Bilan(int ajoutes, List<String> ignores, List<String> erreurs) {}

    /** Colonnes reconnues, avec les titres acceptés (sans accents ni ponctuation). */
    private enum Colonne {
        LICENCE("numero de licence", "n de licence", "n licence", "numero licence", "licence"),
        NOM("nom", "nom de famille", "nom du pilote"),
        PRENOM("prenom", "prenom du pilote"),
        DEPARTEMENT("departement"),
        POIDS("poids", "poids kg"),
        EMAIL("email", "e mail", "adresse e mail", "adresse email", "adresse mail", "mail"),
        NAISSANCE("annee de naissance", "date de naissance", "annee naissance"),
        GENRE("genre", "sexe"),
        NUMERO("numero de pilote", "n de pilote", "numero pilote", "n pilote", "dossard", "numero de dossard"),
        CATEGORIE("categorie"),
        POMPIER("pompier");   // « Etes-vous pompier ? » : oui ou non

        private final List<String> titres;

        Colonne(String... titres) { this.titres = List.of(titres); }
    }

    private static final Pattern ANNEE = Pattern.compile("(19|20)\\d{2}");

    /** Début des questions du Google Form : « Quel est votre nom ? » -> « nom » */
    private static final Pattern QUESTION = Pattern.compile("^(quel(le)? est votre|etes vous) ");

    private final PiloteService piloteService;

    public ImportPilotesService() { this(new PiloteService()); }

    ImportPilotesService(PiloteService piloteService) { this.piloteService = piloteService; }

    /** Importe un fichier .csv ou .xlsx, selon son extension. */
    public Bilan importer(Path fichier) throws IOException, SQLException {
        boolean csv = fichier.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".csv");
        return importer(csv ? Csv.lire(fichier) : Xlsx.lire(fichier));
    }

    Bilan importer(List<List<String>> lignes) throws SQLException {
        if (lignes.isEmpty()) throw new IllegalArgumentException("Le fichier est vide.");
        Map<Colonne, Integer> colonnes = reperer(lignes.get(0));

        Set<String> licences = new HashSet<>();
        Set<Integer> numeros = new HashSet<>();
        for (Pilote p : piloteService.listerTous()) {
            licences.add(normaliser(p.getNumeroLicence()));
            if (p.getNumeroPilote() != null) numeros.add(p.getNumeroPilote());
        }

        int ajoutes = 0;
        List<String> ignores = new ArrayList<>();
        List<String> erreurs = new ArrayList<>();
        for (int i = 1; i < lignes.size(); i++) {
            List<String> ligne = lignes.get(i);
            if (ligne.stream().allMatch(String::isBlank)) continue;
            String repere = "Ligne " + (i + 1) + " : ";
            try {
                Pilote p = lirePilote(ligne, colonnes);
                String licence = normaliser(p.getNumeroLicence());
                if (!licence.isEmpty() && licences.contains(licence)) {
                    ignores.add(repere + "licence " + p.getNumeroLicence() + " déjà enregistrée.");
                    continue;
                }
                if (p.getNumeroPilote() != null && numeros.contains(p.getNumeroPilote())) {
                    erreurs.add(repere + "le numéro de pilote " + p.getNumeroPilote() + " est déjà pris.");
                    continue;
                }
                piloteService.creer(p);
                licences.add(licence);
                if (p.getNumeroPilote() != null) numeros.add(p.getNumeroPilote());
                ajoutes++;
            } catch (IllegalArgumentException e) {
                erreurs.add(repere + e.getMessage());
            } catch (SQLException e) {
                erreurs.add(repere + MessageErreurUtil.traduire(e));
            }
        }
        return new Bilan(ajoutes, ignores, erreurs);
    }

    private static Map<Colonne, Integer> reperer(List<String> entetes) {
        Map<Colonne, Integer> colonnes = new EnumMap<>(Colonne.class);
        for (int i = 0; i < entetes.size(); i++) {
            // les précisions entre parenthèses sont ignorées : « Poids (kg) » -> « poids »
            String titre = normaliser(entetes.get(i).replaceAll("\\(.*?\\)", " ").replace("*", " "));
            titre = QUESTION.matcher(titre).replaceFirst("");
            for (Colonne c : Colonne.values()) {
                if (c.titres.contains(titre)) colonnes.putIfAbsent(c, i);
            }
        }
        if (!colonnes.keySet().containsAll(List.of(Colonne.LICENCE, Colonne.NOM, Colonne.PRENOM))) {
            throw new IllegalArgumentException("La première ligne doit contenir les colonnes "
                    + "« Numéro de licence », « Nom » et « Prénom ».");
        }
        return colonnes;
    }

    private static Pilote lirePilote(List<String> ligne, Map<Colonne, Integer> colonnes) {
        Map<Colonne, String> v = new EnumMap<>(Colonne.class);
        for (Colonne c : Colonne.values()) {
            Integer i = colonnes.get(c);
            v.put(c, i != null && i < ligne.size() ? ligne.get(i).trim() : "");
        }
        Pilote p = new Pilote();
        p.setNumeroLicence(v.get(Colonne.LICENCE));
        p.setNom(v.get(Colonne.NOM));
        p.setPrenom(v.get(Colonne.PRENOM));
        p.setDepartement(v.get(Colonne.DEPARTEMENT));
        p.setEmail(v.get(Colonne.EMAIL));
        p.setPoids(lirePoids(v.get(Colonne.POIDS)));
        p.setAnneeNaissance(lireAnnee(v.get(Colonne.NAISSANCE)));
        p.setGenre(lireGenre(v.get(Colonne.GENRE)));
        p.setNumeroPilote(lireNumero(v.get(Colonne.NUMERO)));
        String categorie = normaliser(v.get(Colonne.CATEGORIE));
        if (categorie.isEmpty()) p.setCategorie(lirePompier(v.get(Colonne.POMPIER), p.getNumeroPilote()));
        else if (categorie.startsWith("open")) p.setCategorie(Categorie.OPEN);
        else if (categorie.startsWith("pompier")) p.setCategorie(Categorie.POMPIER);
        else throw new IllegalArgumentException("catégorie inconnue « " + v.get(Colonne.CATEGORIE) + " ».");
        return p;
    }

    /** Réponse à « Etes-vous pompier ? » ; sans réponse, la catégorie est déduite du numéro de pilote. */
    private static Categorie lirePompier(String s, Integer numeroPilote) {
        return switch (normaliser(s)) {
            case "" -> CategorieConfig.deduire(numeroPilote);
            case "oui", "o", "yes", "y", "vrai", "true", "1" -> Categorie.POMPIER;
            case "non", "n", "no", "faux", "false", "0" -> Categorie.OPEN;
            default -> throw new IllegalArgumentException(
                    "réponse « " + s + " » à « Etes-vous pompier ? » inconnue (oui ou non).");
        };
    }

    private static Double lirePoids(String s) {
        if (s.isEmpty()) return null;
        try {
            double poids = Double.parseDouble(s.toLowerCase(Locale.ROOT).replace("kg", "").replace(',', '.').trim());
            if (poids > 0 && Double.isFinite(poids)) return poids;
        } catch (NumberFormatException e) {
            // message commun ci-dessous
        }
        throw new IllegalArgumentException("poids invalide « " + s + " ».");
    }

    /** Accepte une année, une date écrite (12/03/1990) ou une date Excel (nombre de jours). */
    static Integer lireAnnee(String s) {
        if (s.isEmpty()) return null;
        Matcher m = ANNEE.matcher(s);
        if (m.matches()) return Integer.parseInt(s);
        if (s.matches("\\d{4,5}(\\.\\d+)?")) {
            return LocalDate.of(1899, 12, 30).plusDays((long) Double.parseDouble(s)).getYear();
        }
        if (s.matches("\\d{1,2}[/.-]\\d{1,2}[/.-](19|20)\\d{2}") || s.matches("(19|20)\\d{2}-\\d{2}-\\d{2}")) {
            if (s.charAt(4) == '-') return Integer.parseInt(s.substring(0, 4));
            return Integer.parseInt(s.substring(s.length() - 4));
        }
        throw new IllegalArgumentException("année de naissance invalide « " + s + " ».");
    }

    private static String lireGenre(String s) {
        return switch (normaliser(s)) {
            case "" -> null;
            case "homme", "h", "m", "masculin" -> "Homme";
            case "femme", "f", "feminin" -> "Femme";
            default -> throw new IllegalArgumentException("genre inconnu « " + s + " » (Homme ou Femme).");
        };
    }

    private static Integer lireNumero(String s) {
        if (s.isEmpty()) return null;
        if (!s.matches("\\d{1,6}")) throw new IllegalArgumentException("numéro de pilote invalide « " + s + " ».");
        return Integer.parseInt(s);
    }

    /** Minuscules, sans accents, ponctuation remplacée par une espace. */
    private static String normaliser(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }
}
