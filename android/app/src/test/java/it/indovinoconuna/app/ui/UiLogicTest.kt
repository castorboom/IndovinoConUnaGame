package it.indovinoconuna.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.unit.TextUnit
import it.indovinoconuna.app.core.party.AVATARS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiLogicTest {
    @Test
    fun `i fotogrammi chiave usano la curva su ogni tratto`() {
        val linear = Keyframes(LinearEasing, 0f to 40f, .6f to -6f, 1f to 0f)
        assertEquals(40f, linear.at(0f), 0f)
        assertEquals(17f, linear.at(.3f), .001f)
        assertEquals(-6f, linear.at(.6f), .001f)
        assertEquals(-3f, linear.at(.8f), .001f)
        assertEquals(0f, linear.at(1f), 0f)
        // Una proprietà che il CSS non nomina più resta al suo ultimo valore.
        assertEquals(1f, Keyframes(EasePop, 0f to 0f, .7f to 1f).at(.9f), 0f)
        assertTrue((1..9).any { EasePop.transform(it / 10f) > 1f })
    }

    @Test
    fun `l'anello del fuoco sta fuori dalla forma con gli angoli allargati`() {
        val shape = Outline.Rounded(RoundRect(Rect(0f, 0f, 100f, 50f), CornerRadius(22f)))
        val ring = shape.grown(7f)
        assertEquals(Rect(-7f, -7f, 107f, 57f), Rect(ring.left, ring.top, ring.right, ring.bottom))
        assertEquals(29f, ring.topLeftCornerRadius.x, 0f)
    }

    @Test
    fun `il codice si compone dalla griglia`() {
        assertEquals("A", typeCode("", 'a', error = false))
        assertEquals("ABCD", typeCode("ABCD", 'E', error = false))
        assertEquals("E", typeCode("ABCD", 'E', error = true))
        assertEquals("ABE", typeCode("AB", 'E', error = true))
        assertEquals("AB", typeCode("AB", '0', error = false))
    }

    @Test
    fun `il taglio del testo non spezza le emoji`() {
        assertEquals("ab", clip("ab", 3))
        assertEquals("ab", clip("ab🎤", 3))
        assertEquals("ab🎤", clip("ab🎤c", 4))
    }

    @Test
    fun `sulla TV nessun testo sotto i 24`() {
        val sizes: List<TextUnit> = with(TvType) {
            listOf(displayL, displayM, caps, points, title, bodyL, body, label, caption, answerTitle, answerArtist, button)
        }.map { it.fontSize }
        assertTrue(sizes.all { it.value >= 24f })
    }

    @Test
    fun `ogni avatar ha la sua immagine`() {
        AVATARS.forEach { assertNotNull(it, avatarImage(it)) }
        assertEquals(AVATARS.size, AVATARS.map(::avatarImage).toSet().size)
        assertNull(avatarImage("🦖"))
    }

    @Test
    fun `barre dell'equalizzatore e misure delle copertine`() {
        (0..6).forEach { bar -> (0..30).forEach { assertTrue(equalizerBar(bar, it / 10f) in .25f..1f) } }
        assertEquals(.25f, equalizerBar(0, 0f), .001f)
        assertEquals(1f, equalizerBar(0, 1.1f), .001f)
        assertEquals(listOf(100, 300, 600, 600), listOf(64, 249, 480, 900).map(::coverPixels))
    }

    @Test
    fun `tutte le icone si costruiscono`() {
        with(IndIcons) {
            listOf(
                Info, Heart, Stats, Help, Close, Play, Stop, Square, Note, Volume,
                Thumb, Users, Tv, Phone, Expand, Back, Cast, Check,
            )
        }.forEach { assertTrue(it.name, it.root.iterator().hasNext()) }
    }

    @Test
    fun `appena arrivato il fuoco un OK si ignora, anche tenuto premuto`() {
        var now = 0L
        val guard = LandingGuard { now }
        // Un elemento raggiunto con le frecce risponde subito.
        assertFalse(guard.stops(KeyEventType.KeyDown, 0))
        guard.arrived()
        // Il rilascio della pressione che ha aperto la pagina.
        assertTrue(guard.stops(KeyEventType.KeyUp, 0))
        now = 399
        assertTrue(guard.stops(KeyEventType.KeyDown, 0))
        now = 2_000
        assertTrue(guard.stops(KeyEventType.KeyDown, 1))
        assertTrue(guard.stops(KeyEventType.KeyUp, 0))
        assertFalse(guard.stops(KeyEventType.KeyDown, 0))
        assertFalse(guard.stops(KeyEventType.KeyUp, 0))
    }
}
