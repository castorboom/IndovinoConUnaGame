package it.indovinoconuna.app.touch

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import it.indovinoconuna.app.LicensesScreen
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.nearby.NearbyGame
import it.indovinoconuna.app.core.storage.write
import it.indovinoconuna.app.debug.galleryPages
import it.indovinoconuna.app.home.HomeScreen
import it.indovinoconuna.app.party.host.HostScreen
import it.indovinoconuna.app.party.host.SCREEN_AUDIO_KEY
import it.indovinoconuna.app.party.screen.ReceiverScreen
import it.indovinoconuna.app.party.stage.StageHeader
import it.indovinoconuna.app.party.stage.StageView
import it.indovinoconuna.app.tv.offline
import it.indovinoconuna.app.tv.online
import it.indovinoconuna.app.tv.sceneTags
import it.indovinoconuna.app.ui.IndScreen
import it.indovinoconuna.app.ui.MotionLevel
import org.junit.Test

/**
 * Le pagine su telefoni e tablet, da guardare senza un dispositivo:
 * `tools/gw.sh :app:testDebugUnitTest --tests "*TouchShotsTest" -Pshots=C:/cartella`
 */
class TouchShotsTest : TouchTest() {
    /** Ferma: le immagini mostrano la pagina a riposo. */
    private fun still(content: @Composable () -> Unit) {
        show(MotionLevel.Reduced, content)
        settle()
    }

    private fun host() = still { HostScreen(nav) }

    private fun reset() {
        close()
        graph.store.entries.clear()
        graph.rooms.rooms.value = emptyMap()
        graph.hostAudio.stop()
    }

    @Test
    fun home() = onEveryDevice {
        graph.nearby.found.value = emptyList()
        still { HomeScreen(nav) }
        page("01-home")
        graph.nearby.found.value = listOf(NearbyGame("KWM8", "TV del salotto"), NearbyGame("AB23", "Tablet di Massimiliano"))
        settle()
        page("01-home-vicine")
        tap("Informazioni")
        page("01-informazioni")
    }

    @Test
    fun homeWithoutServer() = onEveryDevice {
        graph.config = graph.config.copy(firebaseConfigured = false)
        still { HomeScreen(nav) }
        page("01-home-senza-server")
    }

    @Test
    fun licenses() = onEveryDevice {
        still { LicensesScreen(nav) }
        page("01-licenze")
        tap("Unbounded")
        settle()
        page("01-licenza")
    }

    @Test
    fun hostSetup() = onEveryDevice {
        reset()
        graph.catalog.index = sceneTags
        host()
        page("02-modalita")
        tap("Online")
        page("02-online")
        tap("Altro numero")
        page("02-quante")
    }

    @Test
    fun hostSetupInPerson() = onEveryDevice {
        reset()
        graph.catalog.index = sceneTags
        host()
        tap("In presenza")
        page("02-presenza")
        keyboard(if (device == Device.PhoneLand) 180 else 300)
        reveal("Aggiungi")
        shot("02-presenza-${device.name}-tastiera")
    }

    @Test
    fun hostWithoutAlbums() = onEveryDevice {
        reset()
        graph.rooms.online.value = false
        host()
        page("02-senza-rete")
        tap("In presenza")
        page("02-presenza-senza-album")
    }

    @Test
    fun onlineLobby() = onEveryDevice {
        for (players in listOf(0, 9)) {
            reset()
            graph.online(Phase.Lobby, players)
            host()
            page("03-sala-$players")
        }
        tap("Collega uno Schermo")
        page("03-collega")
        tap("Chiudi")
        tap("Chiudi la partita")
        page("03-chiudi")
    }

    @Test
    fun onlineQuestion() = onEveryDevice {
        reset()
        graph.online(Phase.Question, 8)
        host()
        page("03-domanda")
        reset()
        graph.online(Phase.Question, 8, plays = true)
        graph.store.write(SCREEN_AUDIO_KEY, true)
        host()
        page("03-domanda-gioca")
        tap("A |")
        page("03-domanda-risposto")
    }

    @Test
    fun onlineReveal() = onEveryDevice {
        reset()
        graph.online(Phase.Reveal, 8)
        host()
        page("03-rivelazione")
        reset()
        graph.online(Phase.Reveal, 12, index = 4)
        graph.store.write(SCREEN_AUDIO_KEY, true)
        host()
        page("03-rivelazione-avviso")
    }

    @Test
    fun onlineFinal() = onEveryDevice {
        reset()
        graph.catalog.index = sceneTags
        graph.online(Phase.Final, 10, index = 4)
        host()
        page("03-finale")
        tap("Musica e canzoni")
        page("03-musica")
    }

    @Test
    fun inPersonLobby() = onEveryDevice {
        reset()
        graph.offline(Phase.Lobby, 7)
        host()
        page("04-sala")
        tap("Collega uno Schermo")
        page("04-collega")
        tap("Genera un codice")
        page("04-collega-codice")
    }

    @Test
    fun inPersonQuestion() = onEveryDevice {
        reset()
        graph.offline(Phase.Question, 5)
        host()
        page("04-domanda")
        tap("Fai ascoltare")
        tap("Mostra la risposta")
        page("04-domanda-risposta")
    }

    @Test
    fun inPersonReveal() = onEveryDevice {
        reset()
        graph.offline(Phase.Reveal, 5)
        host()
        page("04-rivelazione")
        reset()
        graph.offline(Phase.Final, 9)
        host()
        page("04-finale")
    }

    @Test
    fun receiver() = onEveryDevice {
        reset()
        still { ReceiverScreen("", nav) }
        page("05-codice")
        graph.rooms.update("AAAA") { it.copy(host = "regia") }
        still { ReceiverScreen("AAAA", nav) }
        page("05-attesa")
        graph.rooms.rooms.value = emptyMap()
        pass(1_000)
        page("05-chiusa")
    }

    @Test
    fun stages() = onEveryDevice {
        for (name in listOf("lobby", "lobby-offline", "question", "question-offline", "reveal", "reveal-offline", "final")) {
            val snap = galleryPages(8).getValue(name)
            still {
                IndScreen(scroll = false, maxWidth = Dp.Unspecified) {
                    StageHeader(snap)
                    StageView(snap, { 11.4f }, Modifier.weight(1f))
                }
            }
            page("06-$name")
        }
    }
}
