package com.pps.parapente.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import com.pps.parapente.data.AppDatabase
import com.pps.parapente.data.AtelierComplet
import com.pps.parapente.sync.RapportSync
import com.pps.parapente.sync.SyncConfig
import com.pps.parapente.sync.SyncService
import kotlinx.coroutines.CancellationException
import com.pps.parapente.data.ErreurMetier
import com.pps.parapente.service.ExportPdf
import com.pps.parapente.ui.Info
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.pps.parapente.data.AtelierEntity
import com.pps.parapente.data.Creneau
import com.pps.parapente.data.EpreuveEntity
import com.pps.parapente.data.JourneeEntity
import com.pps.parapente.data.MessageErreur
import com.pps.parapente.data.Repository
import com.pps.parapente.data.Role
import com.pps.parapente.data.formaterDate
import com.pps.parapente.data.peutModifierPlanning
import com.pps.parapente.data.plageHoraire
import com.pps.parapente.data.titre
import com.pps.parapente.ui.Bleu
import com.pps.parapente.ui.BoutonDanger
import com.pps.parapente.ui.BoutonPrincipal
import com.pps.parapente.ui.BoutonSecondaire
import com.pps.parapente.ui.CarteBloc
import com.pps.parapente.ui.Champ
import com.pps.parapente.ui.Deroulant
import com.pps.parapente.ui.DialogueConfirmation
import com.pps.parapente.ui.Erreur
import com.pps.parapente.ui.Gris
import com.pps.parapente.ui.Orange
import com.pps.parapente.ui.Page
import com.pps.parapente.ui.SousTitre
import kotlinx.coroutines.launch

/** Fenêtre « nouvelle journée » / « modifier la journée ». */
private class DialogueJournee(val existante: JourneeEntity?)

/** "Planning synchronisé (13/12/2026 15:40) : 2 reçus, 5 envoyés, 1 supprimé." */
private fun resumePlanning(r: RapportSync, envoie: Boolean): String {
    fun n(v: Int, singulier: String, pluriel: String) = "$v " + if (v > 1) pluriel else singulier
    val morceaux = mutableListOf(n(r.planningRecu, "reçu", "reçus"))
    if (envoie) morceaux += n(r.planningEnvoye, "envoyé", "envoyés")
    if (r.planningSupprime > 0) morceaux += n(r.planningSupprime, "supprimé", "supprimés")
    val debut = (if (envoie) "Planning synchronisé (" else "Planning reçu (") + com.pps.parapente.service.maintenantTexte() + ") : "
    return debut + morceaux.joinToString(", ") + " (journées + ateliers)." + (r.avertissement?.let { " ⚠ $it" } ?: "")
}

/**
 * Planning de la compétition : journées > créneaux (matin / après-midi) > ateliers > épreuves.
 * Seuls l'administrateur et le responsable de l'épreuve peuvent modifier le planning ;
 * les autres rôles le consultent en lecture seule (mêmes règles que la version PC).
 *
 * Bouton « Actualiser » : synchronise le planning avec la base en ligne, sans se déconnecter.
 *  - administrateur / responsable : envoie leurs modifications (et suppressions) et reçoit celles des autres ;
 *  - autres rôles : reçoivent le planning en ligne (l'appareil devient identique à la base en ligne).
 * Sans réseau, le planning de l'appareil est simplement relu.
 */
