package it.indovinoconuna.app.party.host

import it.indovinoconuna.app.core.catalog.CatalogErrorKind
import it.indovinoconuna.app.core.catalog.CatalogException
import it.indovinoconuna.app.core.catalog.CatalogRepository
import it.indovinoconuna.app.core.catalog.TagIndex
import it.indovinoconuna.app.core.model.Round
import it.indovinoconuna.app.party.music.allowedRounds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch

internal const val LOST = "Connessione persa: non riesco ad aggiornare la stanza."

/** Vive quanto la partita, e comunque non oltre [this]. */
internal fun CoroutineScope.child() = CoroutineScope(coroutineContext + SupervisorJob(coroutineContext[Job]))

/** true quando il collegamento manca da 3 secondi: le interruzioni brevi non si mostrano. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun Flow<Boolean>.lost(): Flow<Boolean> = distinctUntilChanged().mapLatest { online ->
    if (!online) delay(3_000)
    !online
}.distinctUntilChanged()

/**
 * Il telecomando invita a premere OK due volte: la seconda pressione cadrebbe sul bottone
 * della fase successiva (la risposta A, «Rivela subito»…).
 */
internal class PressGuard(private val now: () -> Long) {
    private var since = now()

    fun settle() {
        since = now()
    }

    /** L'orologio può anche tornare indietro (i box TV lo regolano dopo l'avvio): in quel caso si passa. */
    val open: Boolean get() = now() - since !in 0 until 400
}

/** Quante canzoni si giocano davvero: la scelta fatta, o il massimo permesso dagli album. */
internal fun effectiveRounds(wanted: Int, allowed: List<Int>): Int = if (wanted in allowed) wanted else allowed.lastOrNull() ?: wanted

/** Scelte per la partita successiva. */
data class NextGame(val rounds: Int, val tags: List<String>) {
    fun total(index: TagIndex): Int = effectiveRounds(rounds, allowedRounds(index, tags))
    fun ready(index: TagIndex): Boolean = index.tags.isEmpty() || allowedRounds(index, tags).isNotEmpty()
}

data class PlaylistStatus(val progress: String? = null, val error: String? = null)

/** Prepara le canzoni mentre si è in sala d'attesa, così «Inizia» parte subito. */
internal class PlaylistLoader(
    private val catalog: CatalogRepository,
    private val scope: CoroutineScope,
    private val onStatus: (PlaylistStatus) -> Unit,
    private val onReady: (List<Round>) -> Unit,
) {
    private var job: Job? = null

    fun load(total: Int, tags: List<String>) {
        job?.cancel()
        onStatus(PlaylistStatus())
        job = scope.launch {
            val rounds = try {
                catalog.prepareRounds(total, tags) { done, all ->
                    onStatus(PlaylistStatus(progress = "Preparo la playlist… $done/$all"))
                }
            } catch (e: CatalogException) {
                onStatus(
                    PlaylistStatus(
                        error = if (e.kind == CatalogErrorKind.Rate) {
                            "Il catalogo musicale ha ricevuto troppe richieste: attendi un minuto e riprova."
                        } else {
                            "Non riesco a scaricare le canzoni: controlla la connessione e riprova."
                        },
                    ),
                )
                return@launch
            }
            onStatus(PlaylistStatus())
            onReady(rounds)
        }
    }
}
