package com.pps.parapente.data

import android.content.Context

/** Réglages propres à cet appareil, hors synchronisation. */
class Reglages(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("pps_reglages", Context.MODE_PRIVATE)

    /**
     * Numéros de pilote réservés aux pilotes « open », ex : "46, 100-199" (équivalent de categories.properties sur PC).
     * Vide : tout le monde est pompier. Changer la règle ne modifie pas les pilotes déjà enregistrés.
     */
    var numerosOpen: String
        get() = prefs.getString("numerosOpen", "") ?: ""
        set(value) { prefs.edit().putString("numerosOpen", RegleCategorie.description(value)).apply() }
}
