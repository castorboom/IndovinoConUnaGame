package it.indovinoconuna.app.testing

import kotlinx.coroutines.awaitCancellation
import it.indovinoconuna.app.core.nearby.NearbyGame
import it.indovinoconuna.app.core.nearby.Nearby
import it.indovinoconuna.app.AppConfig
import it.indovinoconuna.app.AppGraph
import it.indovinoconuna.app.core.audio.ClipPlayer
import it.indovinoconuna.app.core.audio.HostAudio
import it.indovinoconuna.app.core.audio.Music
import it.indovinoconuna.app.core.audio.MusicPlayer
import it.indovinoconuna.app.core.catalog.CatalogException
import it.indovinoconuna.app.core.catalog.CatalogRepository
import it.indovinoconuna.app.core.catalog.TagIndex
import it.indovinoconuna.app.core.model.Answer
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Player
import it.indovinoconuna.app.core.model.Reveal
import it.indovinoconuna.app.core.model.RoomState
import it.indovinoconuna.app.core.model.Round
import it.indovinoconuna.app.core.model.Score
import it.indovinoconuna.app.core.model.ScreenAudio
import it.indovinoconuna.app.core.model.ScreenSnapshot
import it.indovinoconuna.app.core.model.Track
import it.indovinoconuna.app.core.net.HttpJson
import it.indovinoconuna.app.core.net.HttpResult
import it.indovinoconuna.app.core.party.ROUND_MS
import it.indovinoconuna.app.core.party.buildRounds
import it.indovinoconuna.app.core.party.parseSnapshot
import it.indovinoconuna.app.core.rng.seeded
import it.indovinoconuna.app.core.rooms.HostCheck
import it.indovinoconuna.app.core.rooms.RoomException
import it.indovinoconuna.app.core.rooms.RoomErrorKind
import it.indovinoconuna.app.core.rooms.RoomRepository
import it.indovinoconuna.app.core.stats.StatField
import it.indovinoconuna.app.core.stats.StatsReporter
import it.indovinoconuna.app.core.storage.LocalStore
import it.indovinoconuna.app.core.storage.storeJson
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.serialization.KSerializer
import okhttp3.HttpUrl

fun testTrack(id: Long, artist: String, title: String, year: Int? = null) =
    Track(id, title, artist, "https://audio-ssl.itunes.apple.com/$id.m4a", year = year)

/** Sei canzoni: «Elisa canzone 0» … «Elisa canzone 5». */
fun testPool(artist: String, base: Long): List<Track> = List(6) { testTrack(base + it, artist, "$artist canzone $it") }

val testPools: List<List<Track>> = listOf(testPool("Elisa", 0), testPool("Nek", 100), testPool("Giorgia", 200), testPool("Arisa", 300))

class FakeStore : LocalStore {
    /** Il JSON salvato, chiave per chiave. */
    val entries = mutableMapOf<String, String>()

    override fun <T> read(key: String, serializer: KSerializer<T>): T? =
        entries[key]?.let { runCatching { storeJson.decodeFromString(serializer, it) }.getOrNull() }

    override fun <T> write(key: String, serializer: KSerializer<T>, value: T) {
        entries[key] = storeJson.encodeToString(serializer, value)
    }

    override fun remove(key: String) {
        entries.remove(key)
    }
}

/**
 * Stanze in memoria con il comportamento delle regole che conta per l'interfaccia: una sola
 * risposta per round e solo durante la domanda. Si pilota con [online], [denied] e [rooms].
 */
class FakeRooms(private val deviceNow: () -> Long = { 0L }) : RoomRepository {
    data class Room(
        val host: String? = null,
        val state: RoomState? = null,
        val players: Map<String, Player> = emptyMap(),
        val scores: Map<String, Score> = emptyMap(),
        val answers: Map<String, Map<String, Answer>> = emptyMap(),
        val screen: String? = null,
    )

    val rooms = MutableStateFlow<Map<String, Room>>(emptyMap())
    var uid = "io"
    var nextCode = "ABCD"

    /** Operazioni (per nome, es. "joinRoom") da rifiutare con [RoomErrorKind.Denied]. */
    val denied = mutableSetOf<String>()

    /** Nomi delle operazioni chiamate, in ordine. */
    val calls = mutableListOf<String>()

    /** Tutte le istantanee pubblicate. */
    val screens = mutableListOf<String>()

    /** Senza rete le letture falliscono e le scritture non si completano mai, come nell'SDK. */
    val online = MutableStateFlow(true)

    override var configured = true
    override val connected: Flow<Boolean> get() = online

    /** Quanto l'orologio del server è avanti su quello del dispositivo. */
    var serverAhead = 0L
    override fun serverNow(): Long = deviceNow() + serverAhead

    fun room(code: String): Room? = rooms.value[code]

    fun update(code: String, change: (Room) -> Room) {
        rooms.value += code to change(rooms.value[code] ?: Room())
    }

    private fun read(name: String) {
        calls += name
        if (!online.value) throw RoomException(RoomErrorKind.Timeout)
        if (name in denied) throw RoomException(RoomErrorKind.Denied)
    }

