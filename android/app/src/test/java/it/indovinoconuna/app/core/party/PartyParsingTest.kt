package it.indovinoconuna.app.core.party

import it.indovinoconuna.app.core.model.PartyMode
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Reveal
import it.indovinoconuna.app.core.model.ScreenAudio
import it.indovinoconuna.app.core.model.ScreenPlayer
import it.indovinoconuna.app.core.model.ScreenSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyParsingTest {
    private val question = mapOf(
        "phase" to "question", "round" to 0L, "total" to 5L, "roundId" to "r0",
        "options" to listOf("a", "b", "c", "d"), "startedAt" to 1L, "durationMs" to 30000L,
    )

    @Test
    fun `scarta stati malformati`() {
        assertNull(parseState(null))
        assertNull(parseState("question"))
        assertNull(parseState(mapOf("phase" to "boh", "round" to 0L, "total" to 1L)))
        assertNull(parseState(question - "round"))
        assertNull(parseState(question + ("total" to "5")))
        assertNull(parseState(question + ("options" to listOf("a", 1L)))?.options)
        assertNull(parseState(question + ("options" to listOf("a", "b", "c", "x".repeat(161))))?.options)
    }

    @Test
    fun `accetta opzioni come lista o mappa e numeri Long o Double`() {
        val parsed = parseState(question)!!
        assertEquals(listOf("a", "b", "c", "d"), parsed.options)
        val map = mapOf("2" to "c", "0" to "a", "3" to "d", "1" to "b")
        val doubles = question + mapOf("options" to map, "round" to 0.0, "total" to 5.0, "startedAt" to 1.0, "durationMs" to 30000.0)
        assertEquals(parsed, parseState(doubles))
        assertEquals(1_800_000_000_123L, parseState(question + ("startedAt" to 1_800_000_000_123L))?.startedAt)
    }

    @Test
    fun `legge la rivelazione e scarta le copertine non fidate`() {
        val reveal = mapOf("correct" to 2L, "title" to "Luce", "artist" to "Elisa", "artwork" to "https://evil.example/a.jpg")
        assertEquals(Reveal(2, "Luce", "Elisa"), parseState(question + mapOf("phase" to "reveal", "reveal" to reveal))?.reveal)
    }

    @Test
    fun `scarta le voci malformate delle mappe`() {
        val ok = mapOf("name" to "Anna", "avatar" to "🎤", "joinedAt" to 1L)
        assertEquals(setOf("a"), parsePlayers(mapOf("a" to ok, "b" to ok - "name", "c" to ok + ("name" to "x".repeat(17)), "d" to 3L)).keys)
        assertTrue(parsePlayers(null).isEmpty())
        val score = mapOf("score" to 10.0, "delta" to 1L, "correct" to true, "streak" to 1L)
        assertEquals(10, parseScores(mapOf("a" to score, "b" to mapOf("score" to 1L)))["a"]?.score)
        assertEquals(setOf("a"), parseAnswers(mapOf("a" to mapOf("choice" to 3L, "at" to 9L), "b" to mapOf("choice" to "3"))).keys)
    }

    private fun snapshot(extra: String = "") =
        parseSnapshot("""{"mode":"offline","phase":"question","round":0,"total":5,"players":[],"screenAudio":true$extra}""")

    @Test
    fun `valida le istantanee ricevute dallo Schermo`() {
        assertEquals(ScreenSnapshot(PartyMode.Offline, Phase.Question, 0, 5, emptyList(), true), snapshot())
        assertNull(parseSnapshot(null))
        assertNull(parseSnapshot("non json"))
        assertNull(parseSnapshot("x".repeat(20000)))
        assertNull(parseSnapshot("[".repeat(6000)))
        assertNull(parseSnapshot("[".repeat(5000) + "]".repeat(5000)))
        assertNull(parseSnapshot("""{"mode":"altro","phase":"question","round":0,"total":5,"players":[]}"""))
        assertNull(snapshot(""","audio":{"id":"a","limit":99,"playing":true,"src":"https://evil.example/a.mp3"}""")?.audio)
        assertEquals(30, snapshot(""","audio":{"id":"a","limit":99,"playing":true,"src":"https://audio-ssl.itunes.apple.com/a.m4a"}""")?.audio?.limit)
        assertNull(snapshot(""","code":"abcd"""")?.code)
        assertEquals("ABCD", snapshot(""","code":"ABCD"""")?.code)
        assertEquals(emptyList<ScreenPlayer>(), snapshot().let {
            parseSnapshot("""{"mode":"online","phase":"lobby","round":0,"total":5,"players":[{"id":"p","name":"${"x".repeat(40)}"},null]}""")?.players
        })
    }

    private val full = ScreenSnapshot(
        mode = PartyMode.Online,
        phase = Phase.Reveal,
        round = 3,
        total = 10,
        players = listOf(ScreenPlayer("u1", "Anna \"la\" 🎤", "🎸", 1550, 1050, 2, 1)),
        screenAudio = false,
        code = "ABCD",
        options = listOf("A – 1", "B – 2", "C – 3", "D – 4"),
        answered = 1,
        step = 2,
        reveal = Reveal(1, "Titolo", "Artista", "https://is1-ssl.mzstatic.com/a.jpg", "Anna"),
        audio = ScreenAudio("x1", "https://audio-ssl.itunes.apple.com/a.m4a", 30, true),
    )

    @Test
    fun `l'istantanea scritta si rilegge uguale`() {
        assertEquals(full, parseSnapshot(encodeSnapshot(full)))
        val minimal = ScreenSnapshot(PartyMode.Offline, Phase.Lobby, 0, 5, emptyList(), false)
        assertEquals(minimal, parseSnapshot(encodeSnapshot(minimal)))
        assertFalse("null" in encodeSnapshot(minimal))
        assertFalse("null" in encodeSnapshot(full.copy(reveal = full.reveal?.copy(artwork = null, winner = null))))
    }

    @Test
    fun `trenta giocatori coi nomi lunghi restano nel limite del database`() {
        val players = List(30) { ScreenPlayer("i".repeat(126) + (10 + it), "\"".repeat(16), "🎤", 99999, 1200, 50, it + 1) }
        val big = full.copy(players = players, options = List(4) { "\"".repeat(160) })
        val json = encodeSnapshot(big)
        assertTrue(json.length <= MAX_SNAPSHOT)
        val parsed = parseSnapshot(json)!!
        assertEquals(players.take(parsed.players.size), parsed.players)
        assertTrue(parsed.players.size in 20..30)
        assertEquals(big.options, parsed.options)
    }

    @Test
    fun `accorcia opzioni e titoli che le regole rifiuterebbero`() {
        val long = full.copy(options = List(4) { "$it" + "x".repeat(300) }, reveal = Reveal(0, "t".repeat(300), "a".repeat(300)))
        val parsed = parseSnapshot(encodeSnapshot(long))!!
        assertEquals(160, parsed.options!![0].length)
        assertEquals(200, parsed.reveal!!.title.length)
    }
}
