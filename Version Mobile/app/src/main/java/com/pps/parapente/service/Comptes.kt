package com.pps.parapente.service

import com.pps.parapente.data.ErreurMetier
import com.pps.parapente.data.Invite
import com.pps.parapente.data.MessageErreur
import com.pps.parapente.data.Repository
import com.pps.parapente.data.Role
import com.pps.parapente.data.Securite
import com.pps.parapente.data.UtilisateurEntity
import com.pps.parapente.sync.CompteDistant
import com.pps.parapente.sync.ComptesSupabase
import com.pps.parapente.sync.SyncConfig
import kotlinx.coroutines.CancellationException

/** Raison lisible d'un échec, sans point final (elle est insérée dans une phrase). */
internal fun raison(e: Throwable): String = MessageErreur.traduire(e).trim().trimEnd('.')

/** Raison lisible d'un échec, terminée par un point. */
internal fun raisonPhrase(e: Throwable): String = raison(e) + "."

/** Rôle lu en ligne, null s'il est inconnu de l'application. */
internal fun roleConnu(role: String?): Role? = Role.values().firstOrNull { it.name == role?.trim() }

private fun cle(identifiant: String?): String = identifiant?.trim()?.lowercase() ?: ""

/** Source des comptes en ligne, null si la synchronisation n'est pas configurée. */
private fun source(config: SyncConfig): ComptesSupabase? = if (config.estConfigure()) ComptesSupabase(config) else null

/**
 * Vérification des comptes au démarrage, pendant l'écran de chargement :
 * - le compte invité est recréé s'il manque ;
 * - un compte de l'appareil absent en ligne est supprimé (sauf invité, admin et comptes pas encore envoyés) ;
 * - un compte modifié en ligne plus récemment est mis à jour ici.
 * Base en ligne vide : rien n'est supprimé. Hors ligne : rien ne change et un message l'explique.
 */
class VerificationComptes(private val repo: Repository, private val config: SyncConfig) {

    enum class Etat { A_JOUR, HORS_LIGNE, NON_CONFIGURE, BASE_EN_LIGNE_VIDE }

    /** message vide : rien à signaler sur l'écran de connexion. */
    data class Resultat(val etat: Etat, val message: String)

    suspend fun verifier(etape: (String) -> Unit): Resultat {
        etape("Vérification des comptes invité et admin…")
        repo.verifierCompteInvite()

        etape("Connexion à la base en ligne…")
        val distante = source(config) ?: return Resultat(Etat.NON_CONFIGURE, MESSAGE_NON_CONFIGURE)
        val enLigne = try {
            distante.lister()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Resultat(Etat.HORS_LIGNE, MESSAGE_HORS_LIGNE)
        }

        etape("Comparaison des comptes avec la base en ligne…")
        if (enLigne.isEmpty()) return Resultat(Etat.BASE_EN_LIGNE_VIDE, MESSAGE_BASE_VIDE)

        val parIdentifiant = enLigne.associateBy { cle(it.identifiant) }
        val aSupprimer = mutableListOf<UtilisateurEntity>()
        val aMettreAJour = mutableListOf<Pair<UtilisateurEntity, CompteDistant>>()
        for (local in repo.utilisateurs()) {
            // Compte créé ici et pas encore envoyé : normal qu'il manque en ligne ; un homonyme en ligne
            // ne le remplace pas (le conflit est signalé à l'envoi).
            if (local.aCreer) continue
            val k = cle(local.identifiant)
            val distant = parIdentifiant[k]
            if (distant == null) {
                if (k != cle(Invite.IDENTIFIANT) && k != "admin") aSupprimer.add(local)
            } else if (distant.majLe != null && distant.majLe > local.updatedAt && roleConnu(distant.role) != null) {
                aMettreAJour.add(local to distant)
            }
        }
        if (aSupprimer.isEmpty() && aMettreAJour.isEmpty()) return Resultat(Etat.A_JOUR, "")

        etape("Mise à jour des comptes de cet appareil…")
        repo.enTransaction {
            aSupprimer.forEach { repo.supprimerUtilisateur(it) }
            aMettreAJour.forEach { (local, d) ->
                repo.mettreAJourCompteDepuisEnLigne(local, d.motDePasseHache, roleConnu(d.role)!!, d.actif, d.majLe)
            }
        }
        return Resultat(Etat.A_JOUR, "")
    }

    companion object {
        // Messages courts et sans jargon : ils s'affichent sur l'écran de connexion, devant tout le monde.
        const val MESSAGE_HORS_LIGNE = "Base en ligne injoignable : seuls les comptes déjà utilisés sur cet appareil " +
            "peuvent se connecter."
        const val MESSAGE_NON_CONFIGURE = "Cette installation n'est pas reliée à la base en ligne. " +
            "Contactez l'administrateur de l'application."
        const val MESSAGE_BASE_VIDE = "Aucun compte en ligne : les comptes de cet appareil ont été conservés."
    }
}

/**
 * Connexion depuis l'écran de connexion. Un compte absent de l'appareil est cherché en ligne :
 * si le mot de passe correspond, il est copié ici puis connecté.
 */
class Connexion(private val repo: Repository, private val config: SyncConfig) {

    enum class Statut {
        CONNECTE,
        IDENTIFIANTS_INCORRECTS,
        /** Compte absent de l'appareil, et l'appareil n'est pas relié à la base en ligne (rien à interroger). */
        NON_CONFIGURE,
        /** Compte absent de l'appareil, et la base en ligne n'a pas répondu (pas d'Internet, délai dépassé...). */
        BASE_INJOIGNABLE
    }

