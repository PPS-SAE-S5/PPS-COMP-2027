package com.pps.parapente.service

import android.content.Context
import android.net.Uri
import com.pps.parapente.data.ErreurMetier
import com.pps.parapente.data.PiloteEntity
import com.pps.parapente.data.RegleCategorie
import com.pps.parapente.data.Repository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream

/**
 * Import des pilotes depuis un fichier Excel (.xlsx) : lecture du fichier choisi dans Android, puis analyse
 * (voir ImportPilotes) SANS rien écrire en base. L'écriture est faite après confirmation, par Repository.importerPilotes.
 */
object ImportPilotesExcel {

    const val TYPE_XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    /** Types proposés dans le sélecteur de fichiers : certains gestionnaires de fichiers ne connaissent pas le type .xlsx. */
    val TYPES_ACCEPTES = arrayOf(TYPE_XLSX, "application/vnd.ms-excel", "application/octet-stream", "*/*")

    const val NOM_MODELE = "modele_import_pilotes.xlsx"

    /**
     * Lit et analyse le fichier. [regleOpen] est la règle des numéros open (ex : "46, 100-199") : elle sert à déduire la
     * catégorie quand le fichier n'a pas de colonne « Catégorie ».
     * @throws ErreurMetier si le fichier est illisible ou inutilisable (message destiné à l'utilisateur)
     */
    suspend fun analyser(contexte: Context, uri: Uri, repo: Repository, regleOpen: String): ImportPilotes.Analyse {
        val lignes = withContext(Dispatchers.IO) {
            try {
                contexte.contentResolver.openInputStream(uri)?.use { Xlsx.lirePremiereFeuille(it) }
                    ?: throw ErreurMetier("Le fichier n'a pas pu être ouvert.")
            } catch (e: IOException) {
                throw ErreurMetier(
                    (e.message ?: "Le fichier n'a pas pu être lu.") +
                        " Seul le format .xlsx est accepté : ouvrez le fichier dans Excel et enregistrez-le en « Classeur Excel (.xlsx) »."
                )
            }
        }
        val existants = repo.pilotes().map { it.versExistant() }
        return try {
            ImportPilotes.analyser(lignes, existants, ImportPilotes.DeduireCategorie { numero ->
                RegleCategorie.deduire(numero, regleOpen).name
            })
        } catch (e: IllegalArgumentException) {
            throw ErreurMetier(e.message ?: "Le fichier ne peut pas être importé.")
        }
    }

    /** Écrit le modèle Excel (feuille « Pilotes » avec les en-têtes + feuille « Aide »). */
    fun ecrireModele(sortie: OutputStream) {
        Xlsx.ecrire(sortie, listOf(ImportPilotes.feuilleModele(), ImportPilotes.feuilleAide()))
    }

    private fun PiloteEntity.versExistant(): ImportPilotes.Existant {
        val e = ImportPilotes.Existant()
        e.id = id
        e.licence = numeroLicence
        e.nom = nom
        e.prenom = prenom
        e.departement = departement
        e.email = email
        e.genre = genre
        e.categorie = categorie
        e.poids = poids
        e.annee = anneeNaissance
        e.numero = numeroPilote
        return e
    }
}
