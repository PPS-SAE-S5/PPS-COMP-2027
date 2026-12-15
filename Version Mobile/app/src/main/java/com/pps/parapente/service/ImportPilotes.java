package com.pps.parapente.service;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Import de pilotes depuis un tableau (lignes lues dans un fichier Excel .xlsx par {@link Xlsx}).
 *
 * Cette classe ne fait que ANALYSER : elle ne touche pas à la base. Elle renvoie ce qui serait créé, mis à jour
 * ou ignoré (avec la raison de chaque ligne ignorée), pour que l'utilisateur confirme avant l'import. L'écriture
 * en base est faite par Repository.importerPilotes. Elle est écrite en Java, sans dépendance Android, pour être
 * testée sur un ordinateur avec de vrais fichiers Excel.
 *
 * Règles :
 *  - un pilote est identifié par son numéro de licence (sans tenir compte des majuscules ni des espaces) ;
 *  - licence, nom et prénom sont obligatoires ;
 *  - un pilote déjà présent est mis à jour avec les seules cellules renseignées du fichier ;
 *  - le numéro de pilote (dossard) doit rester unique : une ligne qui créerait un doublon est ignorée ;
 *  - la catégorie vient de la réponse à « Etes-vous pompier ? » du formulaire Google (oui = pompier, non = open) ou
 *    d'une colonne « Catégorie » ; sans l'une ni l'autre, elle est déduite du numéro de pilote (règle des numéros open)
 *    pour un nouveau pilote ou quand son numéro change. La réponse du formulaire l'emporte sur la règle des numéros.
 *  - le tableau attendu est l'export Excel des réponses du formulaire Google (colonne « Horodateur » ignorée) ; les
 *    anciens titres de colonnes (« N° de licence », « Catégorie »...) restent reconnus.
 */
public final class ImportPilotes {

    private ImportPilotes() { }

    /** Catégories enregistrées en base. */
    public static final String POMPIER = "POMPIER";
    public static final String OPEN = "OPEN";

    /** Règle qui déduit la catégorie (POMPIER ou OPEN) d'un numéro de pilote. */
    public interface DeduireCategorie {
        String categorie(int numeroPilote);
    }

    /** Pilote déjà présent sur l'appareil. */
    public static final class Existant {
        public int id;
        public String licence, nom, prenom, departement, email, genre, categorie;
        public Double poids;
        public Integer annee, numero;
    }

    /**
     * Données d'une ligne du fichier. Une valeur null signifie « cellule vide ou colonne absente » : pour un pilote
     * existant, la valeur actuelle est alors conservée.
     */
    public static final class Ligne {
        public int numeroLigne;            // numéro de ligne dans Excel (à partir de 1)
        public Integer idExistant;         // null : nouveau pilote
        public String licence, nom, prenom, departement, email, genre, categorie;
        public Double poids;
        public Integer annee, numero;
    }

    /** Résultat de l'analyse. */
    public static final class Analyse {
        public final List<Ligne> aCreer = new ArrayList<>();
        public final List<Ligne> aMettreAJour = new ArrayList<>();
        public final List<String> ignores = new ArrayList<>();
        public int lignesLues;
        public int inchanges;
        public final List<String> colonnesReconnues = new ArrayList<>();
        public final List<String> colonnesIgnorees = new ArrayList<>();

        public boolean aImporter() { return !aCreer.isEmpty() || !aMettreAJour.isEmpty(); }
    }

    private enum Champ {
        LICENCE("N° de licence"), NUMERO("N° de pilote"), NOM("Nom"), PRENOM("Prénom"), DEPARTEMENT("Département"),
        POIDS("Poids"), EMAIL("Email"), ANNEE("Année de naissance"), GENRE("Genre"), CATEGORIE("Catégorie"),
        POMPIER("Pompier (oui / non)");

        final String libelle;
        Champ(String libelle) { this.libelle = libelle; }
    }

