package com.pps.parapente.sync

import androidx.room.withTransaction
import com.pps.parapente.data.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime

/**
 * Synchronise la base locale (Room/SQLite) avec la base Supabase (PostgreSQL), dans les deux sens.
 * Même principe que la version PC (voir sync/SyncService.java côté JavaFX) :
 *  - l'id local recommence à 1 sur chaque appareil, donc on fait correspondre les lignes par
 *    une clé "naturelle" stable : identifiant (comptes), numéro de licence (pilotes), uuid
 *    (épreuves, sans clé naturelle), couple pilote+épreuve (inscriptions, résultats).
 *  - "supabaseId" (sur pilotes et épreuves) mémorise l'id numérique attribué par Supabase,
 *    nécessaire pour les clés étrangères des inscriptions/résultats/variables/barèmes.
 *  - Les variables et barèmes d'une épreuve sont remplacés en bloc à chaque synchronisation
 *    (même logique que la modification d'une épreuve dans l'application).
 *
 * Comptes utilisateurs (comme sur PC) : ils sont seulement ENVOYÉS, mot de passe haché inclus, et jamais
 * supprimés en ligne par une synchronisation. Leur lecture se fait ailleurs : vérification au démarrage
 * (VerificationComptes) et chargement d'un compte à sa première connexion (Connexion).
 */
class SyncService(private val db: AppDatabase, config: SyncConfig) {

    private val dao = db.dao()
    private val client: SupabaseClient

    /** Vrai pendant une réception "miroir" : les données distantes écrasent les locales, sans comparer les dates. */
    private var ecraser = false

    init {
        if (!config.estConfigure()) throw IllegalStateException("Cette installation n'est pas reliée à la base en ligne. Contactez l'administrateur de l'application.")
        client = SupabaseClient(config.url, config.cleAnon)
    }

    suspend fun testerConnexion() {
        client.ping()
    }

    /**
     * Bouton du bandeau de la saisie des résultats : reçoit les scores envoyés par les autres appareils,
     * puis envoie les scores saisis ou modifiés ici et pas encore envoyés.
     */
    suspend fun synchroniserScores(): RapportSync {
        val rapport = RapportSync()
        client.ping()
        db.withTransaction {
            ecraser = false
            tirerResultats(rapport)
            tirerHistoriqueSecurise(rapport)
            completerIdsSupabase()
            pousserResultats(rapport, seulementAEnvoyer = true)
            pousserHistoriqueSecurise(rapport)
        }
        return rapport
    }

    /** Bouton « Actualiser » de l'historique des points : reçoit les lignes écrites sur les autres appareils. */
    suspend fun recevoirHistorique(): RapportSync {
        val rapport = RapportSync()
        client.ping()
        db.withTransaction { tirerHistoriqueSecurise(rapport) }
        return rapport
    }

    /**
     * Bouton "Actualiser" du planning de la compétition (journées, ateliers et leurs épreuves)
     */
    suspend fun actualiserPlanning(envoyer: Boolean): RapportSync {
        val rapport = RapportSync()
        client.ping()
        db.withTransaction {
            ecraser = false
            tirerEpreuves(rapport)
            completerIdsSupabase()
            // null : les tables du planning n'existent pas encore en ligne -> avertissement, rien d'autre
            val distant = lireUuidsPlanningDistant()
            if (distant == null) {
                rapport.ajouterAvertissement(messagePlanningAbsent)
            } else if (envoyer) {
                pousserSuppressionsPlanning(rapport)
                // Relu après l'envoi des suppressions : c'est l'état en ligne auquel on se compare
                val apres = lireUuidsPlanningDistant() ?: distant
                tirerPlanning(rapport)
                supprimerPlanningSupprimeEnLigne(rapport, apres.first, apres.second)
                pousserPlanning(rapport)
            } else {
                ecraser = true
                try { tirerPlanning(rapport) } finally { ecraser = false }
                supprimerPlanningLocalAbsentDuDistant(rapport, distant.first, distant.second)
            }
        }
        return rapport
    }

    /** Bouton du bandeau de la gestion des comptes : envoie les comptes créés ou modifiés ici. */
    suspend fun envoyerComptesAEnvoyer(): RapportSync {
        val rapport = RapportSync()
        client.ping()
        db.withTransaction { pousserUtilisateurs(rapport, seulementAEnvoyer = true) }
        return rapport
    }

    /** Fusion dans les deux sens, sans aucune suppression. */
    suspend fun synchroniser(): RapportSync {
        val rapport = RapportSync()
        // Test rapide AVANT d'ouvrir la transaction : sans réseau on échoue en quelques secondes,
        // sans jamais immobiliser la base locale pendant que l'on attend le réseau.
        client.ping()
        db.withTransaction {
            ecraser = false
            tirerPilotes(rapport)
            tirerEpreuves(rapport)
            tirerPlanningSecurise(rapport)
            tirerInscriptions(rapport)
            tirerResultats(rapport)
            tirerHistoriqueSecurise(rapport)

            pousserUtilisateurs(rapport, seulementAEnvoyer = false)
            pousserPilotes(rapport)
            pousserEpreuves(rapport)
            pousserPlanningSecurise(rapport)
            pousserInscriptions(rapport)
            pousserResultats(rapport, seulementAEnvoyer = false)
            pousserHistoriqueSecurise(rapport)
        }
        return rapport
    }

    /**
     * Réception « douce » : récupère les nouveautés de la base en ligne (fusion par date de modification)
     * SANS rien envoyer et SANS rien supprimer, comptes exclus. C'est ce qu'utilise le chargement après connexion :
     *  - un appareil resté en retard ne peut plus RENVOYER en ligne des données supprimées entre-temps ;
     *  - une coupure réseau au démarrage ne peut plus interrompre un ENVOI (suppression puis réécriture des
     *    variables/barèmes d'une épreuve), qui laissait des épreuves vides en ligne.
     */
    suspend fun recevoirNouveautes(): RapportSync {
        val rapport = RapportSync()
        client.ping()
        db.withTransaction {
            ecraser = false
            tirerPilotes(rapport)
            tirerEpreuves(rapport)
            tirerPlanningSecurise(rapport)
            tirerInscriptions(rapport)
            tirerResultats(rapport)
            completerIdsSupabase()
            tirerHistoriqueSecurise(rapport)
        }
        return rapport
    }

    // ============================================================ RECEVOIR / ENVOYER (mode "miroir")

