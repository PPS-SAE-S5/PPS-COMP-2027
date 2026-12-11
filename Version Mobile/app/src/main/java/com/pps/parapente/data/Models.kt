package com.pps.parapente.data

import org.json.JSONObject
import java.util.Calendar

enum class Role(val libelle: String) {
    ADMINISTRATEUR("Administrateur"),
    RESPONSABLE_EPREUVE("Responsable de l'épreuve"),
    BENEVOLE("Bénévole"),
    PILOTE("Pilote"),
    COMITE_PILOTES("Comité des pilotes")
}

/** Modes de calcul des points d'une épreuve (mêmes que la version PC). */
object Mode {
    const val FORMULE = "FORMULE"
    const val BAREME = "BAREME"
}

data class EpreuveComplete(
    val epreuve: EpreuveEntity,
    val parametres: List<ParametreEntity>,
    val bareme: List<BaremeEntity>
)

data class ResultatAffiche(
    val resultat: ResultatEntity,
    val pilote: PiloteEntity?,
    val valeurs: Map<String, Double>
)

data class LigneClassement(
    val pilote: PiloteEntity,
    val total: Double,
    val rang: Int,
    val pointsParEpreuve: Map<Int, Double>
)

/** Compte « invité » de la version PC : accès au classement seulement (rôle Pilote). */
object Invite {
    const val IDENTIFIANT = "invité"
    const val MOT_DE_PASSE = "invitationPPS"
}

/** Moment de la journée d'un atelier. */
object Creneau {
    const val MATIN = "MATIN"
    const val APRES_MIDI = "APRES_MIDI"
    val tous = listOf(MATIN, APRES_MIDI)
    fun libelle(c: String): String = if (c == APRES_MIDI) "Après-midi" else "Matin"
}

/** Un atelier avec ses épreuves dans l'ordre de passage. */
data class AtelierComplet(val atelier: AtelierEntity, val epreuves: List<EpreuveEntity>)

/** "08:00 – 10:30", "dès 08:00", "jusqu'à 10:30" ou chaîne vide. */
fun AtelierEntity.plageHoraire(): String {
    val d = !heureDebut.isNullOrBlank()
    val f = !heureFin.isNullOrBlank()
    return when {
        d && f -> "$heureDebut – $heureFin"
        d -> "dès $heureDebut"
        f -> "jusqu'à $heureFin"
        else -> ""
    }
}

/** "2027-07-25" -> "25/07/2027" (chaîne vide si absente ou illisible). */
fun formaterDate(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    val p = iso.trim().split("-")
    return if (p.size == 3) "${p[2]}/${p[1]}/${p[0]}" else iso
}

val JourneeEntity.titre: String
    get() = if (dateJournee.isNullOrBlank()) nom else "$nom · ${formaterDate(dateJournee)}"

/** Situation d'un pilote sur une épreuve (écran « Suivi des participants »). */
enum class StatutSuivi(val libelle: String) {
    SAISI("Saisi"), DISQUALIFIE("Disqualifié"), PAS_ENCORE_SAISI("Pas encore saisi")
}

data class LigneSuivi(
    val epreuve: String, val valeurs: String, val points: Double?,
    val statut: StatutSuivi, val compteGeneral: Boolean
)

data class SuiviParticipant(
    val pilote: PiloteEntity, val lignes: List<LigneSuivi>, val totalPoints: Double,
    val rang: Int, val nbPilotes: Int, val epreuvesSaisies: Int, val epreuvesAttendues: Int
)

/** Droits (identiques à la version PC) : seuls l'administrateur et le responsable modifient le planning. */
fun Role.peutModifierPlanning(): Boolean = this == Role.ADMINISTRATEUR || this == Role.RESPONSABLE_EPREUVE

val PiloteEntity.nomComplet: String get() = "$prenom $nom".trim()

/** Filtre de classement : général (hommes + femmes), hommes seulement ou femmes seulement. */
enum class FiltreGenre(val libelle: String, val valeur: String?) {
    GENERAL("Général (hommes + femmes)", null),
    HOMMES("Hommes", "Homme"),
    FEMMES("Femmes", "Femme")
}

/** Vrai si le pilote appartient au classement demandé (le général accepte tout le monde, même sans genre). */
fun PiloteEntity.correspond(filtre: FiltreGenre): Boolean =
    filtre.valeur == null || genre?.trim().equals(filtre.valeur, ignoreCase = true)

/** Catégorie d'un pilote : pompier (championnat) ou open (hors championnat). */
enum class Categorie(val libelle: String) {
    POMPIER("Pompier"),
    OPEN("Open");

    companion object {
        /** Valeur enregistrée en base ; tout ce qui n'est pas OPEN est POMPIER. */
        fun depuisCode(code: String?): Categorie =
            if (code?.trim().equals(OPEN.name, ignoreCase = true)) OPEN else POMPIER
    }
}

val PiloteEntity.categorieEnum: Categorie get() = Categorie.depuisCode(categorie)

/** Filtre de classement par catégorie. */
enum class FiltreCategorie(val libelle: String, val categorie: Categorie?) {
    TOUTES("Toutes catégories", null),
    POMPIER("Pompiers (championnat)", Categorie.POMPIER),
    OPEN("Open (hors championnat)", Categorie.OPEN);

    fun accepte(p: PiloteEntity?): Boolean = categorie == null || (p != null && p.categorieEnum == categorie)
}

