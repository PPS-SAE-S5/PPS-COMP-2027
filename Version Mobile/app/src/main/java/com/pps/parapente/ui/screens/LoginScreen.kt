package com.pps.parapente.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pps.parapente.R
import com.pps.parapente.data.AppDatabase
import com.pps.parapente.data.MessageErreur
import com.pps.parapente.data.Repository
import com.pps.parapente.data.Sponsor
import com.pps.parapente.data.SponsorsConfig
import com.pps.parapente.data.UtilisateurEntity
import com.pps.parapente.service.ChargementDonnees
import com.pps.parapente.service.Connexion
import com.pps.parapente.ui.Rouge
import com.pps.parapente.sync.SyncConfig
import com.pps.parapente.ui.Bleu
import com.pps.parapente.ui.BoutonPrincipal
import com.pps.parapente.ui.BoutonSecondaire
import com.pps.parapente.ui.CarteBloc
import com.pps.parapente.ui.Champ
import com.pps.parapente.ui.Fond
import com.pps.parapente.ui.Gris
import com.pps.parapente.ui.Orange
import com.pps.parapente.ui.ZoneSponsors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Écran affiché au démarrage pendant la vérification des comptes. */
@Composable
fun ChargementScreen(etape: String) {
    Box(Modifier.fillMaxSize().background(Fond), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Image(painterResource(R.drawable.logo), contentDescription = null, modifier = Modifier.size(110.dp))
            Text(
                "Championnat de France Pompiers de Parapente",
                fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Bleu, textAlign = TextAlign.Center
            )
            CircularProgressIndicator(color = Orange)
            Text(etape, color = Gris, textAlign = TextAlign.Center)
        }
    }
}

/**
 * Connexion. Après une connexion réussie (invité compris), les données de la base en ligne sont chargées
 * (réception seule) ; un échec n'empêche pas d'entrer et son message est transmis à [onConnecte].
 */
@Composable
fun LoginScreen(
    repo: Repository, db: AppDatabase, config: SyncConfig, messageDemarrage: String?,
    onConnecte: (UtilisateurEntity, avertissement: String?) -> Unit
) {
    var identifiant by remember { mutableStateOf("") }
    var motDePasse by remember { mutableStateOf("") }
    var erreur by remember { mutableStateOf<String?>(null) }
    var enCours by remember { mutableStateOf<String?>(null) }
    var sponsors by remember { mutableStateOf<List<Pair<Sponsor, ImageBitmap?>>>(emptyList()) }
    val contexte = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        sponsors = withContext(Dispatchers.IO) {
            SponsorsConfig.charger(contexte).map { it to SponsorsConfig.logo(contexte, it)?.asImageBitmap() }
        }
    }

    suspend fun chargerPuisEntrer(u: UtilisateurEntity) {
        enCours = "Chargement des données de la base en ligne…"
        val avertissement = ChargementDonnees(db, config).charger()
        enCours = null
        onConnecte(u, avertissement)
    }

    fun connexion() {
        if (identifiant.isBlank() || motDePasse.isEmpty()) {
            erreur = "Veuillez saisir votre identifiant et votre mot de passe."
            return
        }
        erreur = null
        enCours = "Connexion…"
        scope.launch {
            try {
                val issue = Connexion(repo, config).connecter(identifiant.trim(), motDePasse)
                when (issue.statut) {
                    Connexion.Statut.CONNECTE -> chargerPuisEntrer(issue.utilisateur!!)
                    Connexion.Statut.IDENTIFIANTS_INCORRECTS -> erreur = "Identifiant ou mot de passe incorrect."
                    Connexion.Statut.NON_CONFIGURE -> erreur = Connexion.MESSAGE_NON_CONFIGURE
                    Connexion.Statut.BASE_INJOIGNABLE -> erreur = Connexion.MESSAGE_INJOIGNABLE
                }
            } catch (e: Exception) {
                erreur = MessageErreur.traduire(e)
            } finally {
                enCours = null
            }
        }
    }

    // « Non, je veux uniquement suivre le classement » : compte invité, classement seulement
    fun invite() {
        erreur = null
        enCours = "Connexion…"
        scope.launch {
            try {
                val u = repo.connexionInvite()
                if (u == null) erreur = "Le compte invité a été désactivé ou son mot de passe a changé."
                else chargerPuisEntrer(u)
            } catch (e: Exception) {
                erreur = MessageErreur.traduire(e)
            } finally {
                enCours = null
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Fond), contentAlignment = Alignment.Center) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Image(painterResource(R.drawable.logo), contentDescription = null, modifier = Modifier.size(96.dp))
            Text(
                "Championnat de France Pompiers de Parapente",
                fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Bleu, textAlign = TextAlign.Center
            )
            Text("Parapente Pays de Sault - Été 2027", color = Gris)
            if (!messageDemarrage.isNullOrBlank()) {
                Text(messageDemarrage, color = Orange, fontSize = 13.sp, textAlign = TextAlign.Center)
            }
            CarteBloc {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Champ("Identifiant", identifiant, { identifiant = it })
                    Champ("Mot de passe", motDePasse, { motDePasse = it }, motDePasse = true)
                    // Message discret (pas le gros texte rouge en gras réservé aux vraies erreurs de saisie)
                    val message = erreur
                    if (message != null) Text(message, color = Rouge, fontSize = 13.sp)
                    val etape = enCours
                    if (etape != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("  $etape", color = Gris)
                        }
                    } else {
                        BoutonPrincipal("Se connecter") { connexion() }
                    }
                }
            }
            if (enCours == null) BoutonSecondaire("Non, je veux uniquement suivre le classement") { invite() }
            ZoneSponsors(sponsors)
        }
    }
}
