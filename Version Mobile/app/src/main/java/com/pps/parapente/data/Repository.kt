package com.pps.parapente.data

import androidx.room.withTransaction
import com.pps.parapente.service.ImportPilotes
import net.objecthunter.exp4j.ExpressionBuilder

/**
 * Toute la logique métier (identique à la version PC) : authentification, pilotes, épreuves
 * paramétrables, calcul des points (formule ou barème) et classements.
 */
class Repository(private val db: AppDatabase) {

    private val dao = db.dao()

    /** Exécute le bloc dans une seule transaction de la base locale : tout ou rien. */
    suspend fun <T> enTransaction(bloc: suspend () -> T): T = db.withTransaction { bloc() }

    /** Compte connecté : auteur des lignes de l'historique des points. */
    var session: UtilisateurEntity? = null

    // ------------------------------------------------------------------ Authentification

    suspend fun seConnecter(identifiant: String, motDePasse: String): UtilisateurEntity? {
        val u = dao.utilisateurParIdentifiant(identifiant) ?: return null
        return if (Securite.hacher(motDePasse) == u.motDePasse) u else null
    }

    /**
     * Bouton « Non, je veux uniquement suivre le classement » : connexion avec le compte invité (rôle Pilote).
     * Le compte est recréé s'il a disparu. Renvoie null s'il a été désactivé ou si son mot de passe a changé.
     */
    suspend fun connexionInvite(): UtilisateurEntity? {
        verifierCompteInvite()
        return seConnecter(Invite.IDENTIFIANT, Invite.MOT_DE_PASSE)
    }

    /**
     * Recrée les comptes « invité » et « admin » s'ils n'existent plus sur l'appareil (admin / admin123, comme
     * le schéma de la version PC). Sans eux, personne ne pourrait se connecter sur un téléphone non configuré.
     */
    suspend fun verifierCompteInvite() {
        if (!compteExiste(Invite.IDENTIFIANT)) {
            creerCompteDepuisEnLigne(Invite.IDENTIFIANT, Securite.hacher(Invite.MOT_DE_PASSE), Role.PILOTE, true, null)
        }
        if (!compteExiste("admin")) {
            creerCompteDepuisEnLigne("admin", Securite.hacher("admin123"), Role.ADMINISTRATEUR, true, 0L)
        }
    }

    // ------------------------------------------------------------------ Utilisateurs

    suspend fun utilisateurs(): List<UtilisateurEntity> = dao.tousUtilisateurs()

    /** Comptes affichés dans la gestion des comptes : tous sauf le compte invité. */
    suspend fun utilisateursGerables(): List<UtilisateurEntity> {
        val invite = Invite.IDENTIFIANT.lowercase()
        return dao.tousUtilisateurs().filter { it.identifiant.trim().lowercase() != invite }
    }

    /** Vrai si un compte porte cet identifiant sur l'appareil (majuscules et minuscules confondues). */
    suspend fun compteExiste(identifiant: String): Boolean {
        val cle = identifiant.trim().lowercase()
        return dao.tousUtilisateurs().any { it.identifiant.trim().lowercase() == cle }
    }

    /**
     * Crée un compte sur l'appareil, marqué « à créer » en ligne. La vérification en ligne de l'identifiant
     * est faite avant, par CreationCompte.
     */
    suspend fun creerUtilisateur(identifiant: String, motDePasse: String, role: Role?) {
        if (identifiant.isBlank() || motDePasse.isEmpty() || role == null)
            throw ErreurMetier("Identifiant, mot de passe et rôle sont obligatoires.")
        dao.insererUtilisateur(
            UtilisateurEntity(
                identifiant = identifiant.trim(), motDePasse = Securite.hacher(motDePasse), role = role.name,
                aEnvoyer = true, aCreer = true
            )
        )
    }

    /** Copie sur l'appareil d'un compte lu en ligne (rien à renvoyer). */
    suspend fun creerCompteDepuisEnLigne(identifiant: String, motDePasseHache: String, role: Role, actif: Boolean, majLe: Long?) {
        dao.insererUtilisateur(
            UtilisateurEntity(
                identifiant = identifiant, motDePasse = motDePasseHache, role = role.name, actif = actif,
                updatedAt = majLe ?: System.currentTimeMillis()
            )
        )
    }

