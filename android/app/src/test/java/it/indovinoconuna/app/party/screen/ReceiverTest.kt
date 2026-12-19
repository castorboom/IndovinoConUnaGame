package it.indovinoconuna.app.party.screen

import it.indovinoconuna.app.core.model.PartyMode
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.RoomState
import it.indovinoconuna.app.core.model.ScreenAudio
import it.indovinoconuna.app.core.model.ScreenSnapshot
import it.indovinoconuna.app.core.party.encodeSnapshot
import it.indovinoconuna.app.testing.FakeGraph
import it.indovinoconuna.app.testing.FakeRooms
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReceiverTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val graph = FakeGraph(scope)
    private val src = "https://audio-ssl.itunes.apple.com/1.m4a"
    private val lobby = ScreenSnapshot(PartyMode.Online, Phase.Lobby, 0, 5, emptyList(), screenAudio = true, code = "ABCD")

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun room(snap: ScreenSnapshot?, state: RoomState? = null) =
        graph.rooms.update("ABCD") { FakeRooms.Room(host = "regia", state = state, screen = snap?.let(::encodeSnapshot)) }

    private fun question(id: String = "a1", limit: Int = 30, playing: Boolean = true, round: Int = 0) =
        lobby.copy(phase = Phase.Question, round = round, audio = ScreenAudio(id, src, limit, playing))

    @Test
    fun `senza codice lo chiede`() = scope.runTest {
        val vm = ReceiverViewModel(graph)
        vm.open("")
        runCurrent()
        assertEquals(ReceiverState.Enter, vm.state.value)
        assertTrue(graph.rooms.calls.isEmpty())
    }

    @Test
    fun `dall'attesa al palco alla stanza chiusa`() = scope.runTest {
        room(null)
        val vm = ReceiverViewModel(graph)
        vm.open("ABCD")
        assertEquals(ReceiverState.Connecting, vm.state.value)
        runCurrent()
        assertEquals(ReceiverState.Waiting, vm.state.value)
        room(lobby)
        runCurrent()
        assertEquals(ReceiverState.Stage(lobby), vm.state.value)
        // Riaprire lo stesso codice non ricomincia il collegamento.
        vm.open("ABCD")
        assertEquals(ReceiverState.Stage(lobby), vm.state.value)
        graph.rooms.rooms.value = emptyMap()
        runCurrent()
        assertEquals(ReceiverState.Closed, vm.state.value)
    }

    @Test
    fun `codice sbagliato e server irraggiungibile sono casi diversi`() = scope.runTest {
        val vm = ReceiverViewModel(graph)
        vm.open("WXYZ")
        runCurrent()
        assertEquals(ReceiverState.NotFound("WXYZ"), vm.state.value)

        graph.rooms.online.value = false
        vm.connect("ABCD")
        runCurrent()
        assertEquals(ReceiverState.Unreachable, vm.state.value)

        graph.rooms.online.value = true
        room(lobby)
        vm.connect("ABCD")
        runCurrent()
        assertEquals(ReceiverState.Stage(lobby), vm.state.value)
    }

    @Test
    fun `suona solo se tocca allo Schermo e riparte a ogni ascolto nuovo`() = scope.runTest {
        room(question().copy(screenAudio = false))
        val vm = ReceiverViewModel(graph)
        vm.open("ABCD")
        runCurrent()
        assertTrue(graph.clipPlayer.plays.isEmpty())

        room(question("a1", 1))
        runCurrent()
        // Qualcuno risponde: l'istantanea cambia, la canzone no.
        room(question("a1", 1).copy(answered = 2))
        runCurrent()
        assertEquals(listOf(1), graph.clipPlayer.plays)

        room(question("a2", 2))
        runCurrent()
        assertEquals(listOf(1, 2), graph.clipPlayer.plays)
        assertTrue(graph.clipPlayer.playing.value)

        room(question("a2", 2, playing = false))
        runCurrent()
        assertFalse(graph.clipPlayer.playing.value)

        room(question("a3", 4))
        runCurrent()
        assertTrue(graph.clipPlayer.playing.value)
        graph.rooms.rooms.value = emptyMap()
        runCurrent()
        assertFalse(graph.clipPlayer.playing.value)
    }

    @Test
    fun `in background tace e non comincia ascolti nuovi`() = scope.runTest {
        room(question("a1"))
        val vm = ReceiverViewModel(graph)
        vm.open("ABCD")
        runCurrent()
        vm.onForeground(false)
        assertFalse(graph.clipPlayer.playing.value)
        room(question("a2"))
        runCurrent()
        assertEquals(1, graph.clipPlayer.plays.size)
        vm.onForeground(true)
        room(question("a3"))
        runCurrent()
        assertEquals(2, graph.clipPlayer.plays.size)
    }

    @Test
    fun `collegato a metà round mostra il tempo del server`() = scope.runTest {
        graph.rooms.serverAhead = 500
        val startedAt = graph.now() + 500 - 12_000
        room(question(), RoomState(Phase.Question, 0, 5, "r0", startedAt = startedAt))
        val vm = ReceiverViewModel(graph)
        vm.open("ABCD")
        runCurrent()
        assertEquals(12f, vm.elapsed(), .001f)
        advanceTimeBy(3_000L)
        assertEquals(15f, vm.elapsed(), .001f)
    }

    @Test
    fun `tempo dall'arrivo quando il server non aiuta`() {
        val offline = question(limit = 4).copy(mode = PartyMode.Offline)
        // La stanza di una partita in presenza resta in sala d'attesa.
        val room = RoomState(Phase.Lobby, 0, 5)
        assertEquals(2f, stageElapsed(offline, room, 1_000, 3_000), .001f)
        assertEquals(4f, stageElapsed(offline, room, 1_000, 60_000), .001f)
        assertEquals(0f, stageElapsed(question(playing = false).copy(mode = PartyMode.Offline), room, 1_000, 3_000), 0f)
        // Lo stato è ancora quello del round prima.
        val stale = RoomState(Phase.Question, 0, 5, "r0", startedAt = 0)
        assertEquals(2f, stageElapsed(question(round = 1), stale, 1_000, 3_000), .001f)
        // Canzone finita: il conto resta a zero secondi, non riparte da trenta.
        assertEquals(30f, stageElapsed(question(playing = false), null, 0, 45_000), 0f)
        assertEquals(0f, stageElapsed(question().copy(audio = null), null, 0, 5_000), 0f)
    }

    @Test
    fun `play e pausa del telecomando tacciono e fanno ripartire l'ascolto in corso`() = scope.runTest {
        room(question("a1", 4))
        val vm = ReceiverViewModel(graph)
        vm.toggleAudio()
        vm.open("ABCD")
        runCurrent()
        vm.toggleAudio()
        assertFalse(graph.clipPlayer.playing.value)
        vm.toggleAudio()
        assertEquals(listOf(4, 4), graph.clipPlayer.plays)
        room(question("a1", 4, playing = false))
        runCurrent()
        vm.toggleAudio()
        assertFalse(graph.clipPlayer.playing.value)
    }

    @Test
    fun `lo schermo resta acceso a lungo in gioco e poco in attesa`() = scope.runTest {
        room(question())
        val vm = ReceiverViewModel(graph)
        vm.open("ABCD")
        advanceTimeBy(30 * 60_000L)
        assertTrue(vm.keepAwake.value)
        room(lobby)
        advanceTimeBy(9 * 60_000L)
        assertTrue(vm.keepAwake.value)
        advanceTimeBy(2 * 60_000L)
        assertFalse(vm.keepAwake.value)
        room(lobby.copy(total = 10))
        runCurrent()
        assertTrue(vm.keepAwake.value)
    }

    @Test
    fun `avvisa della connessione persa solo dopo tre secondi`() = scope.runTest {
        val vm = ReceiverViewModel(graph)
        backgroundScope.launch { vm.offline.collect {} }
        runCurrent()
        graph.rooms.online.value = false
        advanceTimeBy(2_000L)
        assertFalse(vm.offline.value)
        advanceTimeBy(1_500L)
        assertTrue(vm.offline.value)
        graph.rooms.online.value = true
        runCurrent()
        assertFalse(vm.offline.value)
    }
}