    /** En-têtes du modèle Excel : exactement ceux de l'export des réponses du formulaire Google. */
    public static final String[] EN_TETES_MODELE = {
        "Horodateur", "Quel est votre numéro de licence ?", "Quel est votre nom ?", "Quel est votre prénom ?",
        "Numéro de dossard", "Etes-vous pompier ?", "Quel est votre département", "Quel est votre poids",
        "Quel est votre email ?", "Quel est votre année de naissance ?", "Quel est votre genre ?"
    };

    // ======================================================================== modèle Excel

    /** Feuille des réponses (en-têtes seuls, comme l'export du formulaire Google) ; le modèle y ajoute une feuille d'aide. */
    public static Xlsx.Feuille feuilleModele() {
        Xlsx.Feuille f = new Xlsx.Feuille("Réponses au formulaire 1");
        f.ajouter(Xlsx.ENTETE, (Object[]) EN_TETES_MODELE);
        f.largeurs(19, 30, 20, 25, 18, 20, 26, 30, 19, 32, 21).figer(1);
        return f;
    }

    public static Xlsx.Feuille feuilleAide() {
        Xlsx.Feuille f = new Xlsx.Feuille("Aide");
        f.ajouter(Xlsx.TITRE, "Import des pilotes depuis le formulaire Google");
        f.ajouterVide();
        f.ajouter(Xlsx.NORMAL, "Les pilotes s'inscrivent avec le formulaire Google. Dans Google Sheets : Fichier > Télécharger > Microsoft Excel (.xlsx), puis importez ce fichier depuis « Gestion des pilotes ».");
        f.ajouter(Xlsx.NORMAL, "AVANT D'IMPORTER : remplissez toutes les colonnes de chaque ligne. Le numéro de dossard est vide dans les réponses du formulaire : l'association l'attribue à la main.");
        f.ajouter(Xlsx.NORMAL, "Seule la première feuille du classeur est lue. La colonne « Horodateur » (générée par Google) est ignorée. Les titres de colonnes peuvent être écrits de façon un peu différente (accents, majuscules).");
        f.ajouterVide();
        f.ajouter(Xlsx.ENTETE, "Colonne", "Obligatoire", "Règle");
        f.ajouter(Xlsx.NORMAL, "Quel est votre numéro de licence ?", "Oui", "Identifie le pilote : un pilote déjà présent avec cette licence est mis à jour.");
        f.ajouter(Xlsx.NORMAL, "Quel est votre nom ?", "Oui", "");
        f.ajouter(Xlsx.NORMAL, "Quel est votre prénom ?", "Oui", "");
        f.ajouter(Xlsx.NORMAL, "Numéro de dossard", "À remplir avant l'import", "Nombre entier positif, unique pour chaque pilote. S'il est vide, le pilote est créé sans numéro.");
        f.ajouter(Xlsx.NORMAL, "Etes-vous pompier ?", "Oui", "« oui » = pompier (championnat), « non » = open (hors championnat). Vide : la catégorie est déduite du numéro de dossard avec la règle des numéros open.");
        f.ajouter(Xlsx.NORMAL, "Quel est votre département", "Non", "Texte libre.");
        f.ajouter(Xlsx.NORMAL, "Quel est votre poids", "Non", "Nombre (la virgule est acceptée).");
        f.ajouter(Xlsx.NORMAL, "Quel est votre email ?", "Non", "");
        f.ajouter(Xlsx.NORMAL, "Quel est votre année de naissance ?", "Non", "Une année sur 4 chiffres ou une date complète (l'année est retenue).");
        f.ajouter(Xlsx.NORMAL, "Quel est votre genre ?", "Non", "Homme (H, M) ou Femme (F).");
        f.ajouterVide();
        f.ajouter(Xlsx.NORMAL, "Une cellule vide ne modifie jamais la valeur d'un pilote déjà enregistré.");
        f.largeurs(38, 26, 110);
        return f;
    }

    // ======================================================================== analyse

