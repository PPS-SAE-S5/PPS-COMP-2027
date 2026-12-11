package com.pps.parapente.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pps.parapente.R
import com.pps.parapente.data.MessageErreur
import com.pps.parapente.data.Sponsor
import com.pps.parapente.service.RappelSynchro
import kotlinx.coroutines.launch

/** Page avec barre du haut bleue (et logo optionnel). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(
    titre: String,
    onBack: (() -> Unit)?,
    logo: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    contenu: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        containerColor = Fond,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (logo) {
                            Image(painterResource(R.drawable.logo), contentDescription = null, modifier = Modifier.size(34.dp))
                            Text("  ")
                        }
                        Text(titre, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                    }
                },
                navigationIcon = {
                    if (onBack != null) TextButton(onClick = onBack) { Text("←", color = Color.White, fontSize = 22.sp) }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Bleu, titleContentColor = Color.White, actionIconContentColor = Color.White
                )
            )
        },
        content = contenu
    )
}

@Composable
fun CarteBloc(onClick: (() -> Unit)? = null, contenu: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), content = contenu)
    }
}

/**
 * Icône « œil » dessinée à la main (aucune bibliothèque d'icônes à ajouter) : œil ouvert quand le texte est masqué
 * (toucher pour afficher), œil barré quand il est affiché (toucher pour masquer), comme dans les applis courantes.
 */
