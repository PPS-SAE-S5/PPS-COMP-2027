package com.pps.parapente.service

import com.pps.parapente.data.AppDatabase
import com.pps.parapente.data.Repository
import com.pps.parapente.sync.ComparaisonBase
import com.pps.parapente.sync.RapportSync
import com.pps.parapente.sync.SyncConfig
import com.pps.parapente.sync.SyncService
import kotlinx.coroutines.CancellationException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** "04/12/2026 14:05" */
internal fun maintenantTexte(): String = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date())

/**
 * Chargement des données de la base en ligne juste après une connexion réussie (invité compris) :
 * réception seule, comptes exclus. Un échec ne bloque pas : on travaille avec les données du téléphone.
 */
class ChargementDonnees(private val db: AppDatabase, private val config: SyncConfig) {

    /** Message à afficher en cas d'échec, null si les données ont été chargées ou si rien n'est configuré. */
    suspend fun charger(): String? {
        if (!config.estConfigure()) return null
        try {
            SyncService(db, config).recevoirNouveautes()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return "Les données n'ont pas pu être récupérées depuis la base en ligne (${raison(e)}). " +
                "Vous travaillez avec les données de cet appareil, elles seront rechargées à la prochaine connexion."
        }
        config.derniereSync = maintenantTexte()
        return null
    }
}

/**
 * Bandeau de synchronisation rapide, partagé par la saisie des résultats (scores) et la gestion des comptes.
 * Vert pâle : rien à envoyer. Rouge pâle : au moins un élément n'a pas encore été envoyé.
 */
class RappelSynchro private constructor(
    private val libelles: Libelles,
    private val config: SyncConfig,
    private val compteur: suspend () -> Int,
    private val synchronisation: suspend () -> RapportSync
) {
    class Bandeau(val aEnvoyer: Boolean, val configure: Boolean, val message: String)

    class Resultat(val reussi: Boolean, val message: String)

    private class Libelles(
        /** "score", "compte" */
        val nom: String,
        val texteBouton: String,
        /** Vrai si la synchronisation reçoit aussi des éléments. */
        val recoit: Boolean,
        /** Pourquoi un élément peut rester en attente après une synchronisation réussie. */
        val causeRestants: String?
    )

    val texteBouton: String get() = libelles.texteBouton

    suspend fun etat(): Bandeau {
        val n = compteur()
        val configure = config.estConfigure()
        if (n == 0) return Bandeau(false, configure, "Tous les ${libelles.nom}s de cet appareil ont été envoyés.")
        val suite = if (configure) " vers la base en ligne."
        else " : synchronisation en ligne non configurée (écran « Synchronisation en ligne »)."
        return Bandeau(true, configure, enAttente(n, "n'a pas encore été envoyé", "n'ont pas encore été envoyés") + suite)
    }

    suspend fun synchroniser(): Resultat {
        if (!config.estConfigure()) {
            return Resultat(
                false,
                "Synchronisation impossible : l'adresse et la clé de la base en ligne ne sont pas configurées " +
                    "(écran « Synchronisation en ligne »)."
            )
        }
        val rapport = try {
            synchronisation()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Resultat(
                false,
                "Échec de la synchronisation des ${libelles.nom}s : ${raisonPhrase(e)} " +
                    "Les ${libelles.nom}s restent enregistrés sur cet appareil."
            )
        }
        config.derniereSync = maintenantTexte()
        var bilan = bilan(rapport)
        if (!rapport.avertissement.isNullOrBlank()) bilan += " ⚠ " + rapport.avertissement
        if (rapport.comptesEnConflit.isNotEmpty()) {
            return Resultat(false, bilan + " " + SyncService.messageConflitComptes(rapport.comptesEnConflit))
        }
        val restants = try { compteur() } catch (e: Exception) { 0 }
        if (restants > 0) {
            val cause = libelles.causeRestants ?: "réessayez la synchronisation."
            return Resultat(false, "$bilan " + enAttente(restants, "n'a pas pu être envoyé", "n'ont pas pu être envoyés") + " : " + cause)
        }
        return Resultat(true, bilan)
    }

    /** "Scores synchronisés (date) : 2 reçus, 1 envoyé." ou "Comptes envoyés (date) : 1 envoyé." */
    private fun bilan(r: RapportSync): String {
        val scores = libelles.recoit
        val recus = if (scores) r.resultatsRecus else 0
        val envoyes = if (scores) r.resultatsEnvoyes else r.utilisateursEnvoyes
        val nom = libelles.nom.replaceFirstChar { it.uppercase() } + "s"
        val debut = nom + (if (libelles.recoit) " synchronisés (" else " envoyés (") + maintenantTexte() + ") : "
        val reception = if (libelles.recoit) "$recus " + (if (recus > 1) "reçus, " else "reçu, ") else ""
        return debut + reception + envoyes + if (envoyes > 1) " envoyés." else " envoyé."
    }

    private fun enAttente(n: Int, singulier: String, pluriel: String): String =
        if (n == 1) "1 ${libelles.nom} $singulier" else "$n ${libelles.nom}s $pluriel"

    companion object {
        /** Saisie des résultats : reçoit les scores des autres appareils puis envoie ceux d'ici. */
        fun pourScores(repo: Repository, db: AppDatabase, config: SyncConfig) = RappelSynchro(
            Libelles(
                "score", "Synchroniser les scores", true,
                "son pilote ou son épreuve n'est pas encore dans la base en ligne. Une synchronisation complète " +
                    "(écran « Synchronisation en ligne », par un administrateur ou le responsable de l'épreuve) est nécessaire."
            ),
            config, { repo.compterScoresAEnvoyer() }, { SyncService(db, config).synchroniserScores() }
        )

        /** Gestion des comptes : envoie les comptes créés ou modifiés ici. */
        fun pourComptes(repo: Repository, db: AppDatabase, config: SyncConfig) = RappelSynchro(
            Libelles("compte", "Envoyer les comptes", false, null),
            config, { repo.compterComptesAEnvoyer() }, { SyncService(db, config).envoyerComptesAEnvoyer() }
        )
    }
}