/** Nature d'une ligne de l'historique des points. */
enum class TypeActionPoints(val libelle: String) {
    SAISIE("Saisie"),
    MODIFICATION("Modification"),
    DISQUALIFICATION("Disqualification"),
    RECALCUL_BAREME("Recalcul du barème"),
    SUPPRESSION("Suppression");

    companion object {
        fun depuisCode(code: String?): TypeActionPoints =
            values().firstOrNull { it.name.equals(code?.trim(), ignoreCase = true) } ?: MODIFICATION
    }
}

/** Écart de points apporté par l'action (positif = gain). */
val HistoriquePointEntity.ecart: Double get() = (pointsApres ?: 0.0) - (pointsAvant ?: 0.0)

val HistoriquePointEntity.type: TypeActionPoints get() = TypeActionPoints.depuisCode(typeAction)

/** 700.0 -> "700", 12.5 -> "12,5" */
fun formaterPointsHistorique(points: Double): String =
    if (points == Math.rint(points)) points.toLong().toString()
    else String.format(java.util.Locale.FRANCE, "%.2f", points).trimEnd('0')

/**
 * Phrase du journal, par exemple :
 * Bénévole [user40] : Participant [Jean Dupont] gagne 700 pts en catégorie Pompier-H sur « Marche & Vol »
 */
fun HistoriquePointEntity.message(): String {
    val role = auteurRole?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { code -> Role.values().firstOrNull { it.name == code }?.libelle ?: code } ?: "Utilisateur"
    val sb = StringBuilder("$role [${auteur ?: "inconnu"}] : Participant [${piloteNom?.trim() ?: "?"}] ")
    val e = ecart
    when {
        type == TypeActionPoints.SUPPRESSION -> {
            sb.append("voit son résultat supprimé")
            if (e != 0.0) sb.append(" et perd ${formaterPointsHistorique(-e)} pts")
        }
        e > 0 -> sb.append("gagne ${formaterPointsHistorique(e)} pts")
        e < 0 -> sb.append("perd ${formaterPointsHistorique(-e)} pts")
        else -> sb.append("reste à ${formaterPointsHistorique(pointsApres ?: 0.0)} pts")
    }
    if (!categorie.isNullOrBlank()) sb.append(" en catégorie $categorie")
    if (!epreuveNom.isNullOrBlank()) sb.append(" sur « $epreuveNom »")
    if (!motif.isNullOrBlank()) sb.append(" pour « ${motif.trim()} »")
    if (type == TypeActionPoints.DISQUALIFICATION) sb.append(" (disqualification)")
    if (type == TypeActionPoints.RECALCUL_BAREME) sb.append(" (recalcul du barème)")
    return sb.toString()
}

/** "POMPIER" + "Homme" -> "Pompier-H" ; sans genre -> "Pompier". */
fun libelleCategorieHistorique(p: PiloteEntity): String {
    val base = p.categorieEnum.libelle
    val g = p.genre?.trim()
    return if (g.isNullOrEmpty()) base else base + "-" + g.substring(0, 1).uppercase()
}

/**
 * Règle qui déduit la catégorie d'un pilote à partir de son numéro, comme categories.properties sur PC.
 * Exemple de règle : "46, 100-199" (numéros réservés aux pilotes open, bornes comprises).
 */
object RegleCategorie {
    /** Plages [début, fin] ; les morceaux mal écrits sont ignorés. */
    fun analyser(regle: String?): List<IntRange> {
        if (regle.isNullOrBlank()) return emptyList()
        return regle.split(',', ';').mapNotNull { morceau ->
            val m = morceau.trim()
            if (m.isEmpty()) return@mapNotNull null
            val tiret = m.indexOf('-', 1)
            if (tiret > 0) {
                val a = m.substring(0, tiret).trim().toIntOrNull() ?: return@mapNotNull null
                val b = m.substring(tiret + 1).trim().toIntOrNull() ?: return@mapNotNull null
                minOf(a, b)..maxOf(a, b)
            } else {
                m.toIntOrNull()?.let { it..it }
            }
        }
    }

    fun deduire(numeroPilote: Int?, regle: String?): Categorie =
        if (numeroPilote != null && analyser(regle).any { numeroPilote in it }) Categorie.OPEN else Categorie.POMPIER

    /** Texte de la règle nettoyée : "46, 100-199". */
    fun description(regle: String?): String =
        analyser(regle).joinToString(", ") { if (it.first == it.last) "${it.first}" else "${it.first}-${it.last}" }
}

val PiloteEntity.age: Int
    get() = anneeNaissance?.let { Calendar.getInstance().get(Calendar.YEAR) - it } ?: 0

/** Texte affiché dans les listes déroulantes. */
fun PiloteEntity.libelle(): String =
    nomComplet + if (numeroLicence.isNotBlank()) " (n°$numeroLicence)" else ""

/** "Pilote n°12 · Open", "Pompier" si pas de numéro. */
fun PiloteEntity.dossardEtCategorie(): String =
    (numeroPilote?.let { "Pilote n°$it · " } ?: "") + categorieEnum.libelle

fun ResultatEntity.valeurs(): Map<String, Double> {
    val objet = JSONObject(valeursJson)
    val resultat = linkedMapOf<String, Double>()
    objet.keys().forEach { resultat[it] = objet.getDouble(it) }
    return resultat
}

fun mapVersJson(valeurs: Map<String, Double>): String = JSONObject(valeurs as Map<*, *>).toString()
