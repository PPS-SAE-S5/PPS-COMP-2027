package com.pps.parapente.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.pps.parapente.data.AppDatabase
import com.pps.parapente.data.AtelierEntity
import com.pps.parapente.data.EpreuveComplete
import com.pps.parapente.data.PiloteEntity
import com.pps.parapente.data.Repository
import com.pps.parapente.data.Role
import com.pps.parapente.data.UtilisateurEntity
import com.pps.parapente.sync.SyncConfig
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.pps.parapente.data.MessageErreur
import com.pps.parapente.service.VerificationComptes
import com.pps.parapente.ui.screens.ChargementScreen
import com.pps.parapente.ui.screens.HistoriqueScreen
import com.pps.parapente.ui.screens.AtelierFormScreen
import com.pps.parapente.ui.screens.ClassementScreen
import com.pps.parapente.ui.screens.DashboardScreen
import com.pps.parapente.ui.screens.EpreuveFormScreen
import com.pps.parapente.ui.screens.EpreuvesScreen
import com.pps.parapente.ui.screens.LoginScreen
import com.pps.parapente.ui.screens.PiloteFormScreen
import com.pps.parapente.ui.screens.PilotesScreen
import com.pps.parapente.ui.screens.PlanningScreen
import com.pps.parapente.ui.screens.SaisieScreen
import com.pps.parapente.ui.screens.SuiviScreen
import com.pps.parapente.ui.screens.SyncScreen
import com.pps.parapente.ui.screens.UtilisateursScreen

/** Tous les écrans de l'application (équivalent des fichiers FXML de la version PC). */
sealed interface Ecran {
    data object Login : Ecran
    data object Dashboard : Ecran
    data object Pilotes : Ecran
    data class PiloteForm(val pilote: PiloteEntity?) : Ecran
    data object Epreuves : Ecran
    data class EpreuveForm(val epreuve: EpreuveComplete?) : Ecran
    data object Saisie : Ecran
    data object Classement : Ecran
    data object Utilisateurs : Ecran
    data object Sync : Ecran
    data object Planning : Ecran
    data class AtelierForm(val atelier: AtelierEntity?, val journeeId: Int?) : Ecran
    data object Suivi : Ecran
    data object Historique : Ecran
}