    /**
     * @param lignes    lignes du tableau (la première feuille du classeur)
     * @param existants pilotes déjà présents
     * @param regle     règle de déduction de la catégorie à partir du numéro de pilote
     * @throws IllegalArgumentException si le tableau est inutilisable (colonnes obligatoires introuvables...)
     */
    public static Analyse analyser(List<List<String>> lignes, List<Existant> existants, DeduireCategorie regle) {
        Analyse analyse = new Analyse();

        // ---- 1) ligne d'en-têtes : la première des 15 premières lignes qui contient licence, nom et prénom
        int ligneEntete = -1;
        Map<Champ, Integer> colonnes = null;
        List<String> premiereNonVide = null;
        for (int i = 0; i < Math.min(lignes.size(), 15); i++) {
            List<String> l = lignes.get(i);
            if (estVide(l)) continue;
            if (premiereNonVide == null) premiereNonVide = l;
            Map<Champ, Integer> m = associerColonnes(l);
            if (m.containsKey(Champ.LICENCE) && m.containsKey(Champ.NOM) && m.containsKey(Champ.PRENOM)) {
                ligneEntete = i;
                colonnes = m;
                break;
            }
        }
        if (colonnes == null) {
            List<String> manquantes = new ArrayList<>();
            Map<Champ, Integer> m = premiereNonVide == null ? new HashMap<Champ, Integer>() : associerColonnes(premiereNonVide);
            for (Champ c : new Champ[] {Champ.LICENCE, Champ.NOM, Champ.PRENOM}) if (!m.containsKey(c)) manquantes.add(c.libelle);
            if (premiereNonVide == null) throw new IllegalArgumentException("Le fichier est vide : aucune ligne à importer.");
            StringBuilder lues = new StringBuilder();
            for (String s : premiereNonVide) { if (!s.trim().isEmpty()) { if (lues.length() > 0) lues.append(", "); lues.append(s.trim()); } }
            throw new IllegalArgumentException("Colonnes obligatoires introuvables : " + String.join(", ", manquantes)
                + ". Colonnes lues sur la première ligne : " + lues + ". Utilisez le modèle Excel proposé dans l'écran.");
        }
        List<String> entete = lignes.get(ligneEntete);
        Set<Integer> utilisees = new HashSet<>(colonnes.values());
        for (Champ c : Champ.values()) if (colonnes.containsKey(c)) analyse.colonnesReconnues.add(c.libelle);
        for (int c = 0; c < entete.size(); c++) {
            if (!utilisees.contains(c) && !entete.get(c).trim().isEmpty() && !normaliser(entete.get(c)).equals("horodateur")) {
                analyse.colonnesIgnorees.add(entete.get(c).trim());   // « Horodateur » (généré par Google) n'est pas signalé
            }
        }

        Map<String, Existant> parLicence = new HashMap<>();
        for (Existant e : existants) parLicence.put(cle(e.licence), e);

        // ---- 2) lecture de chaque ligne de données
        List<Ligne> valides = new ArrayList<>();
        Map<String, Integer> dejaVues = new HashMap<>();
        for (int i = ligneEntete + 1; i < lignes.size(); i++) {
            List<String> l = lignes.get(i);
            if (estVide(l)) continue;
            analyse.lignesLues++;
            int numeroExcel = i + 1;
            try {
                Ligne p = lireLigne(l, colonnes, numeroExcel);
                String k = cle(p.licence);
                Integer premiere = dejaVues.get(k);
                if (premiere != null) {
                    throw new IllegalArgumentException("la licence « " + p.licence + " » apparaît déjà à la ligne " + premiere + " du fichier");
                }
                dejaVues.put(k, numeroExcel);
                Existant e = parLicence.get(k);
                if (e != null) p.idExistant = e.id;
                valides.add(p);
            } catch (IllegalArgumentException ex) {
                analyse.ignores.add("Ligne " + numeroExcel + " : " + ex.getMessage() + ".");
            }
        }

        // ---- 3) unicité des numéros de pilote dans l'état FINAL (un échange de numéros entre deux pilotes est permis)
        Set<Integer> rejetees = new HashSet<>();
        boolean conflit = true;
        while (conflit) {
            conflit = false;
            Map<Integer, List<String>> reclame = new LinkedHashMap<>();   // numéro -> licences qui le portent
            Map<String, Ligne> ligneParLicence = new HashMap<>();
            for (Ligne p : valides) if (!rejetees.contains(p.numeroLigne)) ligneParLicence.put(cle(p.licence), p);
            for (Existant e : existants) {
                Ligne p = ligneParLicence.get(cle(e.licence));
                Integer n = (p != null && p.numero != null) ? p.numero : e.numero;
                if (n != null) ajouter(reclame, n, cle(e.licence));
            }
            for (Ligne p : valides) {
                if (rejetees.contains(p.numeroLigne) || p.idExistant != null || p.numero == null) continue;
                ajouter(reclame, p.numero, cle(p.licence));
            }
            for (Map.Entry<Integer, List<String>> en : reclame.entrySet()) {
                if (en.getValue().size() < 2) continue;
                int numero = en.getKey();
                // Qui garde ce numéro ? D'abord le pilote qui l'a déjà ; sinon la première ligne du fichier qui le demande.
                String gagnant = null;
                for (String licenceCle : en.getValue()) {
                    Existant e = parLicence.get(licenceCle);
                    if (e != null && e.numero != null && e.numero == numero) { gagnant = licenceCle; break; }
                }
                if (gagnant == null) {
                    int premiereLigne = Integer.MAX_VALUE;
                    for (String licenceCle : en.getValue()) {
                        Ligne p = ligneParLicence.get(licenceCle);
                        if (p != null && p.numero != null && p.numero == numero && p.numeroLigne < premiereLigne) {
                            premiereLigne = p.numeroLigne;
                            gagnant = licenceCle;
                        }
                    }
                }
                // Les autres lignes qui demandent ce numéro sont ignorées (leurs autres informations aussi).
                for (String licenceCle : en.getValue()) {
                    Ligne p = ligneParLicence.get(licenceCle);
                    if (licenceCle.equals(gagnant) || p == null || p.numero == null || p.numero != numero) continue;
                    analyse.ignores.add("Ligne " + p.numeroLigne + " : le numéro de pilote " + numero
                        + " est déjà attribué à " + decrire(gagnant, existants, valides) + ".");
                    rejetees.add(p.numeroLigne);
                    conflit = true;
                }
                if (conflit) break;
            }
        }

        // ---- 4) classement final : à créer, à mettre à jour ou inchangé
        Map<Integer, Existant> existantParId = new HashMap<>();
        for (Existant e : existants) existantParId.put(e.id, e);
        for (Ligne p : valides) {
            if (rejetees.contains(p.numeroLigne)) continue;
            Existant e = p.idExistant == null ? null : existantParId.get(p.idExistant);
            if (e == null) {
                if (p.categorie == null && p.numero != null) p.categorie = regle.categorie(p.numero);
                analyse.aCreer.add(p);
            } else {
                boolean numeroChange = p.numero != null && !p.numero.equals(e.numero);
                if (p.categorie == null && numeroChange) p.categorie = regle.categorie(p.numero);
                if (differe(p, e)) analyse.aMettreAJour.add(p); else analyse.inchanges++;
            }
        }
        return analyse;
    }

