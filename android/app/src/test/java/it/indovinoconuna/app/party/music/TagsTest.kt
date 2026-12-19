package it.indovinoconuna.app.party.music

import it.indovinoconuna.app.core.catalog.GameTag
import it.indovinoconuna.app.core.catalog.TagIndex
import it.indovinoconuna.app.testing.FakeStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TagsTest {
    private fun tag(name: String, from: Int? = null, to: Int? = null) = GameTag(name, 10, from, to, emptyList())

    private val tags = ('a'..'z').map { tag("$it") }

    /** Ogni tag scelto porta 4 brani. */
    private fun index(total: Int) = TagIndex(tags, total, emptyList()) { it.size * 4 }

    private fun shelf(chosen: List<String>, size: Int, fixed: Boolean) =
        shelfTags(tags, chosen, size, fixed).joinToString("") { it.name }

    @Test
    fun `canzoni consentite secondo i brani`() {
        assertEquals(listOf(5, 10, 15), allowedRounds(TagIndex.Empty, listOf("a")))
        assertEquals(listOf(5, 10, 15), allowedRounds(index(15), emptyList()))
        assertEquals(listOf(5, 10), allowedRounds(index(14), emptyList()))
        assertEquals(emptyList<Int>(), allowedRounds(index(100), listOf("a")))
        assertEquals(listOf(5), allowedRounds(index(100), listOf("a", "b")))
    }

    @Test
    fun `il motivo dei numeri spenti`() {
        assertNull(roundsHint(TagIndex.Empty, emptyList()))
        assertNull(roundsHint(index(15), emptyList()))
        assertEquals("Nel catalogo ci sono 4 brani: al massimo 0 canzoni per partita.", roundsHint(index(4), emptyList()))
        assertEquals("Con questi tag ci sono solo 4 brani: aggiungi altri album.", roundsHint(index(99), listOf("a")))
        assertEquals(
            "Con questi album ci sono 8 brani: al massimo 5 canzoni per partita.",
            roundsHint(index(99), listOf("a", "b")),
        )
    }

    @Test
    fun `ultimi tag salvati e riletti senza quelli spariti`() {
        val store = FakeStore()
        assertEquals(emptyList<String>(), loadLastTags(store))
        saveLastTags(store, listOf("c", "sparito", "a"))
        assertEquals(listOf("c", "sparito", "a"), loadLastTags(store))
        assertEquals(listOf("c", "a"), keepExisting(loadLastTags(store), tags))
        store.entries.keys.toList().forEach { store.entries[it] = "{rotto" }
        assertEquals(emptyList<String>(), loadLastTags(store))
    }

    @Test
    fun `la mensola mostra i primi e quelli scelti`() {
        assertEquals("abcde", shelf(emptyList(), 5, fixed = true))
        assertEquals("abcdexz", shelf(listOf("z", "b", "x"), 5, fixed = false))
    }

    @Test
    fun `sulla TV la mensola non si allunga`() {
        // Escono gli ultimi non scelti: la e, scelta, resta.
        assertEquals("abexz", shelf(listOf("z", "e", "x"), 5, fixed = true))
        assertEquals("abcde", shelf(listOf("a", "b", "c", "d", "e", "z"), 5, fixed = true))
        for (n in 0..tags.size) {
            val chosen = tags.takeLast(n).map { it.name }
            val row = shelfTags(tags, chosen, 9, fixed = true).map { it.name }
            assertEquals(9, row.toSet().size)
            assertEquals(9, row.size)
            assertTrue(n > 9 || row.containsAll(chosen))
        }
        assertEquals(3, shelfTags(tags.take(3), listOf("a"), 9, fixed = true).size)
    }

    @Test
    fun `scegliere e togliere un album`() {
        assertEquals(listOf("a", "b"), toggled(listOf("a"), "b"))
        assertEquals(listOf("b"), toggled(listOf("a", "b"), "a"))
    }

    @Test
    fun testi() {
        assertEquals("1 brano", songs(1))
        assertEquals("1980–1989", years(tag("x", 1980, 1989)))
        assertEquals("1980", years(tag("x", 1980, 1980)))
        assertNull(years(tag("x", 1980)))
        assertEquals("30 brani: nessun album scelto, si gioca con tutto il catalogo", choiceSummary(index(30), emptyList()))
        assertEquals("4 brani da questo album", choiceSummary(index(30), listOf("a")))
        assertEquals("8 brani da 2 album", choiceSummary(index(30), listOf("a", "b")))
        assertEquals("Anni 80", tagTitle("anni 80"))
        assertEquals("L'estate Hip-Hop", tagTitle("l'estate hip-hop"))
    }

    @Test
    fun `tinta uguale al sito`() {
        assertEquals(288, hue("anni 80"))
        assertEquals(289, hue("rock 🎤"))
    }

    @Test
    fun `colonne per larghezza`() {
        assertEquals(5, albumColumns(tv = true, 1920, 1100f, 24f))
        assertEquals(7, albumColumns(tv = true, 1920, 1728f, 24f))
        assertEquals(3, albumColumns(tv = false, 411, 379f, 4f))
        assertEquals(4, albumColumns(tv = false, 800, 576f, 4f))
    }
}