@Composable
fun PpsApp(repo: Repository, db: AppDatabase, syncConfig: SyncConfig) {
    var ecran by remember { mutableStateOf<Ecran>(Ecran.Login) }
    var utilisateur by remember { mutableStateOf<UtilisateurEntity?>(null) }
    var demarrageTermine by remember { mutableStateOf(false) }
    var etapeDemarrage by remember { mutableStateOf("Démarrage…") }
    var messageDemarrage by remember { mutableStateOf<String?>(null) }
    var avertissement by remember { mutableStateOf<String?>(null) }

    // Écran de chargement : vérification des comptes de l'appareil avec la base en ligne.
    // Hors ligne, l'application démarre quand même avec les comptes déjà présents.
    LaunchedEffect(Unit) {
        try {
            val resultat = VerificationComptes(repo, syncConfig).verifier { etapeDemarrage = it }
            messageDemarrage = resultat.message.ifBlank { null }
        } catch (e: Exception) {
            messageDemarrage = "Les comptes n'ont pas pu être vérifiés avec la base en ligne."
        }
        demarrageTermine = true
    }

    if (!demarrageTermine) {
        ChargementScreen(etapeDemarrage)
        return
    }

    // Bouton "retour" du téléphone
    BackHandler(enabled = ecran != Ecran.Login && ecran != Ecran.Dashboard) {
        if (ecran == Ecran.Classement && utilisateur?.role == Role.PILOTE.name) {
            // Le pilote n'a pas de tableau de bord : « retour » le déconnecte (comme sur PC)
            repo.session = null
            utilisateur = null
            ecran = Ecran.Login
        } else {
            ecran = when (ecran) {
                is Ecran.PiloteForm -> Ecran.Pilotes
                is Ecran.EpreuveForm -> Ecran.Epreuves
                is Ecran.AtelierForm -> Ecran.Planning
                else -> Ecran.Dashboard
            }
        }
    }

    // Après connexion : le pilote arrive directement sur le classement, les autres rôles sur le tableau de bord
    fun apresConnexion(connecte: UtilisateurEntity, alerte: String?) {
        repo.session = connecte
        utilisateur = connecte
        avertissement = alerte
        ecran = if (connecte.role == Role.PILOTE.name) Ecran.Classement else Ecran.Dashboard
    }

    val u = utilisateur
    if (u == null) {
        LoginScreen(repo, db, syncConfig, messageDemarrage) { connecte, alerte -> apresConnexion(connecte, alerte) }
        return
    }

    val versDashboard = { ecran = Ecran.Dashboard }
    val deconnexion = { repo.session = null; utilisateur = null; ecran = Ecran.Login }

    when (val courant = ecran) {
        Ecran.Login -> LoginScreen(repo, db, syncConfig, messageDemarrage) { connecte, alerte -> apresConnexion(connecte, alerte) }
        Ecran.Dashboard -> DashboardScreen(
            utilisateur = u,
            aller = { ecran = it },
            deconnexion = deconnexion
        )
        Ecran.Pilotes -> PilotesScreen(repo, onBack = versDashboard, onOuvrir = { ecran = Ecran.PiloteForm(it) })
        is Ecran.PiloteForm -> PiloteFormScreen(repo, courant.pilote, onTermine = { ecran = Ecran.Pilotes })
        Ecran.Epreuves -> EpreuvesScreen(repo, onBack = versDashboard, onOuvrir = { ecran = Ecran.EpreuveForm(it) })
        is Ecran.EpreuveForm -> EpreuveFormScreen(repo, courant.epreuve, onTermine = { ecran = Ecran.Epreuves })
        Ecran.Saisie -> SaisieScreen(repo, db, syncConfig, u, onBack = versDashboard)
        Ecran.Classement -> ClassementScreen(
            repo,
            onBack = if (u.role == Role.PILOTE.name) deconnexion else versDashboard
        )
        // Garde-fous d'accès : même si une carte était ajoutée par erreur au tableau de bord, seul l'administrateur
        // ouvre la gestion des comptes ; seuls l'administrateur et le responsable de l'épreuve ouvrent la synchronisation.
        Ecran.Utilisateurs ->
            if (u.role == Role.ADMINISTRATEUR.name) UtilisateursScreen(repo, db, syncConfig, onBack = versDashboard)
            else LaunchedEffect(Unit) { ecran = Ecran.Dashboard }
        Ecran.Sync ->
            if (u.role == Role.ADMINISTRATEUR.name || u.role == Role.RESPONSABLE_EPREUVE.name)
                SyncScreen(db, syncConfig, Role.valueOf(u.role), onBack = versDashboard)
            else LaunchedEffect(Unit) { ecran = Ecran.Dashboard }
        Ecran.Planning -> PlanningScreen(
            repo, db, syncConfig, Role.valueOf(u.role), onBack = versDashboard,
            onAtelier = { atelier, journeeId -> ecran = Ecran.AtelierForm(atelier, journeeId) }
        )
        is Ecran.AtelierForm -> AtelierFormScreen(repo, courant.atelier, courant.journeeId, onTermine = { ecran = Ecran.Planning })
        Ecran.Suivi -> SuiviScreen(repo, onBack = versDashboard)
        Ecran.Historique -> HistoriqueScreen(repo, db, syncConfig, Role.valueOf(u.role), onBack = versDashboard)
    }

    // Données non chargées après la connexion : message non bloquant
    avertissement?.let { texte ->
        AlertDialog(
            onDismissRequest = { avertissement = null },
            title = { Text("Données non chargées") },
            text = { Text(texte) },
            confirmButton = { TextButton(onClick = { avertissement = null }) { Text("OK") } }
        )
    }
}
