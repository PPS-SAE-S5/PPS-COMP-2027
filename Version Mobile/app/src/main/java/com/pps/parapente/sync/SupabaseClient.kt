package com.pps.parapente.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException

/**
 * Appels REST bruts vers l'API PostgREST exposée automatiquement par Supabase. Aucune
 * bibliothèque Supabase nécessaire (HttpURLConnection + org.json, tous deux déjà inclus
 * dans Android) : donc aucune nouvelle dépendance Gradle.
 */
class SupabaseClient(url: String, private val cleAnon: String, private val delaiLectureMs: Int = 25_000) {

    private val baseUrl = url.trimEnd('/')

    suspend fun recuperer(table: String, select: String): JSONArray = withContext(Dispatchers.IO) {
        val encode = URLEncoder.encode(select, "UTF-8")
        val conn = ouvrir("$baseUrl/rest/v1/$table?select=$encode", "GET")
        val corps = lire(conn)
        verifier(conn, corps, "lecture de la table « $table »")
        JSONArray(corps)
    }

    /** Lecture filtrée, ex : filtre = "identifiant=eq.admin" (valeur déjà encodée pour l'URL). */
    suspend fun recupererOu(table: String, select: String, filtre: String): JSONArray = withContext(Dispatchers.IO) {
        val encode = URLEncoder.encode(select, "UTF-8")
        val conn = ouvrir("$baseUrl/rest/v1/$table?select=$encode&$filtre", "GET")
        val corps = lire(conn)
        verifier(conn, corps, "lecture de la table « $table »")
        JSONArray(corps)
    }

    /**
     * Test de connexion RAPIDE (délais courts). Sert à échouer tout de suite et proprement quand il n'y a
     * pas de réseau, AVANT de démarrer une synchronisation (qui garde la base locale occupée tant qu'elle dure).
     */
    suspend fun ping() {
        // CORRECTION « la première synchronisation échoue, la deuxième réussit » : le tout premier appel après une
        // période d'inactivité est lent (résolution DNS + connexion sécurisée + réveil du projet Supabase gratuit) et
        // dépassait l'ancien délai de 8 s. On laisse donc plus de temps et on retente UNE fois en cas de problème réseau.
        val essais = listOf(Pair(10_000, 15_000), Pair(15_000, 30_000)) // (délai de connexion, délai de lecture) en ms
        var derniere: IOException? = null
        for ((i, delais) in essais.withIndex()) {
            try {
                pingUnEssai(delais.first, delais.second)
                return
            } catch (e: IOException) {
                // Problème réseau (délai dépassé, DNS, connexion refusée...) : nouvel essai. Une réponse du serveur
                // (clé refusée, table absente...) est une RuntimeException de verifier() : elle n'est JAMAIS retentée.
                derniere = e
                if (i < essais.lastIndex) delay(if (e is UnknownHostException) 1_500L else 300L)
            }
        }
        throw derniere ?: IOException("Connexion impossible")
    }

    private suspend fun pingUnEssai(delaiConnexion: Int, delaiLecture: Int): Unit = withContext(Dispatchers.IO) {
        val conn = ouvrir("$baseUrl/rest/v1/pilotes?select=id&limit=1", "GET", delaiConnexion, delaiLecture)
        try {
            val corps = lire(conn)
            verifier(conn, corps, "test de connexion")
        } finally {
            conn.disconnect()
        }
    }

    /** Insère ou met à jour (upsert) selon la ou les colonnes de conflit, renvoie la ligne enregistrée. */
    suspend fun envoyer(table: String, ligne: JSONObject, colonneConflit: String): JSONObject = withContext(Dispatchers.IO) {
        val encode = URLEncoder.encode(colonneConflit, "UTF-8")
        val conn = ouvrir("$baseUrl/rest/v1/$table?on_conflict=$encode", "POST")
        conn.setRequestProperty("Prefer", "resolution=merge-duplicates,return=representation")
        ecrire(conn, JSONArray().put(ligne).toString())
        val corps = lire(conn)
        verifier(conn, corps, "écriture dans la table « $table »")
        val resultat = JSONArray(corps)
        if (resultat.length() == 0) {
            throw RuntimeException("Supabase n'a renvoyé aucune ligne après l'enregistrement dans « $table ».")
        }
        resultat.getJSONObject(0)
    }

    /** Supprime toutes les lignes correspondant à un filtre PostgREST simple (ex: "epreuve_id=eq.12"). */
    suspend fun supprimerOu(table: String, filtre: String): Unit = withContext(Dispatchers.IO) {
        val conn = ouvrir("$baseUrl/rest/v1/$table?$filtre", "DELETE")
        val corps = lire(conn)
        verifier(conn, corps, "suppression dans la table « $table »")
    }

    /**
     * Insertion de plusieurs lignes ; une ligne dont la colonne de conflit existe déjà en ligne est ignorée
     * (ON CONFLICT DO NOTHING) : ni mise à jour, ni erreur.
     */
    suspend fun insererSansDoublon(table: String, lignes: JSONArray, colonneConflit: String): Unit = withContext(Dispatchers.IO) {
        if (lignes.length() == 0) return@withContext
        val encode = URLEncoder.encode(colonneConflit, "UTF-8")
        val conn = ouvrir("$baseUrl/rest/v1/$table?on_conflict=$encode", "POST")
        conn.setRequestProperty("Prefer", "resolution=ignore-duplicates,return=minimal")
        ecrire(conn, lignes.toString())
        val corps = lire(conn)
        verifier(conn, corps, "écriture dans la table « $table »")
    }

    /** Insertion simple (sans upsert) d'une ou plusieurs lignes. */
    suspend fun inserer(table: String, lignes: JSONArray): Unit = withContext(Dispatchers.IO) {
        if (lignes.length() == 0) return@withContext
        val conn = ouvrir("$baseUrl/rest/v1/$table", "POST")
        ecrire(conn, lignes.toString())
        val corps = lire(conn)
        verifier(conn, corps, "écriture dans la table « $table »")
    }

    private fun ouvrir(
        urlStr: String, methode: String,
        delaiConnexion: Int = minOf(10_000, delaiLectureMs), delaiLecture: Int = delaiLectureMs
    ): HttpURLConnection {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = methode
        conn.connectTimeout = delaiConnexion
        conn.readTimeout = delaiLecture
        conn.setRequestProperty("apikey", cleAnon)
        conn.setRequestProperty("Authorization", "Bearer $cleAnon")
        conn.setRequestProperty("Content-Type", "application/json")
        return conn
    }

    private fun ecrire(conn: HttpURLConnection, corps: String) {
        conn.doOutput = true
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(corps) }
    }

    private fun lire(conn: HttpURLConnection): String {
        val flux = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        return flux?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() } ?: ""
    }

    private fun verifier(conn: HttpURLConnection, corps: String, contexte: String) {
        if (conn.responseCode >= 300) {
            val message = try { JSONObject(corps).optString("message", corps) } catch (e: Exception) { corps }
            throw RuntimeException("Échec de connexion à Supabase ($contexte, code ${conn.responseCode}) : $message")
        }
    }
}
