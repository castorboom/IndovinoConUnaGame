package it.indovinoconuna.app.party.player

import androidx.lifecycle.ViewModelStore
import it.indovinoconuna.app.core.model.Answer
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Player
import it.indovinoconuna.app.core.model.Reveal
import it.indovinoconuna.app.core.model.RoomState
import it.indovinoconuna.app.core.model.Score
import it.indovinoconuna.app.core.party.AVATARS
import it.indovinoconuna.app.core.storage.read
import it.indovinoconuna.app.core.storage.write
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val graph = FakeGraph(scope)
    private val rooms = graph.rooms
    private val options = listOf("Elisa – Luce", "Nek – Laura non c'è", "Giorgia – Come saprei", "Arisa – Sincerità")
    private val mario = PlayerSession("ABCD", "Mario", AVATARS[3])

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val PlayerViewModel.form get() = (ui.value as PlayerUi.Join).form
    private val PlayerViewModel.playing get() = ui.value as PlayerUi.Playing
    private val PlayerViewModel.view get() = playing.view
    private val PlayerViewModel.question get() = view as RoomView.Question

    private fun lobby(code: String = "ABCD") =
        rooms.update(code) { FakeRooms.Room(host = "regia", state = RoomState(Phase.Lobby, 0, 5)) }

    private fun member() = rooms.update("ABCD") { it.copy(players = it.players + ("io" to Player("Mario", AVATARS[3], 1))) }

    private suspend fun ask(round: Int) = rooms.startQuestion("ABCD", round, 5, options)

    private suspend fun reveal(round: Int, correct: Int, scores: Map<String, Score> = emptyMap()) =
        rooms.publishReveal("ABCD", round, 5, options, Reveal(correct, "Luce", "Elisa"), scores)

    private fun TestScope.opened(code: String = ""): PlayerViewModel =
        PlayerViewModel(graph).also {
            it.open(code)
            runCurrent()
        }

    /** Già dentro la stanza ABCD. */
    private fun TestScope.inside(): PlayerViewModel {
        lobby()
        member()
        graph.store.write(SESSION_KEY, mario)
        return opened()
    }

    // ---- Entrare --------------------------------------------------------------------

    @Test
    fun `il modulo si apre subito e senza toccare la rete`() = scope.runTest {
        rooms.online.value = false
        val vm = opened()
        assertEquals("", vm.form.code)
        assertFalse(vm.form.given)
        assertFalse(vm.form.ready)
        assertTrue(vm.form.avatar in AVATARS)
        assertTrue(rooms.calls.isEmpty())
    }

    @Test
    fun `partita vicina e nome ricordato - un tocco per sceglierla, uno per entrare`() = scope.runTest {
        lobby()
        graph.store.write(SESSION_KEY, mario.copy(code = ""))
        val vm = opened()
        vm.choose("abcd")
        assertTrue(vm.form.given && vm.form.ready)
        assertEquals("ABCD", vm.form.code)
        assertEquals(AVATARS[3], vm.form.avatar)
        vm.join()
        assertTrue(vm.form.busy)
        runCurrent()
        assertEquals(RoomView.Lobby, vm.view)
        assertEquals("Mario", rooms.room("ABCD")?.players?.get("io")?.name)
        assertEquals(mario, graph.store.read<PlayerSession>(SESSION_KEY))
        assertEquals("ABCD", vm.address.value)
    }

    @Test
    fun `il codice di un link non si richiede, ma si puo cambiare`() = scope.runTest {
        val vm = opened("WXYZ")
        assertTrue(vm.form.given)
        assertEquals("WXYZ", vm.form.code)
        assertFalse("manca il nome", vm.form.ready)
        vm.changeCode()
        assertFalse(vm.form.given)
        assertEquals("", vm.form.code)
        vm.setCode("ab-c0d9")
        assertEquals("ABCD", vm.form.code)
        assertFalse("scritto a mano resta modificabile", vm.form.given)
        // Un QR che non è di una stanza non cambia nulla.
        vm.choose("x")
        assertEquals("ABCD", vm.form.code)
    }

    @Test
    fun `nome ripulito, vuoto non basta`() = scope.runTest {
        lobby()
        val vm = opened("ABCD")
        vm.setName("   ")
        vm.join()
        assertFalse(vm.form.busy)
        vm.setName("  Anna   Maria ")
        vm.setAvatar(AVATARS[0])
        vm.join()
        runCurrent()
        assertEquals(PlayerSession("ABCD", "Anna Maria", AVATARS[0]), vm.playing.session)
    }

    @Test
    fun `stanza inesistente - il codice torna modificabile`() = scope.runTest {
        val vm = opened("WXYZ")
        vm.setName("Mario")
        vm.join()
        runCurrent()
        assertEquals(JoinError.NotFound, vm.form.error)
        assertFalse(vm.form.given || vm.form.busy)
        assertEquals("WXYZ", vm.form.code)
        assertFalse("joinRoom" in rooms.calls)
        vm.setCode("WXY")
        assertNull(vm.form.error)
    }

    @Test
    fun `senza rete o con un rifiuto si resta sul modulo e si puo riprovare`() = scope.runTest {
        lobby()
        val vm = opened("ABCD")
        vm.setName("Mario")
        rooms.online.value = false
        vm.join()
        runCurrent()
        assertEquals(JoinError.Offline, vm.form.error)
        assertTrue("il codice era giusto", vm.form.given)
        rooms.online.value = true
        rooms.denied += "joinRoom"
        vm.join()
        runCurrent()
        assertEquals(JoinError.Refused, vm.form.error)
        assertNull(graph.store.read<PlayerSession>(SESSION_KEY))
        rooms.denied.clear()
        vm.join()
        runCurrent()
        assertEquals(RoomView.Lobby, vm.view)
    }

    @Test
    fun `mentre si entra il modulo e fermo`() = scope.runTest {
        lobby()
        val vm = opened("ABCD")
        vm.setName("Mario")
        vm.join()
        vm.setName("Luigi")
        vm.changeCode()
        vm.join()
        runCurrent()
        assertEquals("Mario", vm.playing.session.name)
        assertEquals(1, rooms.calls.count { it == "joinRoom" })
    }

    // ---- Riprendere -------------------------------------------------------------------

    @Test
    fun `dopo un riavvio si riprende la partita e la risposta gia data`() = scope.runTest {
        lobby()
        member()
        ask(0)
        rooms.sendAnswer("ABCD", "r0", "io", 2)
        graph.store.write(SESSION_KEY, mario)
        val vm = PlayerViewModel(graph)
        vm.open("")
        assertEquals(PlayerUi.Connecting, vm.ui.value)
        runCurrent()
        assertEquals(2, vm.question.picked)
        assertFalse(vm.pick(1))
        assertEquals("ABCD", vm.address.value)
        // La pagina aggiorna il suo indirizzo: non deve ricominciare.
        vm.open("ABCD")
        assertEquals(2, vm.question.picked)
    }

    @Test
    fun `il link di un'altra stanza vale piu della partita a meta`() = scope.runTest {
        lobby()
        member()
        lobby("WXYZ")
        graph.store.write(SESSION_KEY, mario)
        val vm = opened("WXYZ")
        assertEquals("WXYZ", vm.form.code)
        assertTrue(vm.form.given && vm.form.ready)
        assertEquals("finché non si entra altrove la partita resta", "ABCD", graph.store.read<PlayerSession>(SESSION_KEY)?.code)
    }

    @Test
    fun `entrando altrove si lascia la stanza di prima`() = scope.runTest {
        lobby()
        member()
        lobby("WXYZ")
        graph.store.write(SESSION_KEY, mario)
        val vm = opened("WXYZ")
        rooms.denied += "joinRoom"
        vm.join()
        runCurrent()
        assertTrue("finché non si è dentro si resta nell'altra", "io" in rooms.room("ABCD")!!.players)
        rooms.denied.clear()
        vm.join()
        runCurrent()
        assertEquals(RoomView.Lobby, vm.view)
        assertTrue("io" in rooms.room("WXYZ")!!.players)
        assertTrue(rooms.room("ABCD")!!.players.isEmpty())
    }

    @Test
    fun `stanza sparita o giocatore rimosso nel frattempo`() = scope.runTest {
        graph.store.write(SESSION_KEY, mario)
        assertEquals("", opened().form.code)
        assertEquals("ABCD", opened("ABCD").form.code)
        // La stanza c'è: basta un tocco per rientrare.
        lobby()
        val vm = opened()
        assertTrue(vm.form.given && vm.form.ready)
        assertEquals("ABCD", vm.form.code)
    }

    @Test
    fun `server irraggiungibile - la partita non si perde`() = scope.runTest {
        lobby()
        member()
        graph.store.write(SESSION_KEY, mario)
        rooms.online.value = false
        val vm = opened()
        assertEquals(PlayerUi.Unreachable, vm.ui.value)
        assertEquals(mario, graph.store.read<PlayerSession>(SESSION_KEY))
        rooms.online.value = true
        vm.resume()
        runCurrent()
        assertEquals(RoomView.Lobby, vm.view)

        rooms.online.value = false
        val other = opened()
        other.chooseAnother()
        assertEquals("", other.form.code)
        assertEquals("Mario", other.form.name)
    }

    // ---- Giocare ----------------------------------------------------------------------

    @Test
    fun `domanda, risposta, esito e classifica`() = scope.runTest {
        val vm = inside()
        assertEquals(RoomView.Lobby, vm.view)
        ask(0)
        runCurrent()
        assertEquals(options, vm.question.options)
        assertNull(vm.question.picked)
        assertTrue(vm.pick(0))
        assertFalse("una sola risposta", vm.pick(1))
        runCurrent()
        assertEquals(0, vm.question.picked)
        assertEquals(0, rooms.room("ABCD")?.answers?.get("r0")?.get("io")?.choice)
        reveal(0, correct = 0, mapOf("io" to Score(900, 900, true, 1)))
        runCurrent()
        assertEquals(Outcome.Correct, (vm.view as RoomView.Result).outcome)
        assertEquals(900, vm.playing.rank?.score?.score)

        ask(1)
        runCurrent()
        assertNull("la risposta del round prima non vale", vm.question.picked)
        vm.pick(3)
        runCurrent()
        reveal(1, correct = 2)
        runCurrent()
        assertEquals(Outcome.Wrong, (vm.view as RoomView.Result).outcome)

        ask(2)
        reveal(2, correct = 2)
        runCurrent()
        assertEquals(Outcome.Missed, (vm.view as RoomView.Result).outcome)
        rooms.publishFinal("ABCD", 4, 5)
        runCurrent()
        assertEquals(RoomView.Final, vm.view)
    }

    @Test
    fun `una risposta mai arrivata al server non e mai Esatto`() = scope.runTest {
        val vm = inside()
        ask(0)
        runCurrent()
        // Senza rete la scrittura resta in coda: si vede la scelta, ma l'esito lo dà il server.
        rooms.online.value = false
        assertTrue(vm.pick(0))
        runCurrent()
        assertEquals(0, vm.question.picked)
        rooms.online.value = true
        reveal(0, correct = 0)
        runCurrent()
        assertEquals(Outcome.Missed, (vm.view as RoomView.Result).outcome)
    }

    @Test
    fun `se la risposta viene rifiutata a domanda aperta si puo riprovare`() = scope.runTest {
        val vm = inside()
        ask(0)
        runCurrent()
        rooms.denied += "sendAnswer"
        vm.pick(0)
        runCurrent()
        assertNull(vm.question.picked)
        rooms.denied.clear()
        assertTrue(vm.pick(1))
        runCurrent()
        assertEquals(1, vm.question.picked)
    }

    @Test
    fun `nella rivincita il primo round non e gia risposto`() = scope.runTest {
        val vm = inside()
        ask(0)
        runCurrent()
        rooms.online.value = false
        vm.pick(0)
        runCurrent()
        rooms.online.value = true
        rooms.resetRoom("ABCD", 5)
        runCurrent()
        assertEquals(RoomView.Lobby, vm.view)
        ask(0)
        runCurrent()
        assertNull(vm.question.picked)

        // Anche se il telefono si perde la sala d'attesa fra le due partite.
        rooms.online.value = false
        vm.pick(0)
        runCurrent()
        rooms.online.value = true
        advanceTimeBy(5_000)
        rooms.resetRoom("ABCD", 5)
        ask(0)
        runCurrent()
        assertNull(vm.question.picked)
        assertTrue(vm.pick(2))
    }

    @Test
    fun `il tempo scorre sull'orologio del server`() = scope.runTest {
        rooms.serverAhead = 7_000
        val vm = inside()
        assertEquals(0f, vm.timeLeft(), 0f)
        ask(0)
        runCurrent()
        assertEquals(1f, vm.timeLeft(), .001f)
        advanceTimeBy(15_000)
        assertEquals(.5f, vm.timeLeft(), .001f)
        advanceTimeBy(60_000)
        assertEquals(0f, vm.timeLeft(), 0f)
    }

    @Test
    fun `l'avviso di connessione aspetta tre secondi`() = scope.runTest {
        val vm = inside()
        backgroundScope.launch { vm.lost.collect {} }
        runCurrent()
        rooms.online.value = false
        advanceTimeBy(2_900)
        assertFalse(vm.lost.value)
        advanceTimeBy(200)
        assertTrue(vm.lost.value)
        rooms.online.value = true
        runCurrent()
        assertFalse(vm.lost.value)
    }

    // ---- Uscire -----------------------------------------------------------------------

    @Test
    fun `uscendo si lascia la stanza e si ricorda il nome`() = scope.runTest {
        val vm = inside()
        vm.leave()
        runCurrent()
        assertTrue(rooms.room("ABCD")!!.players.isEmpty())
        assertEquals("", vm.form.code)
        assertEquals("Mario", vm.form.name)
        assertEquals("", vm.address.value)
        assertEquals(mario.copy(code = ""), graph.store.read<PlayerSession>(SESSION_KEY))
        // Inquadrando di nuovo lo stesso QR la stanza si riapre.
        vm.open("ABCD")
        assertTrue(vm.form.given && vm.form.ready)
    }

    @Test
    fun `rimosso dalla Regia - un tocco per tornare al modulo, uno per rientrare`() = scope.runTest {
        val vm = inside()
        rooms.kickPlayer("ABCD", "io")
        runCurrent()
        assertEquals(RoomView.Kicked, vm.view)
        vm.leave()
        runCurrent()
        assertFalse("leaveRoom" in rooms.calls)
        assertTrue(vm.form.given && vm.form.ready)
        vm.join()
        runCurrent()
        assertEquals(RoomView.Lobby, vm.view)
    }

    @Test
    fun `stanza chiusa`() = scope.runTest {
        val vm = inside()
        rooms.closeRoom("ABCD")
        runCurrent()
        assertEquals(RoomView.Closed, vm.view)
        vm.leave()
        assertEquals("", vm.form.code)
        assertFalse(vm.form.given)
        runCurrent()
        assertFalse("leaveRoom" in rooms.calls)
    }

    @Test
    fun `chiudere la pagina non fa uscire dalla partita`() = scope.runTest {
        val vm = inside()
        val owner = ViewModelStore().apply { put("vm", vm) }
        owner.clear()
        runCurrent()
        assertTrue("io" in rooms.room("ABCD")!!.players)
        assertEquals(RoomView.Lobby, opened().view)
    }

    @Test
    fun `una risposta altrui non conta`() = scope.runTest {
        val vm = inside()
        ask(0)
        rooms.update("ABCD") { it.copy(answers = mapOf("r0" to mapOf("altro" to Answer(1, 5)))) }
        runCurrent()
        assertNull(vm.question.picked)
    }
}
