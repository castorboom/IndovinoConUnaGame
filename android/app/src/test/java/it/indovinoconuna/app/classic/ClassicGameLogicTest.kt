package it.indovinoconuna.app.classic

import it.indovinoconuna.app.core.storage.write
import it.indovinoconuna.app.testing.FakeStore
import it.indovinoconuna.app.testing.testTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SITE = "https://indovinoconuna.it"

/** I primi quattro sono i casi di src/classic/game.test.ts. */
class ClassicGameLogicTest {
    private val empty = Game(testTrack(1, "Elisa", "Luce"))
    private val right = Guess.Correct("x")
    private val wrong = Guess.Wrong("y")
    private fun play(vararg guesses: Guess) = guesses.fold(empty, ::addGuess)

    @Test
    fun `avanza di un passo a ogni tentativo e finisce dopo sei`() {
        var game = empty
        repeat(6) { i ->
            assertFalse(game.finished)
            assertEquals(i, game.step)
            assertEquals(listOf(1, 2, 4, 8, 16, 30)[i], game.limit)
            game = addGuess(game, Guess.Skip)
        }
        assertTrue(game.finished)
        assertFalse(game.won)
        assertSame(game, addGuess(game, Guess.Skip))
    }

    @Test
    fun `si ferma alla risposta giusta`() {
        val game = play(Guess.Skip, right)
        assertTrue(game.won)
        assertSame(game, addGuess(game, Guess.Skip))
        assertEquals(88, score(game))
        assertEquals(30, game.limit)
    }

    @Test
    fun `aggiorna le statistiche senza mutarle`() {
        val stats = ClassicStats()
        assertEquals(ClassicStats(listOf(0, 1, 0, 0, 0, 0), 0), recordResult(stats, play(wrong, right)))
        assertEquals(ClassicStats(List(6) { 0 }, 1), recordResult(stats, empty.copy(guesses = List(6) { Guess.Skip })))
        assertEquals(ClassicStats(), stats)
    }

    @Test
    fun `costruisce il testo da condividere`() {
        val text = shareText(play(Guess.Skip, right), SITE)
        assertTrue(text, "🔉⬛️🟩⬜⬜⬜⬜" in text)
        assertTrue(text, text.endsWith("Gioca su: https://indovinoconuna.it"))
    }

    @Test
    fun `l'altoparlante segue il punteggio`() {
        assertTrue(shareText(play(right), SITE).startsWith("🔊🟩"))
        assertTrue(shareText(play(wrong, right), SITE).startsWith("🔊🟥🟩"))
        assertEquals(60, score(play(Guess.Skip, Guess.Skip, Guess.Skip, Guess.Skip, Guess.Skip, right)))
        assertTrue(shareText(empty.copy(guesses = List(6) { wrong }), SITE).startsWith("🔇🟥🟥🟥🟥🟥🟥"))
    }

    @Test
    fun `riassume le statistiche`() {
        val stats = ClassicStats(listOf(1, 0, 1, 0, 0, 0), 1)
        assertEquals(listOf(3, 2, 67), listOf(stats.played, stats.won, stats.winRate))
        assertEquals(0, ClassicStats().winRate)
    }

    @Test
    fun `la partita torna uguale dal salvataggio, canzone compresa`() {
        val store = FakeStore()
        val game = play(Guess.Skip, wrong, right)
        store.write(GAME_KEY, game)
        assertEquals(game, store.classicGame())
    }

    @Test
    fun `un salvataggio incoerente vale come assente`() {
        val store = FakeStore()
        store.entries[GAME_KEY] = """{"key":"seme","guesses":[]}"""
        assertNull(store.classicGame())
        store.write(GAME_KEY, empty.copy(guesses = List(7) { Guess.Skip }))
        assertNull(store.classicGame())
        store.entries[STATS_KEY] = """{"wins":[1,2],"fails":3}"""
        assertEquals(ClassicStats(), store.classicStats())
    }

    @Test
    fun `ricorda gli ultimi cinquanta brani senza doppioni`() {
        val store = FakeStore()
        (1L..60L).forEach(store::rememberTrack)
        store.rememberTrack(55)
        val recent = store.recentTracks()
        assertEquals(50, recent.size)
        assertEquals(listOf(55L, 60L, 59L), recent.take(3))
        assertEquals(recent.distinct(), recent)
    }
}
