package com.pps.parapente.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;

import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Lecture et écriture de classeurs Excel (.xlsx) SANS bibliothèque externe : un .xlsx est une archive ZIP de
 * fichiers XML (java.util.zip + SAX, tous deux fournis par Android). Aucune dépendance Gradle à ajouter.
 *
 * Écriture : feuilles simples (texte, nombres, styles d'en-tête). Lecture : première feuille du classeur, valeurs
 * rendues sous forme de texte. Ce fichier est volontairement en Java : il est indépendant d'Android, ce qui permet de
 * le tester sur un ordinateur avec de vrais fichiers Excel.
 */
public final class Xlsx {

    private Xlsx() { }

    /** Styles des lignes d'une feuille écrite. */
    public static final int NORMAL = 0;
    public static final int ENTETE = 1;
    public static final int TITRE = 2;
    public static final int GRAS = 3;

    /** Limite de taille d'une partie du classeur une fois décompressée (protège d'une archive piégée). */
    private static final long TAILLE_MAX_PARTIE = 40L * 1024 * 1024;

    // =================================================================================== ÉCRITURE

    /** Une feuille à écrire : un nom, des lignes (chacune avec un style) et des largeurs de colonnes. */
    public static final class Feuille {
        private final String nom;
        private final List<Object[]> lignes = new ArrayList<>();
        private final List<Integer> styles = new ArrayList<>();
        private int[] largeurs = new int[0];
        private int lignesFigees = 0;

        public Feuille(String nom) { this.nom = nom; }

        /** Ajoute une ligne : chaque cellule est un String, un Number ou null (cellule vide). */
        public Feuille ajouter(int style, Object... cellules) {
            lignes.add(cellules);
            styles.add(style);
            return this;
        }

        public Feuille ajouterVide() { return ajouter(NORMAL); }

        /** Largeurs en nombre de caractères, une par colonne. */
        public Feuille largeurs(int... l) { this.largeurs = l; return this; }

        /** Nombre de lignes du haut qui restent visibles quand on fait défiler la feuille. */
        public Feuille figer(int nbLignes) { this.lignesFigees = nbLignes; return this; }

        public String nom() { return nom; }
        public int nbLignes() { return lignes.size(); }
    }

    /** Écrit un classeur .xlsx ; le flux n'est pas fermé. */
    public static void ecrire(OutputStream sortie, List<Feuille> feuilles) throws IOException {
        if (feuilles == null || feuilles.isEmpty()) throw new IllegalArgumentException("Un classeur doit contenir au moins une feuille.");
        List<String> noms = nomsUniques(feuilles);
        ZipOutputStream zip = new ZipOutputStream(sortie);

        StringBuilder types = new StringBuilder();
        types.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
             .append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
             .append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
             .append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
             .append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
             .append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>");
        for (int i = 1; i <= feuilles.size(); i++) {
            types.append("<Override PartName=\"/xl/worksheets/sheet").append(i)
                 .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
        }
        types.append("</Types>");
        partie(zip, "[Content_Types].xml", types.toString());

        partie(zip, "_rels/.rels",
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
            + "</Relationships>");

        StringBuilder classeur = new StringBuilder();
        classeur.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
                .append("<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" ")
                .append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>");
        StringBuilder rels = new StringBuilder();
        rels.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
            .append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
        for (int i = 1; i <= feuilles.size(); i++) {
            classeur.append("<sheet name=\"").append(echapper(noms.get(i - 1))).append("\" sheetId=\"").append(i)
                    .append("\" r:id=\"rId").append(i).append("\"/>");
            rels.append("<Relationship Id=\"rId").append(i)
                .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet")
                .append(i).append(".xml\"/>");
        }
        classeur.append("</sheets></workbook>");
        rels.append("<Relationship Id=\"rId").append(feuilles.size() + 1)
            .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
            .append("</Relationships>");
        partie(zip, "xl/workbook.xml", classeur.toString());
        partie(zip, "xl/_rels/workbook.xml.rels", rels.toString());
        partie(zip, "xl/styles.xml", styles());

        for (int i = 0; i < feuilles.size(); i++) {
            partie(zip, "xl/worksheets/sheet" + (i + 1) + ".xml", feuille(feuilles.get(i)));
        }
        zip.finish();
    }

    private static void partie(ZipOutputStream zip, String nom, String contenu) throws IOException {
        zip.putNextEntry(new ZipEntry(nom));
        zip.write(contenu.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    /** Excel : 31 caractères maximum, sans : \ / ? * [ ], unique sans tenir compte de la casse. */
    private static List<String> nomsUniques(List<Feuille> feuilles) {
        List<String> resultat = new ArrayList<>();
        Set<String> pris = new HashSet<>();
        for (Feuille f : feuilles) {
            String base = f.nom == null ? "" : f.nom.replaceAll("[:\\\\/?*\\[\\]]", "-").replaceAll("^'+|'+$", "").trim();
            if (base.isEmpty()) base = "Feuille";
            if (base.length() > 31) base = base.substring(0, 31).trim();
            String nom = base;
            int n = 2;
            while (pris.contains(nom.toLowerCase())) {
                String suffixe = " (" + n++ + ")";
                nom = base.substring(0, Math.min(base.length(), 31 - suffixe.length())) + suffixe;
            }
            pris.add(nom.toLowerCase());
            resultat.add(nom);
        }
        return resultat;
    }

    private static String styles() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
            + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
            // 0 normal, 1 gras blanc, 2 gras 14, 3 gras
            + "<fonts count=\"4\">"
            + "<font><sz val=\"11\"/><name val=\"Calibri\"/></font>"
            + "<font><b/><sz val=\"11\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font>"
            + "<font><b/><sz val=\"14\"/><color rgb=\"FF1F3A5F\"/><name val=\"Calibri\"/></font>"
            + "<font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font>"
            + "</fonts>"
            + "<fills count=\"3\">"
            + "<fill><patternFill patternType=\"none\"/></fill>"
            + "<fill><patternFill patternType=\"gray125\"/></fill>"
            + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF1F3A5F\"/><bgColor indexed=\"64\"/></patternFill></fill>"
            + "</fills>"
            + "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>"
            + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
            + "<cellXfs count=\"4\">"
            + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>"
            + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\" wrapText=\"1\"/></xf>"
            + "<xf numFmtId=\"0\" fontId=\"2\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/>"
            + "<xf numFmtId=\"0\" fontId=\"3\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/>"
            + "</cellXfs>"
            + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>"
            + "</styleSheet>";
    }

    private static String feuille(Feuille f) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
          .append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");
        if (f.lignesFigees > 0) {
            sb.append("<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"").append(f.lignesFigees)
              .append("\" topLeftCell=\"A").append(f.lignesFigees + 1)
              .append("\" activePane=\"bottomLeft\" state=\"frozen\"/><selection pane=\"bottomLeft\"/></sheetView></sheetViews>");
        }
        if (f.largeurs.length > 0) {
            sb.append("<cols>");
            for (int i = 0; i < f.largeurs.length; i++) {
                sb.append("<col min=\"").append(i + 1).append("\" max=\"").append(i + 1)
                  .append("\" width=\"").append(f.largeurs[i]).append("\" customWidth=\"1\"/>");
            }
            sb.append("</cols>");
        }
        sb.append("<sheetData>");
        for (int r = 0; r < f.lignes.size(); r++) {
            Object[] cellules = f.lignes.get(r);
            int style = f.styles.get(r);
            sb.append("<row r=\"").append(r + 1).append("\">");
            for (int c = 0; c < cellules.length; c++) {
                Object v = cellules[c];
                if (v == null) continue;
                String ref = nomColonne(c) + (r + 1);
                String s = style == NORMAL ? "" : " s=\"" + style + "\"";
                if (v instanceof Number) {
                    String nombre = nombre((Number) v);
                    if (nombre == null) continue;
                    sb.append("<c r=\"").append(ref).append("\"").append(s).append("><v>").append(nombre).append("</v></c>");
                } else {
                    String texte = nettoyer(String.valueOf(v));
                    if (texte.isEmpty() && style == NORMAL) continue;
                    sb.append("<c r=\"").append(ref).append("\"").append(s).append(" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                      .append(echapper(texte)).append("</t></is></c>");
                }
            }
            sb.append("</row>");
        }
        sb.append("</sheetData></worksheet>");
        return sb.toString();
    }

    /** 0 -> A, 25 -> Z, 26 -> AA. */
    static String nomColonne(int index) {
        StringBuilder sb = new StringBuilder();
        int n = index + 1;
        while (n > 0) {
            int reste = (n - 1) % 26;
            sb.insert(0, (char) ('A' + reste));
            n = (n - 1) / 26;
        }
        return sb.toString();
    }

    /** Écriture décimale simple (point), jamais de notation scientifique ; null pour NaN et l'infini. */
    private static String nombre(Number n) {
        if (n instanceof Double || n instanceof Float) {
            double d = n.doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) return null;
            return BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();
        }
        return n.toString();
    }

    private static String echapper(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Retire les caractères de contrôle interdits en XML 1.0 (sinon Excel déclare le fichier corrompu). */
    private static String nettoyer(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\t' || c == '\n' || c == '\r' || c >= 0x20 && c != 0xFFFE && c != 0xFFFF) sb.append(c);
        }
        return sb.toString();
    }

    // =================================================================================== LECTURE

    /**
     * Lit la première feuille d'un classeur .xlsx. Chaque ligne est une liste de textes (cellule vide : "").
     * Les nombres sont rendus sans notation scientifique ni ".0" inutile ; les lignes vides sont conservées
     * (le numéro de ligne dans la liste est le numéro de ligne dans Excel moins 1).
     *
     * @throws IOException si le fichier n'est pas un classeur .xlsx lisible (ex : ancien format .xls)
     */
    public static List<List<String>> lirePremiereFeuille(InputStream entree) throws IOException {
        Map<String, byte[]> parties = new HashMap<>();
        ZipInputStream zip = new ZipInputStream(entree);
        try {
            ZipEntry e;
            boolean archive = false;
            while ((e = zip.getNextEntry()) != null) {
                archive = true;
                String nom = e.getName().replace('\\', '/');
                if (nom.startsWith("/")) nom = nom.substring(1);
                boolean utile = nom.equals("xl/workbook.xml") || nom.equals("xl/_rels/workbook.xml.rels")
                    || nom.equals("xl/sharedStrings.xml")
                    || (nom.startsWith("xl/worksheets/") && nom.endsWith(".xml"));
                if (utile) parties.put(nom, lire(zip));
                zip.closeEntry();
            }
            if (!archive) throw new IOException("Ce fichier n'est pas un classeur Excel .xlsx.");
        } finally {
            zip.close();
        }
        if (!parties.containsKey("xl/workbook.xml")) throw new IOException("Ce fichier n'est pas un classeur Excel .xlsx.");

        String chemin = cheminPremiereFeuille(parties);
        byte[] contenu = chemin == null ? null : parties.get(chemin);
        if (contenu == null) throw new IOException("Le classeur ne contient aucune feuille lisible.");

        List<String> partages = parties.containsKey("xl/sharedStrings.xml")
            ? lireChainesPartagees(parties.get("xl/sharedStrings.xml")) : new ArrayList<String>();
        return lireFeuille(contenu, partages);
    }

    private static byte[] lire(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] tampon = new byte[8192];
        long total = 0;
        int n;
        while ((n = in.read(tampon)) > 0) {
            total += n;
            if (total > TAILLE_MAX_PARTIE) throw new IOException("Le classeur est trop volumineux.");
            out.write(tampon, 0, n);
        }
        return out.toByteArray();
    }

    private static SAXParser analyseur() throws IOException {
        try {
            SAXParserFactory usine = SAXParserFactory.newInstance();
            usine.setNamespaceAware(false);
            // Pas de DOCTYPE ni d'entités externes dans un classeur Excel (protection contre XXE) ;
            // un analyseur qui ne connaît pas ces options les ignore.
            try { usine.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true); } catch (Exception ignoree) { }
            try { usine.setFeature("http://xml.org/sax/features/external-general-entities", false); } catch (Exception ignoree) { }
            try { usine.setFeature("http://xml.org/sax/features/external-parameter-entities", false); } catch (Exception ignoree) { }
            return usine.newSAXParser();
        } catch (Exception e) {
            throw new IOException("Lecture XML impossible : " + e.getMessage(), e);
        }
    }

    private static void analyser(byte[] contenu, DefaultHandler gestionnaire) throws IOException {
        try {
            analyseur().parse(new InputSource(new ByteArrayInputStream(contenu)), gestionnaire);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Le fichier Excel est illisible ou corrompu.", e);
        }
    }

    private static String cheminPremiereFeuille(Map<String, byte[]> parties) throws IOException {
        // 1) feuille désignée par le classeur (ordre des onglets) via ses relations
        final String[] premiere = new String[1];
        analyser(parties.get("xl/workbook.xml"), new DefaultHandler() {
            @Override public void startElement(String uri, String local, String qName, Attributes a) {
                if (premiere[0] == null && (qName.equals("sheet") || qName.endsWith(":sheet"))) {
                    String id = a.getValue("r:id");
                    if (id == null) id = a.getValue("id");
                    premiere[0] = id;
                }
            }
        });
        if (premiere[0] != null && parties.containsKey("xl/_rels/workbook.xml.rels")) {
            final Map<String, String> cibles = new HashMap<>();
            analyser(parties.get("xl/_rels/workbook.xml.rels"), new DefaultHandler() {
                @Override public void startElement(String uri, String local, String qName, Attributes a) {
                    if (qName.equals("Relationship") || qName.endsWith(":Relationship")) cibles.put(a.getValue("Id"), a.getValue("Target"));
                }
            });
            String cible = cibles.get(premiere[0]);
            if (cible != null) {
                cible = cible.replace('\\', '/');
                String chemin = cible.startsWith("/") ? cible.substring(1) : "xl/" + cible;
                if (parties.containsKey(chemin)) return chemin;
            }
        }
        // 2) à défaut : la première feuille par ordre alphabétique (sheet1.xml, sheet2.xml...)
        TreeMap<String, byte[]> feuilles = new TreeMap<>();
        for (Map.Entry<String, byte[]> e : parties.entrySet()) {
            if (e.getKey().startsWith("xl/worksheets/")) feuilles.put(e.getKey(), e.getValue());
        }
        return feuilles.isEmpty() ? null : feuilles.firstKey();
    }

    private static List<String> lireChainesPartagees(byte[] contenu) throws IOException {
        final List<String> chaines = new ArrayList<>();
        analyser(contenu, new DefaultHandler() {
            private StringBuilder courant;
            private boolean dansTexte;
            private int dansPhonetique;

            @Override public void startElement(String uri, String local, String qName, Attributes a) {
                if (qName.equals("si")) courant = new StringBuilder();
                else if (qName.equals("rPh")) dansPhonetique++;
                else if (qName.equals("t") && dansPhonetique == 0) dansTexte = true;
            }
            @Override public void characters(char[] ch, int start, int length) {
                if (dansTexte && courant != null) courant.append(ch, start, length);
            }
            @Override public void endElement(String uri, String local, String qName) {
                if (qName.equals("t")) dansTexte = false;
                else if (qName.equals("rPh")) dansPhonetique--;
                else if (qName.equals("si") && courant != null) { chaines.add(courant.toString()); courant = null; }
            }
        });
        return chaines;
    }

    private static List<List<String>> lireFeuille(byte[] contenu, final List<String> partages) throws IOException {
        final TreeMap<Integer, TreeMap<Integer, String>> cellules = new TreeMap<>();
        analyser(contenu, new DefaultHandler() {
            private int ligne = -1;
            private int colonneSuivante = 0;
            private int colonne;
            private String type;
            private StringBuilder valeur;
            private StringBuilder texteInline;
            private boolean dansValeur, dansTexteInline, dansCellule;
            private int dansPhonetique;

            @Override public void startElement(String uri, String local, String qName, Attributes a) {
                if (qName.equals("row")) {
                    String r = a.getValue("r");
                    ligne = (r != null && r.matches("\\d+")) ? Integer.parseInt(r) - 1 : ligne + 1;
                    colonneSuivante = 0;
                } else if (qName.equals("c")) {
                    String ref = a.getValue("r");
                    colonne = (ref != null) ? indexColonne(ref) : colonneSuivante;
                    if (colonne < 0) colonne = colonneSuivante;
                    colonneSuivante = colonne + 1;
                    type = a.getValue("t");
                    valeur = new StringBuilder();
                    texteInline = new StringBuilder();
                    dansCellule = true;
                } else if (dansCellule && qName.equals("v")) {
                    dansValeur = true;
                } else if (dansCellule && qName.equals("rPh")) {
                    dansPhonetique++;
                } else if (dansCellule && qName.equals("t") && dansPhonetique == 0) {
                    dansTexteInline = true;
                }
            }
            @Override public void characters(char[] ch, int start, int length) {
                if (dansValeur) valeur.append(ch, start, length);
                else if (dansTexteInline) texteInline.append(ch, start, length);
            }
            @Override public void endElement(String uri, String local, String qName) {
                if (qName.equals("v")) dansValeur = false;
                else if (qName.equals("t")) dansTexteInline = false;
                else if (qName.equals("rPh")) dansPhonetique--;
                else if (qName.equals("c") && dansCellule) {
                    dansCellule = false;
                    String texte = valeurCellule(type, valeur.toString(), texteInline.toString(), partages);
                    if (!texte.isEmpty() && ligne >= 0) {
                        TreeMap<Integer, String> l = cellules.get(ligne);
                        if (l == null) { l = new TreeMap<>(); cellules.put(ligne, l); }
                        l.put(colonne, texte);
                    }
                }
            }
        });

        List<List<String>> resultat = new ArrayList<>();
        if (cellules.isEmpty()) return resultat;
        int derniereLigne = cellules.lastKey();
        for (int r = 0; r <= derniereLigne; r++) {
            List<String> ligne = new ArrayList<>();
            TreeMap<Integer, String> l = cellules.get(r);
            if (l != null) {
                int derniere = l.lastKey();
                for (int c = 0; c <= derniere; c++) ligne.add(l.containsKey(c) ? l.get(c) : "");
            }
            resultat.add(ligne);
        }
        return resultat;
    }

    private static String valeurCellule(String type, String v, String inline, List<String> partages) {
        if ("inlineStr".equals(type)) return inline;
        if ("s".equals(type)) {
            try {
                int i = Integer.parseInt(v.trim());
                return i >= 0 && i < partages.size() ? partages.get(i) : "";
            } catch (NumberFormatException e) {
                return "";
            }
        }
        if ("b".equals(type)) return v.trim().equals("1") ? "TRUE" : "FALSE";
        if ("e".equals(type)) return "";
        if ("str".equals(type) || "d".equals(type)) return v;
        // nombre (type "n" ou absent) : 12.0 -> 12 ; 1.2E3 -> 1200
        String t = v.trim();
        if (t.isEmpty()) return inline;
        try {
            return new BigDecimal(t).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException e) {
            return t;
        }
    }

    /** "B3" -> 1 ; "AA10" -> 26 ; -1 si illisible. */
    static int indexColonne(String ref) {
        int n = 0;
        int i = 0;
        while (i < ref.length() && Character.isLetter(ref.charAt(i))) {
            char c = Character.toUpperCase(ref.charAt(i));
            if (c < 'A' || c > 'Z') return -1;
            n = n * 26 + (c - 'A' + 1);
            i++;
        }
        return i == 0 ? -1 : n - 1;
    }
}