    private static void ajouter(Map<Integer, List<String>> m, Integer numero, String licenceCle) {
        List<String> l = m.get(numero);
        if (l == null) { l = new ArrayList<>(); m.put(numero, l); }
        if (!l.contains(licenceCle)) l.add(licenceCle);
    }

    private static String decrire(String licenceCle, List<Existant> existants, List<Ligne> valides) {
        for (Existant e : existants) if (cle(e.licence).equals(licenceCle)) return e.prenom + " " + e.nom + " (licence " + e.licence + ")";
        for (Ligne p : valides) if (cle(p.licence).equals(licenceCle)) return p.prenom + " " + p.nom + " (ligne " + p.numeroLigne + " du fichier)";
        return "un autre pilote";
    }

    /** Vrai si au moins une valeur renseignée dans le fichier diffère de celle du pilote existant. */
    private static boolean differe(Ligne p, Existant e) {
        return differeTexte(p.nom, e.nom) || differeTexte(p.prenom, e.prenom) || differeTexte(p.departement, e.departement)
            || differeTexte(p.email, e.email) || differeTexte(p.genre, e.genre) || differeTexte(p.categorie, e.categorie)
            || (p.poids != null && !p.poids.equals(e.poids))
            || (p.annee != null && !p.annee.equals(e.annee))
            || (p.numero != null && !p.numero.equals(e.numero));
    }

