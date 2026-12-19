package it.indovinoconuna.app.party.stage

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import it.indovinoconuna.app.core.rng.seeded
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StageLogicTest {
    @Test
    fun `conto alla rovescia e punti in palio`() {
        assertEquals(1f, timeLeft(0f), 0f)
        assertEquals(.5f, timeLeft(15f), .0001f)
        assertEquals(0f, timeLeft(45f), 0f)
        assertEquals(listOf(30, 30, 29, 1, 0, 0), listOf(0f, .5f, 1f, 29.9f, 30f, 99f).map(::secondsLeft))
        assertEquals(1000, livePoints(0f, .1f))
        assertEquals(850, livePoints(5f, .25f))
        assertEquals(100, livePoints(30f, .1f))
        // Tra uno scatto e l'altro il numero non cambia.
        assertEquals(livePoints(5f, .25f), livePoints(5.2f, .25f))
    }

    @Test
    fun `le righe della classifica stanno nello spazio`() {
        assertEquals(8, fitRows(760, rows = 8, limit = 8))
        assertEquals(3, fitRows(760, rows = 3, limit = 8))
        assertEquals(8, fitRows(720, rows = 30, limit = 8))
        // Non entrano tutte: una in meno lascia il posto a «…e altri n».
        assertEquals(7, fitRows(660, rows = 8, limit = 8))
        assertEquals(1, fitRows(10, rows = 8, limit = 8))
        for (height in 125..900) for (rows in 1..30) {
            val n = fitRows(height, rows, 8)
            assertTrue(n * 85 + (if (rows > n) 40 else -8) <= height)
        }
    }

    @Test
    fun `gli ascolti si aprono e si riempiono in proporzione ai secondi`() {
        val segments = stepSegments(350f, 10f)
        assertEquals(listOf(10f, 10f, 20f, 40f, 80f, 140f), segments.map { it.width })
        assertEquals(listOf(0f, 20f, 40f, 70f, 120f, 210f), segments.map { it.x })
        assertEquals(listOf(1f, 1f, .5f, 0f, 0f, 0f), segments.map { segmentFill(it, step = 2, elapsed = 3f) })
        // Un ascolto ancora chiuso resta vuoto anche se il tempo lo supera.
        assertEquals(0f, segmentFill(segments[3], step = 2, elapsed = 8f), 0f)
    }

    @Test
    fun `le etichette strette non si sovrappongono`() {
        assertEquals(listOf(0, 48, 180), labelPositions(listOf(5f, 25f, 200f), listOf(40, 40, 40), 8))
    }

    @Test
    fun `i coriandoli entrano ed escono in dissolvenza`() {
        assertEquals(listOf(0f, 1f, 0f), listOf(0f, .1f, 1f).map(::confettiAlpha))
        val pieces = confettiPieces(70, seeded("test"))
        assertEquals(70, pieces.size)
        assertTrue(pieces.all { it.left in 0f..1f && it.delay + it.duration <= 6.4f && it.drift in -120f..120f })
    }

    @Test
    fun `il QR si rilegge`() {
        val url = "https://indovinoconuna.it/party/play/KWM8"
        val matrix = qrMatrix(url)
        val scale = 8
        val side = matrix.width * scale
        val pixels = IntArray(side * side) { if (matrix.get(it % side / scale, it / side / scale)) 0xFF000000.toInt() else -1 }
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(side, side, pixels)))
        assertEquals(url, QRCodeReader().decode(bitmap, mapOf(DecodeHintType.TRY_HARDER to true)).text)
        // Il margine è di un modulo.
        assertEquals(1, matrix.enclosingRectangle[0])
    }
}
