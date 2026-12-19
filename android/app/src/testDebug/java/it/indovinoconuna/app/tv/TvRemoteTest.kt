package it.indovinoconuna.app.tv

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import android.view.KeyEvent.KEYCODE_ENTER
import android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
import it.indovinoconuna.app.core.audio.Music
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.home.HomeScreen
import it.indovinoconuna.app.nav.Route
import it.indovinoconuna.app.party.host.HostScreen
import it.indovinoconuna.app.party.host.offlineSave
import it.indovinoconuna.app.party.host.onlineSave
import it.indovinoconuna.app.party.screen.ReceiverScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Le pagine guidate solo con frecce, OK e Indietro, come dal divano. */
class TvRemoteTest : TvTest() {
    private fun assertFocus(start: String) {
        val now = focused()
        assertTrue("fuoco su «$now», atteso «$start»", now?.startsWith(start) == true)
    }

    private fun host() = show { HostScreen(nav) }

    @Test
    fun `dalla Home si arriva ovunque`() {
        show { HomeScreen(nav) }
        assertFocus("Schermo")
        press(KEYCODE_DPAD_RIGHT)
        assertFocus("Ospita una partita")
        ok()
        assertEquals(listOf<Any>(Route.PartyHost), nav.visited)
        press(KEYCODE_DPAD_DOWN)
        press(KEYCODE_DPAD_LEFT)
        assertFocus("Informazioni")
        ok()
        assertFocus("Chiudi")
        press(KEYCODE_BACK)
        assertFocus("Informazioni")
    }

    @Test
    fun `il codice si scrive con le frecce e un OK di troppo non annulla`() {
        graph.rooms.update("AABB") { it.copy(host = "regia") }
        show { ReceiverScreen("", nav) }
        assertFocus("A")
        ok(2)
        press(KEYCODE_DPAD_RIGHT)
        ok()
        doubleOk()
        assertTrue(labels().any { it == "In attesa della Regia…" })
        assertFocus("Cambia codice")
        ok()
        assertFocus("A")
    }

    @Test
    fun `doppio OK su Online apre il modulo e basta`() {
        graph.catalog.index = sceneTags
        host()
        assertFocus("Online")
        doubleOk()
        assertFocus("Crea la stanza")
        assertTrue("createRoom" !in graph.rooms.calls)
        press(KEYCODE_BACK)
        assertFocus("Online")
    }

    @Test
    fun `un numero di canzoni a piacere col telecomando`() {
        host()
        assertFocus("Online")
        ok()
        repeat(6) { if (focused()?.endsWith("canzoni") != true) press(KEYCODE_DPAD_UP) }
        assertFocus("10 canzoni")
        press(KEYCODE_DPAD_RIGHT, 3)
        assertFocus("Altro numero di canzoni")
        ok()
        assertFocus("+1")
        ok(2)
        press(KEYCODE_DPAD_RIGHT)
        assertFocus("+5")
        ok()
        press(KEYCODE_DPAD_DOWN)
        assertFocus("Fatto")
        ok()
        assertFocus("Altro numero: 17 canzoni")
    }

    @Test
    fun `una partita online intera col telecomando`() {
        graph.online(Phase.Lobby, 3)
        host()
        assertFocus("Inizia la partita")
        // I comandi del touch qui non ci sono: la musica si spegne col tasto play/pausa.
        assertTrue(labels().none { "musica di sottofondo" in it || it == "Collega uno Schermo" })
        assertEquals(Music.Waiting, graph.music)
        press(KEYCODE_MEDIA_PLAY_PAUSE)
        assertNull(graph.music)
        press(KEYCODE_MEDIA_PLAY_PAUSE)
        assertEquals(Music.Waiting, graph.music)
        doubleOk()
        assertFocus("Rivela subito")
        assertNull(graph.music)
        repeat(sceneRounds.size) { i ->
            assertEquals(i, graph.store.onlineSave()?.index)
            doubleOk()
            assertFocus(if (i == sceneRounds.lastIndex) "Classifica finale" else "Prossima canzone")
            doubleOk()
        }
        assertFocus("Gioca ancora")
        assertEquals(Music.Final, graph.music)
        press(KEYCODE_DPAD_LEFT, 2)
        assertFocus("Musica e canzoni")
        doubleOk()
        assertFocus("Fatto")
        doubleOk()
        assertFocus("Gioca ancora")
        assertEquals(Phase.Final, graph.store.onlineSave()?.phase)
        ok()
        assertFocus("Inizia la partita")
        assertTrue(labels().none { it == "Chiudi" })
        // La prima pressione avvisa e scade da sola; due di fila chiedono conferma.
        press(KEYCODE_BACK)
        val hint = { labels().any { it == "Premi ancora Indietro per chiudere" } }
        assertTrue(hint())
        // Le attese dentro Compose seguono l'orologio vero, non quello simulato.
        val limit = System.nanoTime() + 10_000_000_000
        while (hint() && System.nanoTime() < limit) {
            Thread.sleep(20)
            pass(16)
        }
        assertFalse(hint())
        press(KEYCODE_BACK, 2)
        assertFocus("Annulla")
        press(KEYCODE_DPAD_RIGHT)
        ok()
        assertNull(graph.rooms.room("KWM8"))
        assertFocus("Online")
    }

