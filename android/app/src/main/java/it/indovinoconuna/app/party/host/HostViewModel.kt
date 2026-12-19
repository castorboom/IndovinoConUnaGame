package it.indovinoconuna.app.party.host

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import it.indovinoconuna.app.AppGraph
import it.indovinoconuna.app.core.catalog.TagIndex
import it.indovinoconuna.app.core.model.PartyMode
import it.indovinoconuna.app.core.party.AVATARS
import it.indovinoconuna.app.core.party.MIN_ROUNDS
import it.indovinoconuna.app.core.party.ROUND_CHOICES
import it.indovinoconuna.app.core.party.cleanName
import it.indovinoconuna.app.core.rooms.HostCheck
import it.indovinoconuna.app.core.rooms.RoomException
import it.indovinoconuna.app.core.storage.read
import it.indovinoconuna.app.core.storage.write
import it.indovinoconuna.app.party.music.maxRounds
import it.indovinoconuna.app.party.music.keepExisting
import it.indovinoconuna.app.party.music.loadLastTags
import it.indovinoconuna.app.party.music.saveLastTags
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface HostStage {
    data object Connecting : HostStage

    /** C'è una partita online salvata, ma non si riesce a sapere se la stanza è ancora nostra. */
    data object Unreachable : HostStage

    /** [uid] null = senza server di gioco: solo in presenza. */
    data class Setup(val uid: String?) : HostStage
    data class Online(val host: OnlineHost) : HostStage
    data class Offline(val host: OfflineHost) : HostStage
}

data class SetupForm(
    val mode: PartyMode? = null,
    val rounds: Int = ROUND_CHOICES[1],
    val name: String = "",
    val players: List<OfflinePlayer> = emptyList(),
    /** null = non ancora toccati: si propongono gli ultimi usati. */
    val tags: List<String>? = null,
    val busy: Boolean = false,
    val error: String? = null,
    /** null = non ancora toccato: vale l'ultima scelta. */
    val autoplay: Boolean? = null,
)

/** Musica e durata calcolate dal modulo e dal catalogo. */
data class MusicChoice(val index: TagIndex, val tags: List<String>, val max: Int, val rounds: Int, val ready: Boolean) {
    val usesTags: Boolean get() = index.tags.isNotEmpty()
}

/** [index] null = catalogo non ancora controllato. */
internal fun musicChoice(form: SetupForm, index: TagIndex?, last: List<String>): MusicChoice {
    val known = index ?: TagIndex.Empty
    val tags = form.tags ?: keepExisting(last, known.tags)
    val max = maxRounds(known, tags)
    return MusicChoice(known, tags, max, effectiveRounds(form.rounds, max), ready = index != null && max >= MIN_ROUNDS)
}

