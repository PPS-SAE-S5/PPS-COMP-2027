package com.pps.parapente.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pps.parapente.data.AppDatabase
import com.pps.parapente.data.HistoriquePointEntity
import com.pps.parapente.sync.SyncConfig
import com.pps.parapente.sync.SyncService
import com.pps.parapente.data.MessageErreur
import com.pps.parapente.data.Repository
import com.pps.parapente.data.Role
import com.pps.parapente.data.TypeActionPoints
import com.pps.parapente.data.ecart
import com.pps.parapente.data.formaterPointsHistorique
import com.pps.parapente.data.message
import com.pps.parapente.data.type
import com.pps.parapente.ui.Bleu
import com.pps.parapente.ui.CarteBloc
import com.pps.parapente.ui.Champ
import com.pps.parapente.ui.Deroulant
import com.pps.parapente.ui.Erreur
import com.pps.parapente.ui.Gris
import com.pps.parapente.ui.Page
import com.pps.parapente.ui.Rouge
import com.pps.parapente.ui.Vert
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TOUTES_LES_EPREUVES = "Toutes les épreuves"

/** Rôles autorisés à consulter l'historique des points (comme sur PC). */
fun Role.peutVoirHistorique(): Boolean = this == Role.ADMINISTRATEUR || this == Role.COMITE_PILOTES

/**
 * Historique des modifications de points, en lecture seule : aucune action ne modifie ou supprime une ligne.
 * Administrateur et comité des pilotes seulement. L'ouverture et « Actualiser » reçoivent d'abord les lignes
 * écrites sur les autres appareils (table historique_points en ligne).
 */
@Composable
fun HistoriqueScreen(repo: Repository, db: AppDatabase, config: SyncConfig, role: Role, onBack: () -> Unit) {
    var lignes by remember { mutableStateOf<List<HistoriquePointEntity>>(emptyList()) }
    var epreuve by remember { mutableStateOf(TOUTES_LES_EPREUVES) }
    var recherche by remember { mutableStateOf("") }
    var masquerRecalculs by remember { mutableStateOf(false) }
    var erreur by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var reception by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val format = remember { SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.FRANCE) }

    suspend fun charger() {
        if (!role.peutVoirHistorique()) {
            erreur = "Accès réservé à l'administrateur et au comité des pilotes."
            return
        }
        try {
            lignes = repo.historique()
            erreur = null
        } catch (e: Exception) {
            erreur = "Erreur de chargement de l'historique : " + MessageErreur.traduire(e)
        }
    }

    /** Reçoit les lignes écrites sur les autres appareils, puis relit l'historique du téléphone. */
    suspend fun actualiser() {
        info = null
        if (role.peutVoirHistorique() && config.estConfigure()) {
            reception = true
            try {
                val rapport = SyncService(db, config).recevoirHistorique()
                info = (if (rapport.historiqueRecu > 1) "${rapport.historiqueRecu} lignes reçues" else "${rapport.historiqueRecu} ligne reçue") +
                    " de la base en ligne." + (rapport.avertissement?.let { " ⚠ $it" } ?: "")
            } catch (e: Exception) {
                info = "Base en ligne non consultée (${MessageErreur.traduire(e).trimEnd('.')}) : affichage des lignes de cet appareil."
            } finally {
                reception = false
            }
        }
        charger()
    }

    LaunchedEffect(Unit) { actualiser() }

    // Épreuves présentes dans l'historique, y compris celles supprimées depuis
    val choixEpreuves = listOf(TOUTES_LES_EPREUVES) +
        lignes.mapNotNull { it.epreuveNom?.takeIf { n -> n.isNotBlank() } }.distinct().sortedBy { it.lowercase() }
    val cle = recherche.trim().lowercase()
    val filtrees = lignes.filter { h ->
        (!masquerRecalculs || h.type != TypeActionPoints.RECALCUL_BAREME) &&
            (epreuve == TOUTES_LES_EPREUVES || epreuve == h.epreuveNom) &&
            (cle.isEmpty() || (h.piloteNom ?: "").lowercase().contains(cle) || (h.piloteLicence ?: "").lowercase().contains(cle))
    }

    Page(
        "Historique des points", onBack,
        actions = { TextButton(enabled = !reception, onClick = { scope.launch { actualiser() } }) { Text("Actualiser", color = Color.White) } }
    ) { pad ->
        Column(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Erreur(erreur)
            if (reception) Text("Réception de l'historique en ligne…", color = Gris, fontSize = 12.sp)
            info?.let { Text(it, color = Gris, fontSize = 12.sp) }
            if (role.peutVoirHistorique()) {
                Deroulant("Épreuve", choixEpreuves, epreuve, { it }, { epreuve = it })
                Champ("Rechercher un pilote (nom ou licence)", recherche, { recherche = it })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = masquerRecalculs, onCheckedChange = { masquerRecalculs = it })
                    Text("Masquer les recalculs du barème", fontSize = 13.sp)
                }
                Text("${filtrees.size} ligne(s) affichée(s) sur ${lignes.size}", color = Gris, fontSize = 12.sp)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                    items(filtrees, key = { it.id }) { h ->
                        CarteBloc {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(format.format(Date(h.dateAction)), color = Gris, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                Text(h.type.libelle, color = Bleu, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Text(h.message(), fontSize = 14.sp)
                            Row(Modifier.fillMaxWidth()) {
                                val e = h.ecart
                                val texteEcart = when {
                                    e > 0 -> "+" + formaterPointsHistorique(e)
                                    e < 0 -> "-" + formaterPointsHistorique(-e)
                                    else -> "0"
                                }
                                Text(
                                    "Écart : $texteEcart",
                                    color = if (e > 0) Vert else if (e < 0) Rouge else Gris,
                                    fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f)
                                )
                                h.pointsApres?.let { Text("Total : ${formaterPointsHistorique(it)} pts", fontSize = 13.sp) }
                            }
                        }
                    }
                }
            }
        }
    }
}
