package it.indovinoconuna.app.party.player

import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.AnnotatedString
import it.indovinoconuna.app.core.model.Answer
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Player
import it.indovinoconuna.app.core.model.Reveal
import it.indovinoconuna.app.core.model.RoomState
import it.indovinoconuna.app.core.model.Score
import it.indovinoconuna.app.core.nearby.NearbyGame
import it.indovinoconuna.app.core.party.AVATARS
import it.indovinoconuna.app.core.storage.write
import it.indovinoconuna.app.nav.Route
import it.indovinoconuna.app.party.join.FakeScanner
import it.indovinoconuna.app.party.join.LocalQrScanner
import it.indovinoconuna.app.testing.FakeRooms
import it.indovinoconuna.app.touch.Device
import it.indovinoconuna.app.touch.TouchTest
import it.indovinoconuna.app.ui.MotionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** Il giocatore col dito, su telefoni e tablet. Le immagini si salvano con `-Pshots=cartella`. */
class PlayerTouchTest : TouchTest() {
    private val options = listOf(
        "Elisa – Luce (Tramonti a nord est)",
        "Nek – Laura non c'è",
        "Raffaella Carrà – A far l'amore comincia tu (Remastered 2011)",
        "Arisa – Sincerità",
    )
    private val mario = PlayerSession("KWM8", "Massimiliano", AVATARS[3])
    private val asking get() = RoomState(Phase.Question, 2, 10, "r2", options, graph.now() - 8_000, 30_000)

    private fun room(state: RoomState, scores: Map<String, Score> = emptyMap(), answer: Int? = null, member: Boolean = true) =
        graph.rooms.update("KWM8") {
            FakeRooms.Room(
                host = "regia",
                state = state,
                players = mapOf("p1" to Player("Anna", AVATARS[1], 1)) +
                    if (member) mapOf("io" to Player(mario.name, mario.avatar, 2)) else emptyMap(),
                scores = scores,
                answers = if (answer == null) emptyMap() else mapOf("r2" to mapOf("io" to Answer(answer, 1))),
            )
        }

    private fun open(code: String = "", motion: MotionLevel = MotionLevel.Reduced) {
        show(motion) { CompositionLocalProvider(LocalQrScanner provides FakeScanner()) { PlayerScreen(code, nav) } }
        pass(500)
    }

    private fun has(text: String) = labels().any { text in it }

    /** Il proprio nome in testata può accorciarsi: accanto a un punteggio di cinque cifre non sempre ci sta. */
    private fun assertClean(scene: String) =
        assertEquals("$scene su $device", emptyList<String>(), troubles() - "TAGLIATO «${mario.name}»")

    private fun look(scene: String) {
        page("07-$scene")
        assertClean(scene)
    }

    private fun assertInView(label: String) {
        val node = nodes().first { it.label()?.startsWith(label) == true }
        assertEquals("«$label» su $device", node.size.height.toFloat(), node.boundsInWindow.height, 1f)
    }

    private val haptics get() = roots(topView()).map { shadowOf(it as View).lastHapticFeedbackPerformed() }

    @Test
    fun `dalla partita vicina alla risposta`() {
        room(RoomState(Phase.Lobby, 0, 10), member = false)
        graph.store.write(SESSION_KEY, mario.copy(code = ""))
        graph.nearby.found.value = listOf(NearbyGame("KWM8", "TV del salotto"))
        open(motion = MotionLevel.Full)
        tap("Entra nella stanza KWM8")
        assertTrue("il codice si vede e non si richiede", has("K W M 8") && !has("Codice della stanza"))
        tap("Entra")
        assertTrue(labels().toString(), has("Sei dentro!"))
        assertTrue(nav.visited.toString(), Route.PartyPlay("KWM8") in nav.visited)

        room(asking)
        pass(1_500)
        assertTrue(HapticFeedbackConstants.LONG_PRESS in haptics)
        assertTrue(roots(topView()).any { (it as View).keepScreenOn })
        tap("B |")
        assertTrue(HapticFeedbackConstants.CONFIRM in haptics)
        assertTrue(labels().toString(), has("Risposta inviata!"))
        assertEquals(1, graph.rooms.room("KWM8")?.answers?.get("r2")?.get("io")?.choice)
    }