    data class Issue(val statut: Statut, val utilisateur: UtilisateurEntity? = null)

    suspend fun connecter(identifiant: String, motDePasse: String): Issue {
        if (repo.compteExiste(identifiant)) return issue(repo.seConnecter(identifiant, motDePasse))

        val distante = source(config) ?: return Issue(Statut.NON_CONFIGURE)
        val compte = try {
            distante.trouver(identifiant)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Issue(Statut.BASE_INJOIGNABLE)
        }
        if (compte == null || !compte.actif) return Issue(Statut.IDENTIFIANTS_INCORRECTS)
        val role = roleConnu(compte.role)
        if (role == null || Securite.hacher(motDePasse) != compte.motDePasseHache) return Issue(Statut.IDENTIFIANTS_INCORRECTS)

        repo.creerCompteDepuisEnLigne(compte.identifiant, compte.motDePasseHache, role, true, compte.majLe)
        return issue(repo.seConnecter(compte.identifiant, motDePasse))
    }

    private fun issue(u: UtilisateurEntity?) =
        if (u != null) Issue(Statut.CONNECTE, u) else Issue(Statut.IDENTIFIANTS_INCORRECTS)

    companion object {
        // Deux causes, deux messages : l'ancien message disait toujours « une connexion Internet est nécessaire », même quand
        // le téléphone était bien connecté. La liaison avec la base en ligne est intégrée à l'application (local.properties
        // à la compilation) : « non configuré » ne peut arriver que si ce fichier était absent ou vide au moment de compiler.
        const val MESSAGE_NON_CONFIGURE = "Ce compte n'est pas encore sur cet appareil, et cette installation n'est pas " +
            "reliée à la base en ligne. Contactez l'administrateur de l'application."
        const val MESSAGE_INJOIGNABLE = "Ce compte n'est pas encore sur cet appareil et la base en ligne ne répond pas. " +
            "Vérifiez la connexion Internet, puis réessayez."
    }
}

/**
 * Création d'un compte depuis la gestion des comptes. Quand la synchronisation est configurée, l'identifiant
 * doit être libre en ligne (majuscules et minuscules confondues), donc Internet est nécessaire.
 */
class CreationCompte(private val repo: Repository, private val config: SyncConfig) {

    enum class Etat { CREE, IDENTIFIANT_PRIS, HORS_LIGNE }

    data class Resultat(val etat: Etat, val message: String)

    suspend fun creer(identifiant: String, motDePasse: String, role: Role?): Resultat {
        val id = identifiant.trim()
        if (id.isEmpty() || motDePasse.isEmpty() || role == null)
            throw ErreurMetier("Identifiant, mot de passe et rôle sont obligatoires.")
        if (repo.compteExiste(id)) {
            return Resultat(
                Etat.IDENTIFIANT_PRIS,
                "Un compte avec cet identifiant existe déjà sur cet appareil (les majuscules/minuscules ne comptent pas)."
            )
        }
        val distante = source(config)
        if (distante != null) {
            val existeEnLigne = try {
                distante.existe(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return Resultat(
                    Etat.HORS_LIGNE,
                    "Une connexion Internet est nécessaire pour créer un compte : l'identifiant doit être vérifié " +
                        "dans la base en ligne. " + raisonPhrase(e)
                )
            }
            if (existeEnLigne) {
                return Resultat(
                    Etat.IDENTIFIANT_PRIS,
                    "Le compte « $id » existe déjà dans la base en ligne (les majuscules/minuscules ne comptent pas). " +
                        "Choisissez un autre identifiant."
                )
            }
        }
        repo.creerUtilisateur(id, motDePasse, role)
        return Resultat(
            Etat.CREE,
            if (distante != null) "Compte « $id » créé. Envoyez-le en ligne avec le bouton du bandeau."
            else "Compte « $id » créé sur cet appareil (synchronisation en ligne non configurée)."
        )
    }
}

/**
 * Suppression d'un compte : en ligne d'abord, puis sur l'appareil. Hors ligne, rien n'est supprimé,
 * sinon le compte serait recopié ici à sa prochaine connexion.
 */
class SuppressionCompte(private val repo: Repository, private val config: SyncConfig) {

    enum class Etat { SUPPRIME_PARTOUT, SUPPRIME_ICI, ECHEC_EN_LIGNE }

    data class Resultat(val etat: Etat, val message: String)

    suspend fun supprimer(compte: UtilisateurEntity): Resultat {
        val id = compte.identifiant
        val distante = source(config)
        if (distante == null) {
            repo.supprimerUtilisateur(compte)
            return Resultat(Etat.SUPPRIME_ICI, "Compte « $id » supprimé de cet appareil (synchronisation en ligne non configurée).")
        }
        try {
            distante.supprimer(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Resultat(
                Etat.ECHEC_EN_LIGNE,
                "Compte « $id » non supprimé : ${raisonPhrase(e)} Une connexion à la base en ligne est nécessaire, " +
                    "sinon le compte serait recopié ici à sa prochaine connexion. Vous pouvez le désactiver en attendant."
            )
        }
        repo.supprimerUtilisateur(compte)
        return Resultat(Etat.SUPPRIME_PARTOUT, "Compte « $id » supprimé, en ligne et sur cet appareil.")
    }
}