    /**
     * Base en ligne -> application (équivalent d'un "git pull").
     * Après l'opération, pilotes, épreuves, inscriptions et résultats de l'application sont
     * IDENTIQUES à ceux de la base en ligne : ce qui n'existe pas en ligne est supprimé en local.
     * Les comptes utilisateurs ne sont pas touchés : ils sont alignés au démarrage.
     */
    suspend fun recevoirDepuisSupabase(): RapportSync {
        val rapport = RapportSync()
        client.ping()
        // Lectures réseau faites AVANT d'ouvrir la transaction locale.
        val distPilotes = client.recuperer("pilotes", "numero_licence")
        val distEpreuves = client.recuperer("epreuves", "uuid")

        // Base en ligne vide : la réception est AUTORISÉE (l'utilisateur a confirmé dans l'écran de synchronisation).
        // L'application devient alors vide elle aussi (pilotes, épreuves, inscriptions, résultats, planning) ;
        // les comptes et l'historique des points sont conservés. On le signale dans le rapport.
        val baseEnLigneVide = distPilotes.length() == 0 && distEpreuves.length() == 0
        val appareilAvaitDesDonnees = dao.tousPilotes().isNotEmpty() || dao.toutesEpreuves().isNotEmpty() ||
            dao.toutesJournees().isNotEmpty()

        val licences = (0 until distPilotes.length()).map { cle(distPilotes.getJSONObject(it).texteOuNull("numero_licence")) }.toSet()
        val uuids = (0 until distEpreuves.length()).map { cle(distEpreuves.getJSONObject(it).texteOuNull("uuid")) }.toSet()
        val inscriptionsDistantes = clesLiaisonsDistantes("inscriptions_epreuve")
        val resultatsDistants = clesLiaisonsDistantes("resultats")
        val planningDistant = lireUuidsPlanningDistant() // null si les tables du planning n'existent pas en ligne

        try {
            db.withTransaction {
                ecraser = true
                tirerPilotes(rapport)
                tirerEpreuves(rapport)
                if (planningDistant != null) tirerPlanning(rapport) else rapport.ajouterAvertissement(messagePlanningAbsent)
                tirerInscriptions(rapport)
                tirerResultats(rapport)
                tirerHistoriqueSecurise(rapport)

                // Épreuves et pilotes absents en ligne : leurs inscriptions/résultats/variables/barèmes
                // partent avec eux (ON DELETE CASCADE de Room).
                for (e in dao.toutesEpreuves()) {
                    if (cle(e.uuid) !in uuids) { dao.supprimerEpreuve(e.id); rapport.epreuvesSupprimees++ }
                }
                for (p in dao.tousPilotes()) {
                    if (cle(p.numeroLicence) !in licences) { dao.supprimerPilote(p.id); rapport.pilotesSupprimes++ }
                }

                // Journées et ateliers supprimés en ligne : supprimés ici aussi.
                if (planningDistant != null) {
                    supprimerPlanningLocalAbsentDuDistant(rapport, planningDistant.first, planningDistant.second)
                    dao.viderSuppressionsPlanning() // l'appareil est maintenant identique à la base en ligne
                }

                // Inscriptions / résultats isolés absents en ligne (pilote et épreuve existent encore).
                val pilotesParId = dao.tousPilotes().associateBy { it.id }
                val epreuvesParId = dao.toutesEpreuves().associateBy { it.id }
                for (ins in dao.toutesInscriptions()) {
                    val k = cleLiaison(pilotesParId[ins.piloteId]?.numeroLicence, epreuvesParId[ins.epreuveId]?.uuid)
                    if (k !in inscriptionsDistantes) { dao.supprimerInscription(ins.id); rapport.inscriptionsSupprimees++ }
                }
                for (res in dao.tousResultats()) {
                    val k = cleLiaison(pilotesParId[res.piloteId]?.numeroLicence, epreuvesParId[res.epreuveId]?.uuid)
                    if (k !in resultatsDistants) { dao.supprimerResultat(res.id); rapport.resultatsSupprimes++ }
                }
            }
        } finally {
            ecraser = false
        }
        if (baseEnLigneVide && appareilAvaitDesDonnees) {
            rapport.ajouterAvertissement(
                "La base en ligne était vide : les données de cet appareil ont été effacées pour être identiques " +
                    "(les comptes et l'historique des points sont conservés)."
            )
        }
        return rapport
    }

    /**
     * Application -> base en ligne (équivalent d'un "git push").
     * Après l'opération, la base en ligne est IDENTIQUE à l'application : ce qui n'existe pas
     * en local est supprimé en ligne (donc pour tous les appareils).
     * Les comptes de cet appareil sont envoyés, mais aucun compte n'est supprimé en ligne.
     */
    suspend fun envoyerVersSupabase(): RapportSync {
        val rapport = RapportSync()
        client.ping()

        // Garde-fou : base locale vide + base en ligne remplie = on refuse de tout effacer en ligne.
        if (dao.tousPilotes().isEmpty() && dao.toutesEpreuves().isEmpty() &&
            (client.recuperer("pilotes", "id").length() > 0 || client.recuperer("epreuves", "id").length() > 0)
        ) {
            throw ErreurMetier("La base de cet appareil est vide : envoi annulé pour ne pas effacer la base en ligne.")
        }

        db.withTransaction {
            pousserUtilisateurs(rapport, seulementAEnvoyer = false)
            pousserPilotes(rapport)
            pousserEpreuves(rapport)
            val planningEnvoye = pousserPlanningSecurise(rapport)
            pousserInscriptions(rapport)
            pousserResultats(rapport, seulementAEnvoyer = false)
            pousserHistoriqueSecurise(rapport)
            supprimerDistantAbsentsDuLocal(rapport)
            if (planningEnvoye) {
                supprimerPlanningDistantAbsentDuLocal(rapport)
                dao.viderSuppressionsPlanning() // la base en ligne est maintenant identique à l'appareil
            }
        }
        return rapport
    }

    private suspend fun supprimerDistantAbsentsDuLocal(rapport: RapportSync) {
        val pilotesLocaux = dao.tousPilotes()
        val epreuvesLocales = dao.toutesEpreuves()
        val licences = pilotesLocaux.map { cle(it.numeroLicence) }.toSet()
        val uuids = epreuvesLocales.map { cle(it.uuid) }.toSet()
        val pilotesParId = pilotesLocaux.associateBy { it.id }
        val epreuvesParId = epreuvesLocales.associateBy { it.id }
        val inscriptionsLocales = dao.toutesInscriptions()
            .map { cleLiaison(pilotesParId[it.piloteId]?.numeroLicence, epreuvesParId[it.epreuveId]?.uuid) }.toSet()
        val resultatsLocaux = dao.tousResultats()
            .map { cleLiaison(pilotesParId[it.piloteId]?.numeroLicence, epreuvesParId[it.epreuveId]?.uuid) }.toSet()

        // Épreuves absentes en local : on efface explicitement leurs enfants côté serveur
        // (on ne suppose pas que Supabase a des ON DELETE CASCADE), puis l'épreuve elle-même.
        val epreuves = client.recuperer("epreuves", "id,uuid")
        for (i in 0 until epreuves.length()) {
            val r = epreuves.getJSONObject(i)
            if (cle(r.texteOuNull("uuid")) in uuids) continue
            val id = r.getInt("id")
            for (enfant in listOf("resultats", "inscriptions_epreuve", "epreuve_parametres", "bareme_points")) {
                client.supprimerOu(enfant, "epreuve_id=eq.$id")
            }
            supprimerLiensPlanningDistants("epreuve_id=eq.$id")
            client.supprimerOu("epreuves", "id=eq.$id")
            rapport.epreuvesSupprimees++
        }

        val pilotes = client.recuperer("pilotes", "id,numero_licence")
        for (i in 0 until pilotes.length()) {
            val r = pilotes.getJSONObject(i)
            if (cle(r.texteOuNull("numero_licence")) in licences) continue
            val id = r.getInt("id")
            client.supprimerOu("resultats", "pilote_id=eq.$id")
            client.supprimerOu("inscriptions_epreuve", "pilote_id=eq.$id")
            client.supprimerOu("pilotes", "id=eq.$id")
            rapport.pilotesSupprimes++
        }

        rapport.inscriptionsSupprimees += supprimerLiaisonsDistantesAbsentes("inscriptions_epreuve", inscriptionsLocales)
        rapport.resultatsSupprimes += supprimerLiaisonsDistantesAbsentes("resultats", resultatsLocaux)
    }

