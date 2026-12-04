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
            return Resultat(Etat.HORS_LIGNE, MESSAGE_HORS_LIGNE.format(raison(e)))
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
        const val MESSAGE_HORS_LIGNE = "Comptes non vérifiés avec la base en ligne (%s). Seuls les comptes " +
            "déjà utilisés sur cet appareil peuvent se connecter ; une connexion Internet est nécessaire " +
            "pour charger un compte lors de sa première connexion."
        const val MESSAGE_NON_CONFIGURE = "Synchronisation en ligne non configurée : seuls les comptes " +
            "déjà présents sur cet appareil peuvent se connecter."
        const val MESSAGE_BASE_VIDE = "La table des comptes en ligne est vide : aucun compte de cet appareil " +
            "n'a été supprimé."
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
        /** Compte absent de l'appareil et base en ligne injoignable ou non configurée. */
        COMPTE_A_CHARGER_HORS_LIGNE
    }

    data class Issue(val statut: Statut, val utilisateur: UtilisateurEntity? = null)

    suspend fun connecter(identifiant: String, motDePasse: String): Issue {
        if (repo.compteExiste(identifiant)) return issue(repo.seConnecter(identifiant, motDePasse))

        val distante = source(config) ?: return Issue(Statut.COMPTE_A_CHARGER_HORS_LIGNE)
        val compte = try {
            distante.trouver(identifiant)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Issue(Statut.COMPTE_A_CHARGER_HORS_LIGNE)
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
        const val MESSAGE_HORS_LIGNE = "Ce compte n'a encore jamais été utilisé sur cet appareil : une connexion " +
            "Internet est nécessaire pour le charger depuis la base en ligne."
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
