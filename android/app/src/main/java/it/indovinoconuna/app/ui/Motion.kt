package it.indovinoconuna.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay

val EaseOut: Easing = CubicBezierEasing(.2f, .8f, .2f, 1f)

/** Va oltre il traguardo e torna: limitare sempre l'alpha a 0..1. */
val EasePop: Easing = CubicBezierEasing(.34f, 1.56f, .64f, 1f)
val EaseInOut: Easing = CubicBezierEasing(.42f, 0f, .58f, 1f)

const val FAST_MS = 180
const val BASE_MS = 420
const val STAGGER_MS = 90

/** Fotogrammi chiave del CSS: la curva vale per ogni tratto, non per l'animazione intera. */
internal class Keyframes(private val easing: Easing, private vararg val stops: Pair<Float, Float>) {
    fun at(progress: Float): Float {
        val next = stops.indexOfFirst { it.first >= progress }
        if (next < 0) return stops.last().second
        if (next == 0) return stops.first().second
        val (from, a) = stops[next - 1]
        val (to, b) = stops[next]
        return a + (b - a) * easing.transform((progress - from) / (to - from))
    }
}

private object Rest : State<Float> {
    override val value = 1f
}

/**
 * Avanzamento lineare 0→1 che riparte quando cambia [key]. Con chiave null, o con le animazioni spente,
 * è già a riposo. Va letto solo dentro graphicsLayer o in fase di disegno.
 */
@Composable
internal fun rememberProgress(key: Any?, durationMs: Int, delayMs: Int = 0): State<Float> {
    if (key == null || LocalMotion.current == MotionLevel.Reduced) return Rest
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(progress) { progress.animateTo(1f, tween(durationMs, delayMs, LinearEasing)) }
    return progress.asState()
}

private fun Modifier.animated(progress: State<Float>, block: GraphicsLayerScope.(Float) -> Unit): Modifier =
    if (progress === Rest) {
        this
    } else {
        graphicsLayer {
            // Niente strato fuori schermo durante la dissolvenza: costa, e taglierebbe l'anello del fuoco.
            compositingStrategy = CompositingStrategy.ModulateAlpha
            block(progress.value)
        }
    }

private fun GraphicsLayerScope.scale(value: Float) {
    scaleX = value
    scaleY = value
}

// Per tutte le anim*: ripartono quando cambia `key`; con `key` null l'elemento è già a riposo.

private val popA = Keyframes(EasePop, 0f to 0f, .7f to 1f)
private val popS = Keyframes(EasePop, 0f to .6f, .7f to 1.06f, 1f to 1f)

@Composable
fun Modifier.animPop(key: Any? = Unit, index: Int = 0, delayMs: Int = 0): Modifier =
    animated(rememberProgress(key, BASE_MS, index * STAGGER_MS + delayMs)) {
        alpha = popA.at(it).coerceIn(0f, 1f)
        scale(popS.at(it))
    }

@Composable
fun Modifier.animRise(key: Any? = Unit, index: Int = 0, delayMs: Int = 0): Modifier =
    animated(rememberProgress(key, BASE_MS, index * STAGGER_MS + delayMs)) {
        val p = EaseOut.transform(it)
        alpha = p
        translationY = (1 - p) * 24 * density
    }

@Composable
fun Modifier.animDrop(key: Any? = Unit, index: Int = 0): Modifier =
    animated(rememberProgress(key, BASE_MS, index * STAGGER_MS)) {
        val p = EaseOut.transform(it)
        alpha = p
        translationY = (p - 1) * 16 * density
    }

private val dealA = Keyframes(EaseOut, 0f to 0f, .6f to 1f)
private val dealY = Keyframes(EaseOut, 0f to 40f, .6f to -6f, 1f to 0f)
private val dealR = Keyframes(EaseOut, 0f to -3f, .6f to .5f, 1f to 0f)
private val dealS = Keyframes(EaseOut, 0f to .92f, .6f to 1.02f, 1f to 1f)
internal const val DEAL_MS = 560
internal const val DEAL_STAGGER_MS = 110

internal fun GraphicsLayerScope.deal(p: Float) {
    compositingStrategy = CompositingStrategy.ModulateAlpha
    alpha = dealA.at(p).coerceIn(0f, 1f)
    translationY = dealY.at(p) * density
    rotationZ = dealR.at(p)
    scale(dealS.at(p))
}

