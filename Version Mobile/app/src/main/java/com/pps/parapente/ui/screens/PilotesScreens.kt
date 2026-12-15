package com.pps.parapente.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import com.pps.parapente.data.Categorie
import com.pps.parapente.data.ErreurMetier
import com.pps.parapente.data.Reglages
import com.pps.parapente.data.RegleCategorie
import com.pps.parapente.data.categorieEnum
import com.pps.parapente.data.dossardEtCategorie
import com.pps.parapente.ui.Bleu
import com.pps.parapente.ui.Info
import com.pps.parapente.ui.Orange
import com.pps.parapente.data.MessageErreur
import com.pps.parapente.data.PiloteEntity
import com.pps.parapente.data.Repository
import com.pps.parapente.data.nomComplet
import com.pps.parapente.ui.BoutonDanger
import com.pps.parapente.ui.BoutonPrincipal
import com.pps.parapente.ui.BoutonSecondaire
import com.pps.parapente.ui.CarteBloc
import com.pps.parapente.ui.Champ
import com.pps.parapente.ui.DialogueConfirmation
import com.pps.parapente.ui.Deroulant
import com.pps.parapente.ui.Erreur
import com.pps.parapente.ui.Gris
import com.pps.parapente.ui.Page
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.pps.parapente.service.ImportPilotes
import com.pps.parapente.service.ImportPilotesExcel

@Composable
fun PilotesScreen(repo: Repository, onBack: () -> Unit, onOuvrir: (PiloteEntity?) -> Unit) {
    var pilotes by remember { mutableStateOf<List<PiloteEntity>>(emptyList()) }
    var erreur by remember { mutableStateOf<String?>(null) }
    val reglages = Reglages(LocalContext.current)
    var regleOpen by remember { mutableStateOf(reglages.numerosOpen) }
    var regleOuverte by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    var infoImport by remember { mutableStateOf<String?>(null) }
    var analyseImport by remember { mutableStateOf<ImportPilotes.Analyse?>(null) }
    var importEnCours by remember { mutableStateOf(false) }
    val contexte = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        try { pilotes = repo.pilotes() } catch (e: Exception) { erreur = MessageErreur.traduire(e) }
    }

    // Import : l'utilisateur choisit un fichier .xlsx ; il est ANALYSÉ d'abord, rien n'est écrit avant confirmation
    val choisirFichier = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        erreur = null; infoImport = null; importEnCours = true
        scope.launch {
            try {
                analyseImport = ImportPilotesExcel.analyser(contexte, uri, repo, reglages.numerosOpen)
            } catch (e: Exception) {
                erreur = MessageErreur.traduire(e)
            } finally {
                importEnCours = false
            }
        }
    }

    // Modèle Excel : l'utilisateur choisit où enregistrer le fichier (Téléchargements, Drive...)
    val enregistrerModele = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(ImportPilotesExcel.TYPE_XLSX)
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    contexte.contentResolver.openOutputStream(uri)?.use { ImportPilotesExcel.ecrireModele(it) }
                        ?: throw ErreurMetier("Le fichier n'a pas pu être créé à cet emplacement.")
                }
                erreur = null
                infoImport = "Modèle enregistré : ${ImportPilotesExcel.NOM_MODELE}"
            } catch (e: Exception) {
                infoImport = null
                erreur = if (e is ErreurMetier) MessageErreur.traduire(e)
                else "Le modèle n'a pas pu être enregistré. Vérifiez l'emplacement choisi puis réessayez."
            }
        }
    }

    analyseImport?.let { a ->
        DialogueImport(
            analyse = a,
            onImporter = {
                analyseImport = null
                scope.launch {
                    try {
                        val (crees, misAJour) = repo.importerPilotes(a)
                        pilotes = repo.pilotes()
                        erreur = null
                        infoImport = "Import terminé : $crees pilote(s) créé(s), $misAJour mis à jour."
                    } catch (e: Exception) {
                        infoImport = null
                        erreur = MessageErreur.traduire(e)
                    }
                }
            },
            onFermer = { analyseImport = null }
        )
    }

    Page("Gestion des pilotes", onBack) { pad ->
        Column(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BoutonPrincipal("+ Nouveau pilote") { onOuvrir(null) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BoutonSecondaire("Importer (Excel)", Modifier.weight(1f)) {
                    if (!importEnCours) choisirFichier.launch(ImportPilotesExcel.TYPES_ACCEPTES)
                }
                BoutonSecondaire("Modèle Excel", Modifier.weight(1f)) { enregistrerModele.launch(ImportPilotesExcel.NOM_MODELE) }
            }
            // Rappel affiché en permanence sous le bouton : l'application n'impose rien, c'est à l'association de remplir le fichier
            Text(
                "Avant d'importer : remplissez toutes les colonnes de chaque ligne, notamment le numéro de dossard " +
                    "(vide dans les réponses du formulaire : à attribuer par l'association).",
                color = Orange, fontSize = 12.sp
            )
            if (importEnCours) Text("Lecture du fichier…", color = Gris)
            Erreur(erreur)
            Info(infoImport)
            CarteBloc(onClick = { regleOuverte = !regleOuverte }) {
                Text("Catégories pompier / open", fontWeight = FontWeight.Bold)
                Text(
                    if (reglages.numerosOpen.isBlank()) "Aucun numéro open : tout pilote est pompier."
                    else "Numéros « open » : ${reglages.numerosOpen}.",
                    color = Gris
                )
                if (regleOuverte) {
                    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Numéros de pilote réservés aux participants open (hors championnat), séparés par des virgules ; " +
                                "une plage s'écrit début-fin. Exemple : 46, 100-199. La catégorie est proposée à la saisie " +
                                "du numéro et reste modifiable ; les pilotes déjà enregistrés ne changent pas.",
                            color = Gris, fontSize = 12.sp
                        )
                        Champ("Numéros open", regleOpen, { regleOpen = it })
                        BoutonSecondaire("Enregistrer la règle") {
                            reglages.numerosOpen = regleOpen
                            regleOpen = reglages.numerosOpen
                            info = "Règle enregistrée sur cet appareil."
                        }
                        Info(info)
                    }
                }
            }
            if (pilotes.isEmpty()) Text("Aucun pilote inscrit pour le moment.", color = Gris)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                items(pilotes, key = { it.id }) { p ->
                    CarteBloc(onClick = { onOuvrir(p) }) {
                        Text(p.nomComplet, fontWeight = FontWeight.Bold)
                        Text(p.dossardEtCategorie(), color = Bleu, fontSize = 13.sp)
                        Text("Licence n°${p.numeroLicence} • ${p.departement ?: "département non renseigné"}", color = Gris)
                        Text(
                            listOfNotNull(p.genre, p.anneeNaissance?.toString(), p.poids?.let { "$it kg" })
                                .joinToString(" • "),
                            color = Gris
                        )
                    }
                }
            }
        }
    }
}

