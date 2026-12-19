package it.indovinoconuna.app.core.nearby

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.withTimeoutOrNull

/** Dopo un errore del sistema (Wi-Fi spento, troppe richieste) si riprova con calma. */
internal const val RETRY_MS = 10_000L

/** Gli annunci arrivano a raffica: si aspetta un attimo prima di interrogare il server. */
internal const val SETTLE_MS = 200L

/** Oltre, il server si considera irraggiungibile e la partita si mostra lo stesso. */
internal const val CHECK_MS = 4_000L

/** Chi ospita può sparire senza salutare: l'annuncio resta nelle cache della rete, la stanza no. */
internal const val RECHECK_MS = 30_000L

/** Limiti contro una rete che annuncia di tutto. */
internal const val MAX_NAMES = 64
internal const val MAX_GAMES = 8

/**
 * Partite annunciate sulla rete locale. [exists] chiede al server se la stanza c'è ancora e può fallire.
 * Le reti per ospiti che isolano i dispositivi fra loro non danno errori: la lista resta vuota.
 */
internal class LanNearby(
    private val mdns: Mdns,
    private val host: () -> String,
    private val exists: suspend (code: String) -> Boolean,
) : Nearby {
    override fun games(): Flow<List<NearbyGame>> = flow {
        // Codici già offerti in questa raccolta: un annuncio nuovo non deve far sparire gli altri mentre si ricontrolla.
        val known = mutableSetOf<String>()
        emitAll(announced().distinctUntilChanged().latestChecked(known))
    }.distinctUntilChanged()

    private fun announced(): Flow<List<NearbyGame>> = flow {
        val names = LinkedHashMap<String, NearbyGame>()
        emit(emptyList())
        mdns.discover().collect { event ->
            when (event) {
                is MdnsEvent.Lost -> names.remove(event.name)
                is MdnsEvent.Found -> if (names.size < MAX_NAMES) parseServiceName(event.name)?.let { names[event.name] = it }
            }
            emit(names.values.distinctBy { it.code }.take(MAX_GAMES))
        }
        throw MdnsException("Ricerca terminata")
    }.retryWhen { cause, _ ->
        (cause is Exception).also { if (it) delay(RETRY_MS) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun Flow<List<NearbyGame>>.latestChecked(known: MutableSet<String>) = flatMapLatest { games ->
        flow {
            emit(games.filter { it.code in known })
            if (games.isEmpty()) return@flow
            delay(SETTLE_MS)
            while (true) {
                val offered = coroutineScope { games.map { async { it.takeIf { game -> check(game.code) != false } } }.awaitAll() }
                    .filterNotNull()
                known.clear()
                offered.mapTo(known) { it.code }
                emit(offered)
                delay(RECHECK_MS)
            }
        }
    }

    /** null = non si sa: senza server decide la schermata di gioco, che sa spiegare il problema. */
    private suspend fun check(code: String): Boolean? = try {
        withTimeoutOrNull(CHECK_MS) { exists(code) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    override suspend fun advertise(code: String) {
        while (true) {
            try {
                mdns.register(serviceName(code, host()))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                delay(RETRY_MS)
            }
        }
    }
}
