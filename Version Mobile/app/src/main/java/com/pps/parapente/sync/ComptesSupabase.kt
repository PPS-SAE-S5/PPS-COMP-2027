package com.pps.parapente.sync

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.Instant
import java.time.OffsetDateTime

/** Compte tel qu'il est enregistré dans la table « utilisateurs » de Supabase. */
data class CompteDistant(
    val identifiant: String,
    val motDePasseHache: String,
    val role: String,
    val actif: Boolean,
    /** Date de dernière modification en ligne (millisecondes), null si inconnue. */
    val majLe: Long?
) {
    companion object {
        /** Lit une ligne renvoyée par Supabase ; null si elle n'a pas d'identifiant. */
        fun depuisJson(ligne: JSONObject): CompteDistant? {
            val identifiant = ligne.optString("identifiant", "").trim()
            if (identifiant.isEmpty()) return null
            return CompteDistant(
                identifiant = identifiant,
                motDePasseHache = ligne.optString("mot_de_passe", ""),
                role = ligne.optString("role", ""),
                actif = ligne.optBoolean("actif", true),
                majLe = lireDate(if (ligne.isNull("updated_at")) null else ligne.optString("updated_at"))
            )
        }

        fun lireDate(texte: String?): Long? {
            if (texte.isNullOrBlank() || texte == "null") return null
            return try {
                OffsetDateTime.parse(texte).toInstant().toEpochMilli()
            } catch (e: Exception) {
                try { Instant.parse(texte).toEpochMilli() } catch (e2: Exception) { null }
            }
        }
    }
}

/**
 * Accès aux comptes de la table « utilisateurs » en ligne. Délai court (15 s) : l'écran de chargement
 * et la connexion ne restent pas bloqués quand le réseau est mauvais.
 */
class ComptesSupabase(config: SyncConfig) {

    private val client = SupabaseClient(config.url, config.cleAnon, DELAI_MS)

    suspend fun lister(): List<CompteDistant> = lire(client.recuperer("utilisateurs", "*"))

    suspend fun trouver(identifiant: String): CompteDistant? =
        lire(client.recupererOu("utilisateurs", "*", "identifiant=eq." + encoder(identifiant))).firstOrNull()

    suspend fun existe(identifiant: String): Boolean = existe(client, identifiant)

    /**
     * Supprime le compte en ligne puis vérifie qu'il a disparu : Supabase ignore sans erreur une suppression
     * que sa politique de sécurité (RLS) n'autorise pas.
     */
    suspend fun supprimer(identifiant: String) {
        client.supprimerOu("utilisateurs", "identifiant=eq." + encoder(identifiant))
        if (trouver(identifiant) != null) {
            throw IllegalStateException(
                "Supabase a refusé de supprimer le compte en ligne : la politique de sécurité (RLS) " +
                    "de la table « utilisateurs » doit autoriser la suppression (DELETE)."
            )
        }
    }

    companion object {
        const val DELAI_MS = 15_000

        /** Recherche sans tenir compte des majuscules ; utilisée aussi par la synchronisation avant d'ajouter un compte. */
        suspend fun existe(client: SupabaseClient, identifiant: String): Boolean =
            client.recupererOu("utilisateurs", "identifiant", filtreSansCasse(identifiant)).length() > 0

        /** Filtre PostgREST insensible à la casse ; %, _ et \ sont échappés pour une égalité exacte. */
        fun filtreSansCasse(identifiant: String): String {
            val motif = identifiant.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
            return "identifiant=ilike." + URLEncoder.encode(motif, "UTF-8").replace("+", "%20")
        }

        private fun encoder(identifiant: String): String =
            URLEncoder.encode(identifiant.trim(), "UTF-8").replace("+", "%20")

        private fun lire(lignes: JSONArray): List<CompteDistant> =
            (0 until lignes.length()).mapNotNull { CompteDistant.depuisJson(lignes.getJSONObject(it)) }
    }
}
