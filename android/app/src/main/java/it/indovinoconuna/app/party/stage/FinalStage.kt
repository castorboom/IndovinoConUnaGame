package it.indovinoconuna.app.party.stage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.indovinoconuna.app.core.model.ScreenPlayer
import it.indovinoconuna.app.core.rng.systemRng
import it.indovinoconuna.app.ui.Avatar
import it.indovinoconuna.app.ui.FormFactor
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.LocalMotion
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.MotionLevel
import it.indovinoconuna.app.ui.animGrow
import it.indovinoconuna.app.ui.animPop
import it.indovinoconuna.app.ui.animRise
import it.indovinoconuna.app.ui.animStamp

/** Sulla TV il podio sta a sinistra e gli altri a destra, così nessuno resta fuori dallo schermo. */
@Composable
internal fun FinalStage(players: List<ScreenPlayer>) {
    if (!LocalWindow.current.isTv) return TouchFinal(players)
    val dims = Ind.dims
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(dims.gap), Alignment.CenterHorizontally) {
        IndText("Partita finita!", Ind.type.displayL, Modifier.animStamp().semantics { heading() }, textAlign = TextAlign.Center)
        players.firstOrNull()?.let {
            IndText(
                "Vince ${it.name}!",
                Ind.type.displayM,
                Modifier.animRise(delayMs = 1400),
                color = Ind.colors.acqua,
                textAlign = TextAlign.Center,
            )
        }
        val others = players.drop(3)
        if (others.isNotEmpty()) {
            Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(48.dp), Alignment.Bottom) {
                Podium(players, Modifier.weight(1.15f))
                Board(others, Modifier.weight(1f).fillMaxHeight(), limit = 7)
            }
        } else {
            Podium(players, Modifier.weight(1f))
        }
    }
}

/** In orizzontale podio e classifica affiancati, in verticale uno sotto l'altra. */
@Composable
private fun TouchFinal(players: List<ScreenPlayer>) {
    val window = LocalWindow.current
    val dims = Ind.dims
    val winner = players.firstOrNull()?.let { "Vince ${it.name}!" }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(dims.gap), Alignment.CenterHorizontally) {
        if (window.compact) {
            IndText(
                listOfNotNull("Partita finita!", winner).joinToString(" "),
                Ind.type.title,
                Modifier.animStamp().semantics { heading() },
                color = Ind.colors.acqua,
                textAlign = TextAlign.Center,
            )
        } else {
            IndText(
                "Partita finita!",
                Ind.type.displayL,
                Modifier.animStamp().semantics { heading() },
                textAlign = TextAlign.Center,
                fit = true,
            )
            if (winner != null) {
                IndText(
                    winner,
                    Ind.type.displayM,
                    Modifier.animRise(delayMs = 1400),
                    color = Ind.colors.acqua,
                    textAlign = TextAlign.Center,
                    fit = true,
                )
            }
        }
        val others = players.drop(3)
        if (window.landscape && others.isNotEmpty()) {
            Row(
                Modifier.widthIn(max = 1100.dp).fillMaxWidth(),
                Arrangement.spacedBy(dims.gapLarge),
                // Dove la classifica non entra tutta il podio deve restare in vista, in alto.
                if (window.compact) Alignment.Top else Alignment.CenterVertically,
            ) {
                Podium(players, Modifier.weight(1f))
                Board(others, Modifier.weight(1f), limit = 7)
            }
        } else {
            Podium(players, Modifier.widthIn(max = 560.dp))
            if (others.isNotEmpty()) Board(others, Modifier.widthIn(max = 720.dp).fillMaxWidth(), limit = 7)
        }
    }
}