    private suspend fun supprimerLiaisonsDistantesAbsentes(table: String, clesLocales: Set<String>): Int {
        var n = 0
        val lignes = client.recuperer(table, "pilote_id,epreuve_id,pilotes(numero_licence),epreuves(uuid)")
        for (i in 0 until lignes.length()) {
            val r = lignes.getJSONObject(i)
            val p = r.optJSONObject("pilotes") ?: continue
            val e = r.optJSONObject("epreuves") ?: continue
            val k = cleLiaison(p.texteOuNull("numero_licence"), e.texteOuNull("uuid"))
            if (k in clesLocales) continue
            client.supprimerOu(table, "pilote_id=eq.${r.getInt("pilote_id")}&epreuve_id=eq.${r.getInt("epreuve_id")}")
            n++
        }
        return n
    }

    /** Clés métier "licence|uuid_epreuve" des lignes distantes d'une table de liaison (inscriptions, résultats). */
    private suspend fun clesLiaisonsDistantes(table: String): Set<String> {
        val cles = mutableSetOf<String>()
        val lignes = client.recuperer(table, "pilote_id,epreuve_id,pilotes(numero_licence),epreuves(uuid)")
        for (i in 0 until lignes.length()) {
            val r = lignes.getJSONObject(i)
            val p = r.optJSONObject("pilotes") ?: continue
            val e = r.optJSONObject("epreuves") ?: continue
            cles.add(cleLiaison(p.texteOuNull("numero_licence"), e.texteOuNull("uuid")))
        }
        return cles
    }

    /**
     * Mémorise l'id Supabase des pilotes et épreuves déjà en ligne. Sans lui, les scores d'un pilote reçu
     * depuis la base en ligne (et jamais envoyé depuis ce téléphone) ne pouvaient pas partir avec le bouton
     * « Synchroniser les scores » : il fallait une synchronisation complète, interdite au bénévole.
     */
    private suspend fun completerIdsSupabase() {
        val pilotesLocaux = dao.tousPilotes().associateBy { cle(it.numeroLicence) }
        val pilotes = client.recuperer("pilotes", "id,numero_licence")
        for (i in 0 until pilotes.length()) {
            val r = pilotes.getJSONObject(i)
            val local = pilotesLocaux[cle(r.texteOuNull("numero_licence"))] ?: continue
            val id = r.getInt("id")
            if (local.supabaseId != id) dao.definirSupabaseIdPilote(local.id, id)
        }
        val epreuvesLocales = dao.toutesEpreuves().associateBy { cle(it.uuid) }
        val epreuves = client.recuperer("epreuves", "id,uuid")
        for (i in 0 until epreuves.length()) {
            val r = epreuves.getJSONObject(i)
            val local = epreuvesLocales[cle(r.texteOuNull("uuid"))] ?: continue
            val id = r.getInt("id")
            if (local.supabaseId != id) dao.definirSupabaseIdEpreuve(local.id, id)
        }
    }

    /** Normalise une clé métier (licence ou uuid) pour la comparer sans souci de majuscules/espaces. */
    private fun cle(valeur: String?): String = valeur?.trim()?.lowercase() ?: ""

    private fun cleLiaison(licence: String?, uuid: String?): String = cle(licence) + "|" + cle(uuid)

    // ============================================================ UTILITAIRES

    private fun lireInstant(o: JSONObject, champ: String): Long? {
        val s = o.texteOuNull(champ) ?: return null
        if (s.isBlank()) return null
        return try {
            OffsetDateTime.parse(s).toInstant().toEpochMilli()
        } catch (e: Exception) {
            try { Instant.parse(s).toEpochMilli() } catch (e2: Exception) { null }
        }
    }

    private fun estPlusRecent(distante: Long?, locale: Long?): Boolean {
        if (ecraser) return true
        if (distante == null) return false
        return locale == null || distante > locale
    }

    /**
     * Lit un texte JSON en renvoyant un VRAI null quand la valeur est null.
     * Sur Android, optString(champ, null) renvoie la chaîne "null" pour un null JSON (ex : departement ou genre
     * vides côté Supabase), ce qui polluait la base locale et faisait disparaître des pilotes des classements
     * Hommes/Femmes. isNull() se comporte pareil partout.
     */
    private fun JSONObject.texteOuNull(cle: String): String? = if (isNull(cle)) null else optString(cle, null)

    private fun versIso(epochMillis: Long): String = Instant.ofEpochMilli(epochMillis).toString()

    private fun mettreOuNull(o: JSONObject, champ: String, valeur: Any?) {
        o.put(champ, valeur ?: JSONObject.NULL)
    }

    // ============================================================ COMPTES UTILISATEURS (envoi seulement)

    /**
     * seulementAEnvoyer : vrai pour n'envoyer que les comptes créés ou modifiés ici.
     * Un compte créé ici (aCreer) est AJOUTÉ seulement si son identifiant est encore libre en ligne ;
     * sinon il reste en attente et son identifiant est signalé dans le rapport.
     */
    private suspend fun pousserUtilisateurs(rapport: RapportSync, seulementAEnvoyer: Boolean) {
        val comptes = if (seulementAEnvoyer) dao.comptesAEnvoyer() else dao.tousUtilisateurs()
        for (u in comptes) {
            val payload = JSONObject().apply {
                put("identifiant", u.identifiant)
                put("mot_de_passe", u.motDePasse)
                put("role", u.role)
                put("actif", u.actif)
                put("updated_at", versIso(u.updatedAt))
            }
            if (u.aCreer) {
                if (ComptesSupabase.existe(client, u.identifiant)) {
                    rapport.comptesEnConflit.add(u.identifiant)
                    continue
                }
                client.inserer("utilisateurs", JSONArray().put(payload))
            } else {
                client.envoyer("utilisateurs", payload, "identifiant")
            }
            dao.marquerCompteEnvoye(u.id) // validé avec le reste de la transaction
            rapport.utilisateursEnvoyes++
        }
        if (rapport.comptesEnConflit.isNotEmpty()) rapport.ajouterAvertissement(messageConflitComptes(rapport.comptesEnConflit))
    }

    // ============================================================ PILOTES

