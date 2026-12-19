package it.indovinoconuna.app.party.player

import androidx.compose.ui.unit.dp
import it.indovinoconuna.app.core.model.Answer
import it.indovinoconuna.app.core.model.Loaded
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Player
import it.indovinoconuna.app.core.model.Reveal
import it.indovinoconuna.app.core.model.RoomState
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerLogicTest {
    private val host = Loaded.Value("regia")
    private val me = Loaded.Value(Player("Mario", "🎤", 1))
    private val asking = RoomState(Phase.Question, 1, 5, "r1", listOf("a", "b", "c", "d"), startedAt = 100, durationMs = 30_000)
    private val shown = RoomState(Phase.Reveal, 1, 5, "r1", asking.options, reveal = Reveal(2, "Luce", "Elisa"))

    private fun view(state: RoomState?, answer: ServerAnswer? = null, sent: Sent? = null) =
        roomView(host, Loaded.Value(state), me, answer, sent)

    private fun answered(round: String, choice: Int?) = ServerAnswer(round, Loaded.Value(choice?.let { Answer(it, 1) }))

    private fun picked(view: RoomView) = (view as RoomView.Question).picked

    @Test
    fun `l'ordine - carico, chiusa, rimosso, poi la fase`() {
        assertEquals(RoomView.Loading, roomView(Loaded.Loading, Loaded.Value(null), Loaded.Value(null), null, null))
        assertEquals(RoomView.Loading, roomView(host, Loaded.Value(asking), Loaded.Loading, null, null))
        assertEquals(RoomView.Closed, roomView(Loaded.Value(null), Loaded.Value(asking), Loaded.Value(null), null, null))
        assertEquals(RoomView.Closed, view(null))
        assertEquals(RoomView.Kicked, roomView(host, Loaded.Value(asking), Loaded.Value(null), null, null))
        assertEquals(RoomView.Lobby, view(RoomState(Phase.Lobby, 0, 5)))
        assertEquals(RoomView.Final, view(RoomState(Phase.Final, 4, 5)))
    }

    @Test
    fun `uno stato incompleto aspetta e non rompe nulla`() {
        assertEquals(RoomView.Waiting, view(asking.copy(options = null)))
        assertEquals(RoomView.Waiting, view(asking.copy(roundId = null)))
        assertEquals(RoomView.Waiting, view(shown.copy(reveal = null)))
        assertEquals(RoomView.Waiting, view(shown.copy(roundId = null)))
        assertEquals(30_000L, (view(asking.copy(durationMs = null)) as RoomView.Question).durationMs)
    }

    @Test
    fun `durante la domanda vale il server, poi la scelta locale dello stesso round`() {
        assertEquals(null, picked(view(asking)))
        assertEquals(3, picked(view(asking, sent = Sent("r1", 100, 3))))
        assertEquals(0, picked(view(asking, answered("r1", 0), Sent("r1", 100, 3))))
        assertEquals(null, picked(view(asking, answered("r0", 0))))
        assertEquals(null, picked(view(asking, sent = Sent("r1", 99, 3))))
    }

    @Test
    fun `alla rivelazione conta solo la risposta del server`() {
        fun outcome(answer: ServerAnswer?) = (view(shown, answer, Sent("r1", 100, 2)) as RoomView.Result).outcome
        assertEquals(Outcome.Correct, outcome(answered("r1", 2)))
        assertEquals(Outcome.Wrong, outcome(answered("r1", 0)))
        assertEquals(Outcome.Missed, outcome(answered("r1", null)))
        assertEquals(RoomView.Loading, view(shown, ServerAnswer("r1", Loaded.Loading), Sent("r1", 100, 2)))
        assertEquals(RoomView.Loading, view(shown, answered("r0", 2)))
    }

    @Test
    fun `il tempo resta fra 1 e 0`() {
        val question = view(asking) as RoomView.Question
        assertEquals(1f, timeLeft(question, 50), 0f)
        assertEquals(.5f, timeLeft(question, 15_100), .001f)
        assertEquals(0f, timeLeft(question, 99_999), 0f)
        assertEquals(1f, timeLeft(question.copy(startedAt = null), 99_999), 0f)
    }

    @Test
    fun `avatar in due o quattro righe`() {
        assertEquals(4, avatarColumns(328.dp))
        assertEquals(8, avatarColumns(412.dp))
        assertEquals(8, avatarColumns(544.dp))
    }
}