@Composable
fun PlanningScreen(
    repo: Repository, db: AppDatabase, config: SyncConfig, role: Role, onBack: () -> Unit,
    onAtelier: (atelier: AtelierEntity?, journeeId: Int?) -> Unit
) {
    val peutModifier = role.peutModifierPlanning()
    // « Épreuves à placer » : réservé à l'administrateur
    val voitEpreuvesAPlacer = role == Role.ADMINISTRATEUR
    var synchro by remember { mutableStateOf(false) }
    var infoSynchro by remember { mutableStateOf<String?>(null) }
    var erreurSynchro by remember { mutableStateOf<String?>(null) }
    var journees by remember { mutableStateOf<List<JourneeEntity>>(emptyList()) }
    var selectionId by remember { mutableStateOf(0) }
    var ateliers by remember { mutableStateOf<List<AtelierComplet>>(emptyList()) }
    var libres by remember { mutableStateOf<List<EpreuveEntity>>(emptyList()) }
    var totalActives by remember { mutableStateOf(0) }
    var erreur by remember { mutableStateOf<String?>(null) }
    var dialogueJournee by remember { mutableStateOf<DialogueJournee?>(null) }
    var erreurDialogue by remember { mutableStateOf<String?>(null) }
    var atelierASupprimer by remember { mutableStateOf<AtelierEntity?>(null) }
    var journeeASupprimer by remember { mutableStateOf<JourneeEntity?>(null) }
    var nbAteliersJournee by remember { mutableStateOf(0) }
    var info by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val contexte = LocalContext.current

    // Export PDF : l'utilisateur choisit où enregistrer le fichier (Téléchargements, Drive...)
    val exportPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val journee = journees.firstOrNull { it.id == selectionId }
        if (uri == null || journee == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val liste = repo.ateliersComplets(journee.id)
                withContext(Dispatchers.IO) {
                    contexte.contentResolver.openOutputStream(uri)?.use { ExportPdf.ecrire(contexte, journee, liste, it) }
                        ?: throw ErreurMetier("Le fichier PDF n'a pas pu être créé à cet emplacement.")
                }
                erreur = null
                info = "PDF enregistré : ${ExportPdf.nomFichier(journee)}"
            } catch (e: Exception) {
                info = null
                erreur = if (e is ErreurMetier) MessageErreur.traduire(e)
                else "Le PDF n'a pas pu être enregistré. Vérifiez l'emplacement choisi puis réessayez."
            }
        }
    }

    suspend fun rafraichir() {
        try {
            val liste = repo.journees()
            journees = liste
            if (liste.none { it.id == selectionId }) selectionId = liste.firstOrNull()?.id ?: 0
            ateliers = if (selectionId != 0) repo.ateliersComplets(selectionId) else emptyList()
            libres = repo.epreuvesNonAffectees()
            totalActives = repo.compterEpreuvesActives()
            erreur = null
        } catch (e: Exception) {
            erreur = MessageErreur.traduire(e)
        }
    }

    /** Bouton « Actualiser » : synchronise le planning avec la base en ligne, puis relit celui de l'appareil. */
    suspend fun actualiser() {
        infoSynchro = null
        erreurSynchro = null
        if (!config.estConfigure()) {
            erreurSynchro = "Planning de cet appareil affiché : la base en ligne n'est pas configurée."
        } else {
            synchro = true
            try {
                val rapport = SyncService(db, config).actualiserPlanning(envoyer = peutModifier)
                config.derniereSync = com.pps.parapente.service.maintenantTexte()
                infoSynchro = resumePlanning(rapport, peutModifier)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                erreurSynchro = "Base en ligne non consultée (${MessageErreur.traduire(e).trimEnd('.')}) : " +
                    "affichage du planning de cet appareil." +
                    (if (peutModifier) " Vos modifications seront envoyées au prochain « Actualiser »." else "")
            } finally {
                synchro = false
            }
        }
        rafraichir()
    }

    LaunchedEffect(Unit) { rafraichir() }

    Page(
        "Planning de la compétition", onBack,
        actions = {
            TextButton(enabled = !synchro, onClick = { scope.launch { actualiser() } }) {
                Text("Actualiser", color = androidx.compose.ui.graphics.Color.White)
            }
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Erreur(erreur)
            if (synchro) {
                Text(
                    if (peutModifier) "Synchronisation du planning avec la base en ligne…" else "Réception du planning en ligne…",
                    color = Gris, fontSize = 12.sp
                )
            }
            Info(infoSynchro)
            Erreur(erreurSynchro)

            if (peutModifier) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BoutonPrincipal("+ Nouvelle journée", Modifier.weight(1f)) {
                        erreurDialogue = null
                        dialogueJournee = DialogueJournee(null)
                    }
                    BoutonPrincipal("+ Nouvel atelier", Modifier.weight(1f)) {
                        if (journees.isEmpty()) erreur = "Créez d'abord une journée : un atelier doit être rattaché à une journée."
                        else onAtelier(null, if (selectionId == 0) null else selectionId)
                    }
                }
            }

            // Journées (une pastille par journée)
            if (journees.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    journees.forEach { j ->
                        val choisir = { selectionId = j.id; scope.launch { rafraichir() }; Unit }
                        if (j.id == selectionId) {
                            Button(onClick = choisir, colors = ButtonDefaults.buttonColors(containerColor = Bleu)) { Text(j.titre) }
                        } else {
                            OutlinedButton(onClick = choisir) { Text(j.titre) }
                        }
                    }
                }
            }

            val courante = journees.firstOrNull { it.id == selectionId }
            if (courante == null) {
                Text(
                    if (peutModifier) "Aucune journée pour le moment. Touchez « + Nouvelle journée » pour commencer à organiser la compétition."
                    else "Le planning n'a pas encore été créé.",
                    color = Gris
                )
            } else {
                SousTitre(courante.titre)
                BoutonSecondaire("Exporter la journée en PDF") { info = null; exportPdf.launch(ExportPdf.nomFichier(courante)) }
                Info(info)
                if (peutModifier) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BoutonSecondaire("Renommer / date", Modifier.weight(1f)) {
                            erreurDialogue = null
                            dialogueJournee = DialogueJournee(courante)
                        }
                        BoutonDanger("Supprimer la journée", Modifier.weight(1f)) {
                            scope.launch {
                                try {
                                    nbAteliersJournee = repo.compterAteliers(courante.id)
                                    journeeASupprimer = courante
                                } catch (e: Exception) { erreur = MessageErreur.traduire(e) }
                            }
                        }
                    }
                }

                Creneau.tous.forEach { creneau ->
                    val duCreneau = ateliers.filter { it.atelier.creneau == creneau }
                    val compte = when (duCreneau.size) {
                        0 -> "aucun atelier"
                        1 -> "1 atelier"
                        else -> "${duCreneau.size} ateliers"
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            Creneau.libelle(creneau), fontWeight = FontWeight.Bold, fontSize = 16.sp,
                            color = if (creneau == Creneau.MATIN) Orange else Bleu
                        )
                        Text("   ·   $compte", color = Gris)
                    }
                    if (duCreneau.isEmpty()) Text("Aucun atelier sur ce créneau.", color = Gris, fontSize = 13.sp)
                    duCreneau.forEach { ac ->
                        CarteBloc {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(ac.atelier.nom, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                val meta = listOfNotNull(
                                    ac.atelier.plageHoraire().ifBlank { null },
                                    ac.atelier.lieu?.ifBlank { null },
                                    ac.atelier.responsable?.ifBlank { null }?.let { "Resp. $it" }
                                ).joinToString("   ·   ")
                                if (meta.isNotEmpty()) Text(meta, color = Gris, fontSize = 13.sp)
                                if (ac.epreuves.isEmpty()) {
                                    Text("Aucune épreuve dans cet atelier.", color = Gris, fontSize = 13.sp)
                                } else {
                                    ac.epreuves.forEachIndexed { i, e -> Text("${i + 1}.  ${e.nom}") }
                                }
                                if (peutModifier) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        BoutonSecondaire("Modifier", Modifier.weight(1f)) { onAtelier(ac.atelier, null) }
                                        BoutonDanger("Supprimer", Modifier.weight(1f)) { atelierASupprimer = ac.atelier }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Épreuves qui ne sont encore dans aucun atelier (administrateur seulement)
            if (voitEpreuvesAPlacer) {
                SousTitre("Épreuves à placer")
                Text(
                    "$totalActives " + (if (totalActives > 1) "épreuves actives" else "épreuve active") + " · ${libres.size} à placer",
                    color = Gris, fontSize = 13.sp
                )
                if (libres.isEmpty()) {
                    Text("Toutes les épreuves sont placées.", color = Gris)
                } else {
                    libres.forEach { Text("•  ${it.nom}") }
                    Text("Ouvrez ou créez un atelier pour les y ajouter.", color = Gris, fontSize = 12.sp)
                }
            }
        }
    }

    // ----- fenêtres -----
    dialogueJournee?.let { d ->
        DialogueJourneeUi(
            existante = d.existante, suggestion = "Journée ${journees.size + 1}", erreur = erreurDialogue,
            onValider = { nom, date ->
                scope.launch {
                    try {
                        if (d.existante == null) selectionId = repo.creerJournee(nom, date).id
                        else repo.modifierJournee(d.existante, nom, date)
                        dialogueJournee = null
                        erreurDialogue = null
                        rafraichir()
                    } catch (e: Exception) {
                        erreurDialogue = MessageErreur.traduire(e)
                    }
                }
            },
            onAnnuler = { dialogueJournee = null; erreurDialogue = null }
        )
    }

    journeeASupprimer?.let { j ->
        DialogueConfirmation(
            message = if (nbAteliersJournee == 0) "Supprimer la journée « ${j.nom} » ?"
            else "Supprimer la journée « ${j.nom} » et ses $nbAteliersJournee atelier(s) ?\n" +
                "Les épreuves ne sont pas supprimées : elles redeviendront « à placer ».",
            onConfirmer = {
                journeeASupprimer = null
                scope.launch {
                    try { repo.supprimerJournee(j.id); selectionId = 0; rafraichir() }
                    catch (e: Exception) { erreur = MessageErreur.traduire(e) }
                }
            },
            onAnnuler = { journeeASupprimer = null }
        )
    }

    atelierASupprimer?.let { a ->
        DialogueConfirmation(
            message = "Supprimer l'atelier « ${a.nom} » ?\nSes épreuves ne sont pas supprimées : elles redeviendront « à placer ».",
            onConfirmer = {
                atelierASupprimer = null
                scope.launch {
                    try { repo.supprimerAtelier(a.id); rafraichir() }
                    catch (e: Exception) { erreur = MessageErreur.traduire(e) }
                }
            },
            onAnnuler = { atelierASupprimer = null }
        )
    }
}