    private static boolean differeTexte(String fichier, String actuel) {
        return fichier != null && !fichier.equals(actuel == null ? "" : actuel);
    }

    // ======================================================================== lecture d'une ligne

    private static Ligne lireLigne(List<String> l, Map<Champ, Integer> col, int numeroExcel) {
        Ligne p = new Ligne();
        p.numeroLigne = numeroExcel;
        p.licence = texte(l, col, Champ.LICENCE);
        p.nom = texte(l, col, Champ.NOM);
        p.prenom = texte(l, col, Champ.PRENOM);
        List<String> manquants = new ArrayList<>();
        if (p.licence == null) manquants.add("N° de licence");
        if (p.nom == null) manquants.add("nom");
        if (p.prenom == null) manquants.add("prénom");
        if (!manquants.isEmpty()) {
            throw new IllegalArgumentException((manquants.size() == 1 ? "champ obligatoire manquant (" : "champs obligatoires manquants (")
                + String.join(", ", manquants) + ")");
        }
        p.departement = texte(l, col, Champ.DEPARTEMENT);
        p.email = texte(l, col, Champ.EMAIL);

        String brut = texte(l, col, Champ.NUMERO);
        if (brut != null) {
            Integer n = entierPositif(brut);
            if (n == null) throw new IllegalArgumentException("le numéro de pilote « " + brut + " » doit être un nombre entier positif");
            p.numero = n;
        }
        brut = texte(l, col, Champ.POIDS);
        if (brut != null) {
            Double d = decimal(brut);
            if (d == null || d <= 0 || d > 500) throw new IllegalArgumentException("le poids « " + brut + " » n'est pas un nombre valide");
            p.poids = d;
        }
        brut = texte(l, col, Champ.ANNEE);
        if (brut != null) {
            Integer a = annee(brut);
            if (a == null) throw new IllegalArgumentException("l'année de naissance « " + brut + " » n'est pas valide");
            p.annee = a;
        }
        brut = texte(l, col, Champ.GENRE);
        if (brut != null) {
            p.genre = genre(brut);
            if (p.genre == null) throw new IllegalArgumentException("le genre « " + brut + " » n'est pas reconnu (Homme ou Femme)");
        }
        brut = texte(l, col, Champ.CATEGORIE);
        if (brut != null) {
            p.categorie = categorie(brut);
            if (p.categorie == null) throw new IllegalArgumentException("la catégorie « " + brut + " » n'est pas reconnue (Pompier ou Open)");
        }
        if (p.categorie == null) {
            brut = texte(l, col, Champ.POMPIER);
            if (brut != null) {
                p.categorie = pompier(brut);
                if (p.categorie == null) {
                    throw new IllegalArgumentException("la réponse « " + brut + " » à « Etes-vous pompier ? » n'est pas reconnue (oui ou non)");
                }
            }
        }
        return p;
    }

    private static String texte(List<String> l, Map<Champ, Integer> col, Champ c) {
        Integer i = col.get(c);
        if (i == null || i >= l.size()) return null;
        String s = l.get(i).trim();
        return s.isEmpty() ? null : s;
    }

    private static boolean estVide(List<String> l) {
        for (String s : l) if (!s.trim().isEmpty()) return false;
        return true;
    }

    private static String cle(String licence) {
        return licence == null ? "" : licence.trim().toLowerCase();
    }

    // ======================================================================== reconnaissance des valeurs

    /** Minuscules, sans accents, sans espaces ni ponctuation : « N° de licence * » -> « ndelicence ». */
    static String normaliser(String s) {
        String sansAccents = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        StringBuilder sb = new StringBuilder();
        for (char c : sansAccents.toLowerCase().toCharArray()) if (Character.isLetterOrDigit(c)) sb.append(c);
        return sb.toString();
    }

