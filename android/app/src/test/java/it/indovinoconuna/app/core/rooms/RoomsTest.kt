package it.indovinoconuna.app.core.rooms

import it.indovinoconuna.app.core.model.Loaded
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Reveal
import it.indovinoconuna.app.core.model.Score
import it.indovinoconuna.app.core.party.parseScores
import it.indovinoconuna.app.core.party.parseState
import it.indovinoconuna.app.testing.FakeGraph
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val NOW = "ORA"

/** I contenuti scritti devono avere esattamente le chiavi ammesse da database.rules.json. */
class RoomsTest {
    private val options = listOf("a", "b", "c", "d" + "x".repeat(200))

    @Test
    fun `crea la stanza in sala d'attesa`() {
        assertEquals(
            mapOf(
                "meta" to mapOf("host" to "u1", "createdAt" to NOW),
                "state" to mapOf("phase" to "lobby", "round" to 0, "total" to 10),
            ),
            roomPayload("u1", 10, NOW),
        )
    }

    @Test
    fun `la domanda ha id, durata e opzioni nei limiti`() {
        val payload = questionPayload(3, 10, options, NOW)
        assertEquals(setOf("phase", "round", "roundId", "total", "options", "startedAt", "durationMs"), payload.keys)
        assertEquals("r3", payload["roundId"])
        assertEquals(30_000L, payload["durationMs"])
        assertEquals(NOW, payload["startedAt"])
        assertEquals(160, parseState(payload)?.options?.last()?.length)
    }

    @Test
    fun `la rivelazione porta insieme stato e punteggi`() {
        fun payload(artwork: String?) = revealPayload(
            0, 5, options, Reveal(1, "t".repeat(300), "Elisa", artwork, winner = "Anna"), mapOf("u1" to Score(10, 5, true, 1)),
        )
        val payload = payload("https://is1-ssl.mzstatic.com/a.jpg")
        assertEquals(setOf("state", "scores"), payload.keys)
        assertEquals(mapOf("u1" to mapOf("score" to 10, "delta" to 5, "correct" to true, "streak" to 1)), payload["scores"])
        assertEquals(mapOf("u1" to Score(10, 5, true, 1)), parseScores(payload["scores"]))
        val state = payload["state"] as Map<*, *>
        assertEquals(setOf("phase", "round", "roundId", "total", "options", "reveal"), state.keys)
        assertEquals(setOf("correct", "title", "artist", "artwork"), (state["reveal"] as Map<*, *>).keys)
        assertEquals(200, parseState(state)?.reveal?.title?.length)
        for (bad in listOf(null, "", "https://a.b.mzstatic.com/x")) {
            val reveal = (payload(bad)["state"] as Map<*, *>)["reveal"] as Map<*, *>
            assertEquals(setOf("correct", "title", "artist"), reveal.keys)
        }
    }

    @Test
    fun `le altre scritture hanno le chiavi previste`() {
        assertEquals(mapOf("phase" to "final", "round" to 4, "total" to 5), finalPayload(4, 5))
        assertEquals(mapOf("state" to lobbyPayload(5), "scores" to null, "answers" to null), resetPayload(5))
        assertEquals(mapOf("players/u1" to null, "scores/u1" to null), kickPayload("u1"))
        assertEquals(mapOf("name" to "Anna", "avatar" to "🎤", "joinedAt" to NOW), playerPayload("Anna", "🎤", NOW))
        assertEquals(mapOf("choice" to 2, "at" to NOW), answerPayload(2, NOW))
    }

    @Test
    fun `l'ora del server non salta se il dispositivo corregge la sua`() {
        var wall = 1_000_000L
        var monotonic = 500L
        val clock = ServerClock({ wall }, { monotonic })
        assertEquals(1_000_000L, clock.now())
        // Il dispositivo è indietro di due minuti.
        clock.onOffset(120_000)
        assertEquals(1_120_000L, clock.now())
        wall += 120_000 + 10
        monotonic += 10
        assertEquals(1_120_010L, clock.now())
        clock.onOffset(0)
        assertEquals(1_120_010L, clock.now())
    }

    @Test
    fun `una rimozione annullata con la coda si rimanda, una rifiutata no`() = runTest {
        var sent = 0
        untilSent { if (++sent < 3) throw RoomException(RoomErrorKind.Canceled) }
        assertEquals(3, sent)
        val refused = runCatching { untilSent { sent++; throw RoomException(RoomErrorKind.Denied) } }
        assertTrue(refused.isFailure)
        assertEquals(4, sent)
    }

    @Test
    fun `asLoaded comincia dal caricamento`() = runTest {
        assertEquals(listOf(Loaded.Loading, Loaded.Value(null), Loaded.Value(1)), flowOf(null, 1).asLoaded().toList())
    }

    @Test
    fun `la stanza finta accetta una sola risposta e solo durante la domanda`() = runTest {
        val graph = FakeGraph(this)
        val rooms = graph.rooms
        val code = rooms.createRoom(rooms.signIn(), 5)
        rooms.joinRoom(code, "u2", "Anna", "🎤")
        suspend fun answer() = runCatching { rooms.sendAnswer(code, "r0", "u2", 1) }
        assertTrue(answer().isFailure)
        rooms.startQuestion(code, 0, 5, options)
        assertTrue(answer().isSuccess)
        assertEquals(RoomErrorKind.Denied, (answer().exceptionOrNull() as RoomException).kind)
        assertEquals(Phase.Question, rooms.room(code)?.state?.phase)
        assertEquals(FakeGraph.EPOCH, rooms.room(code)?.answers?.get("r0")?.get("u2")?.at)
        rooms.online.value = false
        assertEquals(HostCheck.Unreachable, rooms.checkHost(code, "io"))
    }
}
