package com.pps.parapente.sync

import com.pps.parapente.data.AppDatabase
import org.json.JSONArray

/**
 * Compare la base du téléphone à la base en ligne pour l'indicateur du tableau de bord.
 * Lecture seule des deux côtés.
 */
class ComparaisonBase(private val db: AppDatabase, config: SyncConfig) {

    private val client = SupabaseClient(config.url, config.cleAnon, DELAI_MS)

    /** Nombre de lignes en ligne absentes du téléphone ou modifiées en ligne plus récemment, par table. */
    suspend fun enRetardParTable(): Map<String, Int> {
        val dao = db.dao()
        val pilotes = dao.tousPilotes()
        val epreuves = dao.toutesEpreuves()
        val licenceParId = pilotes.associate { it.id to it.numeroLicence }
        val uuidParId = epreuves.associate { it.id to it.uuid }
        fun liaison(piloteId: Int, epreuveId: Int) = cle(licenceParId[piloteId] + "|" + uuidParId[epreuveId])

        val resultat = linkedMapOf<String, Int>()
        resultat["pilotes"] = compter(
            pilotes.associate { cle(it.numeroLicence) to it.updatedAt },
            distant(client.recuperer("pilotes", "numero_licence,updated_at"), "numero_licence")
        )
        resultat["épreuves"] = compter(
            epreuves.associate { cle(it.uuid) to it.updatedAt },
            distant(client.recuperer("epreuves", "uuid,updated_at"), "uuid")
        )
        resultat["journées"] = compter(
            dao.toutesJournees().associate { cle(it.uuid) to it.updatedAt },
            distant(client.recuperer("journees", "uuid,updated_at"), "uuid")
        )
        resultat["ateliers"] = compter(
            dao.tousAteliers().associate { cle(it.uuid) to it.updatedAt },
            distant(client.recuperer("ateliers", "uuid,updated_at"), "uuid")
        )
        // Les inscriptions du téléphone n'ont pas de date : seule leur présence est comparée.
        resultat["inscriptions"] = compter(
            dao.toutesInscriptions().associate { liaison(it.piloteId, it.epreuveId) to Long.MAX_VALUE },
            distantLiaison(client.recuperer("inscriptions_epreuve", "pilotes(numero_licence),epreuves(uuid)"))
        )
        resultat["résultats"] = compter(
            dao.tousResultats().associate { liaison(it.piloteId, it.epreuveId) to it.updatedAt },
            distantLiaison(client.recuperer("resultats", "updated_at,pilotes(numero_licence),epreuves(uuid)"))
        )
        return resultat.filterValues { it > 0 }
    }

    companion object {
        const val DELAI_MS = 10_000

        /** Écart toléré entre deux dates (arrondis de stockage). */
        private const val TOLERANCE_MS = 1_000L

        fun compter(local: Map<String, Long?>, distant: Map<String, Long?>): Int =
            distant.count { (cle, dateEnLigne) ->
                if (cle !in local) return@count true
                val dateLocale = local[cle]
                dateEnLigne != null && (dateLocale == null || dateEnLigne > dateLocale + TOLERANCE_MS)
            }

        private fun cle(valeur: String?): String = valeur?.trim()?.lowercase() ?: ""

        private fun distant(lignes: JSONArray, colonneCle: String): Map<String, Long?> {
            val res = HashMap<String, Long?>()
            for (i in 0 until lignes.length()) {
                val r = lignes.getJSONObject(i)
                val c = if (r.isNull(colonneCle)) "" else r.optString(colonneCle, "")
                if (c.isBlank()) continue
                res[cle(c)] = CompteDistant.lireDate(if (r.isNull("updated_at")) null else r.optString("updated_at"))
            }
            return res
        }

        private fun distantLiaison(lignes: JSONArray): Map<String, Long?> {
            val res = HashMap<String, Long?>()
            for (i in 0 until lignes.length()) {
                val r = lignes.getJSONObject(i)
                val p = r.optJSONObject("pilotes") ?: continue
                val e = r.optJSONObject("epreuves") ?: continue
                val licence = if (p.isNull("numero_licence")) "" else p.optString("numero_licence", "")
                val uuid = if (e.isNull("uuid")) "" else e.optString("uuid", "")
                if (licence.isBlank() || uuid.isBlank()) continue
                val date = if (!r.has("updated_at") || r.isNull("updated_at")) null else CompteDistant.lireDate(r.optString("updated_at"))
                res[cle("$licence|$uuid")] = date
            }
            return res
        }
    }
}