/**
 * Indicateur d'état des données du tableau de bord :
 * vert = rien à envoyer et rien de plus récent en ligne ; orange = scores ou comptes en attente d'envoi ;
 * rouge = la base en ligne a des données plus récentes (le rouge l'emporte sur l'orange) ;
 * gris = état non vérifiable (synchronisation non configurée, base en ligne injoignable) et rien à envoyer.
 */
class EtatDonnees(private val repo: Repository, private val db: AppDatabase, private val config: SyncConfig) {

    enum class Couleur { VERT, ORANGE, ROUGE, GRIS }

    class Etat(val couleur: Couleur, val texte: String, val detail: String)

    suspend fun evaluer(): Etat {
        val attente = try {
            enAttente(repo.compterScoresAEnvoyer(), repo.compterComptesAEnvoyer())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Etat(Couleur.GRIS, "État des données inconnu", "Lecture de la base du téléphone impossible : ${raisonPhrase(e)}")
        }
        if (!config.estConfigure()) {
            val detail = "Synchronisation en ligne non configurée : impossible de comparer avec la base en ligne."
            return if (attente == null) Etat(Couleur.GRIS, "Synchronisation non configurée", detail)
            else Etat(Couleur.ORANGE, "Données en attente d'envoi", "$attente\n$detail")
        }
        val enRetard = try {
            ComparaisonBase(db, config).enRetardParTable()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val detail = "Base en ligne non vérifiée : ${raisonPhrase(e)}"
            return if (attente == null) Etat(Couleur.GRIS, "Données non vérifiées", detail)
            else Etat(Couleur.ORANGE, "Données en attente d'envoi", "$attente\n$detail")
        }
        val total = enRetard.values.sum()
        if (total > 0) {
            var detail = (if (total == 1) "1 modification en ligne n'est pas encore sur cet appareil"
            else "$total modifications en ligne ne sont pas encore sur cet appareil") +
                " (" + enRetard.entries.joinToString(", ") { "${it.key} : ${it.value}" } + ").\n" +
                "Déconnectez-vous puis reconnectez-vous pour les charger."
            if (attente != null) detail += "\n$attente"
            return Etat(Couleur.ROUGE, "Données en retard", detail)
        }
        if (attente != null) {
            return Etat(
                Couleur.ORANGE, "Données en attente d'envoi",
                "$attente\nUtilisez le bouton de synchronisation de la saisie des résultats ou de la gestion des comptes."
            )
        }
        return Etat(Couleur.VERT, "Données à jour", "Rien à envoyer, et rien de plus récent dans la base en ligne.")
    }

    companion object {
        /** "2 scores et 1 compte en attente d'envoi.", ou null s'il n'y a rien. */
        fun enAttente(scores: Int, comptes: Int): String? {
            val parties = buildList {
                if (scores > 0) add("$scores " + if (scores > 1) "scores" else "score")
                if (comptes > 0) add("$comptes " + if (comptes > 1) "comptes" else "compte")
            }
            return if (parties.isEmpty()) null else parties.joinToString(" et ") + " en attente d'envoi."
        }
    }
}