    private suspend fun write(name: String) {
        calls += name
        if (!online.value) CompletableDeferred<Unit>().await()
        if (name in denied) throw RoomException(RoomErrorKind.Denied)
    }

    override suspend fun signIn(): String {
        read("signIn")
        return uid
    }

    override suspend fun createRoom(uid: String, total: Int): String {
        read("createRoom")
        update(nextCode) { Room(uid, RoomState(Phase.Lobby, 0, total)) }
        return nextCode
    }

    override suspend fun checkHost(code: String, uid: String): HostCheck {
        calls += "checkHost"
        return when {
            !online.value -> HostCheck.Unreachable
            room(code)?.host == uid -> HostCheck.Owner
            else -> HostCheck.NotOwner
        }
    }

    override suspend fun startQuestion(code: String, round: Int, total: Int, options: List<String>) {
        write("startQuestion")
        update(code) { it.copy(state = RoomState(Phase.Question, round, total, "r$round", options, serverNow(), ROUND_MS)) }
    }

    override suspend fun publishReveal(
        code: String,
        round: Int,
        total: Int,
        options: List<String>,
        reveal: Reveal,
        scores: Map<String, Score>,
    ) {
        write("publishReveal")
        update(code) { it.copy(state = RoomState(Phase.Reveal, round, total, "r$round", options, reveal = reveal), scores = scores) }
    }

    override suspend fun publishFinal(code: String, round: Int, total: Int) {
        write("publishFinal")
        update(code) { it.copy(state = RoomState(Phase.Final, round, total)) }
    }

    override suspend fun resetRoom(code: String, total: Int) {
        write("resetRoom")
        update(code) { it.copy(state = RoomState(Phase.Lobby, 0, total), scores = emptyMap(), answers = emptyMap()) }
    }

    override suspend fun kickPlayer(code: String, uid: String) {
        write("kickPlayer")
        update(code) { it.copy(players = it.players - uid, scores = it.scores - uid) }
    }

    override suspend fun publishScreen(code: String, json: String) {
        screens += json
        write("publishScreen")
        update(code) { it.copy(screen = json) }
    }

    override suspend fun closeRoom(code: String) {
        write("closeRoom")
        rooms.value -= code
    }

    override suspend fun roomExists(code: String): Boolean {
        read("roomExists")
        return room(code)?.host != null
    }

    override suspend fun hasJoined(code: String, uid: String): Boolean {
        calls += "hasJoined"
        return online.value && room(code)?.players?.containsKey(uid) == true
    }

    override suspend fun joinRoom(code: String, uid: String, name: String, avatar: String) {
        read("joinRoom")
        update(code) { it.copy(players = it.players + (uid to Player(name, avatar, serverNow()))) }
    }

    override suspend fun leaveRoom(code: String, uid: String) {
        write("leaveRoom")
        update(code) { it.copy(players = it.players - uid) }
    }

    override suspend fun sendAnswer(code: String, roundId: String, uid: String, choice: Int) {
        write("sendAnswer")
        val state = room(code)?.state
        val round = room(code)?.answers?.get(roundId).orEmpty()
        if (state?.phase != Phase.Question || state.roundId != roundId || uid in round) throw RoomException(RoomErrorKind.Denied)
        update(code) { it.copy(answers = it.answers + (roundId to round + (uid to Answer(choice, serverNow())))) }
    }

    private fun <T> node(code: String, pick: (Room?) -> T): Flow<T> = rooms.map { pick(it[code]) }.distinctUntilChanged()

    override fun host(code: String) = node(code) { it?.host }
    override fun state(code: String) = node(code) { it?.state }
    override fun player(code: String, uid: String) = node(code) { it?.players?.get(uid) }
    override fun players(code: String) = node(code) { it?.players.orEmpty() }
    override fun scores(code: String) = node(code) { it?.scores.orEmpty() }
    override fun answers(code: String, roundId: String) = node(code) { it?.answers?.get(roundId).orEmpty() }
    override fun answer(code: String, roundId: String, uid: String) = node(code) { it?.answers?.get(roundId)?.get(uid) }
    override fun screen(code: String): Flow<ScreenSnapshot?> = node(code) { parseSnapshot(it?.screen) }
}

class FakeCatalog : CatalogRepository {
    /** Se impostata, ogni richiesta fallisce così (tranne [gameTags], che non lancia mai). */
    var failure: CatalogException? = null
    var index: TagIndex = TagIndex.Empty
    var pools: List<List<Track>> = testPools

    /** Round da restituire così come sono, al posto di quelli costruiti da [pools]. */
    var rounds: List<Round>? = null

    /** Brani restituiti da [pickTrack], in ordine; l'ultimo si ripete. */
    var picks: List<Track> = testPools[0]
    var results: List<Track> = emptyList()
    val searched = mutableListOf<String>()
    val prepared = mutableListOf<Pair<Int, List<String>>>()
    private var picked = 0

    override suspend fun pickTrack(seed: String, avoid: Set<Long>): Track {
        failure?.let { throw it }
        return picks[picked.coerceAtMost(picks.lastIndex)].also { picked++ }
    }

