package it.indovinoconuna.app.party.stage

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import it.indovinoconuna.app.core.party.ROUND_MS
import it.indovinoconuna.app.core.party.STEPS
import it.indovinoconuna.app.core.party.points
import it.indovinoconuna.app.core.party.stepSeconds
import it.indovinoconuna.app.core.rng.Rng
import kotlin.math.ceil
import kotlin.math.floor

/** Tempo che resta nel round online, da 1 a 0. */
internal fun timeLeft(elapsed: Float): Float = (1 - elapsed * 1000 / ROUND_MS).coerceIn(0f, 1f)

internal fun secondsLeft(elapsed: Float): Int = ceil(ROUND_MS / 1000 - elapsed).toInt().coerceIn(0, (ROUND_MS / 1000).toInt())

/** Punti in palio, aggiornati a scatti di [step] secondi: a ogni fotogramma non si leggerebbero. */
internal fun livePoints(elapsed: Float, step: Float): Int =
    points((floor(elapsed / step + .001f) * step * 1000).toLong(), 1)

// Misure della classifica in pixel di progetto (LeaderboardList sulla TV).
private const val BOARD_ROW = 85
private const val BOARD_MORE = 40

/** Righe di classifica che entrano in [height]: sulla TV non si scorre, il resto diventa «…e altri n». */
internal fun fitRows(height: Int, rows: Int, limit: Int): Int {
    if (rows <= limit && rows * BOARD_ROW - 8 <= height) return rows
    return ((height - BOARD_MORE) / BOARD_ROW).coerceIn(1, limit)
}

/** Un ascolto della modalità in presenza: da [from] a [to] secondi. */
internal class Segment(val from: Int, val to: Int, val x: Float, val width: Float)

internal fun stepSegments(width: Float, gap: Float): List<Segment> {
    val unit = (width - gap * (STEPS.size - 1)) / STEPS.last()
    return STEPS.mapIndexed { i, to ->
        val from = STEPS.getOrElse(i - 1) { 0 }
        Segment(from, to, from * unit + i * gap, (to - from) * unit)
    }
}

/** Quanto è piena la barra di un ascolto (0..1): quelli non ancora aperti restano vuoti. */
internal fun segmentFill(segment: Segment, step: Int, elapsed: Float): Float =
    if (segment.to > stepSeconds(step)) 0f else ((elapsed - segment.from) / (segment.to - segment.from)).coerceIn(0f, 1f)

/** Etichette centrate sui [centers], spostate quanto basta perché non si tocchino: i primi due ascolti sono strettissimi. */
internal fun labelPositions(centers: List<Float>, widths: List<Int>, gap: Int): List<Int> {
    var free = 0
    return centers.mapIndexed { i, center ->
        val x = maxOf(free, (center - widths[i] / 2f).toInt())
        free = x + widths[i] + gap
        x
    }
}

/** Un coriandolo: lunghezze in unità CSS, posizione iniziale in frazione dello schermo. */
internal class ConfettiPiece(
    val left: Float,
    val delay: Float,
    val duration: Float,
    val drift: Float,
    val turn: Float,
    val color: Int,
    val shape: Int,
)

internal fun confettiPieces(count: Int, rnd: Rng): List<ConfettiPiece> = List(count) { i ->
    ConfettiPiece(
        left = rnd().toFloat(),
        delay = rnd().toFloat() * 1.6f,
        duration = 2.6f + rnd().toFloat() * 2.2f,
        drift = (rnd().toFloat() - .5f) * 240,
        turn = 360 + rnd().toFloat() * 720,
        color = i,
        shape = i % 3,
    )
}

internal fun confettiAlpha(progress: Float): Float =
    (if (progress < .1f) progress / .1f else (1 - progress) / .9f).coerceIn(0f, 1f)

/** Un modulo per punto, margine compreso: a ingrandirlo pensa il disegno, senza sfumature. */
internal fun qrMatrix(text: String): BitMatrix = QRCodeWriter().encode(
    text,
    BarcodeFormat.QR_CODE,
    0,
    0,
    mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M),
)
