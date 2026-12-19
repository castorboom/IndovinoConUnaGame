package it.indovinoconuna.app.touch

import it.indovinoconuna.app.core.audio.Music
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.nearby.NearbyGame
import it.indovinoconuna.app.core.storage.write
import it.indovinoconuna.app.home.HomeScreen
import it.indovinoconuna.app.nav.Route
import it.indovinoconuna.app.party.host.HostScreen
import it.indovinoconuna.app.party.host.SCREEN_AUDIO_KEY
import it.indovinoconuna.app.party.screen.ReceiverScreen
import it.indovinoconuna.app.tv.offline
import it.indovinoconuna.app.tv.online
import it.indovinoconuna.app.tv.receiver
import it.indovinoconuna.app.tv.sceneTags
import it.indovinoconuna.app.ui.MotionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Le pagine usate col dito, su un telefono. */
class TouchFlowTest : TouchTest() {
    private fun host() = show(MotionLevel.Reduced) { HostScreen(nav) }

    @Test
    fun `dalla Home si arriva alle quattro pagine`() {
        show(MotionLevel.Reduced) { HomeScreen(nav) }
        listOf("Gioca da solo", "Partecipa", "Ospita una partita", "Schermo").forEach(::tap)
        assertEquals(listOf<Any>(Route.Classic, Route.PartyPlay(), Route.PartyHost, Route.PartyScreen()), nav.visited)
    }

    @Test
    fun `senza server Partecipa e Schermo sono spenti`() {
        graph.config = graph.config.copy(firebaseConfigured = false)
        show(MotionLevel.Reduced) { HomeScreen(nav) }
        assertEquals(listOf(true, false, true, false), listOf("Gioca da solo", "Partecipa", "Ospita una partita", "Schermo").map(::enabled))
    }

    @Test
    fun `una partita vicina si apre con un tocco dalla Home`() {
        show(MotionLevel.Reduced) { HomeScreen(nav) }
        graph.nearby.found.value = listOf(NearbyGame("KWM8", "TV del salotto"))
        settle()
        tap(labels().first { "TV del salotto" in it || "KWM8" in it })
        assertEquals(listOf<Any>(Route.PartyPlay("KWM8")), nav.visited)
    }

    @Test
    fun `la musica di sottofondo si spegne e si riaccende col suo bottone`() {
        graph.online(Phase.Lobby, 3)
        host()
        assertEquals(Music.Waiting, graph.music)
        tap("Spegni la musica di sottofondo")
        assertNull(graph.music)
        // La scelta resta anche riaprendo la Regia.
        host()
        assertNull(graph.music)
        tap("Accendi la musica di sottofondo")
        assertEquals(Music.Waiting, graph.music)
        tap("Inizia la partita")
        assertTrue(labels().none { "musica di sottofondo" in it })
        assertNull(graph.music)
    }

    @Test
    fun `la Regia sul telefono collega uno Schermo e si chiude con conferma`() {
        graph.offline(Phase.Lobby, 2)
        host()
        tap("Collega uno Schermo")
        tap("Genera un codice")
        assertTrue(labels().any { it == "ABCD" })
        tap("Chiudi")
        tap("Chiudi la partita")
        tap("Annulla")
        assertTrue(labels().any { it == "Chi gioca?" })
        tap("Chiudi la partita")
        tap("Chiudi la partita")
        assertTrue(labels().any { it.startsWith("Online") })
    }

    /** Testi mozzi, parole spezzate e tasti piccoli, in ogni pagina della Regia e a ogni misura. */
    @Test
    fun `nessuna pagina della Regia ha testi spezzati o comandi piccoli`() {
        val found = mutableListOf<String>()
        onEveryDevice {
            fun check(page: String) {
                // Sedici W non sono un nome vero: può finire coi puntini.
                troubles().filter { "WWWW" !in it }.mapTo(found) { "${device.name} $page: $it" }
            }
            fun open(page: String, scene: () -> Unit) {
                close()
                graph.store.entries.clear()
                graph.rooms.rooms.value = emptyMap()
                graph.catalog.index = sceneTags
                scene()
                host()
                check(page)
            }
            open("modalità") {}
            tap("Online")
            check("online")
            tap("Altro numero")
            check("quante canzoni")
            open("sala") { graph.online(Phase.Lobby, 9) }
            tap("Collega uno Schermo")
            check("collega")
            open("domanda") { graph.online(Phase.Question, 8, plays = true) }
            tap("A |")
            check("risposta data")
            open("rivelazione") { graph.online(Phase.Reveal, 8, index = 4) }
            open("finale") { graph.online(Phase.Final, 10, index = 4) }
            open("sala in presenza") { graph.offline(Phase.Lobby, 7) }
            open("domanda in presenza") { graph.offline(Phase.Question, 5) }
            tap("Mostra la risposta")
            check("risposta mostrata")
            open("rivelazione in presenza") { graph.offline(Phase.Reveal, 5) }
            open("finale in presenza") { graph.offline(Phase.Final, 9) }
        }
        assertEquals("", found.distinct().joinToString("\n"))
    }

    @Test
    fun `le quattro risposte si vedono tutte senza scorrere`() {
        val scrolling = mutableListOf<String>()
        for (screenAudio in listOf(false, true)) {
            Device.entries.filter { it.font == 1f }.forEach {
                use(it)
                graph.store.write(SCREEN_AUDIO_KEY, screenAudio)
                graph.online(Phase.Question, 8, plays = true)
                host()
                if (scrolls()) scrolling += "$it, audio sullo Schermo: $screenAudio"
            }
        }
        assertEquals(emptyList<String>(), scrolling)
    }

    @Test
    fun `lo Schermo senza rete tiene intera la crocetta`() {
        val found = mutableListOf<String>()
        onEveryDevice {
            graph.rooms.online.value = true
            graph.receiver(Phase.Final)
            show(MotionLevel.Reduced) { ReceiverScreen("KWM8", nav) }
            graph.rooms.online.value = false
            pass(4_000)
            assertTrue(labels().toString(), "Connessione persa" in labels() && "Spegni la musica di sottofondo" in labels())
            page("05-senza-rete")
            troubles().filter { "WWWW" !in it }.mapTo(found) { "$device: $it" }
        }
        assertEquals("", found.joinToString("\n"))
    }

    @Test
    fun `il palco non annuncia la partita iniziata`() {
        graph.online(Phase.Lobby, 1)
        host()
        settle()
        tap("Inizia la partita")
        settle()
        assertFalse(graph.nearby.advertised == "KWM8")
    }
}