    override suspend fun searchTracks(term: String): List<Track> {
        searched += term
        failure?.let { throw it }
        return results
    }

    private var held: CompletableDeferred<TagIndex>? = null

    /** I tag arriveranno solo quando si completa il risultato. */
    fun hold(): CompletableDeferred<TagIndex> = CompletableDeferred<TagIndex>().also { held = it }

    override suspend fun gameTags(): TagIndex = held?.await() ?: index

    override suspend fun prepareRounds(total: Int, tags: List<String>, onProgress: (done: Int, all: Int) -> Unit): List<Round> {
        prepared += total to tags
        failure?.let { throw it }
        return rounds ?: buildRounds(pools, total, seeded("test"))
    }
}

/** Audio muto: non si ferma da solo, si pilota con [elapsed], [finish] e [fail]. */
class FakeHostAudio : HostAudio {
    override val state = MutableStateFlow<ScreenAudio?>(null)
    override val failed = MutableStateFlow(false)
    val preloaded = mutableListOf<String>()
    var localAudio = true
    var elapsed = 0f
    var released = false
    private var plays = 0

    fun finish() = stop()

    fun fail() {
        failed.value = true
    }

    override fun setLocal(local: Boolean) {
        localAudio = local
    }

    override fun preload(src: String) {
        preloaded += src
    }

    override fun play(src: String, limitSeconds: Int) {
        failed.value = false
        elapsed = 0f
        state.value = ScreenAudio("a${++plays}", src, limitSeconds, playing = true)
    }

    override fun stop() {
        state.value = state.value?.copy(playing = false)
    }

    override fun retry() {
        state.value?.let { play(it.src, it.limit) }
    }

    override fun elapsedSeconds(): Float = if (state.value?.playing == true) elapsed else 0f

    override fun release() {
        stop()
        released = true
    }
}

class FakeClipPlayer : ClipPlayer {
    override val playing = MutableStateFlow(false)
    override val failed = MutableStateFlow(false)
    val loaded = mutableListOf<String>()

    /** Limite di ogni ascolto, in ordine. */
    val plays = mutableListOf<Int>()
    var position = 0f
    var released = false

    override fun load(src: String) {
        loaded += src
        playing.value = false
    }

    override fun play(limitSeconds: Int) {
        plays += limitSeconds
        position = 0f
        playing.value = true
    }

    override fun stop() {
        position = 0f
        playing.value = false
    }

    override fun positionSeconds(): Float = position

    override fun release() {
        stop()
        released = true
    }
}

class FakeStats : StatsReporter {
    val recorded = mutableListOf<Pair<Long, List<StatField>>>()

    override fun record(trackId: Long, fields: List<StatField>) {
        recorded += trackId to fields
    }
}

/** Risponde con [respond] e ricorda le richieste. */
class FakeHttp(var respond: suspend (HttpUrl) -> HttpResult) : HttpJson {
    val urls = mutableListOf<HttpUrl>()
    val patches = mutableListOf<Pair<HttpUrl, String>>()

    override suspend fun get(url: HttpUrl): HttpResult {
        urls += url
        return respond(url)
    }

    override suspend fun patch(url: HttpUrl, json: String): HttpResult {
        patches += url to json
        return respond(url)
    }
}

/** Grafo completo, senza rete né Firebase. */
class FakeNearby : Nearby {
    val found = MutableStateFlow<List<NearbyGame>>(emptyList())

    /** Codice annunciato in questo momento. */
    var advertised: String? = null

    override fun games() = found
    override suspend fun advertise(code: String) {
        advertised = code
        try {
            awaitCancellation()
        } finally {
            advertised = null
        }
    }
}

class FakeGraph(override val appScope: CoroutineScope, private val clock: () -> Long) : AppGraph {
    /** Su tempo virtuale: `now()` è il tempo di [scope] più [EPOCH]. */
    @OptIn(ExperimentalCoroutinesApi::class)
    constructor(scope: TestScope, appScope: CoroutineScope = scope.backgroundScope) : this(appScope, { EPOCH + scope.currentTime })

    override var config = AppConfig("https://indovinoconuna.it", "indovinoconuna.it", firebaseConfigured = true)
    override val store = FakeStore()
    override val rooms = FakeRooms(::now)
    override val catalog = FakeCatalog()
    override val stats = FakeStats()
    override val nearby = FakeNearby()

    /** Gli stessi oggetti dati alle schermate. */
    val hostAudio = FakeHostAudio()
    val clipPlayer = FakeClipPlayer()

    override fun now(): Long = clock()
    override fun newHostAudio(scope: CoroutineScope): HostAudio = hostAudio
    override fun newClipPlayer(scope: CoroutineScope): ClipPlayer = clipPlayer

    /** Musica di sottofondo in corso. */
    var music: Music? = null
    override fun newMusicPlayer() = object : MusicPlayer {
        override suspend fun play(music: Music?) {
            this@FakeGraph.music = music
        }

        override fun release() {
            music = null
        }
    }

    companion object {
        const val EPOCH = 1_800_000_000_000L
    }
}
