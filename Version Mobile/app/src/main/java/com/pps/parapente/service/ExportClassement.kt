package com.pps.parapente.service

import com.pps.parapente.data.FiltreCategorie
import com.pps.parapente.data.FiltreGenre
import com.pps.parapente.data.Repository
import com.pps.parapente.data.categorieEnum
import com.pps.parapente.data.fmt
import com.pps.parapente.data.nomComplet
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Export des classements en Excel (.xlsx) : une feuille « Classement général » puis une feuille par épreuve dont le
 * classement est affiché. Les filtres choisis à l'écran (général / hommes / femmes, catégorie) sont appliqués et rappelés
 * en haut de chaque feuille. Les points sont de vrais nombres (triables, additionnables dans Excel).
 */
object ExportClassement {

    const val TYPE_XLSX = ImportPilotesExcel.TYPE_XLSX

    suspend fun feuilles(repo: Repository, filtre: FiltreGenre, categorie: FiltreCategorie): List<Xlsx.Feuille> {
        val epreuves = repo.epreuves()
        val general = repo.classementGeneral(filtre, categorie)
        val colonnes = epreuves.filter { it.epreuve.actif && it.epreuve.compteDansGeneral && it.epreuve.afficherClassement }
        val rappel = "Classement : ${filtre.libelle}  ·  Catégorie : ${categorie.libelle}"
        val exporteLe = "Exporté le " + SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date())

        val resultat = mutableListOf<Xlsx.Feuille>()

        // ---------- Classement général ----------
        val f = Xlsx.Feuille("Classement général")
        f.ajouter(Xlsx.TITRE, "Championnat de France Pompiers de Parapente — Classement général")
        f.ajouter(Xlsx.NORMAL, rappel)
        f.ajouter(Xlsx.NORMAL, exporteLe)
        f.ajouterVide()
        val entete = mutableListOf<Any?>("Rang", "N°", "Pilote", "Département", "Genre", "Catégorie")
        colonnes.forEach { entete.add(it.epreuve.nom) }
        entete.add("TOTAL")
        f.ajouter(Xlsx.ENTETE, *entete.toTypedArray())
        general.forEach { l ->
            val ligne = mutableListOf<Any?>(
                l.rang, l.pilote.numeroPilote, l.pilote.nomComplet, l.pilote.departement, l.pilote.genre,
                l.pilote.categorieEnum.libelle
            )
            colonnes.forEach { c -> ligne.add(arrondi(l.pointsParEpreuve[c.epreuve.id] ?: 0.0)) }
            ligne.add(arrondi(l.total))
            f.ajouter(Xlsx.NORMAL, *ligne.toTypedArray())
        }
        val largeurs = mutableListOf(7, 6, 28, 22, 10, 12)
        colonnes.forEach { largeurs.add(maxOf(12, minOf(it.epreuve.nom.length + 2, 28))) }
        largeurs.add(10)
        f.largeurs(*largeurs.toIntArray()).figer(5)
        resultat.add(f)

        // ---------- Détail de chaque épreuve dont le classement est affiché ----------
        epreuves.filter { it.epreuve.afficherClassement }.forEach { ec ->
            val g = Xlsx.Feuille(ec.epreuve.nom)
            g.ajouter(Xlsx.TITRE, "Classement de l'épreuve : ${ec.epreuve.nom}")
            g.ajouter(Xlsx.NORMAL, rappel)
            g.ajouter(Xlsx.NORMAL, exporteLe)
            g.ajouterVide()
            g.ajouter(
                Xlsx.ENTETE, "Rang", "N°", "Pilote", "Département", "Genre", "Catégorie", "Valeurs saisies", "Points", "Disqualifié"
            )
            repo.classementEpreuve(ec.epreuve.id, filtre, categorie).forEachIndexed { index, r ->
                g.ajouter(
                    Xlsx.NORMAL, index + 1, r.pilote?.numeroPilote, r.pilote?.nomComplet ?: "?", r.pilote?.departement,
                    r.pilote?.genre, r.pilote?.categorieEnum?.libelle,
                    r.valeurs.entries.joinToString(", ") { "${it.key}=${fmt(it.value)}" },
                    arrondi(r.resultat.points), if (r.resultat.disqualifie) "Oui" else ""
                )
            }
            g.largeurs(7, 6, 28, 22, 10, 12, 40, 10, 12).figer(5)
            resultat.add(g)
        }
        return resultat
    }

    fun ecrire(sortie: OutputStream, feuilles: List<Xlsx.Feuille>) = Xlsx.ecrire(sortie, feuilles)

    /** Ex : classement_general_toutes-categories_2026-12-06.xlsx */
    fun nomFichier(filtre: FiltreGenre, categorie: FiltreCategorie): String {
        val genre = when (filtre) {
            FiltreGenre.GENERAL -> "general"
            FiltreGenre.HOMMES -> "hommes"
            FiltreGenre.FEMMES -> "femmes"
        }
        val cat = when (categorie) {
            FiltreCategorie.TOUTES -> "toutes-categories"
            FiltreCategorie.POMPIER -> "pompiers"
            FiltreCategorie.OPEN -> "open"
        }
        return "classement_${genre}_${cat}_" + SimpleDateFormat("yyyy-MM-dd", Locale.FRANCE).format(Date()) + ".xlsx"
    }

    /** 98.30000000000001 -> 98.3 (évite le bruit des calculs en virgule flottante dans Excel). */
    private fun arrondi(v: Double): Double = Math.round(v * 100.0) / 100.0
}
