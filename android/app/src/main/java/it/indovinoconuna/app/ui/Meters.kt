package it.indovinoconuna.app.ui

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val CubicOut = Easing { 1 - (1 - it) * (1 - it) * (1 - it) }

/** Numero che conta fino al nuovo valore; sui dispositivi deboli ci salta. */
@Composable
fun CounterText(
    value: Int,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Ind.colors.ink,
    suffix: String = "",
) {
    val spec = if (LocalMotion.current == MotionLevel.Full) tween<Int>(900, easing = CubicOut) else snap()
    val shown = animateIntAsState(value, spec, label = "punti")
    val measurer = rememberTextMeasurer()
    // Lo spazio è già quello del valore finale: mentre conta si ridisegna il numero, non la riga.
    IndText(
        "$value$suffix",
        style,
        modifier.drawWithContent {
            val now = shown.value
            if (now == value) {
                drawContent()
            } else {
                val text = measurer.measure("$now$suffix", style, softWrap = false, maxLines = 1)
                drawText(text, color, Offset(size.width - text.size.width, 0f))
            }
        },
        color,
        maxLines = 1,
    )
}

/**
 * Barra di avanzamento: [unlocked] è la parte già ascoltabile, [marks] le tacche dei passi (0..1).
 * [fraction] viene letta solo in fase di disegno.
 */
@Composable
fun ProgressBar(
    fraction: () -> Float,
    modifier: Modifier = Modifier,
    unlocked: Float = 1f,
    marks: List<Float> = emptyList(),
    height: Dp = 8.dp,
) {
    val colors = Ind.colors
    Box(
        modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(50)).drawBehind {
            fun bar(color: Color, to: Float) =
                drawRect(color, size = Size(size.width * to.coerceIn(0f, 1f), size.height))
            bar(colors.line, 1f)
            if (unlocked < 1f) bar(colors.acquaSoft, unlocked)
            bar(colors.acqua, fraction())
            marks.forEach {
                drawRect(colors.surface, Offset(size.width * it - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
            }
        },
    )
}

/** Timer ad anello: acqua, poi corallo che pulsa negli ultimi 5 secondi. [fraction] è il tempo che resta (1→0). */
@Composable
fun TimerRing(fraction: () -> Float, seconds: Int, size: Dp, modifier: Modifier = Modifier) {
    val colors = Ind.colors
    val urgent = seconds in 1..5
    val beat = if (urgent && LocalMotion.current != MotionLevel.Reduced) {
        rememberInfiniteTransition(label = "urgenza")
            .animateFloat(1f, 1.04f, infiniteRepeatable(tween(500, easing = EaseInOut), RepeatMode.Reverse), "battito")
    } else {
        null
    }
    val stroke = maxOf(6.dp, size / 12)
    Box(
        modifier
            .size(size)
            .clearAndSetSemantics { contentDescription = "$seconds secondi" }
            .graphicsLayer {
                val s = beat?.value ?: 1f
                scaleX = s
                scaleY = s
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val width = stroke.toPx()
            val corner = Offset(width / 2, width / 2)
            val ring = Size(this.size.width - width, this.size.height - width)
            drawArc(colors.surfaceHigh, 0f, 360f, false, corner, ring, style = Stroke(width))
            val sweep = 360f * fraction().coerceIn(0f, 1f)
            if (sweep > 0f) {
                val bar = if (urgent) colors.corallo else colors.acqua
                drawArc(bar, -90f, sweep, false, corner, ring, style = Stroke(width, cap = StrokeCap.Round))
            }
        }
        val tick = rememberProgress(if (urgent) seconds else null, 400)
        val digits = (size.value * .36f / LocalDensity.current.fontScale).sp
        IndText(
            "$seconds",
            Ind.type.displayL.copy(fontSize = digits, lineHeight = digits * 1.2f),
            Modifier.graphicsLayer {
                val s = 1.35f - .35f * EaseOut.transform(tick.value)
                scaleX = s
                scaleY = s
            },
            maxLines = 1,
        )
    }
}

private val EQ_OFFSETS = floatArrayOf(0f, .35f, .15f, .6f, .25f, .5f, .1f)
private const val EQ_SECONDS = 1.1f

/** Altezza (0,25..1) di una barra: va e torna ogni 1,1 s, ciascuna col suo anticipo. */
internal fun equalizerBar(index: Int, seconds: Float): Float {
    val turn = (seconds + EQ_OFFSETS[index]) / EQ_SECONDS % 2
    return .25f + .75f * EaseInOut.transform(if (turn <= 1) turn else 2 - turn)
}

/** Sette barre in un solo Canvas. L'altezza la decide [modifier]; ferme quando non suona nulla. */
@Composable
fun Equalizer(playing: Boolean, modifier: Modifier = Modifier, color: Color = Ind.colors.acqua) {
    val motion = LocalMotion.current
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, motion) {
        if (!playing || motion == MotionLevel.Reduced) return@LaunchedEffect
        val from = clock.floatValue
        val start = withFrameNanos { it }
        while (true) {
            if (motion == MotionLevel.Lite) delay(50)
            withFrameNanos { clock.floatValue = (from + (it - start) / 1e9f) % (2 * EQ_SECONDS) }
        }
    }
    val tv = LocalWindow.current.isTv
    val bar = if (tv) 9.dp else 6.dp
    val gap = if (tv) 8.dp else 6.dp
    val least = Modifier.sizeIn(minWidth = bar * EQ_OFFSETS.size + gap * (EQ_OFFSETS.size - 1), minHeight = if (tv) 40.dp else 20.dp)
    // Un Box e non un Canvas: senza un'altezza data da fuori il Canvas misura zero, e le barre non si vedono.
    Box(
        modifier.then(least).drawBehind {
            val width = bar.toPx()
            val step = width + gap.toPx()
            val left = (size.width - step * EQ_OFFSETS.size + gap.toPx()) / 2
            EQ_OFFSETS.indices.forEach { i ->
                val h = size.height * equalizerBar(i, clock.floatValue)
                drawRoundRect(color, Offset(left + i * step, size.height - h), Size(width, h), CornerRadius(width / 2))
            }
        },
    )
}
