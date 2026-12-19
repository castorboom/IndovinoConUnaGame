package it.indovinoconuna.app.party.host

import it.indovinoconuna.app.core.catalog.GameTag
import it.indovinoconuna.app.core.catalog.TagIndex
import it.indovinoconuna.app.core.model.PartyMode
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.RoomState
import it.indovinoconuna.app.core.storage.write
import it.indovinoconuna.app.testing.FakeGraph
import it.indovinoconuna.app.testing.FakeRooms
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HostViewModelTest {
    private val online = OnlineSave("ABCD", 5)
    private val offline = OfflineSave(5, players = listOf(OfflinePlayer("a", "Anna", "🎤", 3)))

    private class Setup(private val test: TestScope) {
        val scope = CoroutineScope(test.backgroundScope.coroutineContext + UnconfinedTestDispatcher(test.testScheduler))
        val graph = FakeGraph(test, scope)

        /** Passato il momento in cui un OK di troppo si ignora. */
        fun pause() = test.advanceTimeBy(500)
        fun model() = HostViewModel(graph, scope).also { pause() }
        fun HostViewModel.choose(mode: PartyMode) {
            setMode(mode)
            pause()
        }
        fun room(host: String) {
            graph.rooms.rooms.value = mapOf("ABCD" to FakeRooms.Room(host, RoomState(Phase.Lobby, 0, 5)))
        }
    }

    @Test
    fun `riprende la stanza se e ancora nostra`() = runTest {
        val s = Setup(this)
        s.room("io")
        s.graph.store.write(ONLINE_KEY, online)
        val stage = s.model().stage.value as HostStage.Online
        assertEquals("ABCD", stage.host.ui.value.save.code)
    }

    @Test
    fun `il salvataggio si cancella solo se la stanza e di un altro`() = runTest {
        val s = Setup(this)
        s.room("altro")
        s.graph.store.write(ONLINE_KEY, online)
        assertEquals(HostStage.Setup("io"), s.model().stage.value)
        assertNull(s.graph.store.onlineSave())
    }

    @Test
    fun `server irraggiungibile, il salvataggio resta e si puo riprovare`() = runTest {
        val s = Setup(this)
        s.room("io")
        s.graph.store.write(ONLINE_KEY, online)
        s.graph.rooms.online.value = false
        val model = s.model()
        assertEquals(HostStage.Unreachable, model.stage.value)
        assertNotNull(s.graph.store.onlineSave())
        model.playInPerson()
        assertEquals(HostStage.Setup(null), model.stage.value)
        assertEquals(PartyMode.Offline, model.form.value.mode)
        s.graph.rooms.online.value = true
        model.connect()
        assertTrue(model.stage.value is HostStage.Online)
    }

    @Test
    fun `la partita in presenza riprende senza aspettare il server`() = runTest {
        val s = Setup(this)
        s.graph.store.write(OFFLINE_KEY, offline)
        assertTrue(s.model().stage.value is HostStage.Offline)
        assertEquals(emptyList<String>(), s.graph.rooms.calls)
    }

    @Test
    fun `senza Firebase si gioca in presenza`() = runTest {
        val s = Setup(this)
        s.graph.rooms.configured = false
        val model = s.model()
        assertEquals(HostStage.Setup(null), model.stage.value)
        with(s) { model.choose(PartyMode.Offline) }
        model.createOffline()
        assertEquals(HostStage.Setup(null), model.stage.value)
        model.edit { it.copy(players = offline.players) }
        model.createOffline()
        assertTrue(model.stage.value is HostStage.Offline)
        assertEquals(emptyList<String>(), s.graph.rooms.calls)
    }

    @Test
    fun `l'host col nome entra anche come giocatore`() = runTest {
        val s = Setup(this)
        val model = s.model()
        with(s) { model.choose(PartyMode.Online) }
        model.edit { it.copy(name = "  Lo\u200Bris ") }
        model.createOnline()
        val host = (model.stage.value as HostStage.Online).host
        assertTrue(host.ui.value.save.plays)
        assertEquals("Lo ris", s.graph.rooms.room("ABCD")?.players?.get("io")?.name)
        assertEquals(10, host.ui.value.save.total)
        assertNotNull(s.graph.store.onlineSave())
    }

    @Test
    fun `doppio OK sulla modalita non crea la stanza`() = runTest {
        val s = Setup(this)
        val model = s.model()
        model.setMode(PartyMode.Online)
        model.createOnline()
        assertTrue(model.stage.value is HostStage.Setup)
        assertEquals(0, s.graph.rooms.calls.count { it == "createRoom" })
        s.pause()
        model.createOnline()
        // E chiusa la stanza, il secondo OK non riapre subito il modulo.
        (model.stage.value as HostStage.Online).host.close()
        model.setMode(PartyMode.Online)
        assertNull(model.form.value.mode)
        s.pause()
        model.setMode(PartyMode.Offline)
        model.edit { it.copy(players = offline.players) }
        model.createOffline()
        assertTrue(model.stage.value is HostStage.Setup)
    }

    @Test
    fun `se l'host non riesce a entrare la stanza appena creata si chiude`() = runTest {
        val s = Setup(this)
        s.graph.rooms.denied += "joinRoom"
        val model = s.model()
        with(s) { model.choose(PartyMode.Online) }
        model.edit { it.copy(name = "Loris") }
        model.createOnline()
        assertTrue(model.stage.value is HostStage.Setup)
        assertEquals("Non riesco a creare la stanza. Riprova tra poco.", model.form.value.error)
        assertFalse(model.form.value.busy)
        assertNull(s.graph.rooms.room("ABCD"))
        assertNull(s.graph.store.onlineSave())
    }

    @Test
    fun `chiusa la stanza si torna alla scelta`() = runTest {
        val s = Setup(this)
        val model = s.model()
        with(s) { model.choose(PartyMode.Online) }
        model.createOnline()
        (model.stage.value as HostStage.Online).host.close()
        assertEquals(HostStage.Setup("io"), model.stage.value)
        assertEquals(SetupForm(), model.form.value)
    }

    @Test
    fun `un salvataggio incoerente vale come assente`() = runTest {
        val s = Setup(this)
        s.graph.store.write(OFFLINE_KEY, offline.copy(phase = Phase.Question))
        s.graph.store.write(ONLINE_KEY, online.copy(code = "ab"))
        assertNull(s.graph.store.offlineSave())
        assertNull(s.graph.store.onlineSave())
    }

    @Test
    fun `gli album limitano le canzoni`() {
        val index = TagIndex(listOf(GameTag("rock", 7, null, null, emptyList())), 40, emptyList()) { 7 }
        val all = musicChoice(SetupForm(rounds = 15), index, listOf("sparito"))
        assertEquals(emptyList<String>(), all.tags)
        assertEquals(15, all.rounds)
        val rock = musicChoice(SetupForm(rounds = 15), index, listOf("rock"))
        assertEquals(listOf("rock"), rock.tags)
        assertEquals(5, rock.rounds)
        assertTrue(rock.ready)
        assertFalse(musicChoice(SetupForm(), null, emptyList()).ready)
        assertEquals("5 canzoni · Rock", nextSummary(index, NextGame(10, listOf("rock"))))
    }
}