/** Podio dei primi tre: i gradini crescono (3°, 2°, 1°), poi i nomi saltano dentro. */
@Composable
private fun Podium(rows: List<ScreenPlayer>, modifier: Modifier = Modifier) {
    val colors = Ind.colors
    val window = LocalWindow.current
    val tv = window.isTv
    val tablet = window.form == FormFactor.Tablet
    // Gradini più alti dove c'è spazio, più bassi dove manca.
    val scale = if (tablet) (if (window.landscape) 1.1f else 1.4f) else if (window.compact) .5f else .8f
    Row(
        modifier.semantics { contentDescription = "Podio" },
        Arrangement.spacedBy(if (tv) 17.dp else 12.dp, Alignment.CenterHorizontally),
        Alignment.Bottom,
    ) {
        // Ordine sul palco: 2° a sinistra, 1° al centro, 3° a destra.
        listOfNotNull(rows.getOrNull(1), rows.getOrNull(0), rows.getOrNull(2)).forEach { row ->
            val place = row.position.coerceIn(1, 3)
            val turn = 3 - place
            val (step, ink) = when (place) {
                1 -> colors.acqua to colors.onAcqua
                2 -> colors.viola to colors.onViola
                else -> colors.corallo to colors.onCorallo
            }
            val height = when (place) {
                1 -> if (tv) 249.dp else 176.dp * scale
                2 -> if (tv) 181.dp else 128.dp * scale
                else -> if (tv) 136.dp else 96.dp * scale
            }
            Column(
                Modifier.weight(1f, fill = false).width(if (tv) 272.dp else if (tablet) 168.dp else 104.dp).semantics(mergeDescendants = true) {},
                Arrangement.spacedBy(if (tv) 20.dp else 12.dp),
                Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier.animPop(delayMs = 600 + turn * 250),
                    Arrangement.spacedBy(4.dp),
                    Alignment.CenterHorizontally,
                ) {
                    Avatar(row.name, row.avatar, size = if (tv) 95.dp else if (tablet) 68.dp else if (window.compact) 36.dp else 48.dp)
                    IndText(
                        row.name,
                        Ind.type.body.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = if (tv) 36.sp else if (tablet) 21.sp else 16.sp,
                            lineHeight = if (tv) 42.sp else if (tablet) 26.sp else 20.sp,
                        ),
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        fit = !tv,
                    )
                    IndText(
                        "${row.score} punti",
                        Ind.type.points.copy(fontSize = if (tv) 25.sp else if (tablet) 16.sp else Ind.type.points.fontSize * .7f),
                        color = colors.inkMuted,
                        maxLines = 1,
                    )
                }
                val corner = if (tv) 22.dp else 14.dp
                Box(
                    Modifier
                        .animGrow(index = turn)
                        .fillMaxWidth()
                        .height(height)
                        .background(step, RoundedCornerShape(topStart = corner, topEnd = corner))
                        .padding(top = if (tv) 16.dp else if (window.compact) 4.dp else 12.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    IndText(
                        "${row.position}",
                        Ind.type.displayL.copy(fontSize = if (tv) 64.sp else if (tablet) 40.sp else 28.sp, lineHeight = if (tv) 70.sp else if (tablet) 46.sp else 34.sp),
                        color = ink,
                    )
                }
            }
        }
    }
}

/**
 * Coriandoli in un solo Canvas, una volta sola. Cadono su tutto lo schermo, margini compresi,
 * qualunque sia il posto occupato da questo elemento.
 */
@Composable
internal fun Confetti(modifier: Modifier = Modifier) {
    val count = when (LocalMotion.current) {
        MotionLevel.Full -> 70
        MotionLevel.Lite -> 22
        MotionLevel.Reduced -> return
    }
    val colors = Ind.colors
    val palette = remember(colors) { listOf(colors.acqua, colors.corallo, colors.viola, colors.risposte[2], colors.verdeMenta) }
    val window = LocalWindow.current
    // Le misure del CSS, ingrandite sulla TV come il resto del palco.
    val unit = if (window.isTv) 1.42f else 1f
    val pieces = remember(count) { confettiPieces(count, systemRng) }
    val clock = remember { mutableFloatStateOf(0f) }
    val origin = remember { arrayOf(Offset.Zero) }
    LaunchedEffect(pieces) {
        val end = pieces.maxOf { it.delay + it.duration }
        val start = withFrameNanos { it } - (clock.floatValue * 1e9f).toLong()
        while (clock.floatValue < end) withFrameNanos { clock.floatValue = (it - start) / 1e9f }
    }
    Canvas(modifier.onPlaced { origin[0] = it.positionInRoot() }) {
        val css = unit * density
        val width = window.widthDp * density
        val height = window.heightDp * density
        for (piece in pieces) {
            val p = (clock.floatValue - piece.delay) / piece.duration
            if (p <= 0f || p >= 1f) continue
            val box = if (piece.shape == 1) Size(8 * css, 18 * css) else Size(12 * css, 12 * css)
            val at = Offset(
                piece.left * width + piece.drift * css * p - origin[0].x,
                -60 * css + p * (height * 1.1f + 40 * css) - origin[0].y,
            )
            val color = palette[piece.color % palette.size]
            val alpha = confettiAlpha(p)
            rotate(piece.turn * p, at + Offset(box.width / 2, box.height / 2)) {
                if (piece.shape == 0) {
                    drawRect(color, at, box, alpha)
                } else {
                    drawRoundRect(color, at, box, CornerRadius(box.width / 2), alpha = alpha)
                }
            }
        }
    }
}