/** Résumé de l'import avant écriture en base : ce qui sera créé, mis à jour, et les lignes ignorées avec leur raison. */
@Composable
private fun DialogueImport(analyse: ImportPilotes.Analyse, onImporter: () -> Unit, onFermer: () -> Unit) {
    AlertDialog(
        onDismissRequest = onFermer,
        title = { Text("Import des pilotes") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${analyse.lignesLues} ligne(s) lue(s) dans le fichier.")
                Text(
                    "• ${analyse.aCreer.size} pilote(s) à créer\n• ${analyse.aMettreAJour.size} pilote(s) à mettre à jour\n" +
                        "• ${analyse.inchanges} déjà à jour\n• ${analyse.ignores.size} ligne(s) ignorée(s)",
                    fontWeight = FontWeight.Bold
                )
                if (analyse.colonnesReconnues.isNotEmpty())
                    Text("Colonnes reconnues : " + analyse.colonnesReconnues.joinToString(", "), color = Gris, fontSize = 12.sp)
                if (analyse.colonnesIgnorees.isNotEmpty())
                    Text("Colonnes non utilisées : " + analyse.colonnesIgnorees.joinToString(", "), color = Gris, fontSize = 12.sp)
                if (analyse.ignores.isNotEmpty()) {
                    Text("Lignes ignorées :", fontWeight = FontWeight.Bold)
                    analyse.ignores.take(10).forEach { Text(it, fontSize = 12.sp) }
                    if (analyse.ignores.size > 10) Text("… et ${analyse.ignores.size - 10} autre(s).", color = Gris, fontSize = 12.sp)
                }
                if (!analyse.aImporter()) Text("Rien à importer.", color = Gris)
            }
        },
        confirmButton = {
            if (analyse.aImporter()) TextButton(onClick = onImporter) { Text("Importer") }
            else TextButton(onClick = onFermer) { Text("Fermer") }
        },
        dismissButton = { if (analyse.aImporter()) TextButton(onClick = onFermer) { Text("Annuler") } }
    )
}