@Composable
private fun DialogueJourneeUi(
    existante: JourneeEntity?, suggestion: String, erreur: String?,
    onValider: (nom: String, date: String) -> Unit, onAnnuler: () -> Unit
) {
    var nom by remember { mutableStateOf(existante?.nom ?: suggestion) }
    var date by remember { mutableStateOf(formaterDate(existante?.dateJournee)) }
    AlertDialog(
        onDismissRequest = onAnnuler,
        title = { Text(if (existante == null) "Nouvelle journée" else "Modifier la journée") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Champ("Nom *", nom, { nom = it })
                Champ("Date (jj/mm/aaaa, facultatif)", date, { date = it })
                Erreur(erreur)
            }
        },
        confirmButton = { TextButton(onClick = { onValider(nom, date) }) { Text("Enregistrer") } },
        dismissButton = { TextButton(onClick = onAnnuler) { Text("Annuler") } }
    )
}

/**
 * Formulaire d'un atelier : informations (journée, créneau, horaires, lieu, responsable) + liste ORDONNÉE des
 * épreuves qu'il regroupe (l'ordre de la liste est l'ordre de passage).
 */
@Composable
fun AtelierFormScreen(repo: Repository, existant: AtelierEntity?, journeeParDefaut: Int?, onTermine: () -> Unit) {
    var nom by remember { mutableStateOf(existant?.nom ?: "") }
    var journees by remember { mutableStateOf<List<JourneeEntity>>(emptyList()) }
    var journeeId by remember { mutableStateOf(existant?.journeeId ?: journeeParDefaut ?: 0) }
    var creneau by remember { mutableStateOf(existant?.creneau ?: Creneau.MATIN) }
    var debut by remember { mutableStateOf(existant?.heureDebut ?: "") }
    var fin by remember { mutableStateOf(existant?.heureFin ?: "") }
    var lieu by remember { mutableStateOf(existant?.lieu ?: "") }
    var responsable by remember { mutableStateOf(existant?.responsable ?: "") }
    val epreuves = remember { mutableStateListOf<EpreuveEntity>() }
    var disponibles by remember { mutableStateOf<List<EpreuveEntity>>(emptyList()) }
    var erreur by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        try {
            journees = repo.journees()
            disponibles = repo.epreuvesDisponibles(existant?.id ?: 0)
            if (existant != null) {
                epreuves.clear()
                epreuves.addAll(repo.epreuvesDeAtelier(existant.id))
            }
        } catch (e: Exception) {
            erreur = MessageErreur.traduire(e)
        }
    }

    // On ne propose que les épreuves libres, et pas celles déjà dans la liste
    val proposees = disponibles.filter { d -> epreuves.none { it.id == d.id } }

    fun enregistrer() {
        scope.launch {
            try {
                val base = existant ?: AtelierEntity(journeeId = journeeId, nom = "")
                repo.sauverAtelier(
                    base.copy(
                        journeeId = journeeId, nom = nom, creneau = creneau,
                        heureDebut = debut, heureFin = fin, lieu = lieu, responsable = responsable
                    ),
                    epreuves.toList()
                )
                onTermine()
            } catch (e: Exception) {
                erreur = MessageErreur.traduire(e)
            }
        }
    }

    Page(if (existant == null) "Nouvel atelier" else "Modifier l'atelier", onBack = onTermine) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Un atelier regroupe plusieurs épreuves sur un créneau d'une journée de compétition.",
                color = Gris, fontSize = 12.sp
            )
            Text("Tous les champs marqués * sont obligatoires.", color = Gris, fontSize = 12.sp)
            Champ("Nom de l'atelier * (ex : Atelier Atterrissage)", nom, { nom = it })
            Deroulant("Journée *", journees, journees.firstOrNull { it.id == journeeId }, { it.titre }, { journeeId = it.id })

            SousTitre("Créneau *")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Creneau.tous.forEach { c ->
                    RadioButton(selected = creneau == c, onClick = { creneau = c })
                    Text(Creneau.libelle(c), modifier = Modifier.padding(end = 16.dp))
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Champ("Début * (HH:mm)", debut, { debut = it }, modifier = Modifier.weight(1f))
                Champ("Fin * (HH:mm)", fin, { fin = it }, modifier = Modifier.weight(1f))
            }
            Champ("Lieu * (ex : Zone d'atterrissage)", lieu, { lieu = it })
            Champ("Responsable * (ex : Dupont)", responsable, { responsable = it })

            SousTitre("Épreuves de l'atelier")
            Text(
                "L'ordre de la liste est l'ordre de passage. Une épreuve ne peut appartenir qu'à un seul atelier.",
                color = Gris, fontSize = 12.sp
            )
            if (epreuves.isEmpty()) Text("Aucune épreuve dans cet atelier pour le moment.", color = Gris)
            epreuves.forEachIndexed { i, e ->
                CarteBloc {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}.  ${e.nom}", modifier = Modifier.weight(1f))
                        TextButton(onClick = { if (i > 0) epreuves.add(i - 1, epreuves.removeAt(i)) }) { Text("▲") }
                        TextButton(onClick = { if (i < epreuves.size - 1) epreuves.add(i + 1, epreuves.removeAt(i)) }) { Text("▼") }
                        TextButton(onClick = { epreuves.removeAt(i) }) { Text("✕") }
                    }
                }
            }
            if (proposees.isEmpty()) {
                Text("Toutes les épreuves actives sont déjà placées dans un atelier.", color = Gris, fontSize = 13.sp)
            } else {
                Deroulant("Ajouter une épreuve", proposees, null, { it.nom }, { epreuves.add(it) })
            }

            Erreur(erreur)
            BoutonPrincipal("Enregistrer l'atelier") { enregistrer() }
            BoutonSecondaire("Annuler", onClick = onTermine)
        }
    }
}
