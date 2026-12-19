package it.indovinoconuna.app.core.text

import it.indovinoconuna.app.core.model.Track
import it.indovinoconuna.app.testing.testTrack
import org.junit.Assert.assertEquals
import org.junit.Test

/** Gli stessi casi di src/lib/language.test.ts. */
class LanguageTest {
    private fun alone(title: String, artist: String = "Nessuno", vararg tags: String): Language {
        val song = testTrack(1, artist, title)
        return languageOf(listOf(song)) { tags.toList() }(song)
    }

    @Test
    fun `riconosce i titoli italiani, anche con parole ambigue`() {
        val titles = listOf(
            "In bicicletta", "A muso duro", "Indietro no", "Le ragazze", "Su quel pianeta libero", "La canzone di Gaston", "Perché no",
        )
        for (t in titles) assertEquals(t, Language.It, alone(t))
    }

    @Test
    fun `riconosce i titoli stranieri`() {
        val titles = listOf(
            "Like a Virgin", "The Music I Like", "All the Things She Said", "Cuando calienta el sol", "Je ne regrette rien",
        )
        for (t in titles) assertEquals(t, Language.Other, alone(t))
    }

    @Test
    fun `il titolo conta più dell'artista`() {
        assertEquals(Language.Other, alone("Never Be the Same", "Alexia", "italiani"))
    }

    @Test
    fun `se il titolo non dice nulla valgono i tag, poi gli altri brani dell'artista`() {
        assertEquals(Language.It, alone("Maometto", "X", "cantautori"))
        assertEquals(Language.Other, alone("Umbrella", "Rihanna", "internazionale"))
        val list: List<Track> = listOf("Roma Roma", "You and the night", "Into the fire")
            .mapIndexed { i, t -> testTrack(i + 1L, "Band", t) }
        assertEquals(Language.Other, languageOf(list)(list[0]))
    }
}