    @Test
    fun `Indietro chiede conferma solo se c'e qualcosa da perdere`() {
        room(asking)
        graph.store.write(SESSION_KEY, mario)
        open()
        press(KeyEvent.KEYCODE_BACK)
        assertTrue(has("Vuoi uscire dalla partita?"))
        look("uscire")
        tap("Annulla")
        assertTrue(has("Che canzone è?"))
        press(KeyEvent.KEYCODE_BACK)
        tap("Esci")
        assertTrue(labels().toString(), has("Partecipa"))
        assertFalse("io" in graph.rooms.room("KWM8")!!.players)
        press(KeyEvent.KEYCODE_BACK)
        assertEquals("indietro", nav.visited.last())
    }

    @Test
    fun `se la stanza si chiude durante la conferma la domanda sparisce`() {
        room(asking)
        graph.store.write(SESSION_KEY, mario)
        open()
        tap("Esci")
        graph.rooms.rooms.value = emptyMap()
        pass(500)
        assertFalse(has("Vuoi uscire dalla partita?"))
        assertTrue(has("La stanza è stata chiusa"))
        tap("Torna indietro")
        assertTrue(has("Codice della stanza"))
    }

    @Test
    fun moduli() = onEveryDevice {
        graph.store.entries.clear()
        graph.nearby.found.value = emptyList()
        open()
        look("partecipa")
        graph.nearby.found.value = listOf(NearbyGame("KWM8", "TV del salotto"))
        graph.store.write(SESSION_KEY, mario.copy(code = ""))
        open()
        look("partecipa-vicine")
        open("KWM8")
        look("partecipa-codice")
        // Con tutto già pronto «Entra» si vede senza scorrere.
        val enter = nodes().first { it.label() == "Entra" }
        val bottom = enter.positionInWindow.y + enter.size.height
        assertTrue("$device: $bottom", bottom <= screenHeight)
        graph.rooms.rooms.value = emptyMap()
        tap("Entra")
        assertInView("Stanza non trovata")
        look("partecipa-non-trovata")
        graph.nearby.found.value = emptyList()
        open()
        // Prima c'è la scritta con lo stesso nome: si cerca il campo.
        val field = nodes().first { it.label() == "Codice della stanza" && SemanticsActions.SetText in it.config }
        field.config[SemanticsActions.SetText].action!!(AnnotatedString("KWM8"))
        pass(500)
        // Scritto a mano, «Entra» può stare in fondo alla pagina: l'avviso si deve vedere lo stesso.
        tap("Entra")
        assertInView("Stanza non trovata")
        keyboard(if (device == Device.PhoneLand) 180 else 300)
        reveal("Il tuo nome")
        shot("07-partecipa-${device.name}-tastiera")
    }

    @Test
    fun partita() = onEveryDevice {
        graph.store.write(SESSION_KEY, mario)
        graph.rooms.online.value = true
        room(RoomState(Phase.Lobby, 0, 10))
        open()
        look("attesa")
        room(asking)
        open()
        look("domanda")
        room(asking, answer = 2)
        open()
        look("risposto")
        val reveal = RoomState(Phase.Reveal, 2, 10, "r2", options, reveal = Reveal(2, "A far l'amore comincia tu", "Raffaella Carrà"))
        val scores = mapOf("io" to Score(12_450, 1_100, true, 3), "p1" to Score(9_000))
        room(reveal, scores, answer = 2)
        open()
        look("esatto")
        room(reveal, scores, answer = 1)
        open()
        look("sbagliato")
        room(reveal, scores)
        open()
        look("scaduto")
        room(RoomState(Phase.Final, 9, 10), scores)
        open()
        look("finale")
        graph.rooms.online.value = false
        pass(4_000)
        look("senza-rete")
        graph.rooms.online.value = true
        graph.rooms.update("KWM8") { it.copy(players = emptyMap()) }
        pass(500)
        look("rimosso")
        graph.rooms.online.value = false
        open()
        look("irraggiungibile")
    }
}
