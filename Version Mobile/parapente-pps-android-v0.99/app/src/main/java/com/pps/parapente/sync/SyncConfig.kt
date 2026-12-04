package com.pps.parapente.sync

import android.content.Context
import android.content.SharedPreferences
import com.pps.parapente.BuildConfig

/**
 * Paramètres de connexion à Supabase, enregistrés dans les préférences de l'application
 * (stockage privé à l'application, propre à cet appareil).
 */
class SyncConfig(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("pps_sync", Context.MODE_PRIVATE)

    /**
     * Sans valeur saisie sur le téléphone, l'URL et la clé viennent de local.properties au moment de la
     * compilation (supabase.url et supabase.anonKey) : un téléphone neuf est relié dès l'installation.
     */
    var url: String
        get() = prefs.getString("url", "")?.ifBlank { null } ?: BuildConfig.SUPABASE_URL
        set(value) { prefs.edit().putString("url", value.trim()).apply() }

    var cleAnon: String
        get() = prefs.getString("cleAnon", "")?.ifBlank { null } ?: BuildConfig.SUPABASE_CLE
        set(value) { prefs.edit().putString("cleAnon", value.trim()).apply() }

    var derniereSync: String
        get() = prefs.getString("derniereSync", "") ?: ""
        set(value) { prefs.edit().putString("derniereSync", value).apply() }

    fun estConfigure(): Boolean = url.isNotBlank() && cleAnon.isNotBlank()
}
