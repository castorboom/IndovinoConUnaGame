package it.indovinoconuna.app.classic

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import it.indovinoconuna.app.AppGraph
import it.indovinoconuna.app.core.catalog.CatalogErrorKind
import it.indovinoconuna.app.core.catalog.CatalogException
import it.indovinoconuna.app.core.model.Track
import it.indovinoconuna.app.core.party.sameSong
import it.indovinoconuna.app.core.party.trackLabel
import it.indovinoconuna.app.core.rng.randomSeed
import it.indovinoconuna.app.core.stats.classicFields
import it.indovinoconuna.app.core.storage.read
import it.indovinoconuna.app.core.storage.write
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal sealed interface ClassicState {
    data object Loading : ClassicState
    data class Failed(val kind: CatalogErrorKind) : ClassicState
    data class Ready(val game: Game) : ClassicState
}

/** Gioco classico in solitaria. Dopo un riavvio la partita riparte da dov'era, con la stessa canzone. */
internal class ClassicViewModel(private val graph: AppGraph) : ViewModel() {
    private val player = graph.newClipPlayer(viewModelScope)
    private val store = graph.store
    private var picking: Job? = null

    val playing: StateFlow<Boolean> = player.playing
    val audioFailed: StateFlow<Boolean> = player.failed
    val search = SongSearchState(viewModelScope, graph.catalog::searchTracks)

    var state by mutableStateOf<ClassicState>(ClassicState.Loading)
        private set
    var stats by mutableStateOf(store.classicStats())
        private set

    /** Alla prima apertura si spiega come si gioca. */
    val firstTime: Boolean get() = store.read<Boolean>(PLAYED_KEY) != true

    private val game: Game? get() = (state as? ClassicState.Ready)?.game

    init {
        store.classicGame()?.let(::open) ?: pick()
    }

    private fun open(game: Game) {
        state = ClassicState.Ready(game)
        player.load(game.track.previewUrl)
    }

    private fun pick() {
        picking?.cancel()
        state = ClassicState.Loading
        picking = viewModelScope.launch {
            try {
                val next = Game(graph.catalog.pickTrack(randomSeed(), store.recentTracks().toSet()))
                store.rememberTrack(next.track.id)
                store.write(GAME_KEY, next)
                open(next)
            } catch (e: CatalogException) {
                state = ClassicState.Failed(e.kind)
            }
        }
    }

    fun retry() {
        if (state is ClassicState.Failed) pick()
    }

    /** A partita finita ne comincia un'altra. */
    fun another() {
        if (game?.finished != true) return
        player.stop()
        // Se la scelta fallisce, riaprendo l'app non deve ricomparire la partita appena lasciata.
        store.remove(GAME_KEY)
        pick()
    }

    fun skip() = guess(Guess.Skip)

    fun confirm() {
        val picked = search.picked ?: return
        val track = game?.track ?: return
        val label = trackLabel(picked)
        guess(if (sameSong(picked, track)) Guess.Correct(label) else Guess.Wrong(label))
    }

    private fun guess(guess: Guess) {
        val before = game ?: return
        val after = addGuess(before, guess)
        if (after === before) return
        player.stop()
        search.clear()
        store.write(GAME_KEY, after)
        state = ClassicState.Ready(after)
        // Si passa di qui una volta sola: una partita già finita non accetta altri tentativi.
        if (after.finished) {
            graph.stats.record(after.track.id, classicFields(after.wonAt))
            stats = recordResult(stats, after)
            store.write(STATS_KEY, stats)
        }
    }

    /** Sempre dall'inizio. Dopo un errore riprova a caricare l'anteprima. */
    fun togglePlay() {
        val now = game ?: return
        if (player.playing.value) player.stop() else player.play(now.limit)
    }

    fun stopAudio() = player.stop()

    fun position(): Float = player.positionSeconds()

    fun helpSeen() = store.write(PLAYED_KEY, true)

    override fun onCleared() = player.release()
}
