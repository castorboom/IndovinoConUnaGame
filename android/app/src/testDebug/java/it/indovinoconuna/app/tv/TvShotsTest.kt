package it.indovinoconuna.app.tv

import android.view.KeyEvent
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import it.indovinoconuna.app.LicensesScreen
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.ScreenSnapshot
import it.indovinoconuna.app.core.storage.write
import it.indovinoconuna.app.debug.galleryPages
import it.indovinoconuna.app.home.HomeScreen
import it.indovinoconuna.app.party.host.HostScreen
import it.indovinoconuna.app.party.host.SCREEN_AUDIO_KEY
import it.indovinoconuna.app.party.music.AlbumBrowser
import it.indovinoconuna.app.party.screen.ReceiverScreen
import it.indovinoconuna.app.party.stage.StageHeader
import it.indovinoconuna.app.party.stage.StageView
import it.indovinoconuna.app.ui.IndScreen
import it.indovinoconuna.app.ui.MotionLevel
import org.junit.Test

/**
 * Le pagine della TV disegnate sulla JVM, da guardare senza un dispositivo:
 * `tools/gw.sh :app:testDebugUnitTest --tests "*TvShotsTest" -Pshots=C:/cartella`
 */
class TvShotsTest : TvTest() {
    private fun stage(snap: ScreenSnapshot, seconds: Float = 11.4f, motion: MotionLevel = MotionLevel.Full) {
        show(motion) {
            IndScreen(scroll = false, maxWidth = Dp.Unspecified) {
                StageHeader(snap)
                StageView(snap, { seconds }, Modifier.weight(1f))
            }
        }
        settle()
    }

    @Test
    fun home() {
        show { HomeScreen(nav) }
        shot("01-home")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        shot("01-home-ospita")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        ok()
        shot("01-informazioni")
    }

    @Test
    fun licenses() {
        show { LicensesScreen(nav) }
        shot("01-licenze")
        ok()
        settle()
        shot("01-licenza")
    }

    @Test
    fun code() {
        show { ReceiverScreen("", nav) }
        shot("02-codice")
        ok(2)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        ok(2)
        shot("02-codice-sbagliato")
        press(KeyEvent.KEYCODE_DPAD_DOWN, 4)
        shot("02-codice-cancella")
    }

    @Test
    fun receiverMessages() {
        graph.rooms.update("AAAA") { it.copy(host = "regia") }
        show { ReceiverScreen("AAAA", nav) }
        settle()
        shot("02-attesa")
        graph.rooms.rooms.value = emptyMap()
        pass(1_000)
        shot("02-chiusa")
    }

    @Test
    fun stages() {
        for (count in listOf(8, 30)) {
            galleryPages(count).entries.forEachIndexed { i, (name, snap) ->
                stage(snap)
                shot("03-$count-${i + 1}-$name")
            }
        }
    }

    @Test
    fun stagesLite() {
        val pages = galleryPages(3)
        for (name in listOf("lobby-offline", "question", "reveal", "final")) {
            stage(pages.getValue(name), seconds = 26.2f, motion = MotionLevel.Lite)
            shot("03-lite-$name")
        }
        stage(galleryPages(0).getValue("lobby"))
        shot("03-vuota-lobby")
    }

    /** La griglia a tutto schermo, aperta dalla scelta nella pagina. */
    @Composable
    private fun TagBrowserScene() {
        var chosen by remember { mutableStateOf(listOf("rock", "estate", "duetti")) }
        IndScreen { AlbumBrowser(sceneTags, chosen, { chosen = it }, {}) }
    }

    private fun host() {
        show { HostScreen(nav) }
        settle()
    }

    @Test
    fun hostSetup() {
        graph.catalog.index = sceneTags
        host()
        shot("04-modalita")
        ok()
        shot("04-online")
        press(KEYCODE_DPAD_LEFT)
        shot("04-online-album")
        ok()
        shot("04-online-album-scelto")
    }

    @Test
    fun hostSetupInPerson() {
        graph.catalog.index = sceneTags
        host()
        press(KEYCODE_DPAD_DOWN)
        ok()
        shot("05-presenza")
    }