    private static Map<Champ, Integer> associerColonnes(List<String> entete) {
        Map<Champ, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i < entete.size(); i++) {
            Champ c = champ(normaliser(entete.get(i)));
            if (c != null && !m.containsKey(c)) m.put(c, i);   // si deux colonnes se ressemblent, la première gagne
        }
        return m;
    }

    private static Champ champ(String n) {
        if (n.isEmpty()) return null;
        if (n.contains("licen")) return Champ.LICENCE;
        if (n.contains("dossard") || n.matches("(n|no|num|numero)(de)?pilote.*") || n.matches("(n|no|num|numero)")) return Champ.NUMERO;
        if (n.contains("prenom")) return Champ.PRENOM;          // avant « nom » : « prenom » contient « nom »
        // « Nom », « Nom de famille », « Quel est votre nom ? »
        if (n.equals("nom") || n.endsWith("nom") || n.startsWith("nomde") || n.startsWith("nomfam") || n.contains("nomdefamille")
            || n.equals("patronyme")) return Champ.NOM;
        if (n.contains("categ")) return Champ.CATEGORIE;
        if (n.contains("pompier")) return Champ.POMPIER;          // « Etes-vous pompier ? » (oui / non)
        if (n.contains("depart") || n.equals("dept") || n.equals("dpt") || n.contains("caserne") || n.equals("cis")
            || n.contains("sdis")) return Champ.DEPARTEMENT;
        if (n.contains("poids")) return Champ.POIDS;
        if (n.contains("mail") || n.contains("courriel")) return Champ.EMAIL;
        if (n.contains("naiss") || n.equals("annee")) return Champ.ANNEE;
        if (n.contains("genre") || n.equals("sexe")) return Champ.GENRE;
        return null;
    }

    private static Integer entierPositif(String s) {
        Double d = decimal(s);
        if (d == null || d <= 0 || d != Math.floor(d) || d > Integer.MAX_VALUE) return null;
        return (int) Math.round(d);
    }

    private static Double decimal(String s) {
        try {
            return Double.valueOf(s.trim().replace(',', '.').replace("\u00a0", "").replace(" ", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** « 1985 », « 12/03/1985 », « 1985-03-12 » ou un numéro de série de date Excel (ex : 31108) -> année. */
    static Integer annee(String s) {
        int courante = Calendar.getInstance().get(Calendar.YEAR);
        String t = s.trim();
        if (t.matches("\\d{1,2}[/.\\-]\\d{1,2}[/.\\-]\\d{4}") || t.matches("\\d{4}[/.\\-]\\d{1,2}[/.\\-]\\d{1,2}.*")) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(19|20)\\d{2}").matcher(t);
            if (m.find()) return anneeValide(Integer.parseInt(m.group()), courante);
        }
        Double d = decimal(t);
        if (d != null && d == Math.floor(d)) {
            int v = (int) Math.round(d);
            if (v >= 1900 && v <= 2200) return anneeValide(v, courante);
            if (v > 2200 && v < 100000) return anneeValide(LocalDate.of(1899, 12, 30).plusDays(v).getYear(), courante);
        }
        return null;
    }

    private static Integer anneeValide(int a, int courante) {
        return a >= 1900 && a <= courante ? a : null;
    }

    static String genre(String s) {
        String n = normaliser(s);
        switch (n) {
            case "h": case "m": case "mr": case "homme": case "hommes": case "masculin": case "male": case "man": case "monsieur":
                return "Homme";
            case "f": case "mme": case "femme": case "femmes": case "feminin": case "female": case "woman": case "madame":
                return "Femme";
            default:
                return null;
        }
    }

    /** Réponse à « Etes-vous pompier ? » : oui -> POMPIER (championnat), non -> OPEN (hors championnat). */
    static String pompier(String s) {
        String n = normaliser(s);
        switch (n) {
            case "oui": case "o": case "yes": case "y": case "vrai": case "true": case "1": case "pompier": case "sapeurpompier":
                return POMPIER;
            case "non": case "n": case "no": case "faux": case "false": case "0": case "civil": case "open":
                return OPEN;
            default:
                return null;
        }
    }

    static String categorie(String s) {
        String n = normaliser(s);
        switch (n) {
            case "pompier": case "pompiers": case "sp": case "championnat": case "spchampionnat":
                return POMPIER;
            case "open": case "horschampionnat": case "opens":
                return OPEN;
            default:
                return null;
        }
    }
}
