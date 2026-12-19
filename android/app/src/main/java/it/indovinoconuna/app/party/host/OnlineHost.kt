package it.indovinoconuna.app.party.host

import it.indovinoconuna.app.AppGraph
import it.indovinoconuna.app.core.audio.HostAudio
import it.indovinoconuna.app.core.catalog.TagIndex
import it.indovinoconuna.app.core.model.Answer
import it.indovinoconuna.app.core.model.PartyMode
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Player
import it.indovinoconuna.app.core.model.Reveal
import it.indovinoconuna.app.core.model.RoomState
import it.indovinoconuna.app.core.model.Round
import it.indovinoconuna.app.core.model.ScreenAudio
import it.indovinoconuna.app.core.model.ScreenSnapshot
import it.indovinoconuna.app.core.party.AUTOPLAY_SECONDS
import it.indovinoconuna.app.core.party.ROUND_MS
import it.indovinoconuna.app.core.party.encodeSnapshot
import it.indovinoconuna.app.core.party.ranking
import it.indovinoconuna.app.core.party.scoreRound
import it.indovinoconuna.app.core.party.toScreenPlayers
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
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class OnlineUi(
    val save: OnlineSave,
    /** null = non ancora caricati. */
    val players: Map<String, Player>? = null,
    /** Risposte del round in corso; null = non ancora caricate. */
    val answers: Map<String, Answer>? = null,
    val screenAudio: Boolean = false,
    val playlist: PlaylistStatus = PlaylistStatus(),
    val error: String? = null,
    val next: NextGame,
    /** Secondi che mancano alla prossima canzone, con l'autoplay. */
    val countdown: Int? = null,
) {
    val answered: Int get() = players.orEmpty().keys.count { it in answers.orEmpty() }
    val everyone: Boolean get() = save.phase == Phase.Question && !players.isNullOrEmpty() && answered == players.size
    val canStart: Boolean get() = save.phase == Phase.Lobby && save.rounds.isNotEmpty() && !players.isNullOrEmpty()

    /** L'host gioca, e non si è rimosso da solo dalla sala d'attesa. */
    fun plays(uid: String): Boolean = save.plays && (players == null || uid in players)

    /** La risposta dell'host, se gioca. */
    fun picked(uid: String): Int? = if (save.plays) save.choice ?: answers?.get(uid)?.choice else null
}

private fun Round.toReveal() = Reveal(correct, track.title, track.artist, track.artwork.ifEmpty { null })

/** La risposta esatta compare solo dalla rivelazione in poi. */
internal fun onlineSnapshot(ui: OnlineUi, audio: ScreenAudio?): ScreenSnapshot {
    val save = ui.save
    return ScreenSnapshot(
        mode = PartyMode.Online,
        phase = save.phase,
        round = save.index,
        total = save.total,
        players = toScreenPlayers(ranking(ui.players.orEmpty(), save.scores)),
        screenAudio = ui.screenAudio,
        code = save.code,
        options = save.round?.options?.takeIf { save.phase == Phase.Question || save.phase == Phase.Reveal },
        answered = ui.answered.takeIf { save.phase == Phase.Question },
        reveal = save.round?.toReveal()?.takeIf { save.phase == Phase.Reveal },
        audio = audio,
    )
}

