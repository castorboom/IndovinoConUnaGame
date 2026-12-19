package it.indovinoconuna.app.core.stats

import it.indovinoconuna.app.core.net.HttpJson
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Statistiche di gioco anonime e aggregate: solo contatori per brano, nessun dato sul giocatore.
 * I nomi sono i campi del database.
 *
 *   cp  partite classiche giocate      cw  partite classiche vinte
 *   c0…c5  vittorie al 1°…6° tentativo
 *   pp  round Party giocati            pg  round Party in cui qualcuno ha indovinato
 */
@Suppress("EnumEntryName")
enum class StatField { cp, cw, c0, c1, c2, c3, c4, c5, pp, pg }

interface StatsReporter {
    /** Incrementa i contatori di un brano. Non lancia mai e non blocca il gioco. */
    fun record(trackId: Long, fields: List<StatField>)
}

/** Debug ed emulatori: non si sporcano le statistiche vere. */
object NoStats : StatsReporter {
    override fun record(trackId: Long, fields: List<StatField>) = Unit
}

class HttpStatsReporter(databaseUrl: String, private val http: HttpJson, private val scope: CoroutineScope) : StatsReporter {
    private val base = databaseUrl.toHttpUrlOrNull()

    override fun record(trackId: Long, fields: List<StatField>) {
        if (base == null || trackId < 0 || fields.isEmpty()) return
        val url = base.newBuilder().addPathSegments("stats/tracks/$trackId.json").build()
        scope.launch {
            try {
                http.patch(url, statsPayload(fields))
            } catch (_: IOException) {
                // Contatore perso: il gioco va avanti.
            }
        }
    }
}

internal fun statsPayload(fields: List<StatField>): String = buildJsonObject {
    for (field in fields.distinct()) {
        putJsonObject(field.name) { putJsonObject(".sv") { put("increment", 1) } }
    }
}.toString()

/** Campi da incrementare per una partita classica finita ([wonAt] = indice del tentativo vincente, -1 se persa). */
fun classicFields(wonAt: Int): List<StatField> =
    if (wonAt !in 0..5) listOf(StatField.cp) else listOf(StatField.cp, StatField.cw, StatField.valueOf("c$wonAt"))
