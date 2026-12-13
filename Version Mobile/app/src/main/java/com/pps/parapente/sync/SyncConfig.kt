package com.pps.parapente.sync

import android.content.Context
import android.content.SharedPreferences
import com.pps.parapente.BuildConfig

/**
 * Paramètres de connexion à Supabase.
 *
 * L'adresse du projet et la clé publique sont INTÉGRÉES à l'application : elles viennent du fichier local.properties
 * (supabase.url et supabase.anonKey) au moment de la compilation et ne peuvent pas être modifiées dans l'application,
 * par personne. Pour changer de projet Supabase, il faut modifier ce fichier puis recompiler.
 * Le reste (date de la dernière synchronisation) est enregistré dans les préférences de l'application.
 */
class SyncConfig(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("pps_sync", Context.MODE_PRIVATE)

    init {
        // Versions précédentes : l'adresse et la clé pouvaient être saisies à la main et étaient gardées sur le téléphone.
        // Ces valeurs ne servent plus (elles auraient pris le pas sur la configuration intégrée) : on les efface.
        if (prefs.contains("url") || prefs.contains("cleAnon")) prefs.edit().remove("url").remove("cleAnon").apply()
    }

    /** Adresse du projet Supabase (lecture seule). */
    val url: String
        get() = nettoyerUrl(BuildConfig.SUPABASE_URL)

    /** Clé API publique (anon / publishable) (lecture seule). */
    val cleAnon: String
        get() = nettoyerCle(BuildConfig.SUPABASE_CLE)

    var derniereSync: String
        get() = prefs.getString("derniereSync", "") ?: ""
        set(value) { prefs.edit().putString("derniereSync", value).apply() }

    fun estConfigure(): Boolean = url.isNotBlank() && cleAnon.isNotBlank()

    companion object {
        /**
         * Ce que l'on copie depuis le tableau de bord Supabase est souvent « sale » : espaces ou retour à la ligne à la
         * fin, adresse sans « https:// », ou adresse de l'API complète (…/rest/v1). On garde l'adresse du projet.
         */
        fun nettoyerUrl(brut: String): String {
            var u = brut.filterNot { it.isWhitespace() }
            if (u.isEmpty()) return ""
            if (!u.startsWith("http://", ignoreCase = true) && !u.startsWith("https://", ignoreCase = true)) u = "https://$u"
            u = u.trimEnd('/')
            for (suffixe in listOf("/rest/v1", "/rest")) {
                if (u.endsWith(suffixe, ignoreCase = true)) u = u.dropLast(suffixe.length).trimEnd('/')
            }
            return u
        }

        /** Une clé n'a jamais d'espace ni de retour à la ligne ; on retire aussi un éventuel préfixe « Bearer ». */
        fun nettoyerCle(brut: String): String = brut.trim().removePrefix("Bearer").filterNot { it.isWhitespace() }
    }
}