/** Regia online. Solo dal thread principale. [release] la chiude senza toccare la stanza né il salvataggio. */
class OnlineHost(
    private val graph: AppGraph,
    parent: CoroutineScope,
    val uid: String,
    initial: OnlineSave,
    private val tagIndex: StateFlow<TagIndex?>,
    /** true se la partita era già cominciata prima di aprire questa Regia. */
    resumed: Boolean,
    private val onExit: () -> Unit,
) {
    private val rooms = graph.rooms
    private val scope = parent.child()
    val audio: HostAudio = graph.newHostAudio(scope)
    private val _ui = MutableStateFlow(
        OnlineUi(initial, screenAudio = graph.store.read<Boolean>(SCREEN_AUDIO_KEY) ?: false, next = NextGame(initial.total, initial.tags)),
    )
    val ui: StateFlow<OnlineUi> = _ui.asStateFlow()

    /** Vero dopo 3 secondi senza collegamento: le scritture restano in coda, quindi da sole non danno errore. */
    val lost = MutableStateFlow(false)

    private val save get() = _ui.value.save
    private val guard = PressGuard(graph::now)
    private val playlist = PlaylistLoader(
        graph.catalog,
        scope,
        onStatus = { status -> edit { it.copy(playlist = status) } },
        onReady = { list -> if (save.phase == Phase.Lobby) change(save.copy(rounds = list, total = list.size)) },
    )
    private var state: RoomState? = null
    private var checked = !resumed
    private var closed = false
    private var watching: Job? = null
    private var hurry: Job? = null
    private var auto: Job? = null
    private var visible = false

    init {
        audio.setLocal(!_ui.value.screenAudio)
        graph.store.write(ONLINE_KEY, initial)
        if (initial.phase == Phase.Lobby && initial.rounds.isEmpty()) playlist.load(initial.total, initial.tags)
        scope.launch { rooms.connected.lost().collect { lost.value = it } }
        scope.launch {
            rooms.players(initial.code).collect { players ->
                edit { it.copy(players = players) }
                hurryIfEveryone()
            }
        }
        scope.launch { rooms.state(initial.code).collect(::onState) }
        if (initial.phase == Phase.Question) watchAnswers()
        scope.launch {
            combine(ui, audio.state) { ui, audio -> ui to audio }
                // Prima di conoscere i giocatori lo Schermo mostrerebbe una classifica vuota.
                .filter { (ui, _) -> ui.players != null }
                .map { (ui, audio) -> encodeSnapshot(onlineSnapshot(ui, audio)) }
                .distinctUntilChanged()
                .collect { json -> scope.launch { quietly { rooms.publishScreen(initial.code, json) } } }
        }
    }

    /** Secondi dall'inizio del round secondo il server, o dell'ascolto finché il server non ha risposto. */
    fun elapsedSeconds(): Float {
        val started = startedAt() ?: return audio.elapsedSeconds()
        return ((serverNow() - started) / 1000f).coerceIn(0f, ROUND_MS / 1000f)
    }

    fun start() {
        if (guard.open && _ui.value.canStart) beginRound(0)
    }

    /** «Rivela subito». */
    fun revealNow() {
        if (guard.open) reveal()
    }

    fun next() {
        if (guard.open) advance()
    }

    private fun advance() {
        if (save.phase != Phase.Reveal) return
        if (save.hasNext) return beginRound(save.index + 1)
        audio.stop()
        goTo(save.copy(phase = Phase.Final))
    }

    fun setAutoplay(on: Boolean) {
        graph.store.write(AUTOPLAY_KEY, on)
        change(save.copy(autoplay = on))
        schedule()
    }

    /** Conto alla rovescia dell'autoplay: solo a schermata visibile, o la partita andrebbe avanti da sola. */
    private fun schedule() {
        auto?.cancel()
        edit { it.copy(countdown = null) }
        if (!visible || !save.autoplay || save.phase != Phase.Reveal) return
        auto = scope.launch {
            for (left in AUTOPLAY_SECONDS downTo 1) {
                edit { it.copy(countdown = left) }
                delay(1000)
            }
            // advance() annulla questo lavoro: deve finire fuori da qui.
            scope.launch { advance() }
        }
    }

    fun onForeground() {
        visible = true
        schedule()
    }

    /** L'host che gioca risponde come tutti, una volta sola. */
    fun pick(choice: Int) {
        val now = _ui.value
        if (!guard.open || save.phase != Phase.Question || !now.plays(uid) || now.picked(uid) != null) return
        val (code, roundId) = save.code to save.roundId
        change(save.copy(choice = choice))
        graph.appScope.launch { quietly { rooms.sendAnswer(code, roundId, uid, choice) } }
    }

    fun kick(player: String) {
        if (!guard.open || save.phase != Phase.Lobby) return
        guard.settle()
        val code = save.code
        graph.appScope.launch { quietly { rooms.kickPlayer(code, player) } }
    }

    fun setNext(next: NextGame) = edit { it.copy(next = next) }

    /** È cambiata la pagina sotto le dita (musica della prossima partita): un OK di troppo non deve far nulla. */
    fun settle() = guard.settle()

    /** Stessa stanza e stessi giocatori, canzoni nuove. */
    fun again() {
        val index = tagIndex.value ?: TagIndex.Empty
        val next = _ui.value.next
        if (!guard.open || save.phase != Phase.Final || !next.ready(index)) return
        audio.stop()
        if (index.tags.isNotEmpty()) saveLastTags(graph.store, next.tags)
        val total = next.total(index)
        goTo(OnlineSave(save.code, total, plays = save.plays, tags = next.tags, autoplay = save.autoplay))
        playlist.load(total, next.tags)
    }

    fun retryPlaylist() {
        guard.settle()
        if (save.phase == Phase.Lobby && save.rounds.isEmpty()) playlist.load(save.total, save.tags)
    }

    /** Tasto play/pausa del telecomando: tace, o riparte da capo. Il tempo del round non cambia. */
    fun toggleAudio() {
        if (save.phase != Phase.Question && save.phase != Phase.Reveal) return
        if (audio.state.value?.playing == true) audio.stop() else audio.retry()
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
    }

    /** In background tace questo dispositivo; se suona lo Schermo, la partita continua a sentirsi lì. */
    fun onBackground() {
        visible = false
        schedule()
        if (!_ui.value.screenAudio) audio.stop()
    }

    /** Chiude la stanza per tutti. */
    fun close() {
        if (closed) return
        val code = save.code
        release()
        graph.store.remove(ONLINE_KEY)
        graph.appScope.launch { quietly { rooms.closeRoom(code) } }
        onExit()
    }

    fun release() {
        closed = true
        scope.cancel()
        audio.release()
    }

    // ---- Svolgimento -----------------------------------------------------------

    private fun beginRound(index: Int) {
        val round = save.rounds.getOrNull(index) ?: return
        audio.play(round.track.previewUrl, (ROUND_MS / 1000).toInt())
        goTo(save.copy(index = index, phase = Phase.Question, choice = null))
        watchAnswers()
    }

    /** Una sola volta per round, chiunque la chieda: tempo scaduto, risposte complete o bottone. */
    private fun reveal() {
        val round = save.round ?: return
        if (save.phase != Phase.Question) return
        watching?.cancel()
        hurry?.cancel()
        val uids = _ui.value.players.orEmpty().keys
        val scores = scoreRound(save.scores, uids, _ui.value.answers.orEmpty(), round.correct, startedAt() ?: serverNow())
        val guessed = uids.any { scores[it]?.correct == true }
        graph.stats.record(round.track.id, if (guessed) listOf(StatField.pp, StatField.pg) else listOf(StatField.pp))
        goTo(save.copy(phase = Phase.Reveal, scores = scores))
    }

    /** Risposte e orologio del round in corso. */
    private fun watchAnswers() {
        watching?.cancel()
        hurry?.cancel()
        edit { it.copy(answers = null) }
        val (code, roundId) = save.code to save.roundId
        watching = scope.launch {
            launch {
                rooms.answers(code, roundId).collect { answers ->
                    edit { it.copy(answers = answers) }
                    hurryIfEveryone()
                }
            }
            while (true) {
                delay(200)
                // Riaprendo l'app a tempo scaduto, rivelare prima di aver letto le risposte azzererebbe tutti.
                if (_ui.value.players == null || _ui.value.answers == null) continue
                val started = startedAt() ?: continue
                if (serverNow() - started >= ROUND_MS) scope.launch { reveal() }
            }
        }
    }

    /** Se hanno risposto tutti non serve aspettare la fine del tempo; chi entra adesso ferma tutto. */
    private fun hurryIfEveryone() {
        if (!_ui.value.everyone) {
            hurry?.cancel()
            hurry = null
        } else if (hurry?.isActive != true) {
            hurry = scope.launch {
                delay(800)
                // reveal() annulla anche questo lavoro: deve finire fuori da qui.
                scope.launch { reveal() }
            }
        }
    }

    private fun onState(next: RoomState?) {
        state = next
        if (checked || next == null) return
        checked = true
        // L'app può essere stata chiusa prima che l'ultima scrittura partisse: la stanza resterebbe indietro.
        if (next.phase != save.phase || (save.phase != Phase.Lobby && next.round != save.index)) publish()
    }

    private fun serverNow() = rooms.serverNow()

    private fun startedAt(): Long? =
        state?.takeIf { save.phase == Phase.Question && it.phase == Phase.Question && it.roundId == save.roundId }?.startedAt

    // ---- Stato e scritture -------------------------------------------------------

    private fun edit(block: (OnlineUi) -> OnlineUi) {
        _ui.value = block(_ui.value)
    }

    private fun change(next: OnlineSave) {
        edit { it.copy(save = next) }
        graph.store.write(ONLINE_KEY, next)
    }

    /** Cambio di fase: prima qui, poi nella stanza, senza aspettare la rete. */
    private fun goTo(next: OnlineSave) {
        guard.settle()
        checked = true
        change(next)
        edit { it.copy(error = null) }
        schedule()
        publish()
    }

    private fun publish() {
        val s = save
        graph.appScope.launch {
            try {
                when (s.phase) {
                    Phase.Lobby -> rooms.resetRoom(s.code, s.total)
                    Phase.Question -> rooms.startQuestion(s.code, s.index, s.total, s.round!!.options)
                    Phase.Reveal -> rooms.publishReveal(s.code, s.index, s.total, s.round!!.options, s.round!!.toReveal(), s.scores)
                    Phase.Final -> rooms.publishFinal(s.code, s.index, s.total)
                }
            } catch (_: RoomException) {
                if (!closed) edit { it.copy(error = LOST) }
            }
        }
    }
}

/** Scritture il cui rifiuto non cambia nulla per chi gioca, come sul sito. */
internal suspend fun quietly(block: suspend () -> Unit) {
    try {
        block()
    } catch (_: RoomException) {
    }
}
