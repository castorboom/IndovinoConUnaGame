package it.indovinoconuna.app.core.nearby

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Una partita in sala d'attesa annunciata da un altro dispositivo della stessa rete. [host] è il nome del dispositivo. */
data class NearbyGame(val code: String, val host: String)

/** Partite vicine: chi ospita si annuncia sulla rete locale, chi vuole giocare le trova senza scrivere il codice. */
interface Nearby {
    /** Le partite in attesa, aggiornate finché si raccoglie. Non fallisce mai: senza rete locale la lista è vuota. */
    fun games(): Flow<List<NearbyGame>>

    /** Annuncia la stanza finché non viene annullata. Non fallisce mai. */
    suspend fun advertise(code: String)
}

object NoNearby : Nearby {
    override fun games(): Flow<List<NearbyGame>> = flowOf(emptyList())
    override suspend fun advertise(code: String) = awaitCancellation()
}