/** Avvio della Regia: riprende la partita in corso, altrimenti fa scegliere come giocare. */
class HostViewModel(
    private val graph: AppGraph,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val _stage = MutableStateFlow<HostStage>(HostStage.Connecting)
    val stage: StateFlow<HostStage> = _stage.asStateFlow()
    private val _form = MutableStateFlow(SetupForm())
    val form: StateFlow<SetupForm> = _form.asStateFlow()
    private val _tags = MutableStateFlow<TagIndex?>(null)
    val tagIndex: StateFlow<TagIndex?> = _tags.asStateFlow()

    val lastTags: List<String> get() = loadLastTags(graph.store)
    private var boot: Job? = null

    /** Ogni pagina si apre col fuoco sul comando principale: la seconda di due pressioni ci cadrebbe sopra. */
    private val guard = PressGuard(graph::now)

    /** Cambia quando si esce dal modulo: una stanza arrivata dopo non serve più. */
    private var attempt = 0

    init {
        connect()
    }

    fun connect() {
        boot?.cancel()
        show(HostStage.Connecting)
        refreshTags()
        boot = viewModelScope.launch {
            val online = graph.store.onlineSave()
            val offline = graph.store.offlineSave()
            // In presenza non serve il server: inutile far aspettare chi è senza rete.
            if (online == null && offline != null) return@launch openOffline(offline)
            val uid = signIn()
            if (online == null) {
                show(HostStage.Setup(uid))
                return@launch
            }
            when (if (uid == null) HostCheck.Unreachable else graph.rooms.checkHost(online.code, uid)) {
                HostCheck.Owner -> openOnline(uid!!, online, resumed = true)
                HostCheck.Unreachable -> show(HostStage.Unreachable)
                HostCheck.NotOwner -> {
                    graph.store.remove(ONLINE_KEY)
                    if (offline != null) openOffline(offline) else show(HostStage.Setup(uid))
                }
            }
        }
    }

    /** Dalla schermata «server non raggiungibile»: il salvataggio online resta per dopo. */
    fun playInPerson() {
        val offline = graph.store.offlineSave()
        if (offline != null) return openOffline(offline)
        _form.value = _form.value.copy(mode = PartyMode.Offline)
        show(HostStage.Setup(null))
    }

    private fun show(stage: HostStage) {
        guard.settle()
        _stage.value = stage
    }

    private suspend fun signIn(): String? = try {
        if (graph.rooms.configured) graph.rooms.signIn() else null
    } catch (_: RoomException) {
        null // resta disponibile la modalità in presenza
    }

    private fun refreshTags() {
        viewModelScope.launch { _tags.value = graph.catalog.gameTags() }
    }

    fun edit(change: (SetupForm) -> SetupForm) {
        _form.value = change(_form.value)
    }

    /** [mode] null = torna alla scelta. */
    fun setMode(mode: PartyMode?) {
        if (mode != null && !guard.open) return
        guard.settle()
        attempt++
        edit { it.copy(mode = mode, busy = false, error = null) }
    }

    val lastAutoplay: Boolean get() = graph.store.read<Boolean>(AUTOPLAY_KEY) ?: false

    fun createOnline() {
        val uid = (_stage.value as? HostStage.Setup)?.uid ?: return
        val music = musicChoice(_form.value, _tags.value, lastTags)
        if (!guard.open || _form.value.busy || !music.ready) return
        edit { it.copy(busy = true, error = null) }
        val nick = cleanName(_form.value.name)
        val autoplay = _form.value.autoplay ?: lastAutoplay
        val mine = ++attempt
        // Nell'appScope: uscendo a metà la stanza appena nata va comunque tolta.
        graph.appScope.launch {
            var code: String? = null
            val done = try {
                code = graph.rooms.createRoom(uid, music.rounds)
                if (nick.isNotEmpty()) graph.rooms.joinRoom(code, uid, nick, AVATARS.random())
                true
            } catch (_: RoomException) {
                false
            }
            val wanted = mine == attempt
            val room = code
            if (room != null && (!done || !wanted)) graph.appScope.launch { quietly { graph.rooms.closeRoom(room) } }
            if (!wanted) return@launch
            edit { it.copy(busy = false, error = if (done) null else "Non riesco a creare la stanza. Riprova tra poco.") }
            if (done && room != null) {
                remember(music)
                graph.store.write(AUTOPLAY_KEY, autoplay)
                openOnline(uid, OnlineSave(room, music.rounds, plays = nick.isNotEmpty(), tags = music.chosen(), autoplay = autoplay), resumed = false)
            }
        }
    }

    fun createOffline() {
        val form = _form.value
        val music = musicChoice(form, _tags.value, lastTags)
        if (!guard.open || form.players.isEmpty() || !music.ready) return
        remember(music)
        openOffline(OfflineSave(music.rounds, players = form.players, tags = music.chosen()))
    }

    private fun MusicChoice.chosen() = if (usesTags) tags else emptyList()

    private fun remember(music: MusicChoice) {
        if (music.usesTags) saveLastTags(graph.store, music.tags)
    }

    private fun openOnline(uid: String, save: OnlineSave, resumed: Boolean) {
        show(HostStage.Online(OnlineHost(graph, viewModelScope, uid, save, _tags, resumed) { exit(uid) }))
    }

    private fun openOffline(save: OfflineSave) {
        show(HostStage.Offline(OfflineHost(graph, viewModelScope, save, _tags) { exit(null) }))
    }

    /** Chiusa una partita si torna alla scelta; [uid] null = il server va ancora cercato. */
    private fun exit(uid: String?) {
        _form.value = SetupForm()
        if (uid == null) return connect()
        refreshTags()
        show(HostStage.Setup(uid))
    }

    override fun onCleared() {
        attempt++
        when (val stage = _stage.value) {
            is HostStage.Online -> stage.host.release()
            is HostStage.Offline -> stage.host.release()
            else -> Unit
        }
    }
}