    private suspend fun tirerPilotes(rapport: RapportSync) {
        val distantes = client.recuperer("pilotes", "*")
        val locaux = dao.tousPilotes().associateBy { it.numeroLicence }
        for (i in 0 until distantes.length()) {
            val r = distantes.getJSONObject(i)
            val licence = r.getString("numero_licence")
            val majDistante = lireInstant(r, "updated_at")
            val local = locaux[licence]
            if (local != null) {
                if (estPlusRecent(majDistante, local.updatedAt)) {
                    dao.majPilote(
                        local.copy(
                            nom = r.getString("nom"), prenom = r.getString("prenom"),
                            departement = r.texteOuNull("departement"),
                            poids = if (r.isNull("poids")) null else r.getDouble("poids"),
                            email = r.texteOuNull("email"),
                            anneeNaissance = if (r.isNull("annee_naissance")) null else r.getInt("annee_naissance"),
                            genre = r.texteOuNull("genre"),
                            categorie = categorieRecue(r, local.categorie),
                            numeroPilote = numeroRecu(r, local),
                            updatedAt = majDistante ?: System.currentTimeMillis()
                        )
                    )
                    rapport.pilotesRecus++
                }
            } else {
                dao.insererPilote(
                    PiloteEntity(
                        numeroLicence = licence, nom = r.getString("nom"), prenom = r.getString("prenom"),
                        departement = r.texteOuNull("departement"),
                        poids = if (r.isNull("poids")) null else r.getDouble("poids"),
                        email = r.texteOuNull("email"),
                        anneeNaissance = if (r.isNull("annee_naissance")) null else r.getInt("annee_naissance"),
                        genre = r.texteOuNull("genre"),
                        categorie = categorieRecue(r, Categorie.POMPIER.name),
                        numeroPilote = numeroRecu(r, null),
                        updatedAt = majDistante ?: System.currentTimeMillis()
                    )
                )
                rapport.pilotesRecus++
            }
        }
    }

    /** Catégorie reçue ; si la colonne n'existe pas en ligne, la valeur du téléphone est gardée. */
    private fun categorieRecue(r: JSONObject, actuelle: String): String =
        if (!r.has("categorie")) actuelle else Categorie.depuisCode(r.texteOuNull("categorie")).name

    /**
     * Numéro de pilote reçu. Gardé tel quel si la colonne n'existe pas en ligne, ou si ce numéro est déjà
     * attribué à un autre pilote du téléphone (le numéro est unique).
     */
    private suspend fun numeroRecu(r: JSONObject, local: PiloteEntity?): Int? {
        if (!r.has("numero_pilote")) return local?.numeroPilote
        val numero = if (r.isNull("numero_pilote")) null else r.getInt("numero_pilote")
        if (numero != null && dao.tousPilotes().any { it.numeroPilote == numero && it.id != local?.id }) return local?.numeroPilote
        return numero
    }

    private suspend fun pousserPilotes(rapport: RapportSync) {
        for (p in dao.tousPilotes()) {
            val payload = JSONObject().apply {
                put("numero_licence", p.numeroLicence)
                put("nom", p.nom)
                put("prenom", p.prenom)
                mettreOuNull(this, "departement", p.departement)
                mettreOuNull(this, "poids", p.poids)
                mettreOuNull(this, "email", p.email)
                mettreOuNull(this, "annee_naissance", p.anneeNaissance)
                mettreOuNull(this, "genre", p.genre)
                mettreOuNull(this, "numero_pilote", p.numeroPilote)
                put("categorie", Categorie.depuisCode(p.categorie).name)
                put("updated_at", versIso(p.updatedAt))
            }
            // Fusion par numéro de licence : évite les doublons si deux appareils ont inscrit
            // le même pilote indépendamment avant leur première synchronisation.
            val retour = client.envoyer("pilotes", payload, "numero_licence")
            dao.definirSupabaseIdPilote(p.id, retour.getInt("id"))
            rapport.pilotesEnvoyes++
        }
    }

    // ============================================================ ÉPREUVES (+ variables + barème)

    private suspend fun tirerEpreuves(rapport: RapportSync) {
        val distantes = client.recuperer("epreuves", "*,epreuve_parametres(*),bareme_points(*)")
        val locaux = dao.toutesEpreuves().associateBy { it.uuid }
        for (i in 0 until distantes.length()) {
            val r = distantes.getJSONObject(i)
            val uuid = r.getString("uuid")
            val majDistante = lireInstant(r, "updated_at")
            val local = locaux[uuid]
            var localId: Int? = null
            var remplacerEnfants = false

            if (local != null) {
                if (estPlusRecent(majDistante, local.updatedAt)) {
                    val maj = local.copy(
                        nom = r.getString("nom"), description = r.texteOuNull("description"),
                        modeCalcul = r.getString("mode_calcul"), formule = r.texteOuNull("formule"),
                        valeurCle = r.texteOuNull("valeur_cle"), sensClassement = r.getString("sens_classement"),
                        afficherClassement = r.getBoolean("afficher_classement"),
                        compteDansGeneral = r.getBoolean("compte_dans_general"),
                        actif = r.getBoolean("actif"), ordre = r.optInt("ordre", 0),
                        updatedAt = majDistante ?: System.currentTimeMillis()
                    )
                    dao.majEpreuve(maj)
                    localId = local.id
                    remplacerEnfants = true
                    rapport.epreuvesRecues++
                }
            } else {
                val nouvelle = EpreuveEntity(
                    uuid = uuid, nom = r.getString("nom"), description = r.texteOuNull("description"),
                    modeCalcul = r.getString("mode_calcul"), formule = r.texteOuNull("formule"),
                    valeurCle = r.texteOuNull("valeur_cle"), sensClassement = r.getString("sens_classement"),
                    afficherClassement = r.getBoolean("afficher_classement"),
                    compteDansGeneral = r.getBoolean("compte_dans_general"),
                    actif = r.getBoolean("actif"), ordre = r.optInt("ordre", 0),
                    updatedAt = majDistante ?: System.currentTimeMillis()
                )
                localId = dao.insererEpreuve(nouvelle).toInt()
                remplacerEnfants = true
                rapport.epreuvesRecues++
            }

            if (remplacerEnfants && localId != null) {
                val parametres = r.optJSONArray("epreuve_parametres")
                val bareme = r.optJSONArray("bareme_points")
                val distantSansVariables = parametres == null || parametres.length() == 0
                val distantSansBareme = bareme == null || bareme.length() == 0

                // GARDE-FOU : une épreuve sans aucune variable (ou, en mode Barème, sans barème) en ligne alors que
                // l'appareil en possède est presque toujours le signe d'un envoi interrompu par une coupure réseau
                // (les variables sont supprimées puis réécrites en deux requêtes). On garde alors les données locales
                // au lieu de les vider : la prochaine synchronisation réparera la base en ligne.
                val garderVariables = distantSansVariables && dao.parametres(localId).isNotEmpty()
                val garderBareme = r.getString("mode_calcul") == Mode.BAREME && distantSansBareme && dao.bareme(localId).isNotEmpty()

                if (!garderVariables) {
                    dao.supprimerParametres(localId)
                    if (parametres != null && parametres.length() > 0) {
                        val liste = (0 until parametres.length()).map { j ->
                            val p = parametres.getJSONObject(j)
                            ParametreEntity(
                                epreuveId = localId, nomVariable = p.getString("nom_variable"),
                                label = p.getString("label"), unite = p.texteOuNull("unite"),
                                obligatoire = p.optBoolean("obligatoire", true), ordre = p.optInt("ordre", 0)
                            )
                        }
                        dao.insererParametres(liste)
                    }
                }
                if (!garderBareme) {
                    dao.supprimerBareme(localId)
                    if (bareme != null && bareme.length() > 0) {
                        val liste = (0 until bareme.length()).map { j ->
                            val b = bareme.getJSONObject(j)
                            BaremeEntity(epreuveId = localId, rang = b.getInt("rang"), points = b.getDouble("points"))
                        }
                        dao.insererBareme(liste)
                    }
                }
            }
        }
    }