    /** Remplace un compte de l'appareil par sa version en ligne, plus récente. */
    suspend fun mettreAJourCompteDepuisEnLigne(u: UtilisateurEntity, motDePasseHache: String, role: Role, actif: Boolean, majLe: Long?) {
        dao.majUtilisateur(
            u.copy(
                motDePasse = motDePasseHache, role = role.name, actif = actif,
                updatedAt = majLe ?: System.currentTimeMillis(), aEnvoyer = false, aCreer = false
            )
        )
    }

    /** Suppression sur l'appareil seulement ; la suppression en ligne est faite avant, par SuppressionCompte. */
    suspend fun supprimerUtilisateur(u: UtilisateurEntity) {
        if (u.identifiant.trim().equals(Invite.IDENTIFIANT, ignoreCase = true))
            throw ErreurMetier("Le compte invité ne peut pas être supprimé.")
        if (u.identifiant == "admin")
            throw ErreurMetier("Le compte administrateur par défaut ne peut pas être supprimé.")
        dao.supprimerUtilisateur(u.id)
    }

    /** Active ou désactive un compte (un compte désactivé ne peut plus se connecter). */
    suspend fun definirActifUtilisateur(u: UtilisateurEntity, actif: Boolean) {
        if (u.identifiant == "admin" && !actif)
            throw ErreurMetier("Le compte administrateur par défaut ne peut pas être désactivé.")
        dao.definirActifUtilisateur(u.id, actif)
    }

    suspend fun changerMotDePasse(u: UtilisateurEntity, nouveauMotDePasse: String) {
        if (nouveauMotDePasse.isBlank()) throw ErreurMetier("Le nouveau mot de passe ne peut pas être vide.")
        dao.changerMotDePasse(u.id, Securite.hacher(nouveauMotDePasse))
    }

    suspend fun compterComptesAEnvoyer(): Int = dao.compterComptesAEnvoyer()

    suspend fun compterScoresAEnvoyer(): Int = dao.compterResultatsAEnvoyer()

    // ------------------------------------------------------------------ Pilotes

    suspend fun pilotes(): List<PiloteEntity> = dao.tousPilotes()

    private fun validerPilote(p: PiloteEntity) {
        if (p.numeroLicence.isBlank()) throw ErreurMetier("Le numéro de licence est obligatoire.")
        if (p.nom.isBlank()) throw ErreurMetier("Le nom est obligatoire.")
        if (p.prenom.isBlank()) throw ErreurMetier("Le prénom est obligatoire.")
        if (p.numeroPilote != null && p.numeroPilote <= 0)
            throw ErreurMetier("Le numéro de pilote doit être un nombre entier positif.")
    }

    suspend fun creerPilote(p: PiloteEntity) {
        validerPilote(p)
        db.withTransaction {
            val id = dao.insererPilote(p).toInt()
            // Règle du club : tout pilote inscrit doit passer les épreuves -> inscription automatique
            dao.inscrirePiloteAuxEpreuvesActives(id)
        }
    }

