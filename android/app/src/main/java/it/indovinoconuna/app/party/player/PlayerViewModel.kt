package it.indovinoconuna.app.party.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import it.indovinoconuna.app.AppGraph
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Rank
import it.indovinoconuna.app.core.party.AVATARS
import it.indovinoconuna.app.core.party.CODE_LENGTH
import it.indovinoconuna.app.core.party.MAX_NAME
import it.indovinoconuna.app.core.party.cleanCode
import it.indovinoconuna.app.core.party.cleanName
import it.indovinoconuna.app.core.party.ranking
import it.indovinoconuna.app.core.rooms.RoomErrorKind
import it.indovinoconuna.app.core.rooms.RoomException
import it.indovinoconuna.app.core.rooms.asLoaded
import it.indovinoconuna.app.core.rooms.untilSent
import it.indovinoconuna.app.core.storage.read
import it.indovinoconuna.app.core.storage.write
import it.indovinoconuna.app.party.host.lost
import it.indovinoconuna.app.party.host.quietly
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Il telefono di chi gioca: entra in una stanza, risponde, e dopo un riavvio riprende da dov'era. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class PlayerViewModel(private val graph: AppGraph) : ViewModel() {
    private val rooms = graph.rooms
    private val _ui = MutableStateFlow<PlayerUi>(PlayerUi.Connecting)
    val ui: StateFlow<PlayerUi> = _ui.asStateFlow()

    private val _address = MutableStateFlow<String?>(null)

    /** La stanza a cui corrisponde la pagina, vuota se nessuna: sul sito è l'indirizzo. */
    val address: StateFlow<String?> = _address.asStateFlow()

    /** Si ascolta solo durante la partita: il modulo non deve aprire connessioni. */
    val lost: StateFlow<Boolean> = rooms.connected.lost().stateIn(viewModelScope, SharingStarted.WhileSubscribed(), false)

    private val sent = MutableStateFlow<Sent?>(null)
    private var uid = ""
    private var job: Job? = null

    private val saved: PlayerSession? get() = graph.store.read<PlayerSession>(SESSION_KEY)

    /** [code] viene da un link, o è vuoto. Si può richiamare a ogni ricomparsa della pagina. */
    fun open(code: String) {
        if (code == _address.value) return
        job?.cancel()
        _address.value = code
        resume()
    }

    /** Rientra nella partita lasciata a metà, se c'è ancora ed è quella chiesta; altrimenti mostra il modulo. */
    fun resume() {
        val asked = _address.value.orEmpty()
        val session = saved?.takeIf { it.code.length == CODE_LENGTH && (asked.isEmpty() || asked == it.code) }
        if (session == null) {
            showForm(asked)
            return
        }
        job?.cancel()
        _ui.value = PlayerUi.Connecting
        job = viewModelScope.launch {
            val exists: Boolean
            val joined: Boolean
            try {
                uid = rooms.signIn()
                exists = rooms.roomExists(session.code)
                joined = exists && rooms.hasJoined(session.code, uid)
            } catch (_: RoomException) {
                _ui.value = PlayerUi.Unreachable
                return@launch
            }
            // La stanza c'è ma non si è più dentro: basta un tocco per rientrare.
            if (joined) play(session) else showForm(if (exists) session.code else asked)
        }
    }

    // ---- Modulo ------------------------------------------------------------------

    private fun showForm(code: String) {
        val known = saved
        val avatar = known?.avatar?.takeIf { it in AVATARS } ?: AVATARS.random()
        _ui.value = PlayerUi.Join(JoinForm(code, given = code.isNotEmpty(), cleanName(known?.name.orEmpty()), avatar))
    }

    private fun edit(change: (JoinForm) -> JoinForm) {
        val form = (_ui.value as? PlayerUi.Join)?.form ?: return
        if (!form.busy) _ui.value = PlayerUi.Join(change(form))
    }

    fun setCode(code: String) = edit { it.copy(code = cleanCode(code), error = null) }
    fun setName(name: String) = edit { it.copy(name = name.take(MAX_NAME)) }
    fun setAvatar(avatar: String) = edit { it.copy(avatar = avatar) }

    /** Codice già pronto: partita vicina o QR. */
    fun choose(code: String) {
        val clean = cleanCode(code)
        if (clean.length == CODE_LENGTH) edit { it.copy(code = clean, given = true, error = null) }
    }

    fun changeCode() = edit { it.copy(code = "", given = false, error = null) }

    /** Da [PlayerUi.Unreachable]: si rinuncia a riprendere, e si sceglie una partita. */
    fun chooseAnother() = showForm("")

    fun join() {
        val form = (_ui.value as? PlayerUi.Join)?.form?.takeIf { it.ready } ?: return
        val session = PlayerSession(form.code, cleanName(form.name), form.avatar)
        _ui.value = PlayerUi.Join(form.copy(busy = true, error = null))
        job?.cancel()
        job = viewModelScope.launch {
            val error = enter(session)
            if (error == null) {
                // Di una partita lasciata a metà si perde il codice: restando in lista la sua Regia aspetterebbe per sempre.
                saved?.code?.takeIf { it.length == CODE_LENGTH && it != session.code }?.let(::removeFrom)
                graph.store.write(SESSION_KEY, session)
                play(session)
            } else {
                // Un codice sbagliato si deve poter correggere, anche se era arrivato già pronto.
                _ui.value = PlayerUi.Join(form.copy(error = error, given = form.given && error != JoinError.NotFound))
            }
        }
    }

    /** null se si è dentro. */
    private suspend fun enter(session: PlayerSession): JoinError? {
        var writing = false
        return try {
            uid = rooms.signIn()
            if (!rooms.roomExists(session.code)) return JoinError.NotFound
            writing = true
            rooms.joinRoom(session.code, uid, session.name, session.avatar)
            null
        } catch (e: CancellationException) {
            // Chi se ne va mentre sta entrando non deve restare in lista: la Regia aspetterebbe la sua risposta.
            if (writing) removeFrom(session.code)
            throw e
        } catch (e: RoomException) {
            if (e.kind == RoomErrorKind.Denied) JoinError.Refused else JoinError.Offline
        }
    }

    private fun removeFrom(code: String) {
        val me = uid
        graph.appScope.launch { quietly { rooms.leaveRoom(code, me) } }
    }

    // ---- Partita -----------------------------------------------------------------

    private suspend fun play(session: PlayerSession) {
        val code = session.code
        val me = uid
        _address.value = code
        sent.value = null
        _ui.value = PlayerUi.Playing(session, RoomView.Loading)

        val roundId = MutableStateFlow<String?>(null)
        val state = rooms.state(code).onEach { now ->
            // Gli id dei round si ripetono nella rivincita: una scelta vale solo finché la sua domanda è aperta.
            if (sent.value?.fits(now) == false) sent.value = null
            roundId.value = now?.takeIf { it.phase == Phase.Question || it.phase == Phase.Reveal }?.roundId
        }.asLoaded()
        val answer: Flow<ServerAnswer?> = roundId.flatMapLatest { id ->
            if (id == null) flowOf(null) else rooms.answer(code, id, me).asLoaded().map { ServerAnswer(id, it) }
        }
        val views = combine(rooms.host(code).asLoaded(), state, rooms.player(code, me).asLoaded(), answer, sent, ::roomView)
        val rank: Flow<Rank?> = combine(rooms.players(code), rooms.scores(code)) { players, scores ->
            ranking(players, scores).find { it.uid == me }
        }
        combine(views, rank.onStart { emit(null) }) { view, mine -> PlayerUi.Playing(session, view, mine) }
            .collect { _ui.value = it }
    }

    /** false se non c'è più nulla da scegliere. */
    fun pick(choice: Int): Boolean {
        val playing = _ui.value as? PlayerUi.Playing ?: return false
        val question = playing.view as? RoomView.Question ?: return false
        if (question.picked != null || sent.value != null || choice !in question.options.indices) return false
        val mine = Sent(question.roundId, question.startedAt, choice)
        sent.value = mine
        val me = uid
        graph.appScope.launch {
            try {
                untilSent { rooms.sendAnswer(playing.session.code, mine.roundId, me, choice) }
            } catch (_: RoomException) {
                // Rifiutata: vale ciò che ha il server. Se la domanda è ancora aperta si può riprovare.
                if (sent.value === mine) sent.value = null
            }
        }
        return true
    }

    fun timeLeft(): Float {
        val question = (_ui.value as? PlayerUi.Playing)?.view as? RoomView.Question ?: return 0f
        return timeLeft(question, rooms.serverNow())
    }

    /** Esce dalla stanza tenendo nome e avatar. Chi è stato rimosso ritrova il codice già pronto per rientrare. */
    fun leave() {
        val playing = _ui.value as? PlayerUi.Playing ?: return
        val session = playing.session
        job?.cancel()
        if (playing.view != RoomView.Closed && playing.view != RoomView.Kicked) removeFrom(session.code)
        graph.store.write(SESSION_KEY, session.copy(code = ""))
        _address.value = ""
        showForm(if (playing.view == RoomView.Kicked) session.code else "")
    }
}
