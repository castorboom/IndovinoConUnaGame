package it.indovinoconuna.app.party.host

import it.indovinoconuna.app.core.catalog.CatalogErrorKind
import it.indovinoconuna.app.core.catalog.CatalogException
import it.indovinoconuna.app.core.catalog.TagIndex
import it.indovinoconuna.app.core.model.Answer
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Player
import it.indovinoconuna.app.core.model.RoomState
import it.indovinoconuna.app.core.model.Round
import it.indovinoconuna.app.core.model.Score
import it.indovinoconuna.app.core.party.parseSnapshot
import it.indovinoconuna.app.core.stats.StatField
import it.indovinoconuna.app.testing.FakeGraph
import it.indovinoconuna.app.testing.FakeRooms
import it.indovinoconuna.app.testing.testTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val CODE = "ABCD"

@OptIn(ExperimentalCoroutinesApi::class)
class OnlineHostTest {
    /** Come Dispatchers.Main.immediate: le coroutine partono subito. */
    private class Setup(test: TestScope) {
        val scope = CoroutineScope(test.backgroundScope.coroutineContext + UnconfinedTestDispatcher(test.testScheduler))
        val graph = FakeGraph(test, scope)
        val rooms = graph.rooms
        var exits = 0

        fun open(save: OnlineSave = OnlineSave(CODE, 5), resumed: Boolean = false, uid: String = "io"): OnlineHost {
            if (rooms.room(CODE) == null) rooms.rooms.value = mapOf(CODE to FakeRooms.Room(uid, RoomState(Phase.Lobby, 0, 5)))
            return OnlineHost(graph, scope, uid, save, MutableStateFlow(TagIndex.Empty), resumed) { exits++ }
        }

        fun join(vararg names: String) = names.forEach { name ->
            rooms.update(CODE) { it.copy(players = it.players + (name to Player(name, "🎤", graph.now()))) }
        }

        fun answer(name: String, choice: Int, round: Int = 0) = rooms.update(CODE) {
            val all = it.answers["r$round"].orEmpty() + (name to Answer(choice, graph.now()))
            it.copy(answers = it.answers + ("r$round" to all))
        }

        fun calls(name: String) = rooms.calls.count { it == name }
    }

    private fun TestScope.setup() = Setup(this)

