package it.indovinoconuna.app.party.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import it.indovinoconuna.app.AppGraph
import it.indovinoconuna.app.core.model.PartyMode
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.RoomState
import it.indovinoconuna.app.core.model.ScreenSnapshot
import it.indovinoconuna.app.core.party.CODE_LENGTH
import it.indovinoconuna.app.core.party.ROUND_MS
import it.indovinoconuna.app.core.rooms.RoomException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

internal sealed interface ReceiverState {
    /** Nessun codice: lo si chiede. */
    data object Enter : ReceiverState
    data object Connecting : ReceiverState
    data class NotFound(val code: String) : ReceiverState
    data object Unreachable : ReceiverState

    /** La stanza c'è, ma la Regia non ha ancora mandato nulla. */
    data object Waiting : ReceiverState
    data class Stage(val snap: ScreenSnapshot) : ReceiverState
    data object Closed : ReceiverState
}

internal fun roomView(host: String?, snap: ScreenSnapshot?): ReceiverState = when {
    host == null -> ReceiverState.Closed
    snap == null -> ReceiverState.Waiting
    else -> ReceiverState.Stage(snap)
}

/**
 * Secondi dall'inizio dell'ascolto. Online vale l'orario d'inizio scritto dal server, così uno Schermo
 * collegato a metà round mostra il conto giusto; altrimenti si conta da quando è arrivato il comando.
 * [arrivedAt] e [now] sono sull'orologio del server.
 */
internal fun stageElapsed(snap: ScreenSnapshot, room: RoomState?, arrivedAt: Long, now: Long): Float {
    val audio = snap.audio
    if (snap.mode == PartyMode.Online && snap.phase == Phase.Question) {
        val startedAt = room?.takeIf { it.phase == Phase.Question && it.round == snap.round }?.startedAt
        if (startedAt != null) return ((now - startedAt) / 1000f).coerceIn(0f, ROUND_MS / 1000f)
        // A canzone finita il tempo resta scaduto, non torna pieno.
        if (audio == null) return 0f
    } else if (audio?.playing != true) {
        return 0f
    }
    return ((now - arrivedAt) / 1000f).coerceIn(0f, audio.limit.toFloat())
}

/** Dopo tanto senza novità lo schermo può spegnersi: in attesa presto, a gioco in corso solo se la Regia è sparita. */
private const val IDLE_WAITING = 10 * 60_000L
private const val IDLE_PLAYING = 60 * 60_000L

/** Una connessione che va e viene per un attimo non merita un avviso davanti a tutti. */
private const val OFFLINE_GRACE = 3_000L

@OptIn(ExperimentalCoroutinesApi::class)
internal class ReceiverViewModel(private val graph: AppGraph) : ViewModel() {
    private data class Clip(val id: String, val src: String, val limit: Int)

    private val player = graph.newClipPlayer(viewModelScope)
    private val _state = MutableStateFlow<ReceiverState>(ReceiverState.Enter)
    val state: StateFlow<ReceiverState> = _state.asStateFlow()
    val audioFailed: StateFlow<Boolean> = player.failed

    val offline: StateFlow<Boolean> = graph.rooms.connected
        .transformLatest { connected ->
            if (!connected) delay(OFFLINE_GRACE)
            emit(!connected)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), false)

    val keepAwake: StateFlow<Boolean> = _state
        .transformLatest { state ->
            emit(true)
            val playing = state is ReceiverState.Stage && (state.snap.phase == Phase.Question || state.snap.phase == Phase.Reveal)
            delay(if (playing) IDLE_PLAYING else IDLE_WAITING)
            emit(false)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private var target: String? = null
    private var job: Job? = null
    private var room: RoomState? = null
    private var heardId: String? = null
    private var arrivedAt = 0L
    private var clip: Clip? = null
    private var foreground = true

    /** Apre [code] se non è già quello corrente: si può richiamare ogni volta che la schermata ricompare. */
    fun open(code: String) {
        if (code != target) connect(code)
    }

    /** Si (ri)collega alla stanza; con un codice incompleto torna a chiederlo. */
    fun connect(code: String) {
        job?.cancel()
        target = code
        room = null
        heardId = null
        listen(null)
        if (code.length != CODE_LENGTH) {
            _state.value = ReceiverState.Enter
            return
        }
        _state.value = ReceiverState.Connecting
        job = viewModelScope.launch {
            try {
                graph.rooms.signIn()
                if (!graph.rooms.roomExists(code)) {
                    _state.value = ReceiverState.NotFound(code)
                    return@launch
                }
            } catch (_: RoomException) {
                _state.value = ReceiverState.Unreachable
                return@launch
            }
            watch(code)
        }
    }

    private suspend fun watch(code: String) {
        val rooms = graph.rooms
        // Lo stato serve solo al conto alla rovescia: non deve far aspettare il resto.
        val round = rooms.state(code).onStart { emit(null) }
        combine(rooms.host(code), rooms.screen(code), round, ::Triple).collect { (host, snap, state) ->
            room = state
            val view = roomView(host, snap)
            val shown = (view as? ReceiverState.Stage)?.snap
            val audio = shown?.audio
            if (audio != null && audio.id != heardId) {
                heardId = audio.id
                arrivedAt = graph.rooms.serverNow()
            }
            listen(if (audio != null && audio.playing && shown.screenAudio) Clip(audio.id, audio.src, audio.limit) else null)
            _state.value = view
        }
    }

    /** Suona ciò che comanda la Regia; ogni ascolto nuovo riparte dall'inizio. */
    private fun listen(next: Clip?) {
        if (next == clip) return
        clip = next
        if (next == null) {
            player.stop()
        } else if (foreground) {
            player.load(next.src)
            player.play(next.limit)
        }
    }

    /** In background si tace e i comandi che arrivano si saltano: al ritorno si riprende dall'ascolto successivo. */
    fun onForeground(visible: Boolean) {
        foreground = visible
        if (!visible) player.stop()
    }

    fun elapsed(): Float {
        val stage = _state.value as? ReceiverState.Stage ?: return 0f
        return stageElapsed(stage.snap, room, arrivedAt, graph.rooms.serverNow())
    }

    /** Tasto play/pausa del telecomando: tace qui, o riparte da capo se l'ascolto è ancora in corso sulla Regia. */
    fun toggleAudio() {
        val now = clip ?: return
        if (player.playing.value) player.stop() else player.play(now.limit)
    }

    override fun onCleared() = player.release()
}
