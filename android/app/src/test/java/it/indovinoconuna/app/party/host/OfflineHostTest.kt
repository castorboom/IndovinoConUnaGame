package it.indovinoconuna.app.party.host

import it.indovinoconuna.app.core.catalog.TagIndex
import it.indovinoconuna.app.core.model.PartyMode
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Round
import it.indovinoconuna.app.core.party.AVATARS
import it.indovinoconuna.app.core.party.parseSnapshot
import it.indovinoconuna.app.core.stats.StatField
import it.indovinoconuna.app.testing.FakeGraph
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun person(id: String, score: Int = 0, delta: Int = 0) = OfflinePlayer(id, id.uppercase(), "🎤", score, delta)

@OptIn(ExperimentalCoroutinesApi::class)
class OfflineHostTest {
    private val two = OfflineSave(5, players = listOf(person("a"), person("b")))

    private class Setup(test: TestScope) {
        val scope = CoroutineScope(test.backgroundScope.coroutineContext + UnconfinedTestDispatcher(test.testScheduler))
        val graph = FakeGraph(test, scope)
        var exits = 0
        fun open(save: OfflineSave) = OfflineHost(graph, scope, save, MutableStateFlow(TagIndex.Empty)) { exits++ }
    }

    private fun TestScope.pass(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test
    fun `i punti non scendono mai sotto zero`() {
        assertEquals(0, two.adjusted("a", -1).players[0].score)
        assertEquals(1, two.adjusted("a", 1).players[0].score)
        assertEquals(0, two.adjusted("a", 1).players[1].score)
    }

    @Test
    fun `classifica con pari merito`() {
        val rows = offlineRanking(listOf(person("a", 1), person("b", 4), person("c", 4), person("d")))
        assertEquals(listOf("b" to 1, "c" to 1, "a" to 3, "d" to 4), rows.map { it.id to it.position })
    }

    @Test
    fun `avatar diversi finche ce ne sono`() {
        var taken = emptyList<OfflinePlayer>()
        repeat(AVATARS.size) { taken = taken + newOfflinePlayer("x", taken) }
        assertEquals(AVATARS.toSet(), taken.map { it.avatar }.toSet())
        assertTrue(newOfflinePlayer("x", taken).avatar in AVATARS)
    }

    @Test
    fun `una partita intera senza toccare Firebase`() = runTest {
        val s = Setup(this)
        val audio = s.graph.hostAudio
        val host = s.open(two)
        pass(500)
        host.start()
        pass(500)
        assertEquals(Phase.Question, host.ui.value.save.phase)
        assertEquals(listOf(host.ui.value.save.round!!.track.previewUrl), audio.preloaded)

        host.toggleListen()
        assertEquals(1, audio.state.value?.limit)
        pass(500)
        host.toggleListen()
        assertEquals(false, audio.state.value?.playing)
        host.extend()
        assertEquals(2, audio.state.value?.limit)
        assertEquals(1, host.ui.value.save.step)
        pass(500)

        host.reveal("b")
        host.reveal("a")
        assertEquals(Phase.Reveal, host.ui.value.save.phase)
        assertEquals(30, audio.state.value?.limit)
        assertEquals(listOf(0, 5), host.ui.value.save.players.map { it.score })
        assertEquals(listOf(0, 5), host.ui.value.save.players.map { it.delta })

        repeat(4) {
            pass(500)
            host.next()
            assertEquals(0, host.ui.value.save.step)
            pass(500)
            host.reveal(null)
        }
        pass(500)
        host.next()
        assertEquals(Phase.Final, host.ui.value.save.phase)
        assertEquals(listOf(listOf(StatField.pp, StatField.pg)) + List(4) { listOf(StatField.pp) }, s.graph.stats.recorded.map { it.second })

        pass(500)
        host.again()
        pass(500)
        val save = host.ui.value.save
        assertEquals(Phase.Lobby, save.phase)
        assertEquals(listOf("a" to 0, "b" to 0), save.players.map { it.id to it.score })
        assertEquals(5, save.rounds.size)
        host.close()
        assertNull(s.graph.store.offlineSave())
        assertEquals(1, s.exits)
        assertEquals(emptyList<String>(), s.graph.rooms.calls)
    }

    @Test
    fun `all'ultimo ascolto non si allunga oltre`() = runTest {
        val s = Setup(this)
        val host = s.open(two)
        pass(500)
        host.start()
        pass(500)
        repeat(9) {
            host.extend()
            pass(500)
        }
        assertEquals(5, host.ui.value.save.step)
        assertEquals(30, s.graph.hostAudio.state.value?.limit)
        assertTrue(host.ui.value.save.lastStep)
    }

    @Test
    fun `doppio OK allunga di un solo passo e non ferma l'ascolto appena partito`() = runTest {
        val s = Setup(this)
        val audio = s.graph.hostAudio
        val host = s.open(two)
        pass(500)
        host.start()
        pass(500)
        host.toggleListen()
        host.toggleListen()
        assertEquals(true, audio.state.value?.playing)
        pass(500)
        host.extend()
        host.extend()
        assertEquals(1, host.ui.value.save.step)
        pass(500)
        host.toggleListen()
        assertEquals(false, audio.state.value?.playing)
    }

    @Test
    fun `rivelata la canzone, play e pausa la fermano e la fanno ripartire`() = runTest {
        val s = Setup(this)
        val audio = s.graph.hostAudio
        val host = s.open(two)
        pass(500)
        host.start()
        pass(500)
        host.reveal(null)
        pass(500)
        host.toggleListen()
        assertEquals(false, audio.state.value?.playing)
        host.toggleListen()
        assertEquals(true, audio.state.value?.playing)
        assertEquals(30, audio.state.value?.limit)
    }

    @Test
    fun `chiusa la pagina della musica, un OK di troppo non azzera la classifica`() = runTest {
        val s = Setup(this)
        val round = Round(testTrack(1, "Elisa", "Luce"), List(4) { "x" }, 0)
        val host = s.open(two.copy(total = 1, rounds = listOf(round), phase = Phase.Final))
        pass(500)
        host.settle()
        host.again()
        assertEquals(Phase.Final, host.ui.value.save.phase)
        pass(500)
        host.again()
        assertEquals(Phase.Lobby, host.ui.value.save.phase)
    }

    @Test
    fun `con uno Schermo collegato resta aperto un ascolto sulla stanza`() = runTest {
        val s = Setup(this)
        val host = s.open(two)
        pass(500)
        assertEquals(0, s.graph.rooms.rooms.subscriptionCount.value)
        host.createCode()
        pass(60_000)
        assertEquals(1, s.graph.rooms.rooms.subscriptionCount.value)
        host.close()
        pass(1)
        assertEquals(0, s.graph.rooms.rooms.subscriptionCount.value)
    }

    @Test
    fun `la risposta torna nascosta a ogni round`() = runTest {
        val s = Setup(this)
        val host = s.open(two)
        pass(500)
        host.start()
        assertFalse(host.ui.value.showAnswer)
        host.showAnswer(true)
        pass(500)
        host.reveal(null)
        pass(500)
        host.next()
        assertFalse(host.ui.value.showAnswer)
    }

    @Test
    fun `la stanza nasce solo col codice e lo Schermo non conosce la canzone`() = runTest {
        val s = Setup(this)
        val rooms = s.graph.rooms
        val host = s.open(two)
        pass(500)
        host.start()
        pass(500)
        assertEquals(emptyList<String>(), rooms.screens)
        host.createCode()
        pass(1)
        assertEquals("ABCD", host.ui.value.save.code)
        val snap = parseSnapshot(rooms.screens.last())!!
        assertEquals(PartyMode.Offline, snap.mode)
        assertEquals(0, snap.step)
        assertNull(snap.reveal)
        val title = host.ui.value.save.round!!.track.title
        assertTrue(rooms.screens.none { title in it })
        host.reveal("a")
        pass(1)
        assertEquals(title, parseSnapshot(rooms.screens.last())!!.reveal?.title)
        assertEquals("A", parseSnapshot(rooms.screens.last())!!.reveal?.winner)
        host.close()
        pass(1)
        assertNull(rooms.room("ABCD"))
    }

    @Test
    fun `codice non creato senza rete`() = runTest {
        val s = Setup(this)
        s.graph.rooms.online.value = false
        val host = s.open(two)
        host.createCode()
        pass(1)
        assertNull(host.ui.value.save.code)
        assertFalse(host.ui.value.codeBusy)
        assertEquals(
            "Non riesco a creare il codice: serve la connessione al server di gioco.",
            host.ui.value.codeError,
        )
    }

    @Test
    fun `riaprendo senza rete lo Schermo si riaggancia quando torna`() = runTest {
        val s = Setup(this)
        val rooms = s.graph.rooms
        rooms.online.value = false
        s.open(two.copy(code = "ABCD"))
        pass(5_000)
        assertEquals(0, rooms.screens.size)
        rooms.online.value = true
        pass(10_000)
        assertEquals("ABCD", parseSnapshot(rooms.screens.last())!!.code)
    }
}
