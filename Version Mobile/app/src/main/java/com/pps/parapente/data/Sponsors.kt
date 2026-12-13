package com.pps.parapente.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Sponsor affiché sur l'écran de connexion ; logo = nom du fichier image, vide s'il n'y en a pas. */
data class Sponsor(val nom: String, val logo: String)

/**
 * Liste des sponsors de l'écran de connexion, même format que sponsors.csv sur PC (nom;logo).
 *
 * 1. Si le fichier Android/data/com.pps.parapente/files/sponsors.csv existe, c'est lui qui compte
 *    (vide : aucun sponsor affiché). Les logos sont cherchés à côté, dans files/sponsors/.
 * 2. Sinon, la liste livrée avec l'application (app/src/main/assets/sponsors/) est utilisée.
 * Aucune liste : la zone des sponsors n'est pas affichée.
 */
object SponsorsConfig {

    private const val DOSSIER_ASSETS = "sponsors"

    fun charger(context: Context): List<Sponsor> = try {
        val externe = fichierExterne(context)
        val octets = if (externe != null && externe.isFile) externe.readBytes()
        else context.assets.open("$DOSSIER_ASSETS/sponsors.csv").use { it.readBytes() }
        analyser(decoder(octets).lines())
    } catch (e: Exception) {
        emptyList() // fichier absent ou illisible : pas de sponsors
    }

    /** Logo du sponsor : dossier files/sponsors/ du téléphone d'abord, puis logos livrés avec l'application. */
    fun logo(context: Context, sponsor: Sponsor): Bitmap? {
        if (sponsor.logo.isBlank()) return null
        val nomSimple = File(sponsor.logo).name
        return try {
            val dossier = context.getExternalFilesDir(null)?.let { File(it, DOSSIER_ASSETS) }
            val local = dossier?.let { File(it, nomSimple) }
            if (local != null && local.isFile) BitmapFactory.decodeFile(local.path)
            else context.assets.open("$DOSSIER_ASSETS/$nomSimple").use { BitmapFactory.decodeStream(it) }
        } catch (e: Exception) {
            null
        }
    }

    private fun fichierExterne(context: Context): File? =
        context.getExternalFilesDir(null)?.let { File(it, "sponsors.csv") }

    /** UTF-8, sinon Windows-1252 (fichier enregistré par Excel). */
    private fun decoder(octets: ByteArray): String = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(octets)).toString()
    } catch (e: CharacterCodingException) {
        String(octets, Charset.forName("windows-1252"))
    }

    /** Lignes « nom;logo » (séparateur « ; », sinon « , »), commentaires « # » et ligne d'en-tête ignorés. */
    fun analyser(lignes: List<String>): List<Sponsor> {
        val sponsors = mutableListOf<Sponsor>()
        for (brute in lignes) {
            val ligne = brute.replace("﻿", "").trim() // BOM ajouté par Excel
            if (ligne.isEmpty() || ligne.startsWith("#")) continue
            var separateur = ligne.indexOf(';')
            if (separateur < 0) separateur = ligne.indexOf(',')
            var nom = if (separateur < 0) ligne else ligne.substring(0, separateur)
            var logo = if (separateur < 0) "" else ligne.substring(separateur + 1)
            val finLogo = logo.indexOf(';') // colonnes en trop ignorées
            if (finLogo >= 0) logo = logo.substring(0, finLogo)
            nom = sansGuillemets(nom)
            logo = sansGuillemets(logo)
            if (nom.isEmpty() || (nom.equals("nom", true) && (logo.isEmpty() || logo.equals("logo", true)))) continue
            sponsors.add(Sponsor(nom, logo))
        }
        return sponsors
    }

    private fun sansGuillemets(valeur: String): String {
        var v = valeur.trim()
        if (v.length >= 2 && v.startsWith("\"") && v.endsWith("\"")) {
            v = v.substring(1, v.length - 1).replace("\"\"", "\"").trim()
        }
        return v
    }
}