@Composable
fun PiloteFormScreen(repo: Repository, pilote: PiloteEntity?, onTermine: () -> Unit) {
    var licence by remember { mutableStateOf(pilote?.numeroLicence ?: "") }
    var nom by remember { mutableStateOf(pilote?.nom ?: "") }
    var prenom by remember { mutableStateOf(pilote?.prenom ?: "") }
    var departement by remember { mutableStateOf(pilote?.departement ?: "") }
    var poids by remember { mutableStateOf(pilote?.poids?.toString() ?: "") }
    var email by remember { mutableStateOf(pilote?.email ?: "") }
    var annee by remember { mutableStateOf(pilote?.anneeNaissance?.toString() ?: "") }
    var genre by remember { mutableStateOf(pilote?.genre ?: "") }
    var numeroPilote by remember { mutableStateOf(pilote?.numeroPilote?.toString() ?: "") }
    var categorie by remember { mutableStateOf(pilote?.categorieEnum ?: Categorie.POMPIER) }
    val contexteForm = LocalContext.current
    val regleOpen = remember { Reglages(contexteForm).numerosOpen }
    var erreur by remember { mutableStateOf<String?>(null) }
    var confirmerSuppression by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun enregistrer() {
        scope.launch {
            try {
                val poidsNombre = if (poids.isBlank()) null
                else poids.trim().replace(',', '.').toDoubleOrNull()
                    ?: throw ErreurMetier("Le poids doit être un nombre.")
                val anneeNombre = if (annee.isBlank()) null
                else annee.trim().toIntOrNull()
                    ?: throw ErreurMetier("L'année de naissance doit être un nombre entier.")
                val numeroNombre = if (numeroPilote.isBlank()) null
                else numeroPilote.trim().toIntOrNull()
                    ?: throw ErreurMetier("Le numéro de pilote doit être un nombre entier positif.")
                // copy() garde supabaseId : les scores de ce pilote restent envoyables sans synchronisation complète
                val p = (pilote ?: PiloteEntity(numeroLicence = "", nom = "", prenom = "")).copy(
                    numeroLicence = licence.trim(), nom = nom.trim(), prenom = prenom.trim(),
                    departement = departement.trim().ifBlank { null }, poids = poidsNombre,
                    email = email.trim().ifBlank { null }, anneeNaissance = anneeNombre,
                    genre = genre.trim().ifBlank { null },
                    numeroPilote = numeroNombre, categorie = categorie.name
                )
                if (pilote == null) repo.creerPilote(p) else repo.majPilote(p)
                onTermine()
            } catch (e: Exception) {
                erreur = MessageErreur.traduire(e)
            }
        }
    }

    Page(if (pilote == null) "Nouveau pilote" else "Fiche pilote", onBack = onTermine) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Champ("N° de licence *", licence, { licence = it })
            Champ("N° de pilote (dossard)", numeroPilote, { saisie ->
                numeroPilote = saisie.filter { it.isDigit() }
                categorie = RegleCategorie.deduire(numeroPilote.toIntOrNull(), regleOpen)
            }, numerique = true)
            Deroulant("Catégorie", Categorie.values().toList(), categorie, { it.libelle }, { categorie = it })
            Text(
                if (regleOpen.isBlank()) "Aucun numéro open défini (écran des pilotes) : catégorie pompier par défaut."
                else "Numéros « open » : $regleOpen.",
                color = Gris, fontSize = 12.sp
            )
            Champ("Nom *", nom, { nom = it })
            Champ("Prénom *", prenom, { prenom = it })
            Champ("Département", departement, { departement = it })
            Champ("Poids (kg)", poids, { poids = it }, numerique = true)
            Champ("Email", email, { email = it })
            Champ("Année de naissance", annee, { annee = it }, numerique = true)
            Deroulant("Genre", listOf("Homme", "Femme"), genre.ifBlank { null }, { it }, { genre = it })
            Erreur(erreur)
            BoutonPrincipal(if (pilote == null) "Ajouter le pilote" else "Enregistrer les modifications") { enregistrer() }
            if (pilote != null) BoutonDanger("Supprimer ce pilote") { confirmerSuppression = true }
            BoutonSecondaire("Annuler", onClick = onTermine)
        }
    }

    if (confirmerSuppression && pilote != null) {
        DialogueConfirmation(
            message = "Supprimer définitivement ${pilote.nomComplet} ainsi que tous ses résultats ?",
            onConfirmer = {
                confirmerSuppression = false
                scope.launch {
                    try { repo.supprimerPilote(pilote.id); onTermine() }
                    catch (e: Exception) { erreur = MessageErreur.traduire(e) }
                }
            },
            onAnnuler = { confirmerSuppression = false }
        )
    }
}
