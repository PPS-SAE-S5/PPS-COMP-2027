package com.pps.parapente.util;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Lecture et écriture de classeurs Excel (.xlsx) simples, sans bibliothèque externe. */
public final class Xlsx {

    /** Feuille à écrire : la première ligne est l'en-tête. Les {@link Number} sont écrits comme nombres. */
    public record Feuille(String nom, List<List<Object>> lignes) {}

    private static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>";
    private static final String NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String NS_REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.";
    private static final int TAILLE_MAX_PARTIE = 20_000_000;

    private Xlsx() {}

    /**
     * Lit la première feuille d'un classeur. Une cellule vide donne une chaîne vide ;
     * l'indice d'une ligne dans la liste est son numéro Excel moins 1.
     *
     * @throws IOException si le fichier n'est pas un classeur .xlsx lisible
     */
    public static List<List<String>> lire(Path fichier) throws IOException {
        try (ZipFile zip = new ZipFile(fichier.toFile())) {
            List<String> partagees = new ArrayList<>();
            if (zip.getEntry("xl/sharedStrings.xml") != null) {
                NodeList si = analyser(zip, "xl/sharedStrings.xml").getElementsByTagNameNS("*", "si");
                for (int i = 0; i < si.getLength(); i++) partagees.add(texte((Element) si.item(i)));
            }
            List<List<String>> lignes = new ArrayList<>();
            NodeList rows = analyser(zip, premiereFeuille(zip)).getElementsByTagNameNS("*", "row");
            for (int i = 0; i < rows.getLength(); i++) {
                Element row = (Element) rows.item(i);
                int numero = row.hasAttribute("r") ? Integer.parseInt(row.getAttribute("r")) : lignes.size() + 1;
                if (numero > 100_000) break;
                while (lignes.size() < numero - 1) lignes.add(new ArrayList<>());
                List<String> ligne = new ArrayList<>();
                NodeList cellules = row.getElementsByTagNameNS("*", "c");
                for (int j = 0; j < cellules.getLength(); j++) {
                    Element c = (Element) cellules.item(j);
                    int colonne = c.hasAttribute("r") ? colonne(c.getAttribute("r")) : ligne.size();
                    if (colonne > 16_383) continue;
                    while (ligne.size() < colonne) ligne.add("");
                    ligne.add(valeur(c, partagees));
                }
                lignes.add(ligne);
            }
            return lignes;
        } catch (RuntimeException e) {
            throw new IOException("Fichier Excel illisible", e);
        }
    }

    private static String valeur(Element c, List<String> partagees) {
        String type = c.getAttribute("t");
        if (type.equals("inlineStr")) return texte(c);
        NodeList v = c.getElementsByTagNameNS("*", "v");
        if (v.getLength() == 0) return "";
        String brut = v.item(0).getTextContent();
        if (type.equals("s")) return partagees.get(Integer.parseInt(brut.trim()));
        if (type.isEmpty() || type.equals("n")) {
            // 12.0 -> 12 et 1.2345E7 -> 12345000 (numéros de licence)
            return new java.math.BigDecimal(brut.trim()).stripTrailingZeros().toPlainString();
        }
        return brut;
    }

    /** Concatène les balises t (texte enrichi compris), sans les annotations phonétiques. */
    private static String texte(Element e) {
        StringBuilder sb = new StringBuilder();
        NodeList t = e.getElementsByTagNameNS("*", "t");
        for (int i = 0; i < t.getLength(); i++) {
            if (!"rPh".equals(t.item(i).getParentNode().getLocalName())) sb.append(t.item(i).getTextContent());
        }
        return sb.toString();
    }

    /** Chemin de la première feuille dans l'ordre des onglets. */
    private static String premiereFeuille(ZipFile zip) throws IOException {
        Element feuille = (Element) analyser(zip, "xl/workbook.xml").getElementsByTagNameNS("*", "sheet").item(0);
        String id = feuille.getAttributeNS(NS_REL, "id");
        NodeList relations = analyser(zip, "xl/_rels/workbook.xml.rels").getElementsByTagNameNS("*", "Relationship");
        for (int i = 0; i < relations.getLength(); i++) {
            Element r = (Element) relations.item(i);
            if (r.getAttribute("Id").equals(id)) {
                String cible = r.getAttribute("Target");
                return cible.startsWith("/") ? cible.substring(1) : "xl/" + cible;
            }
        }
        throw new IOException("Aucune feuille dans le classeur");
    }

    private static Document analyser(ZipFile zip, String nom) throws IOException {
        ZipEntry entree = zip.getEntry(nom);
        if (entree == null) throw new IOException("Partie absente du classeur : " + nom);
        try (var in = zip.getInputStream(entree)) {
            byte[] contenu = in.readNBytes(TAILLE_MAX_PARTIE + 1);
            if (contenu.length > TAILLE_MAX_PARTIE) throw new IOException("Classeur trop volumineux");
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            return f.newDocumentBuilder().parse(new ByteArrayInputStream(contenu));
        } catch (ParserConfigurationException | SAXException e) {
            throw new IOException("Fichier Excel illisible", e);
        }
    }

    private static int colonne(String reference) {
        int n = 0;
        for (int i = 0; i < reference.length() && Character.isLetter(reference.charAt(i)); i++) {
            n = n * 26 + (Character.toUpperCase(reference.charAt(i)) - 'A' + 1);
        }
        return n - 1;
    }

