package com.pps.parapente.service;

import com.pps.parapente.model.Epreuve;
import com.pps.parapente.model.FiltreCategorie;
import com.pps.parapente.model.FiltreGenre;
import com.pps.parapente.model.LigneClassement;
import com.pps.parapente.model.Pilote;
import com.pps.parapente.model.Resultat;
import com.pps.parapente.util.Xlsx;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Export des classements en Excel (issue #49) : une feuille « Général » puis une feuille par épreuve,
 * avec les filtres genre / catégorie choisis. Mêmes règles d'affichage que l'écran « Classements ».
 */
public class ExportClassementExcelService {

    private final ClassementService classementService = new ClassementService();
    private final EpreuveService epreuveService = new EpreuveService();

    public void exporter(Path fichier, FiltreGenre genre, FiltreCategorie categorie) throws IOException, SQLException {
        List<Epreuve> epreuves = epreuveService.listerToutes();
        List<Xlsx.Feuille> feuilles = new ArrayList<>();
        feuilles.add(feuilleGenerale(epreuves, genre, categorie));
        for (Epreuve e : epreuves) {
            if (e.isAfficherClassement()) feuilles.add(feuilleEpreuve(e, genre, categorie));
        }
        Xlsx.ecrire(fichier, feuilles);
    }

    private Xlsx.Feuille feuilleGenerale(List<Epreuve> epreuves, FiltreGenre genre, FiltreCategorie categorie)
            throws SQLException {
        List<Epreuve> colonnes = epreuves.stream()
                .filter(e -> e.isActif() && e.isCompteDansGeneral() && e.isAfficherClassement())
                .toList();
        List<List<Object>> lignes = new ArrayList<>();
        List<Object> entete = entete();
        colonnes.forEach(e -> entete.add(e.getNom()));
        entete.add("TOTAL");
        lignes.add(entete);
        for (LigneClassement l : classementService.calculerClassementGeneral(genre, categorie)) {
            List<Object> ligne = debutLigne(l.getRang(), l.getPilote());
            colonnes.forEach(e -> ligne.add(l.getPointsParEpreuve().getOrDefault(e.getId(), 0.0)));
            ligne.add(l.getTotalPoints());
            lignes.add(ligne);
        }
        return new Xlsx.Feuille("Général", lignes);
    }

    private Xlsx.Feuille feuilleEpreuve(Epreuve epreuve, FiltreGenre genre, FiltreCategorie categorie)
            throws SQLException {
        List<List<Object>> lignes = new ArrayList<>();
        List<Object> entete = entete();
        entete.addAll(Arrays.asList("Valeurs saisies", "Points", "Disqualifié"));
        lignes.add(entete);
        int rang = 1;
        for (Resultat r : classementService.calculerClassementEpreuve(epreuve, genre, categorie)) {
            List<Object> ligne = debutLigne(rang++, r.getPilote());
            ligne.add(r.getValeurs().entrySet().stream()
                    .map(v -> v.getKey() + "=" + v.getValue())
                    .collect(Collectors.joining(", ")));
            ligne.add(r.getPoints());
            ligne.add(r.isDisqualifie() ? "Oui" : "");
            lignes.add(ligne);
        }
        return new Xlsx.Feuille(epreuve.getNom(), lignes);
    }

    private static List<Object> entete() {
        return new ArrayList<>(List.of("Rang", "N° pilote", "Pilote", "Département", "Genre", "Catégorie"));
    }

    private static List<Object> debutLigne(int rang, Pilote p) {
        return new ArrayList<>(Arrays.asList(rang,
                p == null ? null : p.getNumeroPilote(),
                p == null ? "?" : p.getNomComplet(),
                p == null ? null : p.getDepartement(),
                p == null ? null : p.getGenre(),
                p == null ? null : p.getCategorie().getLibelle()));
    }
}