    private suspend fun pousserEpreuves(rapport: RapportSync) {
        for (e in dao.toutesEpreuves()) {
            val payload = JSONObject().apply {
                put("uuid", e.uuid)
                put("nom", e.nom)
                mettreOuNull(this, "description", e.description)
                put("mode_calcul", e.modeCalcul)
                mettreOuNull(this, "formule", e.formule)
                mettreOuNull(this, "valeur_cle", e.valeurCle)
                put("sens_classement", e.sensClassement)
                put("afficher_classement", e.afficherClassement)
                put("compte_dans_general", e.compteDansGeneral)
                put("actif", e.actif)
                put("ordre", e.ordre)
                put("updated_at", versIso(e.updatedAt))
            }
            val retour = client.envoyer("epreuves", payload, "uuid")
            val supabaseId = retour.getInt("id")
            dao.definirSupabaseIdEpreuve(e.id, supabaseId)
            rapport.epreuvesEnvoyees++

            // Variables et barème : on remplace tout côté serveur (même principe que localement).
            val parametresPayload = JSONArray()
            dao.parametres(e.id).forEach { p ->
                parametresPayload.put(JSONObject().apply {
                    put("epreuve_id", supabaseId)
                    put("nom_variable", p.nomVariable)
                    put("label", p.label)
                    mettreOuNull(this, "unite", p.unite)
                    put("obligatoire", p.obligatoire)
                    put("ordre", p.ordre)
                })
            }
            // Garde-fou : jamais de suppression en ligne si cet appareil n'a aucune variable pour cette épreuve.
            if (parametresPayload.length() > 0) {
                client.supprimerOu("epreuve_parametres", "epreuve_id=eq.$supabaseId")
                client.inserer("epreuve_parametres", parametresPayload)
            }

            val baremePayload = JSONArray()
            dao.bareme(e.id).forEach { b ->
                baremePayload.put(JSONObject().apply {
                    put("epreuve_id", supabaseId)
                    put("rang", b.rang)
                    put("points", b.points)
                })
            }
            if (baremePayload.length() > 0) {
                client.supprimerOu("bareme_points", "epreuve_id=eq.$supabaseId")
                client.inserer("bareme_points", baremePayload)
            }
        }
    }

    // ============================================================ PLANNING (journées > ateliers > épreuves)

    private val messagePlanningAbsent =
        "Le planning (journées et ateliers) n'a pas été synchronisé : les tables correspondantes n'existent pas encore en ligne. " +
            "Créez-les avec le script Base-de-donnees/schema.sql du dépôt (éditeur SQL de Supabase), puis recommencez."

    /**
     * Vrai si l'erreur signifie « table inexistante » (planning, historique) ; une simple coupure réseau,
     * elle, doit faire échouer la synchronisation.
     */
    private fun tablePlanningAbsente(e: Exception): Boolean {
        val m = (e.message ?: "").lowercase()
        return "code 404" in m || "pgrst205" in m || "42p01" in m || "does not exist" in m || "could not find the table" in m
    }

