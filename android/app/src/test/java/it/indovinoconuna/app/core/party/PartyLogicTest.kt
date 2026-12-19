package it.indovinoconuna.app.core.party

import it.indovinoconuna.app.core.catalog.CatalogErrorKind
import it.indovinoconuna.app.core.catalog.CatalogException
import it.indovinoconuna.app.core.model.Answer
import it.indovinoconuna.app.core.model.Player
import it.indovinoconuna.app.core.model.Score
import it.indovinoconuna.app.core.rng.seeded
import it.indovinoconuna.app.testing.testPools
import it.indovinoconuna.app.testing.testTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyLogicTest {
    @Test
    fun `genera codici compatibili con le regole del database`() {
        repeat(200) { assertTrue(makeCode().matches(Regex("[A-HJ-NP-Z2-9]{4}"))) }
    }

    @Test
    fun `ripulisce il codice digitato`() = assertEquals("ABCD", cleanCode(" ab-0c1d2e "))

    @Test
    fun `ripulisce i nomi`() {
        assertEquals("Lo ris il Grande", cleanName("  Lo\u200Bris \n  il   Grande Indovino "))
        assertEquals("", cleanName("\u202E"))
        assertEquals("123456789012345", cleanName("123456789012345 7"))
        assertEquals("🎤".repeat(8), cleanName("🎤".repeat(9)))
        assertEquals("a" + "🎤".repeat(7), cleanName("a" + "🎤".repeat(9)))
    }

    @Test
    fun `premia la velocità`() {
        val expected = mapOf(0L to 1000, 5000L to 850, 15000L to 550, 29999L to 100, 30000L to 100, 99000L to 100, -500L to 1000)
        for ((ms, value) in expected) assertEquals("$ms ms", value, points(ms, 1))
        assertEquals(1100, points(0, 3))
        assertEquals(1200, points(0, 99))
    }

    @Test
    fun `calcola il round e azzera la serie di chi sbaglia`() {
        val next = scoreRound(
            mapOf("a" to Score(500, 500, true, 1), "b" to Score(900, 900, true, 2)),
            listOf("a", "b", "c"),
            mapOf("a" to Answer(2, 1000), "b" to Answer(1, 1000)),
            correct = 2,
            startedAt = 1000,
        )
        assertEquals(mapOf("a" to Score(1550, 1050, true, 2), "b" to Score(900), "c" to Score()), next)
    }

    @Test
    fun `gestisce i pari merito`() {
        val players = mapOf("a" to Player("A", "🎤", 1), "b" to Player("B", "🎤", 2), "c" to Player("C", "🎤", 3))
        val rows = ranking(players, mapOf("a" to Score(100), "b" to Score(300), "c" to Score(300)))
        assertEquals(listOf("b" to 1, "c" to 1, "a" to 3), rows.map { it.uid to it.position })
        assertEquals(listOf(1, 1, 3), toScreenPlayers(rows).map { it.position })
    }

    @Test
    fun `porta al massimo trenta giocatori sullo Schermo`() {
        val players = (1..40).associate { "p$it" to Player("P$it", "🎤", it.toLong()) }
        assertEquals(30, toScreenPlayers(ranking(players, emptyMap())).size)
    }

    @Test
    fun `assegna più punti a chi indovina prima`() {
        assertEquals(listOf(1, 2, 30, 30), listOf(0, 1, 5, 99).map(::stepSeconds))
        assertEquals(listOf(6, 5, 1, 1), listOf(0, 1, 5, 99).map(::stepPoints))
    }

    @Test
    fun `costruisce gli stessi round del sito a parità di seme`() {
        val rounds = buildRounds(testPools, 10, seeded("test"))
        assertEquals(
            listOf("4:3", "104:0", "201:3", "301:0", "2:2", "100:1", "204:1", "302:1", "1:0", "105:1"),
            rounds.map { "${it.track.id}:${it.correct}" },
        )
        assertEquals(listOf(0, 3, 5, 4).map { "Elisa – Elisa canzone $it" }, rounds[0].options)
        assertEquals(10, rounds.map { it.track.id }.toSet().size)
        for (r in rounds) {
            assertEquals(4, r.options.toSet().size)
            assertEquals(trackLabel(r.track), r.options[r.correct])
        }
    }

    @Test
    fun `usa come alternative gli altri titoli dello stesso artista`() {
        for (r in buildRounds(testPools, 10, seeded("stesso-artista"))) {
            assertTrue(r.options.all { it.startsWith("${r.track.artist} –") })
        }
    }

    @Test
    fun `prende i titoli dello stesso artista anche fuori dai brani in gioco`() {
        val theme = listOf(listOf(testTrack(1, "Vasco Rossi", "Albachiara")))
        val extra = listOf(
            testTrack(2, "Vasco Rossi", "Sally"),
            testTrack(3, "Vasco Rossi", "Vita spericolata"),
            testTrack(4, "Vasco Rossi", "Senza parole"),
            testTrack(5, "Ligabue", "Certe notti"),
            testTrack(6, "Nek", "Laura non c’è"),
        )
        repeat(20) { assertTrue(buildRounds(theme, 1, extra = extra)[0].options.all { it.startsWith("Vasco Rossi –") }) }
    }

    @Test
    fun `se l'artista ha pochi titoli completa con altri artisti`() {
        val pool = listOf(testTrack(1, "Elisa", "Luce"), testTrack(2, "Elisa", "Gli ostacoli del cuore"))
        val extra = listOf(testTrack(3, "Nek", "Laura non c’è"), testTrack(4, "Arisa", "Sincerità"))
        val round = buildRounds(listOf(pool), 1, seeded("pochi"), extra)[0]
        assertEquals(2, round.options.count { it.startsWith("Elisa –") })
    }

    @Test
    fun `le alternative sono nella lingua della canzone, finché bastano`() {
        val italian = listOf("Il cielo", "La notte di San Lorenzo", "Amore mio", "Una strada", "Vorrei", "Le parole")
            .mapIndexed { i, t -> testTrack(i + 1L, "Italiano $i", t) }
        val foreign = listOf("The Night", "Like You Do", "Into the Fire", "What a World", "My Heart")
            .mapIndexed { i, t -> testTrack(i + 50L, "Straniero $i", t) }
        val rounds = buildRounds((italian + foreign).map { listOf(it) }, 11, seeded("lingua"))
        assertEquals(11, rounds.size)
        for (r in rounds) assertEquals(1, r.options.map { it.startsWith("Straniero") }.toSet().size)
        // Una sola straniera: si completa con quello che c'è.
        assertEquals(4, buildRounds(listOf(listOf(foreign[0])), 1, seeded("poche"), italian)[0].options.size)
    }

    @Test
    fun `con l'anno noto preferisce alternative di cinque anni intorno`() {
        fun song(id: Long, artist: String, year: Int) = testTrack(id, artist, "Brano $id", year)
        val extra = listOf(song(2, "B", 1984), song(3, "C", 1987), song(4, "D", 1989), song(5, "E", 2015), song(6, "F", 2020))
        repeat(20) {
            val round = buildRounds(listOf(listOf(song(1, "A", 1985))), 1, extra = extra)[0]
            assertEquals(1L, round.track.id)
            assertFalse(round.options.any { "Brano 5" in it || "Brano 6" in it })
        }
    }

    @Test
    fun `fallisce se non ci sono abbastanza brani`() {
        for (pools in listOf(emptyList(), listOf(listOf(testTrack(1, "A", "x"))))) {
            assertEquals(CatalogErrorKind.Empty, assertThrows(CatalogException::class.java) { buildRounds(pools, 5) }.kind)
        }
    }

    @Test
    fun `considera uguali edizioni diverse dello stesso brano`() {
        val a = testTrack(1, "Vasco Rossi", "Albachiara")
        assertTrue(sameSong(a, testTrack(2, "Vasco Rossi", "Albachiara (Remastered 2017)")))
        assertFalse(sameSong(a, testTrack(3, "Vasco Rossi", "Sally")))
        assertFalse(sameSong(a, testTrack(4, "Elisa", "Albachiara")))
    }
}