@Composable
private fun BoutonOeil(visible: Boolean, onClick: () -> Unit) {
    val description = if (visible) "Masquer le mot de passe" else "Afficher le mot de passe"
    val couleur = LocalContentColor.current
    IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = description }) {
        Canvas(Modifier.size(24.dp)) {
            val largeur = size.width
            val hauteur = size.height
            val trait = 2.dp.toPx()
            drawOval(
                color = couleur, topLeft = Offset(largeur * 0.06f, hauteur * 0.26f),
                size = Size(largeur * 0.88f, hauteur * 0.48f), style = Stroke(width = trait)
            )
            drawCircle(color = couleur, radius = largeur * 0.13f, center = Offset(largeur / 2f, hauteur / 2f))
            if (visible) {
                drawLine(
                    color = couleur, start = Offset(largeur * 0.16f, hauteur * 0.86f), end = Offset(largeur * 0.84f, hauteur * 0.14f),
                    strokeWidth = trait * 1.2f, cap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
fun Champ(
    label: String, valeur: String, onChange: (String) -> Unit,
    motDePasse: Boolean = false, numerique: Boolean = false, modifier: Modifier = Modifier.fillMaxWidth(),
    lectureSeule: Boolean = false
) {
    // Mot de passe : une icône « œil » permet d'afficher / masquer la saisie (état propre à chaque champ)
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = valeur,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        readOnly = lectureSeule,
        modifier = modifier,
        visualTransformation = if (motDePasse && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (motDePasse) {
            { BoutonOeil(visible) { visible = !visible } }
        } else null,
        keyboardOptions = KeyboardOptions(
            keyboardType = when {
                motDePasse -> KeyboardType.Password
                numerique -> KeyboardType.Decimal
                else -> KeyboardType.Text
            }
        )
    )
}

@Composable
fun BoutonPrincipal(texte: String, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier, colors = ButtonDefaults.buttonColors(containerColor = Orange)) {
        Text(texte, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun BoutonSecondaire(texte: String, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier) { Text(texte) }
}

@Composable
fun BoutonDanger(texte: String, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier, colors = ButtonDefaults.buttonColors(containerColor = Rouge)) {
        Text(texte)
    }
}

@Composable
fun Erreur(message: String?) {
    if (message != null) Text(message, color = Rouge, fontWeight = FontWeight.Bold)
}

@Composable
fun Info(message: String?) {
    if (message != null) Text(message, color = Vert, fontWeight = FontWeight.Bold)
}

@Composable
fun SousTitre(texte: String) {
    Text(texte, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Bleu)
}

/** Liste déroulante générique (ex : choix de l'épreuve, du pilote, du rôle...). */
@Composable
fun <T> Deroulant(
    label: String, elements: List<T>, selection: T?, libelle: (T) -> String,
    onSelection: (T) -> Unit, modifier: Modifier = Modifier.fillMaxWidth()
) {
    var ouvert by remember { mutableStateOf(false) }
    Column(modifier) {
        Text(label, fontSize = 12.sp, color = Gris)
        Box {
            OutlinedButton(onClick = { ouvert = true }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    selection?.let(libelle) ?: "Choisir…",
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text("▾")
            }
            DropdownMenu(expanded = ouvert, onDismissRequest = { ouvert = false }) {
                elements.forEach { element ->
                    DropdownMenuItem(
                        text = { Text(libelle(element)) },
                        onClick = { ouvert = false; onSelection(element) }
                    )
                }
            }
        }
    }
}

@Composable
fun DialogueConfirmation(message: String, onConfirmer: () -> Unit, onAnnuler: () -> Unit) {
    AlertDialog(
        onDismissRequest = onAnnuler,
        title = { Text("Confirmation") },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirmer) { Text("Oui, supprimer", color = Rouge) } },
        dismissButton = { TextButton(onClick = onAnnuler) { Text("Annuler") } }
    )
}

/** Cellule de tableau à largeur fixe (tableaux défilants horizontalement). */
@Composable
fun Cellule(texte: String, largeur: Dp, gras: Boolean = false, couleur: Color = Color.Unspecified) {
    Text(
        texte,
        modifier = Modifier.width(largeur).padding(horizontal = 4.dp, vertical = 6.dp),
        fontWeight = if (gras) FontWeight.Bold else FontWeight.Normal,
        color = couleur,
        fontSize = 13.sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun LigneTableau(entete: Boolean = false, contenu: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .background(if (entete) Bleu else Color.White)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = contenu
    )
}

/**
 * Bandeau de synchronisation rapide (saisie des résultats, gestion des comptes), comme sur PC :
 * vert pâle quand tout est envoyé, rouge pâle quand des éléments attendent, avec le bouton d'envoi.
 * [actualisation] : incrémenter pour relire l'état après une modification sur l'écran.
 * [onVerrouillage] : reçoit vrai pendant la synchronisation (l'écran bloque ses boutons d'enregistrement).
 */
@Composable
fun BandeauSynchro(
    rappel: RappelSynchro,
    actualisation: Int,
    onVerrouillage: (Boolean) -> Unit = {},
    apresSynchro: () -> Unit = {}
) {
    var bandeau by remember { mutableStateOf<RappelSynchro.Bandeau?>(null) }
    var texte by remember { mutableStateOf("") }
    var enCours by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    suspend fun relire(complement: String? = null) {
        try {
            val b = rappel.etat()
            bandeau = b
            texte = if (complement == null) b.message else "$complement ${b.message}"
        } catch (e: Exception) {
            bandeau = null
            texte = "État de la synchronisation inconnu : " + MessageErreur.traduire(e)
        }
    }

    LaunchedEffect(actualisation) { if (!enCours) relire() }

    val aEnvoyer = bandeau?.aEnvoyer ?: true
    Column(
        Modifier
            .fillMaxWidth()
            .background((if (aEnvoyer) Rouge else Vert).copy(alpha = 0.15f), RoundedCornerShape(8.dp))
            .border(1.dp, (if (aEnvoyer) Rouge else Vert).copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(texte, fontSize = 13.sp, color = Color(0xFF243447))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                enabled = !enCours && bandeau?.configure == true,
                onClick = {
                    enCours = true
                    texte = "Synchronisation avec la base en ligne…"
                    onVerrouillage(true)
                    scope.launch {
                        val resultat = rappel.synchroniser()
                        enCours = false
                        onVerrouillage(false)
                        if (resultat.reussi) relire(resultat.message)
                        else { relire(); texte = resultat.message }
                        apresSynchro()
                    }
                }
            ) { Text(if (enCours) "Synchronisation…" else rappel.texteBouton) }
            if (enCours) CircularProgressIndicator(Modifier.padding(start = 12.dp).size(22.dp), strokeWidth = 2.dp)
        }
    }
}

/** Sponsors de l'écran de connexion (rien n'est affiché sans sponsors). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ZoneSponsors(sponsors: List<Pair<Sponsor, ImageBitmap?>>) {
    if (sponsors.isEmpty()) return
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Avec le soutien de", color = Gris, fontSize = 12.sp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            sponsors.forEach { (sponsor, image) ->
                if (image != null) {
                    Image(image, contentDescription = sponsor.nom, modifier = Modifier.height(44.dp).widthIn(max = 150.dp))
                } else {
                    Text(sponsor.nom, color = Bleu, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