    /** Réception du planning sans jamais bloquer le reste : tables absentes en ligne -> avertissement, et on continue. */
    private suspend fun tirerPlanningSecurise(rapport: RapportSync): Boolean {
        return try {
            tirerPlanning(rapport)
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException || !tablePlanningAbsente(e)) throw e
            rapport.ajouterAvertissement(messagePlanningAbsent)
            false
        }
    }

    private suspend fun pousserPlanningSecurise(rapport: RapportSync): Boolean {
        return try {
            pousserPlanning(rapport)
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException || !tablePlanningAbsente(e)) throw e
            rapport.ajouterAvertissement(messagePlanningAbsent)
            false
        }
    }

    /** uuid des journées et des ateliers présents en ligne, ou null si les tables du planning n'existent pas encore. */
    private suspend fun lireUuidsPlanningDistant(): Pair<Set<String>, Set<String>>? {
        return try {
            val journees = client.recuperer("journees", "uuid")
            val ateliers = client.recuperer("ateliers", "uuid")
            Pair(
                (0 until journees.length()).map { cle(journees.getJSONObject(it).texteOuNull("uuid")) }.toSet(),
                (0 until ateliers.length()).map { cle(ateliers.getJSONObject(it).texteOuNull("uuid")) }.toSet()
            )
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException || !tablePlanningAbsente(e)) throw e
            null
        }
    }

    private suspend fun tirerPlanning(rapport: RapportSync) {
        val journees = client.recuperer("journees", "*")
        val ateliers = client.recuperer("ateliers", "*,journees(uuid),atelier_epreuves(ordre,epreuves(uuid))")
        // Journées/ateliers supprimés ici et pas encore supprimés en ligne : on ne les recopie pas
        // (sauf en réception « miroir », où l'appareil doit devenir identique à la base en ligne).
        val supprimesIci = if (ecraser) emptySet<String>() else dao.suppressionsPlanning().map { cle(it.uuid) }.toSet()

        for (i in 0 until journees.length()) {
            val r = journees.getJSONObject(i)
            val uuid = r.getString("uuid")
            if (cle(uuid) in supprimesIci) continue
            val majDistante = lireInstant(r, "updated_at")
            val date = r.texteOuNull("date_journee")?.takeIf { it.isNotBlank() }
            val local = dao.journeeParUuid(uuid)
            if (local != null) {
                if (estPlusRecent(majDistante, local.updatedAt)) {
                    dao.majJournee(
                        local.copy(
                            nom = r.getString("nom"), dateJournee = date, ordre = r.optInt("ordre", 0),
                            updatedAt = majDistante ?: System.currentTimeMillis(), enLigne = true
                        )
                    )
                    rapport.planningRecu++
                } else if (!local.enLigne) {
                    dao.marquerJourneeEnLigne(local.id)
                }
            } else {
                dao.insererJournee(
                    JourneeEntity(
                        uuid = uuid, nom = r.getString("nom"), dateJournee = date, ordre = r.optInt("ordre", 0),
                        updatedAt = majDistante ?: System.currentTimeMillis(), enLigne = true
                    )
                )
                rapport.planningRecu++
            }
        }

        for (i in 0 until ateliers.length()) {
            val r = ateliers.getJSONObject(i)
            val journeeEmb = r.optJSONObject("journees") ?: continue
            val journeeLocale = dao.journeeParUuid(journeeEmb.texteOuNull("uuid") ?: continue) ?: continue
            val uuid = r.getString("uuid")
            if (cle(uuid) in supprimesIci) continue
            val majDistante = lireInstant(r, "updated_at")
            val local = dao.atelierParUuid(uuid)
            var atelierId: Int? = null

            if (local != null) {
                if (estPlusRecent(majDistante, local.updatedAt)) {
                    dao.majAtelier(
                        local.copy(
                            journeeId = journeeLocale.id, nom = r.getString("nom"), creneau = r.getString("creneau"),
                            heureDebut = r.texteOuNull("heure_debut"), heureFin = r.texteOuNull("heure_fin"),
                            lieu = r.texteOuNull("lieu"), responsable = r.texteOuNull("responsable"),
                            ordre = r.optInt("ordre", 0), updatedAt = majDistante ?: System.currentTimeMillis(),
                            enLigne = true
                        )
                    )
                    atelierId = local.id
                    rapport.planningRecu++
                } else if (!local.enLigne) {
                    dao.marquerAtelierEnLigne(local.id)
                }
            } else {
                atelierId = dao.insererAtelier(
                    AtelierEntity(
                        uuid = uuid, journeeId = journeeLocale.id, nom = r.getString("nom"), creneau = r.getString("creneau"),
                        heureDebut = r.texteOuNull("heure_debut"), heureFin = r.texteOuNull("heure_fin"),
                        lieu = r.texteOuNull("lieu"), responsable = r.texteOuNull("responsable"),
                        ordre = r.optInt("ordre", 0), updatedAt = majDistante ?: System.currentTimeMillis(),
                        enLigne = true
                    )
                ).toInt()
                rapport.planningRecu++
            }

            // Épreuves de l'atelier : remplacées en bloc (seulement si l'atelier a été créé/mis à jour ci-dessus)
            if (atelierId != null) {
                dao.supprimerLiensAtelier(atelierId)
                val liens = r.optJSONArray("atelier_epreuves") ?: continue
                for (k in 0 until liens.length()) {
                    val lien = liens.getJSONObject(k)
                    val epreuveEmb = lien.optJSONObject("epreuves") ?: continue
                    val epreuve = dao.epreuveParUuid(epreuveEmb.texteOuNull("uuid") ?: continue) ?: continue
                    // Une épreuve = un seul atelier : on la retire d'un éventuel autre atelier local avant de la placer ici
                    dao.retirerEpreuvesDesAteliers(listOf(epreuve.id))
                    dao.insererLiensAtelier(listOf(AtelierEpreuveEntity(atelierId = atelierId, epreuveId = epreuve.id, ordre = lien.optInt("ordre", 0))))
                }
            }
        }
    }

    private suspend fun pousserPlanning(rapport: RapportSync) {
        // 1) Journées
        val journeesLocales = dao.toutesJournees()
        val idJourneeDistant = mutableMapOf<Int, Int>() // id local -> id Supabase
        for (j in journeesLocales) {
            val payload = JSONObject().apply {
                put("uuid", j.uuid)
                put("nom", j.nom)
                mettreOuNull(this, "date_journee", j.dateJournee)
                put("ordre", j.ordre)
                put("updated_at", versIso(j.updatedAt))
            }
            idJourneeDistant[j.id] = client.envoyer("journees", payload, "uuid").getInt("id")
            dao.marquerJourneeEnLigne(j.id)
            rapport.planningEnvoye++
        }

        // 2) Ateliers (les liens avec les épreuves sont posés ensuite, une fois tous les ateliers envoyés)
        val epreuvesParId = dao.toutesEpreuves().associateBy { it.id } // relues APRÈS l'envoi des épreuves : supabaseId à jour
        val liensLocaux = dao.tousLiensAtelier().groupBy { it.atelierId }
        val liensParAtelierDistant = linkedMapOf<Int, List<IntArray>>() // id Supabase de l'atelier -> [(id Supabase épreuve, ordre)]
        var epreuvesPasEnLigne = 0
        for (a in dao.tousAteliers()) {
            val journeeDistantId = idJourneeDistant[a.journeeId] ?: continue
            val payload = JSONObject().apply {
                put("uuid", a.uuid)
                put("journee_id", journeeDistantId)
                put("nom", a.nom)
                put("creneau", a.creneau)
                mettreOuNull(this, "heure_debut", a.heureDebut)
                mettreOuNull(this, "heure_fin", a.heureFin)
                mettreOuNull(this, "lieu", a.lieu)
                mettreOuNull(this, "responsable", a.responsable)
                put("ordre", a.ordre)
                put("updated_at", versIso(a.updatedAt))
            }
            val atelierDistantId = client.envoyer("ateliers", payload, "uuid").getInt("id")
            dao.marquerAtelierEnLigne(a.id)
            rapport.planningEnvoye++
            val liens = (liensLocaux[a.id] ?: emptyList()).sortedBy { it.ordre }
            liensParAtelierDistant[atelierDistantId] =
                liens.mapNotNull { l -> epreuvesParId[l.epreuveId]?.supabaseId?.let { sid -> intArrayOf(sid, l.ordre) } }
            epreuvesPasEnLigne += liens.size - liensParAtelierDistant.getValue(atelierDistantId).size
        }
        if (epreuvesPasEnLigne > 0) {
            rapport.ajouterAvertissement(
                (if (epreuvesPasEnLigne == 1) "1 épreuve placée dans un atelier n'est pas encore en ligne : elle n'a pas été envoyée avec l'atelier."
                else "$epreuvesPasEnLigne épreuves placées dans des ateliers ne sont pas encore en ligne : elles n'ont pas été envoyées avec leurs ateliers.") +
                    " Faites une synchronisation complète (écran « Synchronisation en ligne »)."
            )
        }

        // 3) Épreuves des ateliers : on efface d'abord TOUS les anciens liens concernés (côté atelier ET côté épreuve,
        //    pour respecter « une épreuve = un seul atelier » quand une épreuve a changé d'atelier), puis on réécrit.
        for ((atelierDistantId, liens) in liensParAtelierDistant) {
            client.supprimerOu("atelier_epreuves", "atelier_id=eq.$atelierDistantId")
            for (lien in liens) client.supprimerOu("atelier_epreuves", "epreuve_id=eq.${lien[0]}")
        }
        for ((atelierDistantId, liens) in liensParAtelierDistant) {
            val lignes = JSONArray()
            for (lien in liens) {
                lignes.put(
                    JSONObject().apply {
                        put("atelier_id", atelierDistantId)
                        put("epreuve_id", lien[0])
                        put("ordre", lien[1])
                    }
                )
            }
            client.inserer("atelier_epreuves", lignes)
        }
    }

    /** Réception miroir : supprime en local les journées et ateliers absents en ligne. */
    private suspend fun supprimerPlanningLocalAbsentDuDistant(rapport: RapportSync, uuidsJournees: Set<String>, uuidsAteliers: Set<String>) {
        // Mode miroir : un planning en ligne vide vide aussi le planning local (base en ligne vide comprise).
        for (a in dao.tousAteliers()) {
            if (cle(a.uuid) !in uuidsAteliers) { dao.supprimerAtelier(a.id); rapport.planningSupprime++ }
        }
        for (j in dao.toutesJournees()) {
            if (cle(j.uuid) !in uuidsJournees) { dao.supprimerJournee(j.id); rapport.planningSupprime++ }
        }
    }

    /** Envoi miroir : supprime en ligne les journées et ateliers absents de cet appareil. */
    private suspend fun supprimerPlanningDistantAbsentDuLocal(rapport: RapportSync) {
        val ateliersLocaux = dao.tousAteliers().map { cle(it.uuid) }.toSet()
        val journeesLocales = dao.toutesJournees().map { cle(it.uuid) }.toSet()
        val ateliers = client.recuperer("ateliers", "id,uuid,journee_id")
        val journees = client.recuperer("journees", "id,uuid")

        // Garde-fou : cet appareil n'a AUCUN planning (ex. il vient d'être mis à jour) alors qu'il en existe un en ligne :
        // on ne l'efface surtout pas, on prévient.
        if (ateliersLocaux.isEmpty() && journeesLocales.isEmpty() && (ateliers.length() > 0 || journees.length() > 0)) {
            rapport.ajouterAvertissement(
                "Le planning en ligne n'a pas été touché : cet appareil n'a pas de planning. " +
                    "Utilisez d'abord « base en ligne → application » pour le récupérer."
            )
            return
        }

        for (i in 0 until ateliers.length()) {
            val r = ateliers.getJSONObject(i)
            if (cle(r.texteOuNull("uuid")) in ateliersLocaux) continue
            val id = r.getInt("id")
            supprimerLiensPlanningDistants("atelier_id=eq.$id")
            client.supprimerOu("ateliers", "id=eq.$id")
            rapport.planningSupprime++
        }
        // Ateliers restants rattachés à une journée à supprimer : on les retire d'abord
        val ateliersRestants = client.recuperer("ateliers", "id,journee_id")
        for (i in 0 until journees.length()) {
            val r = journees.getJSONObject(i)
            if (cle(r.texteOuNull("uuid")) in journeesLocales) continue
            val id = r.getInt("id")
            for (k in 0 until ateliersRestants.length()) {
                val enfant = ateliersRestants.getJSONObject(k)
                if (enfant.optInt("journee_id", -1) != id) continue
                val atelierId = enfant.getInt("id")
                supprimerLiensPlanningDistants("atelier_id=eq.$atelierId")
                client.supprimerOu("ateliers", "id=eq.$atelierId")
            }
            client.supprimerOu("journees", "id=eq.$id")
            rapport.planningSupprime++
        }
    }

    /**
     * Envoie en ligne les suppressions de journées et d'ateliers faites sur cet appareil (ateliers d'abord),
     * puis les oublie. Supprimer en ligne un élément qui n'y est plus (ou n'y a jamais été) ne fait rien.
     */
    private suspend fun pousserSuppressionsPlanning(rapport: RapportSync) {
        val suppressions = dao.suppressionsPlanning().sortedBy { if (it.type == PlanningSuppressionEntity.ATELIER) 0 else 1 }
        for (s in suppressions) {
            val uuid = java.net.URLEncoder.encode(s.uuid.trim(), "UTF-8")
            if (s.type == PlanningSuppressionEntity.ATELIER) {
                val lignes = client.recupererOu("ateliers", "id", "uuid=eq.$uuid")
                for (i in 0 until lignes.length()) {
                    val id = lignes.getJSONObject(i).getInt("id")
                    supprimerLiensPlanningDistants("atelier_id=eq.$id")
                    client.supprimerOu("ateliers", "id=eq.$id")
                    rapport.planningSupprime++
                }
            } else {
                val lignes = client.recupererOu("journees", "id", "uuid=eq.$uuid")
                for (i in 0 until lignes.length()) {
                    val id = lignes.getJSONObject(i).getInt("id")
                    val enfants = client.recupererOu("ateliers", "id", "journee_id=eq.$id")
                    for (k in 0 until enfants.length()) {
                        val atelierId = enfants.getJSONObject(k).getInt("id")
                        supprimerLiensPlanningDistants("atelier_id=eq.$atelierId")
                        client.supprimerOu("ateliers", "id=eq.$atelierId")
                    }
                    client.supprimerOu("journees", "id=eq.$id")
                    rapport.planningSupprime++
                }
            }
            dao.oublierSuppressionPlanning(s.uuid)
        }
    }

    /**
     * Supprime ici les journées et ateliers qui étaient déjà en ligne (enLigne) et n'y sont plus :
     * un autre appareil les a supprimés. Ceux créés ici et jamais envoyés sont gardés (ils vont partir).
     */
    private suspend fun supprimerPlanningSupprimeEnLigne(rapport: RapportSync, uuidsJournees: Set<String>, uuidsAteliers: Set<String>) {
        for (a in dao.tousAteliers()) {
            if (a.enLigne && cle(a.uuid) !in uuidsAteliers) { dao.supprimerAtelier(a.id); rapport.planningSupprime++ }
        }
        for (j in dao.toutesJournees()) {
            if (j.enLigne && cle(j.uuid) !in uuidsJournees) { dao.supprimerJournee(j.id); rapport.planningSupprime++ }
        }
    }

    /** Supprime des lignes de atelier_epreuves en ligne ; ignore le cas où la table n'existe pas encore en ligne. */
    private suspend fun supprimerLiensPlanningDistants(filtre: String) {
        try {
            client.supprimerOu("atelier_epreuves", filtre)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException || !tablePlanningAbsente(e)) throw e
        }
    }

    // ============================================================ HISTORIQUE DES POINTS (union des lignes)

    private val messageHistoriqueAbsent =
        "L'historique des points n'a pas été synchronisé : la table historique_points n'existe pas encore en ligne. " +
            "Créez-la avec le script SQL de l'historique (éditeur SQL de Supabase), puis recommencez."

    /** Table absente en ligne : avertissement et on continue ; une coupure réseau, elle, fait échouer la synchronisation. */
    private suspend fun tirerHistoriqueSecurise(rapport: RapportSync) {
        try {
            tirerHistorique(rapport)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException || !tablePlanningAbsente(e)) throw e
            rapport.ajouterAvertissement(messageHistoriqueAbsent)
        }
    }

    private suspend fun pousserHistoriqueSecurise(rapport: RapportSync) {
        try {
            pousserHistorique(rapport)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException || !tablePlanningAbsente(e)) throw e
            rapport.ajouterAvertissement(messageHistoriqueAbsent)
        }
    }

    /** Ajoute ici les lignes en ligne qui n'y sont pas encore (repérées par uuid). Rien n'est modifié ni supprimé. */
    private suspend fun tirerHistorique(rapport: RapportSync) {
        val distantes = client.recuperer("historique_points", "*")
        val connus = dao.uuidsHistorique().map { cle(it) }.toHashSet()
        for (i in 0 until distantes.length()) {
            val r = distantes.getJSONObject(i)
            val uuid = r.texteOuNull("uuid")?.takeIf { it.isNotBlank() } ?: continue
            if (!connus.add(cle(uuid))) continue
            val ligne = HistoriquePointEntity(
                uuid = uuid,
                dateAction = lireInstant(r, "date_action") ?: System.currentTimeMillis(),
                auteur = r.texteOuNull("auteur"),
                auteurRole = r.texteOuNull("auteur_role"),
                piloteLicence = r.texteOuNull("pilote_licence"),
                piloteNom = r.texteOuNull("pilote_nom"),
                epreuveUuid = r.texteOuNull("epreuve_uuid"),
                epreuveNom = r.texteOuNull("epreuve_nom"),
                categorie = r.texteOuNull("categorie"),
                typeAction = r.texteOuNull("type_action") ?: TypeActionPoints.MODIFICATION.name,
                pointsAvant = if (r.isNull("points_avant")) null else r.optDouble("points_avant", 0.0),
                pointsApres = if (r.isNull("points_apres")) null else r.optDouble("points_apres", 0.0),
                motif = r.texteOuNull("motif"),
                valeursJson = r.texteOuNull("valeurs_json"),
                aEnvoyer = false
            )
            if (dao.insererHistoriqueRecu(ligne) != -1L) rapport.historiqueRecu++
        }
    }

    /** Envoie les lignes écrites ici ; une ligne déjà en ligne (même uuid) est ignorée par Supabase. */
    private suspend fun pousserHistorique(rapport: RapportSync) {
        for (paquet in dao.historiqueAEnvoyer().chunked(200)) {
            val lignes = JSONArray()
            for (h in paquet) {
                lignes.put(JSONObject().apply {
                    put("uuid", h.uuid)
                    put("date_action", versIso(h.dateAction))
                    mettreOuNull(this, "auteur", h.auteur)
                    mettreOuNull(this, "auteur_role", h.auteurRole)
                    mettreOuNull(this, "pilote_licence", h.piloteLicence)
                    mettreOuNull(this, "pilote_nom", h.piloteNom)
                    mettreOuNull(this, "epreuve_uuid", h.epreuveUuid)
                    mettreOuNull(this, "epreuve_nom", h.epreuveNom)
                    mettreOuNull(this, "categorie", h.categorie)
                    put("type_action", h.typeAction)
                    mettreOuNull(this, "points_avant", h.pointsAvant)
                    mettreOuNull(this, "points_apres", h.pointsApres)
                    mettreOuNull(this, "motif", h.motif)
                    mettreOuNull(this, "valeurs_json", h.valeursJson)
                })
            }
            client.insererSansDoublon("historique_points", lignes, "uuid")
            dao.marquerHistoriqueEnvoye(paquet.map { it.id }) // validé avec le reste de la transaction
            rapport.historiqueEnvoye += paquet.size
        }
    }

    // ============================================================ INSCRIPTIONS

    private suspend fun tirerInscriptions(rapport: RapportSync) {
        val distantes = client.recuperer("inscriptions_epreuve", "*,pilotes(numero_licence),epreuves(uuid)")
        val pilotesParLicence = dao.tousPilotes().associateBy { it.numeroLicence }
        val epreuvesParUuid = dao.toutesEpreuves().associateBy { it.uuid }
        for (i in 0 until distantes.length()) {
            val r = distantes.getJSONObject(i)
            val piloteEmb = r.optJSONObject("pilotes") ?: continue
            val epreuveEmb = r.optJSONObject("epreuves") ?: continue
            val pilote = pilotesParLicence[piloteEmb.texteOuNull("numero_licence")] ?: continue
            val epreuve = epreuvesParUuid[epreuveEmb.texteOuNull("uuid")] ?: continue

            if (dao.inscriptionExiste(pilote.id, epreuve.id) == 0) {
                dao.insererInscription(InscriptionEntity(piloteId = pilote.id, epreuveId = epreuve.id))
                rapport.inscriptionsRecues++
            }
        }
    }

    private suspend fun pousserInscriptions(rapport: RapportSync) {
        val pilotesParId = dao.tousPilotes().associateBy { it.id }
        val epreuvesParId = dao.toutesEpreuves().associateBy { it.id }
        for (ins in dao.toutesInscriptions()) {
            val piloteSid = pilotesParId[ins.piloteId]?.supabaseId ?: continue
            val epreuveSid = epreuvesParId[ins.epreuveId]?.supabaseId ?: continue
            val payload = JSONObject().apply {
                put("pilote_id", piloteSid)
                put("epreuve_id", epreuveSid)
            }
            client.envoyer("inscriptions_epreuve", payload, "pilote_id,epreuve_id")
            rapport.inscriptionsEnvoyees++
        }
    }

    // ============================================================ RÉSULTATS

    private suspend fun tirerResultats(rapport: RapportSync) {
        val distantes = client.recuperer("resultats", "*,pilotes(numero_licence),epreuves(uuid)")
        val pilotesParLicence = dao.tousPilotes().associateBy { it.numeroLicence }
        val epreuvesParUuid = dao.toutesEpreuves().associateBy { it.uuid }
        for (i in 0 until distantes.length()) {
            val r = distantes.getJSONObject(i)
            val piloteEmb = r.optJSONObject("pilotes") ?: continue
            val epreuveEmb = r.optJSONObject("epreuves") ?: continue
            val pilote = pilotesParLicence[piloteEmb.texteOuNull("numero_licence")] ?: continue
            val epreuve = epreuvesParUuid[epreuveEmb.texteOuNull("uuid")] ?: continue

            val majDistante = lireInstant(r, "updated_at")
            val existant = dao.resultat(epreuve.id, pilote.id)
            if (existant != null) {
                if (estPlusRecent(majDistante, existant.updatedAt)) {
                    dao.enregistrerResultat(
                        existant.copy(
                            valeursJson = r.optString("valeurs_json", "{}"),
                            points = r.optDouble("points", 0.0),
                            disqualifie = r.optBoolean("disqualifie", false),
                            saisiPar = r.texteOuNull("saisi_par"),
                            updatedAt = majDistante ?: System.currentTimeMillis(),
                            aEnvoyer = false
                        )
                    )
                    rapport.resultatsRecus++
                }
            } else {
                dao.enregistrerResultat(
                    ResultatEntity(
                        epreuveId = epreuve.id, piloteId = pilote.id,
                        valeursJson = r.optString("valeurs_json", "{}"),
                        points = r.optDouble("points", 0.0),
                        disqualifie = r.optBoolean("disqualifie", false),
                        saisiPar = r.texteOuNull("saisi_par"),
                        updatedAt = majDistante ?: System.currentTimeMillis(),
                        aEnvoyer = false
                    )
                )
                rapport.resultatsRecus++
            }
        }
    }

    /** seulementAEnvoyer : vrai pour n'envoyer que les scores pas encore envoyés. */
    private suspend fun pousserResultats(rapport: RapportSync, seulementAEnvoyer: Boolean) {
        val pilotesParId = dao.tousPilotes().associateBy { it.id }
        val epreuvesParId = dao.toutesEpreuves().associateBy { it.id }
        for (res in if (seulementAEnvoyer) dao.resultatsAEnvoyer() else dao.tousResultats()) {
            val piloteSid = pilotesParId[res.piloteId]?.supabaseId ?: continue
            val epreuveSid = epreuvesParId[res.epreuveId]?.supabaseId ?: continue
            val payload = JSONObject().apply {
                put("pilote_id", piloteSid)
                put("epreuve_id", epreuveSid)
                put("valeurs_json", res.valeursJson)
                put("points", res.points)
                put("disqualifie", res.disqualifie)
                mettreOuNull(this, "saisi_par", res.saisiPar)
                put("updated_at", versIso(res.updatedAt))
            }
            client.envoyer("resultats", payload, "epreuve_id,pilote_id")
            dao.marquerResultatEnvoye(res.id) // validé avec le reste de la transaction
            rapport.resultatsEnvoyes++
        }
    }

    companion object {
        /** Message affiché quand des comptes créés ici n'ont pas été envoyés (identifiant déjà pris en ligne). */
        fun messageConflitComptes(identifiants: List<String>): String =
            if (identifiants.size == 1)
                "Le compte « ${identifiants[0]} » existe déjà en ligne : il n'a pas été envoyé. " +
                    "Supprimez-le ici ou recréez-le avec un autre identifiant."
            else
                "Les comptes « ${identifiants.joinToString(" », « ")} » existent déjà en ligne : ils n'ont pas été envoyés. " +
                    "Supprimez-les ici ou recréez-les avec d'autres identifiants."
    }
}