    suspend fun majPilote(p: PiloteEntity) {
        validerPilote(p)
        dao.majPilote(p.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun supprimerPilote(id: Int) = dao.supprimerPilote(id)

    /**
     * Applique une analyse d'import Excel (voir service/ImportPilotes) en UNE transaction : tout ou rien.
     * Un pilote existant n'est modifié que par les cellules renseignées du fichier. Les nouveaux pilotes sont inscrits
     * aux épreuves actives, comme à la création depuis l'écran.
     * @return (pilotes créés, pilotes mis à jour)
     */
    suspend fun importerPilotes(analyse: ImportPilotes.Analyse): Pair<Int, Int> {
        val maintenant = System.currentTimeMillis()
        db.withTransaction {
            val existants = dao.tousPilotes().associateBy { it.id }
            // Les numéros de pilote sont uniques : on libère d'abord ceux qui changent, pour permettre un échange de numéros.
            val numerosQuiChangent = analyse.aMettreAJour
                .filter { l -> l.numero != null && existants[l.idExistant]?.numeroPilote != l.numero }
                .mapNotNull { it.idExistant }
            if (numerosQuiChangent.isNotEmpty()) dao.effacerNumerosPilotes(numerosQuiChangent)

            for (l in analyse.aMettreAJour) {
                val e = existants[l.idExistant] ?: continue
                dao.majPilote(
                    e.copy(
                        nom = l.nom ?: e.nom, prenom = l.prenom ?: e.prenom,
                        departement = l.departement ?: e.departement, poids = l.poids ?: e.poids,
                        email = l.email ?: e.email, anneeNaissance = l.annee ?: e.anneeNaissance,
                        genre = l.genre ?: e.genre, numeroPilote = l.numero ?: e.numeroPilote,
                        categorie = l.categorie ?: e.categorie, updatedAt = maintenant
                    )
                )
            }
            for (l in analyse.aCreer) {
                val id = dao.insererPilote(
                    PiloteEntity(
                        numeroLicence = l.licence, nom = l.nom, prenom = l.prenom,
                        departement = l.departement, poids = l.poids, email = l.email, anneeNaissance = l.annee,
                        genre = l.genre, numeroPilote = l.numero, categorie = l.categorie ?: Categorie.POMPIER.name,
                        updatedAt = maintenant
                    )
                ).toInt()
                dao.inscrirePiloteAuxEpreuvesActives(id)
            }
        }
        return Pair(analyse.aCreer.size, analyse.aMettreAJour.size)
    }

    suspend fun pilotesInscrits(epreuveId: Int): List<PiloteEntity> {
        val ids = dao.pilotesInscrits(epreuveId).toSet()
        return dao.tousPilotes().filter { it.id in ids }
    }

    // ------------------------------------------------------------------ Épreuves

    suspend fun epreuves(): List<EpreuveComplete> =
        dao.toutesEpreuves().map { EpreuveComplete(it, dao.parametres(it.id), dao.bareme(it.id)) }

    private fun validerEpreuve(ec: EpreuveComplete) {
        val e = ec.epreuve
        if (e.nom.isBlank()) throw ErreurMetier("Le nom de l'épreuve est obligatoire.")
        if (e.modeCalcul == Mode.FORMULE && e.formule.isNullOrBlank())
            throw ErreurMetier("La formule de calcul est obligatoire en mode Formule.")
        if (e.modeCalcul == Mode.BAREME) {
            if (e.valeurCle.isNullOrBlank())
                throw ErreurMetier("La variable de classement est obligatoire en mode Barème.")
            if (ec.bareme.isEmpty())
                throw ErreurMetier("Le barème de points (rang -> points) est obligatoire en mode Barème.")
        }
    }

    suspend fun sauverEpreuve(ec: EpreuveComplete) {
        validerEpreuve(ec)
        db.withTransaction {
            val nouvelle = ec.epreuve.id == 0
            val id = if (nouvelle) {
                dao.insererEpreuve(ec.epreuve).toInt()
            } else {
                dao.majEpreuve(ec.epreuve)
                dao.supprimerParametres(ec.epreuve.id)
                dao.supprimerBareme(ec.epreuve.id)
                ec.epreuve.id
            }
            if (ec.parametres.isNotEmpty())
                dao.insererParametres(ec.parametres.map { it.copy(id = 0, epreuveId = id) })
            if (ec.bareme.isNotEmpty())
                dao.insererBareme(ec.bareme.map { it.copy(id = 0, epreuveId = id) })
            if (nouvelle) dao.inscrireTousLesPilotes(id) // tous les pilotes existants passent la nouvelle épreuve
        }
    }

    suspend fun supprimerEpreuve(id: Int) = dao.supprimerEpreuve(id)

    // ------------------------------------------------------------------ Calcul des points

    private fun evaluerFormule(formule: String, variables: Map<String, Double>): Double {
        try {
            val builder = ExpressionBuilder(formule)
            variables.keys.forEach { builder.variable(it) }
            val expression = builder.build()
            variables.forEach { (nom, valeur) -> expression.setVariable(nom, valeur) }
            val resultat = expression.evaluate()
            if (resultat.isNaN() || resultat.isInfinite())
                throw ErreurMetier("Le calcul donne un résultat impossible (division par zéro ?).")
            return resultat
        } catch (e: ErreurMetier) {
            throw e
        } catch (e: ArithmeticException) {
            throw ErreurMetier("Division par zéro dans la formule.")
        } catch (e: Exception) {
            throw ErreurMetier(
                "La formule est invalide, ou utilise une variable non saisie ou mal orthographiée. " +
                    "Vérifiez la configuration de l'épreuve."
            )
        }
    }

    private fun construireVariables(pilote: PiloteEntity, saisies: Map<String, Double>): Map<String, Double> =
        saisies + mapOf("age" to pilote.age.toDouble(), "poidsPilote" to (pilote.poids ?: 0.0))

    /** Mode FORMULE : calcule et enregistre les points d'UN pilote. Le motif (facultatif) va dans l'historique. */
    suspend fun calculerFormule(
        ep: EpreuveComplete, pilote: PiloteEntity, valeurs: Map<String, Double>,
        disqualifie: Boolean, saisiPar: String, motif: String? = null
    ) {
        if (ep.epreuve.modeCalcul != Mode.FORMULE) throw ErreurMetier("Cette épreuve n'est pas en mode Formule.")
        val points = if (disqualifie) 0.0
        else evaluerFormule(ep.epreuve.formule ?: "", construireVariables(pilote, valeurs))
        db.withTransaction {
            val avant = dao.resultat(ep.epreuve.id, pilote.id)
            val apres = nouveauResultat(avant, ep.epreuve.id, pilote.id, valeurs, points, disqualifie, saisiPar)
            dao.enregistrerResultat(apres)
            journaliser(avant, apres, null, motif)
        }
    }

    /**
     * Mode BAREME : enregistre la valeur brute puis recalcule les points de TOUS les pilotes.
     * L'écriture intermédiaire (points à 0) n'est pas tracée : la ligne d'historique du pilote saisi
     * compare son résultat d'avant la saisie à celui d'après le recalcul.
     */
    suspend fun enregistrerBareme(
        ep: EpreuveComplete, pilote: PiloteEntity, valeurs: Map<String, Double>,
        disqualifie: Boolean, saisiPar: String, motif: String? = null
    ) {
        if (ep.epreuve.modeCalcul != Mode.BAREME) throw ErreurMetier("Cette épreuve n'est pas en mode Barème.")
        db.withTransaction {
            val avantSaisie = dao.resultat(ep.epreuve.id, pilote.id)
            dao.enregistrerResultat(nouveauResultat(avantSaisie, ep.epreuve.id, pilote.id, valeurs, 0.0, disqualifie, saisiPar))
            recalculerBareme(ep, pilote.id, avantSaisie, motif)
        }
    }

    private fun nouveauResultat(
        existant: ResultatEntity?, epreuveId: Int, piloteId: Int, valeurs: Map<String, Double>,
        points: Double, disqualifie: Boolean, saisiPar: String
    ): ResultatEntity {
        val maintenant = System.currentTimeMillis()
        return ResultatEntity(
            id = existant?.id ?: 0, epreuveId = epreuveId, piloteId = piloteId,
            valeursJson = mapVersJson(valeurs), points = points, disqualifie = disqualifie, saisiPar = saisiPar,
            dateSaisie = maintenant, updatedAt = maintenant, aEnvoyer = true
        )
    }

    /**
     * Classe tous les résultats sur la variable clé puis attribue les points du barème par rang.
     * Les pilotes dont les points changent à cause du décalage des rangs sont tracés en « recalcul du barème ».
     */
    suspend fun recalculerBareme(
        ep: EpreuveComplete, piloteSaisiId: Int? = null, avantSaisie: ResultatEntity? = null, motif: String? = null
    ) {
        val e = ep.epreuve
        val cle = e.valeurCle?.takeIf { it.isNotBlank() }
            ?: throw ErreurMetier("Aucune variable de classement n'est définie pour cette épreuve.")
        val resultats = dao.resultatsEpreuve(e.id)
        val classables = resultats.filter { !it.disqualifie && it.valeurs().containsKey(cle) }
        val tries = if (e.sensClassement == "DESC")
            classables.sortedByDescending { it.valeurs().getValue(cle) }
        else
            classables.sortedBy { it.valeurs().getValue(cle) }

        val pointsParRang = ep.bareme.associate { it.rang to it.points }
        val dernierPalier = ep.bareme.maxByOrNull { it.rang }?.points ?: 0.0

        val nouveauxPoints = linkedMapOf<ResultatEntity, Double>()
        tries.forEachIndexed { index, r -> nouveauxPoints[r] = pointsParRang[index + 1] ?: dernierPalier }
        val idsClasses = classables.map { it.id }.toSet()
        resultats.filter { it.id !in idsClasses }.forEach { nouveauxPoints[it] = 0.0 }

        for ((r, points) in nouveauxPoints) {
            val saisi = r.piloteId == piloteSaisiId
            if (!saisi && r.points.compareTo(points) == 0) continue // rien ne change pour ce pilote
            val apres = r.copy(points = points, updatedAt = System.currentTimeMillis(), aEnvoyer = true)
            dao.enregistrerResultat(apres)
            if (saisi) journaliser(avantSaisie, apres, null, motif)
            else journaliser(r, apres, TypeActionPoints.RECALCUL_BAREME, null)
        }
    }

    /**
     * Ajoute une ligne à l'historique si quelque chose a changé (nouveau résultat, points ou disqualification).
     * avant = null : première saisie pour ce pilote sur cette épreuve.
     */
    private suspend fun journaliser(avant: ResultatEntity?, apres: ResultatEntity, typeImpose: TypeActionPoints?, motif: String?) {
        val change = avant == null || avant.points.compareTo(apres.points) != 0 || avant.disqualifie != apres.disqualifie
        if (!change) return
        var type = typeImpose ?: when {
            avant == null -> TypeActionPoints.SAISIE
            !avant.disqualifie && apres.disqualifie -> TypeActionPoints.DISQUALIFICATION
            else -> TypeActionPoints.MODIFICATION
        }
        if (apres.disqualifie && (avant == null || !avant.disqualifie) && type != TypeActionPoints.RECALCUL_BAREME) {
            type = TypeActionPoints.DISQUALIFICATION
        }
        val pilote = dao.piloteParId(apres.piloteId)
        val epreuve = dao.epreuveParId(apres.epreuveId)
        val auteur = session
        dao.insererHistorique(
            HistoriquePointEntity(
                auteur = auteur?.identifiant ?: apres.saisiPar,
                auteurRole = auteur?.role,
                piloteLicence = pilote?.numeroLicence,
                piloteNom = pilote?.nomComplet,
                epreuveUuid = epreuve?.uuid,
                epreuveNom = epreuve?.nom,
                categorie = pilote?.let { libelleCategorieHistorique(it) },
                typeAction = type.name,
                pointsAvant = avant?.points,
                pointsApres = apres.points,
                motif = motif?.trim()?.takeIf { it.isNotEmpty() }?.take(500),
                valeursJson = apres.valeursJson
            )
        )
    }

    /** Tout l'historique des points, du plus récent au plus ancien. */
    suspend fun historique(): List<HistoriquePointEntity> = dao.historique()

    // ------------------------------------------------------------------ Résultats & classements

    suspend fun resultat(epreuveId: Int, piloteId: Int): ResultatEntity? = dao.resultat(epreuveId, piloteId)

    /** Classement d'UNE épreuve (points décroissants). */
    suspend fun classementEpreuve(
        epreuveId: Int, filtre: FiltreGenre = FiltreGenre.GENERAL, categorie: FiltreCategorie = FiltreCategorie.TOUTES
    ): List<ResultatAffiche> {
        val pilotes = dao.tousPilotes().associateBy { it.id }
        return dao.resultatsEpreuve(epreuveId)
            .sortedByDescending { it.points }
            .map { ResultatAffiche(it, pilotes[it.piloteId], it.valeurs()) }
            .filter { r -> filtre == FiltreGenre.GENERAL || r.pilote?.correspond(filtre) == true }
            .filter { r -> categorie.accepte(r.pilote) }
    }

    /** Classement général : un pilote inscrit sans résultat sur une épreuve obtient 0 point. */
    suspend fun classementGeneral(
        filtre: FiltreGenre = FiltreGenre.GENERAL, categorie: FiltreCategorie = FiltreCategorie.TOUTES
    ): List<LigneClassement> {
        val pilotes = dao.tousPilotes().filter { it.correspond(filtre) && categorie.accepte(it) }
        val epreuves = dao.toutesEpreuves().filter { it.actif && it.compteDansGeneral }

        val totaux = pilotes.associate { it.id to 0.0 }.toMutableMap()
        val details = pilotes.associate { it.id to mutableMapOf<Int, Double>() }

        for (ep in epreuves) {
            val pointsParPilote = dao.resultatsEpreuve(ep.id).associate { it.piloteId to it.points }
            for (piloteId in dao.pilotesInscrits(ep.id)) {
                if (piloteId !in totaux) continue
                val points = pointsParPilote[piloteId] ?: 0.0
                details.getValue(piloteId)[ep.id] = points
                totaux[piloteId] = totaux.getValue(piloteId) + points
            }
        }

        return pilotes
            .sortedByDescending { totaux.getValue(it.id) }
            .mapIndexed { index, p ->
                LigneClassement(p, totaux.getValue(p.id), index + 1, details.getValue(p.id))
            }
    }

    // ------------------------------------------------------------------ Duplication d'épreuve

    /** Duplique une épreuve (variables et barème inclus, SANS les résultats des pilotes). */
    suspend fun dupliquerEpreuve(idOriginal: Int): EpreuveEntity {
        val original = epreuves().firstOrNull { it.epreuve.id == idOriginal }
            ?: throw ErreurMetier("L'épreuve à dupliquer n'existe plus.")
        val existantes = dao.toutesEpreuves()
        val copie = original.epreuve.copy(
            id = 0, uuid = java.util.UUID.randomUUID().toString(), supabaseId = null,
            nom = nomDeCopie(original.epreuve.nom, existantes.map { it.nom }),
            ordre = (existantes.maxOfOrNull { it.ordre } ?: 0) + 1,
            updatedAt = System.currentTimeMillis()
        )
        // Même traitement qu'une nouvelle épreuve : validation + inscription de tous les pilotes existants
        sauverEpreuve(
            EpreuveComplete(
                copie,
                original.parametres.map { it.copy(id = 0, epreuveId = 0) },
                original.bareme.map { it.copy(id = 0, epreuveId = 0) }
            )
        )
        return dao.toutesEpreuves().first { it.uuid == copie.uuid }
    }

    /** Exemple : « X (copie) », puis « X (copie 2) », « X (copie 3) »... si ce nom est déjà pris. */
    private fun nomDeCopie(nomOriginal: String, existants: List<String>): String {
        val base = "$nomOriginal (copie"
        var candidat = "$base)"
        var n = 2
        while (existants.any { it.equals(candidat, ignoreCase = true) }) candidat = "$base ${n++})"
        return candidat
    }

    // ------------------------------------------------------------------ Planning (journées > ateliers > épreuves)

    private val heureValide = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

    suspend fun journees(): List<JourneeEntity> = dao.toutesJournees()

    suspend fun ateliersComplets(journeeId: Int): List<AtelierComplet> =
        dao.ateliersDeJournee(journeeId).map { AtelierComplet(it, dao.epreuvesDeAtelier(it.id)) }

    suspend fun epreuvesDeAtelier(atelierId: Int): List<EpreuveEntity> = dao.epreuvesDeAtelier(atelierId)
    suspend fun epreuvesNonAffectees(): List<EpreuveEntity> = dao.epreuvesNonAffectees()
    suspend fun epreuvesDisponibles(atelierId: Int): List<EpreuveEntity> = dao.epreuvesDisponibles(atelierId)
    suspend fun compterEpreuvesActives(): Int = dao.compterEpreuvesActives()
    suspend fun compterAteliers(journeeId: Int): Int = dao.compterAteliers(journeeId)

    /** "25/07/2027" -> "2027-07-25" ; vide -> null ; sinon erreur lisible. */
    private fun dateVersIso(saisie: String): String? {
        val texte = saisie.trim()
        if (texte.isEmpty()) return null
        return try {
            java.time.LocalDate.parse(
                texte,
                java.time.format.DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(java.time.format.ResolverStyle.STRICT)
            ).toString()
        } catch (e: java.time.format.DateTimeParseException) {
            throw ErreurMetier("La date doit être au format jj/mm/aaaa (ex : 25/07/2027), ou laissée vide.")
        }
    }

    suspend fun creerJournee(nom: String, dateSaisie: String): JourneeEntity {
        val n = nom.trim()
        if (n.isEmpty()) throw ErreurMetier("Le nom de la journée est obligatoire.")
        val j = JourneeEntity(nom = n, dateJournee = dateVersIso(dateSaisie), ordre = dao.prochainOrdreJournee())
        return j.copy(id = dao.insererJournee(j).toInt())
    }

    suspend fun modifierJournee(j: JourneeEntity, nom: String, dateSaisie: String) {
        val n = nom.trim()
        if (n.isEmpty()) throw ErreurMetier("Le nom de la journée est obligatoire.")
        dao.majJournee(j.copy(nom = n, dateJournee = dateVersIso(dateSaisie), updatedAt = System.currentTimeMillis()))
    }

    /** Supprime la journée et ses ateliers ; les épreuves ne sont pas supprimées (elles redeviennent « à placer »). */
    suspend fun supprimerJournee(id: Int) {
        db.withTransaction {
            // Suppressions mémorisées pour être envoyées en ligne par le bouton « Actualiser » du planning
            for (a in dao.ateliersDeJournee(id)) {
                dao.noterSuppressionPlanning(PlanningSuppressionEntity(a.uuid, PlanningSuppressionEntity.ATELIER))
            }
            dao.toutesJournees().firstOrNull { it.id == id }?.let {
                dao.noterSuppressionPlanning(PlanningSuppressionEntity(it.uuid, PlanningSuppressionEntity.JOURNEE))
            }
            dao.supprimerJournee(id)
        }
    }

    suspend fun supprimerAtelier(id: Int) {
        db.withTransaction {
            dao.tousAteliers().firstOrNull { it.id == id }?.let {
                dao.noterSuppressionPlanning(PlanningSuppressionEntity(it.uuid, PlanningSuppressionEntity.ATELIER))
            }
            dao.supprimerAtelier(id)
        }
    }

    /** Crée ou met à jour un atelier et fixe la liste ordonnée de ses épreuves (une épreuve = un seul atelier). */
    suspend fun sauverAtelier(a: AtelierEntity, epreuves: List<EpreuveEntity>) {
        val nom = a.nom.trim()
        val debut = a.heureDebut?.trim().orEmpty()
        val fin = a.heureFin?.trim().orEmpty()
        val manquants = buildList {
            if (nom.isEmpty()) add("nom de l'atelier")
            if (a.journeeId <= 0) add("journée")
            if (a.creneau !in Creneau.tous) add("créneau (matin ou après-midi)")
            if (debut.isEmpty()) add("heure de début")
            if (fin.isEmpty()) add("heure de fin")
            if (a.lieu.isNullOrBlank()) add("lieu")
            if (a.responsable.isNullOrBlank()) add("responsable")
        }
        if (manquants.size == 1)
            throw ErreurMetier("L'atelier ne peut pas être enregistré : le champ « ${manquants[0]} » est obligatoire.")
        if (manquants.isNotEmpty())
            throw ErreurMetier("L'atelier ne peut pas être enregistré, champs obligatoires manquants :" + manquants.joinToString("") { "\n  • $it" })
        val erreurs = buildList {
            if (!heureValide.matches(debut)) add("L'heure de début « $debut » n'est pas au format HH:mm (ex : 08:00).")
            if (!heureValide.matches(fin)) add("L'heure de fin « $fin » n'est pas au format HH:mm (ex : 10:30).")
            if (isEmpty() && fin <= debut) add("L'heure de fin doit être après l'heure de début.")
        }
        if (erreurs.isNotEmpty()) throw ErreurMetier(erreurs.joinToString("\n"))

        val propre = a.copy(
            nom = nom, heureDebut = debut.ifEmpty { null }, heureFin = fin.ifEmpty { null },
            lieu = a.lieu?.trim()?.ifEmpty { null }, responsable = a.responsable?.trim()?.ifEmpty { null },
            updatedAt = System.currentTimeMillis()
        )
        db.withTransaction {
            val id = if (propre.id == 0) {
                dao.insererAtelier(propre.copy(ordre = dao.prochainOrdreAtelier(propre.journeeId))).toInt()
            } else {
                dao.majAtelier(propre)
                propre.id
            }
            dao.supprimerLiensAtelier(id)
            if (epreuves.isNotEmpty()) {
                dao.retirerEpreuvesDesAteliers(epreuves.map { it.id }) // une épreuve ne peut être que dans un atelier
                dao.insererLiensAtelier(epreuves.mapIndexed { i, e -> AtelierEpreuveEntity(atelierId = id, epreuveId = e.id, ordre = i) })
            }
        }
    }

    // ------------------------------------------------------------------ Suivi des participants

    suspend fun pilotesTries(): List<PiloteEntity> =
        dao.tousPilotes().sortedWith(compareBy({ it.nom.lowercase() }, { it.prenom.lowercase() }))

    /** Scores d'un pilote épreuve par épreuve + total et rang au classement général (hommes + femmes, toutes catégories). */
    suspend fun suivi(pilote: PiloteEntity): SuiviParticipant {
        val epreuves = dao.toutesEpreuves()
        val inscrites = dao.epreuvesDuPilote(pilote.id).toSet()
        val resultats = dao.tousResultats().filter { it.piloteId == pilote.id }.associateBy { it.epreuveId }

        val lignes = mutableListOf<LigneSuivi>()
        var saisies = 0
        var attendues = 0
        for (e in epreuves) {
            val r = resultats[e.id]
            if (!e.actif && r == null) continue
            if (e.id !in inscrites && r == null) continue
            attendues++
            if (r == null) {
                lignes.add(LigneSuivi(e.nom, "", null, StatutSuivi.PAS_ENCORE_SAISI, e.compteDansGeneral))
            } else {
                saisies++
                lignes.add(
                    LigneSuivi(
                        e.nom, formaterValeurs(e, r), r.points,
                        if (r.disqualifie) StatutSuivi.DISQUALIFIE else StatutSuivi.SAISI, e.compteDansGeneral
                    )
                )
            }
        }
        val classement = classementGeneral()
        val ligne = classement.firstOrNull { it.pilote.id == pilote.id }
        return SuiviParticipant(pilote, lignes, ligne?.total ?: 0.0, ligne?.rang ?: 0, classement.size, saisies, attendues)
    }

    /** Exemple : « Temps de marche : 12 min ; Balises : 5 ». */
    private suspend fun formaterValeurs(e: EpreuveEntity, r: ResultatEntity): String {
        val parNom = dao.parametres(e.id).associateBy { it.nomVariable }
        return r.valeurs().entries.joinToString(" ; ") { (cle, valeur) ->
            val p = parNom[cle]
            val libelle = p?.label ?: cle
            val unite = if (p?.unite.isNullOrBlank() || "(" in libelle) "" else " ${p?.unite}"
            "$libelle : ${fmt(valeur)}$unite"
        }
    }
}