    /** Écrit un classeur ; les noms de feuilles sont rendus valides et uniques. */
    public static void ecrire(Path fichier, List<Feuille> feuilles) throws IOException {
        StringBuilder types = new StringBuilder();
        StringBuilder onglets = new StringBuilder();
        StringBuilder relations = new StringBuilder();
        Set<String> noms = new HashSet<>();
        try (OutputStream out = Files.newOutputStream(fichier); ZipOutputStream zip = new ZipOutputStream(out)) {
            for (int i = 0; i < feuilles.size(); i++) {
                int n = i + 1;
                ajouter(zip, "xl/worksheets/sheet" + n + ".xml", feuilleXml(feuilles.get(i).lignes()));
                types.append("<Override PartName=\"/xl/worksheets/sheet").append(n)
                        .append(".xml\" ContentType=\"").append(TYPE).append("worksheet+xml\"/>");
                onglets.append("<sheet name=\"").append(echapper(nomUnique(feuilles.get(i).nom(), noms)))
                        .append("\" sheetId=\"").append(n).append("\" r:id=\"rId").append(n).append("\"/>");
                relations.append("<Relationship Id=\"rId").append(n).append("\" Type=\"").append(NS_REL)
                        .append("/worksheet\" Target=\"worksheets/sheet").append(n).append(".xml\"/>");
            }
            relations.append("<Relationship Id=\"rIdStyles\" Type=\"").append(NS_REL)
                    .append("/styles\" Target=\"styles.xml\"/>");
            ajouter(zip, "[Content_Types].xml", XML
                    + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                    + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                    + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                    + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"" + TYPE + "sheet.main+xml\"/>"
                    + "<Override PartName=\"/xl/styles.xml\" ContentType=\"" + TYPE + "styles+xml\"/>"
                    + types + "</Types>");
            ajouter(zip, "_rels/.rels", XML
                    + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                    + "<Relationship Id=\"rId1\" Type=\"" + NS_REL + "/officeDocument\" Target=\"xl/workbook.xml\"/>"
                    + "</Relationships>");
            ajouter(zip, "xl/workbook.xml", XML + "<workbook xmlns=\"" + NS + "\" xmlns:r=\"" + NS_REL + "\">"
                    + "<sheets>" + onglets + "</sheets></workbook>");
            ajouter(zip, "xl/_rels/workbook.xml.rels", XML
                    + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                    + relations + "</Relationships>");
            // style 0 : normal ; style 1 : gras (en-tête)
            ajouter(zip, "xl/styles.xml", XML + "<styleSheet xmlns=\"" + NS + "\">"
                    + "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font>"
                    + "<font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>"
                    + "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill>"
                    + "<fill><patternFill patternType=\"gray125\"/></fill></fills>"
                    + "<borders count=\"1\"><border/></borders>"
                    + "<cellStyleXfs count=\"1\"><xf/></cellStyleXfs>"
                    + "<cellXfs count=\"2\"><xf xfId=\"0\"/><xf xfId=\"0\" fontId=\"1\" applyFont=\"1\"/></cellXfs>"
                    + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>"
                    + "</styleSheet>");
        }
    }

    private static String feuilleXml(List<List<Object>> lignes) {
        int colonnes = lignes.stream().mapToInt(List::size).max().orElse(1);
        StringBuilder sb = new StringBuilder(XML).append("<worksheet xmlns=\"").append(NS).append("\">")
                .append("<cols><col min=\"1\" max=\"").append(Math.max(1, colonnes))
                .append("\" width=\"18\" customWidth=\"1\"/></cols><sheetData>");
        for (int i = 0; i < lignes.size(); i++) {
            sb.append("<row r=\"").append(i + 1).append("\">");
            for (Object v : lignes.get(i)) {
                String style = i == 0 ? " s=\"1\"" : "";
                if (v == null) {
                    sb.append("<c").append(style).append("/>");
                } else if (v instanceof Number n) {
                    sb.append("<c").append(style).append("><v>").append(n).append("</v></c>");
                } else {
                    // texte « en ligne » : jamais interprété comme une formule
                    sb.append("<c t=\"inlineStr\"").append(style).append("><is><t xml:space=\"preserve\">")
                            .append(echapper(v.toString())).append("</t></is></c>");
                }
            }
            sb.append("</row>");
        }
        return sb.append("</sheetData></worksheet>").toString();
    }

    /** Nom d'onglet accepté par Excel : 31 caractères au plus, sans []:*?/\ et sans doublon. */
    private static String nomUnique(String nom, Set<String> pris) {
        String base = (nom == null ? "" : nom).replaceAll("[\\[\\]:*?/\\\\]", " ")
                .replaceAll("^'+|'+$", "").trim();
        if (base.isEmpty()) base = "Feuille";
        String candidat = base.substring(0, Math.min(31, base.length()));
        for (int i = 2; !pris.add(candidat.toLowerCase(Locale.ROOT)); i++) {
            String suffixe = " (" + i + ")";
            candidat = base.substring(0, Math.min(31 - suffixe.length(), base.length())) + suffixe;
        }
        return candidat;
    }

    private static String echapper(String s) {
        return s.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]", "")
                .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static void ajouter(ZipOutputStream zip, String nom, String contenu) throws IOException {
        zip.putNextEntry(new ZipEntry(nom));
        zip.write(contenu.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