    @Test
    fun hostSetupWithoutServerOrAlbums() {
        graph.rooms.online.value = false
        host()
        shot("05-senza-server")
        ok()
        shot("05-presenza-senza-album")
    }

    @Test
    fun albums() {
        graph.catalog.index = sceneTags
        show { TagBrowserScene() }
        settle()
        shot("04-album-tutti")
    }

    @Test
    fun onlineLobby() {
        graph.online(Phase.Lobby, 8)
        host()
        shot("06-online-lobby")
        press(KEYCODE_DPAD_UP)
        shot("06-online-lobby-giocatore")
    }

    @Test
    fun onlineLobbyCrowded() {
        graph.online(Phase.Lobby, 30)
        graph.store.write(SCREEN_AUDIO_KEY, true)
        host()
        shot("06-online-lobby-30")
    }

    @Test
    fun onlineQuestion() {
        graph.online(Phase.Question, 8)
        host()
        shot("06-online-domanda")
    }

    @Test
    fun onlineQuestionPlaying() {
        graph.online(Phase.Question, 8, plays = true)
        graph.store.write(SCREEN_AUDIO_KEY, true)
        host()
        shot("06-online-domanda-gioca")
        ok()
        shot("06-online-domanda-risposto")
    }

    @Test
    fun onlineReveal() {
        graph.online(Phase.Reveal, 8)
        host()
        shot("06-online-rivelazione")
    }

    @Test
    fun onlineRevealWithNotice() {
        graph.online(Phase.Reveal, 12, index = 4)
        graph.store.write(SCREEN_AUDIO_KEY, true)
        host()
        shot("06-online-rivelazione-avviso")
    }

    @Test
    fun onlineFinal() {
        graph.catalog.index = sceneTags
        graph.online(Phase.Final, 10, index = 4)
        host()
        shot("06-online-finale")
        press(KEYCODE_DPAD_LEFT, 2)
        ok()
        shot("06-online-musica")
    }

    @Test
    fun hostDialogs() {
        graph.online(Phase.Lobby, 3)
        host()
        press(KEYCODE_DPAD_UP, 4)
        shot("07-comandi")
        ok()
        shot("07-dialogo")
        press(KeyEvent.KEYCODE_BACK)
        press(KeyEvent.KEYCODE_BACK)
        shot("07-chiudere")
    }

    @Test
    fun inPerson() {
        graph.offline(Phase.Lobby, 12)
        host()
        shot("08-presenza-lobby")
        press(KEYCODE_DPAD_UP, 8)
        ok()
        shot("08-presenza-codice")
        ok()
        shot("08-presenza-codice-creato")
    }

    @Test
    fun inPersonQuestion() {
        graph.offline(Phase.Question, 4)
        host()
        shot("08-presenza-domanda")
        ok()
        shot("08-presenza-ascolto")
        press(KEYCODE_DPAD_DOWN)
        ok()
        shot("08-presenza-risposta")
    }

    @Test
    fun inPersonQuestionCrowded() {
        graph.offline(Phase.Question, 12)
        graph.store.write(SCREEN_AUDIO_KEY, true)
        host()
        shot("08-presenza-domanda-12")
        press(KEYCODE_DPAD_RIGHT, 2)
        press(KEYCODE_DPAD_DOWN, 12)
        shot("08-presenza-domanda-12-fondo")
    }

    @Test
    fun inPersonReveal() {
        graph.offline(Phase.Reveal, 4)
        host()
        shot("08-presenza-rivelazione")
    }

    @Test
    fun inPersonRevealCrowded() {
        graph.offline(Phase.Reveal, 12)
        host()
        shot("08-presenza-rivelazione-12")
        press(KEYCODE_DPAD_RIGHT)
        press(KEYCODE_DPAD_DOWN, 12)
        shot("08-presenza-rivelazione-12-fondo")
    }

    @Test
    fun inPersonFinal() {
        graph.offline(Phase.Final, 12)
        host()
        shot("08-presenza-finale")
    }
}
