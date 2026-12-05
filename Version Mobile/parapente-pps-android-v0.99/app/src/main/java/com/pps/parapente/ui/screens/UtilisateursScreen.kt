package com.pps.parapente.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.unit.sp
import com.pps.parapente.data.AppDatabase
import com.pps.parapente.data.MessageErreur
import com.pps.parapente.service.CreationCompte
import com.pps.parapente.service.RappelSynchro
import com.pps.parapente.service.SuppressionCompte
import com.pps.parapente.sync.SyncConfig
import com.pps.parapente.ui.BandeauSynchro
import com.pps.parapente.ui.DialogueConfirmation
import com.pps.parapente.data.Repository
import com.pps.parapente.data.Role
import com.pps.parapente.data.UtilisateurEntity
import com.pps.parapente.ui.BoutonDanger
import com.pps.parapente.ui.BoutonPrincipal
import com.pps.parapente.ui.BoutonSecondaire
import com.pps.parapente.ui.CarteBloc
import com.pps.parapente.ui.Champ
import com.pps.parapente.ui.Deroulant
import com.pps.parapente.ui.Erreur
import com.pps.parapente.ui.Gris
import com.pps.parapente.ui.Info
import com.pps.parapente.ui.Page
import com.pps.parapente.ui.Rouge
import com.pps.parapente.ui.SousTitre
import kotlinx.coroutines.launch

@Composable
fun UtilisateursScreen(repo: Repository, db: AppDatabase, config: SyncConfig, onBack: () -> Unit) {
    var utilisateurs by remember { mutableStateOf<List<UtilisateurEntity>>(emptyList()) }
    var identifiant by remember { mutableStateOf("") }
    var motDePasse by remember { mutableStateOf("") }
    var role by remember { mutableStateOf<Role?>(null) }
    var erreur by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var compteOuvertId by remember { mutableStateOf<Int?>(null) }
    var aSupprimer by remember { mutableStateOf<UtilisateurEntity?>(null) }
    var occupe by remember { mutableStateOf(false) }
    var actualisation by remember { mutableStateOf(0) }
    val rappel = remember { RappelSynchro.pourComptes(repo, db, config) }
    val scope = rememberCoroutineScope()

    // Le compte invité n'est pas géré ici : il est recréé automatiquement et ne doit être ni modifié ni supprimé
    suspend fun recharger() {
        utilisateurs = repo.utilisateursGerables()
        actualisation++
    }

    LaunchedEffect(Unit) {
        try { recharger() } catch (e: Exception) { erreur = MessageErreur.traduire(e) }
    }

    Page("Gestion des comptes", onBack) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BandeauSynchro(rappel, actualisation, onVerrouillage = { occupe = it }, apresSynchro = {
                scope.launch { try { utilisateurs = repo.utilisateursGerables() } catch (e: Exception) { erreur = MessageErreur.traduire(e) } }
            })

            SousTitre("Nouveau compte")
            CarteBloc {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Champ("Identifiant *", identifiant, { identifiant = it })
                    Champ("Mot de passe *", motDePasse, { motDePasse = it }, motDePasse = true)
                    Deroulant("Rôle *", Role.values().toList(), role, { it.libelle }, { role = it })
                    if (config.estConfigure()) {
                        Text("Internet est nécessaire : l'identifiant est vérifié dans la base en ligne.", color = Gris, fontSize = 12.sp)
                    }
                    if (occupe) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("  Opération en cours…", color = Gris)
                        }
                    } else BoutonPrincipal("Créer le compte") {
                        occupe = true; erreur = null; info = null
                        scope.launch {
                            try {
                                val r = CreationCompte(repo, config).creer(identifiant, motDePasse, role)
                                if (r.etat == CreationCompte.Etat.CREE) {
                                    identifiant = ""; motDePasse = ""; role = null
                                    info = r.message
                                    recharger()
                                } else {
                                    erreur = r.message
                                }
                            } catch (e: Exception) {
                                erreur = MessageErreur.traduire(e)
                            } finally {
                                occupe = false
                            }
                        }
                    }
                }
            }
            Erreur(erreur)
            Info(info)

            SousTitre("Comptes existants")
            Text("Touchez un compte pour l'activer/désactiver, changer son mot de passe ou le supprimer.", color = Gris)
            utilisateurs.forEach { u ->
                CarteBloc(onClick = { compteOuvertId = if (compteOuvertId == u.id) null else u.id }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(u.identifiant, fontWeight = FontWeight.Bold)
                            Text(
                                Role.valueOf(u.role).libelle + " — " + (if (u.actif) "actif" else "désactivé"),
                                color = if (u.actif) Gris else Rouge
                            )
                            when {
                                u.aCreer -> Text("Pas encore en ligne : à envoyer", color = Rouge, fontSize = 12.sp)
                                u.aEnvoyer -> Text("Modifié ici : à envoyer", color = Rouge, fontSize = 12.sp)
                            }
                        }
                    }

                    if (compteOuvertId == u.id) {
                        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            var nouveauMotDePasse by remember(u.id) { mutableStateOf("") }

                            BoutonSecondaire(if (u.actif) "Désactiver ce compte" else "Réactiver ce compte") {
                                scope.launch {
                                    try {
                                        repo.definirActifUtilisateur(u, !u.actif)
                                        erreur = null
                                        info = u.identifiant + (if (u.actif) " a été désactivé." else " a été réactivé.") +
                                            " Pensez à l'envoyer en ligne."
                                        recharger()
                                    } catch (e: Exception) {
                                        erreur = MessageErreur.traduire(e)
                                    }
                                }
                            }

                            Champ("Nouveau mot de passe", nouveauMotDePasse, { nouveauMotDePasse = it }, motDePasse = true)
                            BoutonSecondaire("Changer le mot de passe") {
                                scope.launch {
                                    try {
                                        repo.changerMotDePasse(u, nouveauMotDePasse)
                                        nouveauMotDePasse = ""
                                        erreur = null
                                        info = "Mot de passe mis à jour pour ${u.identifiant}. Pensez à l'envoyer en ligne."
                                        recharger()
                                    } catch (e: Exception) {
                                        erreur = MessageErreur.traduire(e)
                                    }
                                }
                            }

                            if (u.identifiant != "admin" && !occupe) {
                                BoutonDanger("Supprimer ce compte") { aSupprimer = u }
                            }
                        }
                    }
                }
            }
        }
    }

    aSupprimer?.let { u ->
        DialogueConfirmation(
            message = "Supprimer le compte « ${u.identifiant} » ?\n" +
                if (config.estConfigure()) "Il est supprimé en ligne puis sur cet appareil : Internet est nécessaire."
                else "Il est supprimé de cet appareil.",
            onConfirmer = {
                aSupprimer = null
                occupe = true; erreur = null; info = null
                scope.launch {
                    try {
                        val r = SuppressionCompte(repo, config).supprimer(u)
                        if (r.etat == SuppressionCompte.Etat.ECHEC_EN_LIGNE) erreur = r.message
                        else { info = r.message; compteOuvertId = null }
                        recharger()
                    } catch (e: Exception) {
                        erreur = MessageErreur.traduire(e)
                    } finally {
                        occupe = false
                    }
                }
            },
            onAnnuler = { aSupprimer = null }
        )
    }
}
