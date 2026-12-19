package it.indovinoconuna.app.party.host

import it.indovinoconuna.app.AppGraph
import it.indovinoconuna.app.core.audio.HostAudio
import it.indovinoconuna.app.core.catalog.TagIndex
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.party.encodeSnapshot
import it.indovinoconuna.app.core.party.stepSeconds
import it.indovinoconuna.app.core.rooms.RoomException
import it.indovinoconuna.app.core.stats.StatField
import it.indovinoconuna.app.core.storage.read
import it.indovinoconuna.app.core.storage.write
import it.indovinoconuna.app.party.music.saveLastTags
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

data class OfflineUi(
    val save: OfflineSave,
    /** Sempre nascosta all'inizio di ogni round: su una TV la vedrebbero tutti. */
    val showAnswer: Boolean = false,
    val screenAudio: Boolean = false,
    val playlist: PlaylistStatus = PlaylistStatus(),
    /** Si sta creando la stanza per lo Schermo. */
    val codeBusy: Boolean = false,
    val codeError: String? = null,
    val next: NextGame,
) {
    val canStart: Boolean get() = save.phase == Phase.Lobby && save.rounds.isNotEmpty() && save.players.isNotEmpty()
}

/** Regia in presenza: funziona senza Firebase finché non serve uno Schermo. Solo dal thread principale. */
class OfflineHost(
    private val graph: AppGraph,
    parent: CoroutineScope,
    initial: OfflineSave,
    private val tagIndex: StateFlow<TagIndex?>,
    private val onExit: () -> Unit,
) {
    private val rooms = graph.rooms
    private val scope = parent.child()
    val audio: HostAudio = graph.newHostAudio(scope)
    private val _ui = MutableStateFlow(
        OfflineUi(initial, screenAudio = graph.store.read<Boolean>(SCREEN_AUDIO_KEY) ?: false, next = NextGame(initial.total, initial.tags)),
    )
    val ui: StateFlow<OfflineUi> = _ui.asStateFlow()

    /** Lo Schermo collegato non riceve più aggiornamenti. */
    val lost = MutableStateFlow(false)

    private val save get() = _ui.value.save
    private val guard = PressGuard(graph::now)
    private val playlist = PlaylistLoader(
        graph.catalog,
        scope,
        onStatus = { status -> edit { it.copy(playlist = status) } },
        onReady = { list -> if (save.phase == Phase.Lobby) change(save.copy(rounds = list, total = list.size)) },
    )
    private var closed = false
    private var publisher: Job? = null

    init {
        audio.setLocal(!_ui.value.screenAudio)
        graph.store.write(OFFLINE_KEY, initial)
        if (initial.phase == Phase.Lobby && initial.rounds.isEmpty()) playlist.load(initial.total, initial.tags)
        preload()
        initial.code?.let { code ->
            scope.launch {
                signInEventually()
                publishTo(code)
            }
        }
    }

    fun setPlayers(players: List<OfflinePlayer>) {
        if (save.phase == Phase.Lobby) change(save.copy(players = players))
    }

    fun start() {
        if (!guard.open || !_ui.value.canStart) return
        audio.stop()
        goTo(save.started())
    }

    /** Ascolta il pezzo sbloccato (rivelata la canzone, tutto), oppure ferma. Anche dal tasto play/pausa del telecomando. */
    fun toggleListen() {
        if (!guard.open) return
        val playing = audio.state.value?.playing == true
        when {
            save.phase != Phase.Question && save.phase != Phase.Reveal -> Unit
            playing -> audio.stop()
            save.phase == Phase.Reveal -> audio.retry()
            else -> listen(save.step)
        }
    }

    /** Ogni allungo costa un punto e non si torna indietro: una doppia pressione ne vale uno. */
    fun extend() {
        if (save.phase == Phase.Question && guard.open && !save.lastStep) listen(save.step + 1)
    }

    private fun listen(step: Int) {
        val track = save.round?.track ?: return
        guard.settle()
        audio.play(track.previewUrl, stepSeconds(step))
        if (step != save.step) change(save.copy(step = step))
    }

    fun showAnswer(show: Boolean) = edit { it.copy(showAnswer = show) }

    /** [winnerId] null = nessuno ha indovinato. */
    fun reveal(winnerId: String?) {
        val track = save.round?.track ?: return
        if (save.phase != Phase.Question || !guard.open) return
        graph.stats.record(track.id, if (winnerId != null) listOf(StatField.pp, StatField.pg) else listOf(StatField.pp))
        audio.play(track.previewUrl, 30) // dopo la rivelazione si ascolta tutto il pezzo
        goTo(save.revealed(winnerId))
    }

    fun next() {
        if (save.phase != Phase.Reveal || !guard.open) return
        audio.stop()
        goTo(save.advanced())
    }

    fun adjust(id: String, by: Int) = change(save.adjusted(id, by))

    fun setNext(next: NextGame) = edit { it.copy(next = next) }

    /** È cambiata la pagina sotto le dita (musica della prossima partita): un OK di troppo non deve far nulla. */
    fun settle() = guard.settle()

    fun again() {
        val index = tagIndex.value ?: TagIndex.Empty
        val next = _ui.value.next
        if (!guard.open || save.phase != Phase.Final || !next.ready(index)) return
        audio.stop()
        if (index.tags.isNotEmpty()) saveLastTags(graph.store, next.tags)
        val total = next.total(index)
        goTo(save.rematch(total, next.tags))
        playlist.load(total, next.tags)
    }

    fun retryPlaylist() {
        guard.settle()
        if (save.phase == Phase.Lobby && save.rounds.isEmpty()) playlist.load(save.total, save.tags)
    }

    fun retryAudio() {
        guard.settle()
        audio.retry()
    }

    fun setScreenAudio(on: Boolean) {
        guard.settle()
        graph.store.write(SCREEN_AUDIO_KEY, on)
        audio.setLocal(!on)
        edit { it.copy(screenAudio = on) }
        if (audio.state.value?.playing != true) preload()
    }

    /** La stanza nasce solo se serve collegare uno Schermo. */
    fun createCode() {
        if (save.code != null || _ui.value.codeBusy) return
        edit { it.copy(codeBusy = true, codeError = null) }
        val total = maxOf(1, save.total)
        // Nell'appScope: chiudendo la partita a metà richiesta la stanza appena nata va comunque tolta.
        graph.appScope.launch {
            val code = try {
                rooms.createRoom(rooms.signIn(), total)
            } catch (_: RoomException) {
                null
            }
            when {
                closed -> if (code != null) quietly { rooms.closeRoom(code) }
                code == null -> edit {
                    it.copy(codeBusy = false, codeError = "Non riesco a creare il codice: serve la connessione al server di gioco.")
                }
                else -> {
                    edit { it.copy(codeBusy = false) }
                    change(save.copy(code = code))
                    publishTo(code)
                }
            }
        }
    }

    fun onBackground() {
        if (!_ui.value.screenAudio) audio.stop()
    }

    fun close() {
        if (closed) return
        val code = save.code
        release()
        graph.store.remove(OFFLINE_KEY)
        if (code != null) graph.appScope.launch { quietly { rooms.closeRoom(code) } }
        onExit()
    }

    fun release() {
        closed = true
        scope.cancel()
        audio.release()
    }

    private fun publishTo(code: String) {
        publisher?.cancel()
        publisher = scope.launch {
            launch { rooms.connected.lost().collect { lost.value = it } }
            // Senza ascolti aperti l'SDK chiude il collegamento dopo un minuto di silenzio, e sembrerebbe caduta la rete.
            launch { rooms.host(code).collect {} }
            combine(ui, audio.state) { ui, audio -> encodeSnapshot(offlineSnapshot(ui.save, audio, ui.screenAudio)) }
                .distinctUntilChanged()
                .collect { json -> launch { quietly { rooms.publishScreen(code, json) } } }
        }
    }

    /** Riaprendo la partita la rete può mancare: il gioco va avanti e lo Schermo si aggancia appena torna. */
    private suspend fun signInEventually() {
        while (true) {
            try {
                rooms.signIn()
                return
            } catch (_: RoomException) {
                delay(10_000)
            }
        }
    }

    /** Il brano si scarica prima: così anche l'ascolto da 1 secondo parte subito. */
    private fun preload() {
        if (save.phase == Phase.Question) save.round?.let { audio.preload(it.track.previewUrl) }
    }

    private fun edit(block: (OfflineUi) -> OfflineUi) {
        _ui.value = block(_ui.value)
    }

    private fun change(next: OfflineSave) {
        edit { it.copy(save = next) }
        graph.store.write(OFFLINE_KEY, next)
    }

    private fun goTo(next: OfflineSave) {
        guard.settle()
        edit { it.copy(showAnswer = false) }
        change(next)
        preload()
    }
}
