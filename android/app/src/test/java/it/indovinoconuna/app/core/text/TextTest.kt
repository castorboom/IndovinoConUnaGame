package it.indovinoconuna.app.core.text

import it.indovinoconuna.app.core.rng.randomSeed
import it.indovinoconuna.app.core.rng.seeded
import it.indovinoconuna.app.core.rng.shuffle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** I valori attesi vengono dalle funzioni TypeScript del sito. */
class TextTest {
    @Test
    fun `normalizza accenti e punteggiatura`() {
        mapOf(
            "Max Gazzè" to "max gazze",
            "Coma_Cose" to "coma cose",
            "Al Bano & Romina Power" to "al bano e romina power",
            "Straße" to "stra e",
            "L’Aura" to "l aura",
            "  --  " to "",
        ).forEach { (input, expected) -> assertEquals(expected, normalize(input)) }
    }

    @Test
    fun `estrae il titolo base`() {
        mapOf(
            "Luce (Tramonti a nord est)" to "Luce",
            "Albachiara - Remastered 2017" to "Albachiara",
            "(Se) Fosse" to "(Se) Fosse",
            "A - B - C" to "A",
            "A-B" to "A-B",
            "Titolo\u00a0(Live)" to "Titolo",
            "Sally [Live]" to "Sally",
        ).forEach { (input, expected) -> assertEquals(expected, baseTitle(input)) }
    }

    @Test
    fun `estrae l'artista principale`() {
        mapOf(
            "Elisa & Matilda De Angelis" to "Elisa",
            "Zucchero feat. Sting" to "Zucchero",
            "Elisa con Tizio" to "Elisa",
            "Fabio Concato" to "Fabio Concato",
            "Elodie ft. Marracash" to "Elodie",
            "Simone Cristicchi, X" to "Simone Cristicchi",
            "A With B" to "A",
            "àcon b" to "à",
            "\u00a0Nek\ufeff" to "Nek",
            "& Solo" to "& Solo",
        ).forEach { (input, expected) -> assertEquals(expected, primaryArtist(input)) }
    }

    @Test
    fun `riconosce le versioni alternative`() {
        for (title in listOf("Sally (Live)", "Vivere - Remastered", "Live!", "versioneè")) assertTrue(title, isAlternateVersion(title))
        for (title in listOf("Vivere", "Olivetti", "Mixtape", "Remixato")) assertFalse(title, isAlternateVersion(title))
    }

    @Test
    fun `divide l'opzione in titolo e artista`() {
        assertEquals("Luce" to "Elisa", splitOption("Elisa – Luce"))
        assertEquals("Uno – Due" to "A", splitOption("A – Uno – Due"))
        assertEquals("Senza artista" to null, splitOption("Senza artista"))
    }

    @Test
    fun `assegna a ogni nome lo stesso colore del sito`() {
        val colors = listOf("viola", "acqua", "corallo", "menta")
        fun color(name: String) = colors[(stableHash(name) % 4).toInt()]
        assertEquals(listOf("viola", "menta", "viola"), listOf("Anna", "Luca", "Squadra Blu").map(::color))
    }

    @Test
    fun `il generatore dà gli stessi numeri del sito`() {
        fun first(seed: String) = seeded(seed).let { rnd -> List(4) { (rnd() * 4294967296.0).toLong() } }
        assertEquals(listOf(3079946387, 1488242721, 1149230787, 1078269322), first("test"))
        assertEquals(listOf(1360413048, 1641764609, 3356882890, 2999322983), first("è🎤"))
    }

    @Test
    fun `il mescolamento è deterministico a parità di seme`() {
        val items = (1..8).toList()
        assertEquals(listOf(5, 4, 7, 6, 3, 2, 8, 1), shuffle(items, seeded("20261213")))
        assertEquals(listOf(5, 4, 2, 1, 8, 6, 7, 3), shuffle(items, seeded("20261214")))
        assertEquals(items, shuffle(items, seeded("x")).sorted())
        assertNotEquals(randomSeed(), randomSeed())
    }
}