    @Test
    fun `chi ospita e gioca risponde dalla carta A e il fuoco non si perde`() {
        graph.online(Phase.Question, 3, plays = true)
        host()
        assertFocus("A |")
        ok()
        assertEquals(0, graph.store.onlineSave()?.choice)
        assertFocus("A |")
        press(KEYCODE_DPAD_DOWN, 2)
        assertFocus("Rivela subito")
    }

    @Test
    fun `se un giocatore esce il fuoco passa al vicino`() {
        graph.online(Phase.Lobby, 3)
        host()
        press(KEYCODE_DPAD_UP)
        val chip = focused()
        assertTrue("$chip", chip?.startsWith("Rimuovi ") == true)
        val uid = graph.rooms.room("KWM8")!!.players.entries.first { "Rimuovi ${it.value.name}" == chip }.key
        graph.rooms.update("KWM8") { it.copy(players = it.players - uid) }
        pass(500)
        assertTrue("${focused()}", focused()?.startsWith("Rimuovi ") == true)
        ok()
        assertEquals(1, graph.rooms.room("KWM8")!!.players.size)
        assertTrue("${focused()}", focused()?.startsWith("Rimuovi ") == true)
        graph.rooms.update("KWM8") { it.copy(players = emptyMap()) }
        pass(500)
        assertFocus("Inizia la partita")
    }

    @Test
    fun `in presenza si ascolta, si rivela e si corregge`() {
        graph.offline(Phase.Question, 4, step = 0)
        host()
        assertFocus("Fai ascoltare 1 s")
        doubleOk()
        assertFocus("Ferma")
        assertEquals(true, graph.hostAudio.state.value?.playing)
        press(KEYCODE_DPAD_RIGHT)
        doubleOk()
        assertEquals(1, graph.store.offlineSave()?.step)
        assertTrue(press(KEYCODE_MEDIA_PLAY_PAUSE))
        assertEquals(false, graph.hostAudio.state.value?.playing)
        assertTrue(labels().none { "La terra dei cachi" in it })
        press(KEYCODE_DPAD_RIGHT)
        ok()
        assertEquals(Phase.Reveal, graph.store.offlineSave()?.phase)
        assertFocus("Prossima canzone")
        press(KEYCODE_DPAD_RIGHT)
        assertTrue("${focused()}", focused()?.contains("un punto a ") == true)
    }

    @Test
    fun `arriva il catalogo mentre si scrive il nome`() {
        val index = graph.catalog.hold()
        host()
        press(KEYCODE_DPAD_DOWN)
        ok()
        assertFocus("Nome del giocatore o della squadra")
        ok()
        type("Anna")
        index.complete(sceneTags)
        pass(500)
        assertTrue(labels().any { it.startsWith("CHE MUSICA?") })
        type("B")
        press(KEYCODE_BACK)
        assertFocus("Nome del giocatore o della squadra")
        // Riaperto, il campo continua dalla fine.
        ok()
        type("C")
        press(KEYCODE_ENTER)
        assertFocus("Nome del giocatore o della squadra")
        assertTrue("${labels()}", labels().contains("Rimuovi AnnaBC"))
    }

    @Test
    fun `sullo Schermo i tasti multimediali non escono dall'app`() {
        graph.rooms.update("AAAA") { it.copy(host = "regia") }
        show { ReceiverScreen("AAAA", nav) }
        assertTrue(press(KEYCODE_MEDIA_PLAY_PAUSE))
        assertNotNull(focused())
    }

    @Test
    fun `nella Home i tasti multimediali restano al sistema`() {
        show { HomeScreen(nav) }
        assertFalse(press(KEYCODE_MEDIA_PLAY_PAUSE))
    }
}