@Composable
fun Modifier.animDeal(key: Any? = Unit, index: Int = 0): Modifier =
    animated(rememberProgress(key, DEAL_MS, index * DEAL_STAGGER_MS)) { deal(it) }

private val stampA = Keyframes(EasePop, 0f to 0f, .6f to 1f)
private val stampS = Keyframes(EasePop, 0f to 2.2f, .6f to .92f, 1f to 1f)
private val stampR = Keyframes(EasePop, 0f to -12f, .6f to 2f, 1f to 0f)

@Composable
fun Modifier.animStamp(key: Any? = Unit, delayMs: Int = 0): Modifier =
    animated(rememberProgress(key, 520, delayMs)) {
        alpha = stampA.at(it).coerceIn(0f, 1f)
        rotationZ = stampR.at(it)
        scale(stampS.at(it))
    }

private val shakeX = Keyframes(EaseInOut, 0f to 0f, .2f to -10f, .4f to 9f, .6f to -6f, .8f to 4f, 1f to 0f)
internal const val SHAKE_MS = 480

internal fun GraphicsLayerScope.shake(p: Float) {
    translationX = shakeX.at(p) * density
}

@Composable
fun Modifier.animShake(key: Any? = Unit): Modifier = animated(rememberProgress(key, SHAKE_MS)) { shake(it) }

private val flipA = Keyframes(EaseOut, 0f to 0f, .6f to 1f)
private val flipR = Keyframes(EaseOut, 0f to -100f, .6f to 12f, 1f to 0f)
private val flipS = Keyframes(EaseOut, 0f to .8f, .6f to 1.04f, 1f to 1f)

/** Sui dispositivi deboli il giro della carta diventa una dissolvenza che cresce. */
@Composable
fun Modifier.animFlip(key: Any? = Unit): Modifier {
    val full = LocalMotion.current == MotionLevel.Full
    return animated(rememberProgress(key, 650)) {
        if (full) {
            alpha = flipA.at(it).coerceIn(0f, 1f)
            rotationY = flipR.at(it)
            // Le 900 unità di prospettiva del CSS, a 72 px per unità di RenderNode.
            cameraDistance = 12.5f * density
            scale(flipS.at(it))
        } else {
            val p = EaseOut.transform(it)
            alpha = p
            scale(.8f + .2f * p)
        }
    }
}

@Composable
fun Modifier.animGrow(key: Any? = Unit, index: Int = 0): Modifier =
    animated(rememberProgress(key, 700, index * 120)) {
        transformOrigin = TransformOrigin(.5f, 1f)
        scaleY = EasePop.transform(it)
    }

private val burstA = Keyframes(EaseOut, 0f to 0f, .25f to 1f)
private val burstY = Keyframes(EaseOut, 0f to 20f, .25f to 0f, .45f to 0f, 1f to -8f)
private val burstS = Keyframes(EaseOut, 0f to .5f, .25f to 1.15f, .45f to 1f)

@Composable
fun Modifier.animBurst(key: Any? = Unit): Modifier =
    animated(rememberProgress(key, 1000)) {
        alpha = burstA.at(it).coerceIn(0f, 1f)
        translationY = burstY.at(it) * density
        scale(burstS.at(it))
    }

/**
 * Legge [source] a ogni fotogramma (Full) o ogni 100 ms (Lite, Reduced) finché [running].
 * Lo stato va letto in fase di disegno; per i secondi interi usare derivedStateOf.
 */
@Composable
fun rememberElapsed(key: Any?, running: Boolean, source: () -> Float): State<Float> {
    val read by rememberUpdatedState(source)
    val full = LocalMotion.current == MotionLevel.Full
    val elapsed = remember(key) { mutableFloatStateOf(source()) }
    LaunchedEffect(elapsed, running, full) {
        elapsed.floatValue = read()
        while (running) {
            // Anche a passi lunghi si aspetta un fotogramma: in background l'orologio di Compose si ferma.
            if (!full) delay(84)
            withFrameNanos {}
            elapsed.floatValue = read()
        }
    }
    return elapsed
}