    private fun TestScope.pass(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    /** Regia con i giocatori dati, appena entrata nella prima domanda. */
    private fun TestScope.playing(s: Setup, vararg names: String, plays: Boolean = false): OnlineHost {
        val host = s.open(OnlineSave(CODE, 5, plays = plays))
        s.join(*names)
        pass(500)
        host.start()
        pass(500)
        assertEquals(Phase.Question, host.ui.value.save.phase)
        return host
    }

    @Test
    fun `si comincia solo con le canzoni e almeno un giocatore`() = runTest {
        val s = setup()
        val host = s.open()
        pass(500)
        assertEquals(5, host.ui.value.save.rounds.size)
        host.start()
        assertEquals(Phase.Lobby, host.ui.value.save.phase)
        s.join("anna")
        host.start()
        assertEquals(Phase.Question, host.ui.value.save.phase)
        assertEquals("r0", s.rooms.room(CODE)?.state?.roundId)
        assertEquals(30, s.graph.hostAudio.state.value?.limit)
    }

    @Test
    fun `con l'autoplay si va avanti da soli, ma solo a schermata visibile`() = runTest {
        val s = setup()
        val host = playing(s, "anna")
        host.onForeground()
        host.setAutoplay(true)
        host.revealNow()
        assertEquals(5, host.ui.value.countdown)
        pass(4_900)
        assertEquals(Phase.Reveal, host.ui.value.save.phase)
        pass(200)
        assertEquals(Phase.Question, host.ui.value.save.phase)
        assertEquals(1, host.ui.value.save.index)
        assertNull(host.ui.value.countdown)

        pass(500)
        host.revealNow()
        pass(2_000)
        host.onBackground()
        pass(20_000)
        assertEquals(1, host.ui.value.save.index)
        host.onForeground()
        pass(5_100)
        assertEquals(2, host.ui.value.save.index)

        pass(500)
        host.revealNow()
        pass(2_000)
        host.setAutoplay(false)
        pass(20_000)
        assertEquals(Phase.Reveal, host.ui.value.save.phase)
        assertEquals(2, host.ui.value.save.index)
    }

    @Test
    fun `tempo scaduto e bottone insieme danno una sola rivelazione`() = runTest {
        val s = setup()
        val host = playing(s, "anna", "luca")
        s.answer("anna", host.ui.value.save.round!!.correct)
        pass(29_000)
        assertEquals(Phase.Question, host.ui.value.save.phase)
        pass(1_000)
        assertEquals(Phase.Reveal, host.ui.value.save.phase)
        host.revealNow()
        pass(5_000)
        assertEquals(1, s.calls("publishReveal"))
        assertEquals(listOf(listOf(StatField.pp, StatField.pg)), s.graph.stats.recorded.map { it.second })
        // Risposta dopo mezzo secondo: 1000 - 900 * 0,5/30.
        assertEquals(985, host.ui.value.save.scores["anna"]?.score)
        assertEquals(0, host.ui.value.save.scores["luca"]?.score)
        assertEquals(host.ui.value.save.scores, s.rooms.room(CODE)?.scores)
    }

    @Test
    fun `quando hanno risposto tutti si rivela dopo 800 ms, ma chi entra ferma l'attesa`() = runTest {
        val s = setup()
        val host = playing(s, "anna")
        s.answer("anna", 0)
        pass(700)
        s.join("luca")
        pass(5_000)
        assertEquals(Phase.Question, host.ui.value.save.phase)
        s.answer("luca", 1)
        pass(799)
        assertEquals(Phase.Question, host.ui.value.save.phase)
        pass(2)
        assertEquals(Phase.Reveal, host.ui.value.save.phase)
        assertEquals(1, s.calls("publishReveal"))
    }

    @Test
    fun `lo Schermo conosce la risposta solo dalla rivelazione`() = runTest {
        val s = setup()
        val host = playing(s, "anna")
        pass(3_000)
        val before = s.rooms.screens.toList()
        assertTrue(before.isNotEmpty())
        assertTrue(before.all { parseSnapshot(it)!!.reveal == null && "correct" !in it })
        val asked = parseSnapshot(before.last())!!
        assertEquals(Phase.Question, asked.phase)
        assertEquals(host.ui.value.save.round!!.options, asked.options)
        assertEquals(0, asked.answered)
        host.revealNow()
        pass(1)
        val shown = parseSnapshot(s.rooms.screens.last())!!
        assertEquals(host.ui.value.save.round!!.correct, shown.reveal?.correct)
    }

    @Test
    fun `l'istantanea non si ripubblica col passare del tempo`() = runTest {
        val s = setup()
        playing(s, "anna")
        val count = s.rooms.screens.size
        pass(10_000)
        assertEquals(count, s.rooms.screens.size)
    }

    @Test
    fun `una doppia pressione non attraversa due fasi`() = runTest {
        val s = setup()
        val host = playing(s, "io", "anna", plays = true)
        host.revealNow()
        host.next()
        assertEquals(Phase.Reveal, host.ui.value.save.phase)
        pass(400)
        host.next()
        host.pick(0)
        assertEquals(1, host.ui.value.save.index)
        assertNull(host.ui.value.save.choice)
        pass(400)
        host.pick(0)
        assertEquals(0, host.ui.value.save.choice)
    }

    @Test
    fun `l'host che gioca risponde una volta sola, anche dopo aver riaperto l'app`() = runTest {
        val s = setup()
        val host = playing(s, "io", "anna", plays = true)
        host.pick(2)
        host.pick(1)
        assertEquals(1, s.calls("sendAnswer"))
        assertEquals(2, s.rooms.room(CODE)?.answers?.get("r0")?.get("io")?.choice)
        host.release()
        val again = s.open(s.graph.store.onlineSave()!!, resumed = true)
        pass(500)
        again.pick(1)
        assertEquals(1, s.calls("sendAnswer"))
        assertEquals(2, again.ui.value.picked("io"))
    }

    @Test
    fun `chi non gioca non puo rispondere`() = runTest {
        val s = setup()
        val host = playing(s, "anna")
        host.pick(0)
        assertEquals(0, s.calls("sendAnswer"))
    }

    @Test
    fun `senza rete la partita va avanti e dopo 3 secondi avvisa`() = runTest {
        val s = setup()
        val host = playing(s, "anna")
        s.rooms.online.value = false
        pass(2_900)
        assertFalse(host.lost.value)
        pass(200)
        assertTrue(host.lost.value)
        host.revealNow()
        assertEquals(Phase.Reveal, host.ui.value.save.phase)
        s.rooms.online.value = true
        pass(1)
        assertFalse(host.lost.value)
    }

    @Test
    fun `una scrittura rifiutata si vede`() = runTest {
        val s = setup()
        val host = playing(s, "anna")
        s.rooms.denied += "publishReveal"
        host.revealNow()
        pass(1)
        assertEquals(LOST, host.ui.value.error)
    }

    @Test
    fun `riaprendo a tempo scaduto contano le risposte gia date`() = runTest {
        val s = setup()
        val host = playing(s, "anna", "luca")
        s.answer("anna", host.ui.value.save.round!!.correct)
        host.release()
        pass(40_000)
        val again = s.open(s.graph.store.onlineSave()!!, resumed = true)
        pass(300)
        assertEquals(Phase.Reveal, again.ui.value.save.phase)
        assertEquals(985, again.ui.value.save.scores["anna"]?.score)
    }

    @Test
    fun `riaprendo si ripete l'ultima scrittura mai arrivata`() = runTest {
        val s = setup()
        val host = playing(s, "anna")
        s.rooms.online.value = false
        host.revealNow()
        host.release()
        s.rooms.online.value = true
        assertEquals(Phase.Question, s.rooms.room(CODE)?.state?.phase)
        s.open(s.graph.store.onlineSave()!!, resumed = true)
        pass(1)
        assertEquals(Phase.Reveal, s.rooms.room(CODE)?.state?.phase)
    }

    @Test
    fun `rivincita nella stessa stanza con gli stessi giocatori`() = runTest {
        val s = setup()
        val host = playing(s, "anna")
        repeat(5) {
            host.revealNow()
            pass(500)
            host.next()
            pass(500)
        }
        assertEquals(Phase.Final, host.ui.value.save.phase)
        assertEquals(Phase.Final, s.rooms.room(CODE)?.state?.phase)
        assertEquals(false, s.graph.hostAudio.state.value?.playing)
        host.setNext(NextGame(10, emptyList()))
        host.again()
        pass(500)
        val save = host.ui.value.save
        assertEquals(Phase.Lobby, save.phase)
        assertEquals(CODE, save.code)
        assertEquals(10, save.rounds.size)
        assertTrue(save.scores.isEmpty())
        assertEquals(setOf("anna"), host.ui.value.players?.keys)
        assertEquals(RoomState(Phase.Lobby, 0, 10), s.rooms.room(CODE)?.state)
    }

    @Test
    fun `chiusa la pagina della musica, un OK di troppo non azzera la classifica`() = runTest {
        val s = setup()
        val round = Round(testTrack(1, "Elisa", "Luce"), List(4) { "x" }, 0)
        val host = s.open(OnlineSave(CODE, 1, listOf(round), phase = Phase.Final, scores = mapOf("anna" to Score(900))))
        pass(500)
        host.settle()
        host.again()
        assertEquals(Phase.Final, host.ui.value.save.phase)
        pass(500)
        host.again()
        assertEquals(Phase.Lobby, host.ui.value.save.phase)
    }

    @Test
    fun `play e pausa del telecomando non toccano il tempo del round`() = runTest {
        val s = setup()
        val host = s.open()
        host.toggleAudio()
        assertNull(s.graph.hostAudio.state.value)
        host.release()
        val playing = playing(s, "anna")
        playing.toggleAudio()
        assertEquals(false, s.graph.hostAudio.state.value?.playing)
        val before = playing.elapsedSeconds()
        pass(2_000)
        playing.toggleAudio()
        assertEquals(true, s.graph.hostAudio.state.value?.playing)
        assertEquals(before + 2, playing.elapsedSeconds(), .01f)
    }

    @Test
    fun `errore del catalogo e nuovo tentativo`() = runTest {
        val s = setup()
        s.graph.catalog.failure = CatalogException(CatalogErrorKind.Rate)
        val host = s.open()
        assertEquals(
            "Il catalogo musicale ha ricevuto troppe richieste: attendi un minuto e riprova.",
            host.ui.value.playlist.error,
        )
        s.graph.catalog.failure = null
        host.retryPlaylist()
        assertNull(host.ui.value.playlist.error)
        assertEquals(5, host.ui.value.save.rounds.size)
    }

    @Test
    fun `chiudere toglie la stanza e il salvataggio e non pubblica piu nulla`() = runTest {
        val s = setup()
        val host = playing(s, "anna")
        assertNotNull(s.graph.store.onlineSave())
        val count = s.rooms.screens.size
        host.close()
        pass(1_000)
        assertNull(s.rooms.room(CODE))
        assertNull(s.graph.store.onlineSave())
        assertEquals(count, s.rooms.screens.size)
        assertTrue(s.graph.hostAudio.released)
        assertEquals(1, s.exits)
    }

    @Test
    fun `l'audio dallo Schermo resta scelto e continua in background`() = runTest {
        val s = setup()
        val host = playing(s, "anna")
        host.setScreenAudio(true)
        assertFalse(s.graph.hostAudio.localAudio)
        host.onBackground()
        assertEquals(true, s.graph.hostAudio.state.value?.playing)
        assertTrue(parseSnapshot(s.rooms.screens.last())!!.screenAudio)
        host.setScreenAudio(false)
        host.onBackground()
        assertEquals(false, s.graph.hostAudio.state.value?.playing)
        host.setScreenAudio(true)
        host.release()
        assertTrue(s.open(resumed = true).ui.value.screenAudio)
    }
}
