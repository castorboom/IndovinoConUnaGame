package it.indovinoconuna.app.ui

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent as ComposeKeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import androidx.core.view.ViewCompat
import kotlinx.coroutines.launch

/** Rettangolo del contorno allargato di [by] pixel per lato, angoli compresi. */
internal fun Outline.grown(by: Float): RoundRect {
    val rect = if (this is Outline.Rounded) roundRect else RoundRect(bounds)
    fun CornerRadius.grown() = CornerRadius(x + by, y + by)
    return RoundRect(
        rect.left - by,
        rect.top - by,
        rect.right + by,
        rect.bottom + by,
        rect.topLeftCornerRadius.grown(),
        rect.topRightCornerRadius.grown(),
        rect.bottomRightCornerRadius.grown(),
        rect.bottomLeftCornerRadius.grown(),
    )
}

internal fun RoundRect.toPath(): Path = Path().also { it.addRoundRect(this) }

/**
 * Fuoco e pressione in un solo strato: ingrandimento, e anello giallo fuori dalla forma
 * (staccato dal bordo, perché su alcuni colori delle risposte il giallo non si vedrebbe).
 * [layer] aggiunge altre trasformazioni allo stesso strato.
 */
@Composable
internal fun Modifier.interactive(
    shape: Shape,
    source: InteractionSource,
    focusScale: Float,
    pressScale: Float = 1f,
    layer: (GraphicsLayerScope.() -> Unit)? = null,
): Modifier {
    // Non dagli eventi di [source]: se il fuoco arriva nello stesso istante della pagina nessuno li ascolta ancora,
    // e l'elemento resterebbe scelto ma senza anello.
    var focused by remember { mutableStateOf(false) }
    val pressed by source.collectIsPressedAsState()
    val tv = LocalWindow.current.isTv
    val spec = if (LocalMotion.current == MotionLevel.Reduced) snap<Float>() else tween(FAST_MS, easing = EaseOut)
    val focus = animateFloatAsState(if (focused) 1f else 0f, spec, label = "fuoco")
    val press = animateFloatAsState(if (pressed) pressScale else 1f, spec, label = "pressione")
    val ringColor = Ind.colors.focus
    val gapColor = Ind.colors.surface
    val ring = Ind.dims.focusRing
    val gap = Ind.dims.focusGap
    return onFocusChanged { focused = it.isFocused }
        .zIndex(if (focused) 1f else 0f)
        .graphicsLayer {
            layer?.invoke(this)
            val s = press.value * if (tv) 1 + (focusScale - 1) * focus.value else 1f
            scaleX *= s
            scaleY *= s
        }
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val gapPath = outline.grown(gap.toPx() / 2).toPath()
            val ringPath = outline.grown(gap.toPx() + ring.toPx() / 2).toPath()
            val gapStroke = Stroke(gap.toPx() + 1)
            val ringStroke = Stroke(ring.toPx())
            onDrawWithContent {
                drawContent()
                val alpha = focus.value
                if (alpha > 0f) {
                    drawPath(gapPath, gapColor, alpha, gapStroke)
                    drawPath(ringPath, ringColor, alpha, ringStroke)
                }
            }
        }
}

/** Cliccabile con dito, tastiera e telecomando. Va PRIMA di clip e background, o l'anello viene tagliato. */
@Composable
fun Modifier.indClickable(
    shape: Shape,
    enabled: Boolean = true,
    selected: Boolean? = null,
    focusScale: Float = 1.04f,
    pressScale: Float = .97f,
    role: Role = Role.Button,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    return interactive(shape, source, focusScale, pressScale)
        .clickable(source, indication = null, enabled = enabled, role = role, onClick = onClick)
        .then(if (selected == null) Modifier else Modifier.semantics { this.selected = selected })
}

/** Come [indClickable], per un interruttore. */
@Composable
internal fun Modifier.indToggle(shape: Shape, checked: Boolean, onChange: (Boolean) -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    return interactive(shape, source, focusScale = 1.02f, pressScale = .97f)
        .toggleable(checked, source, indication = null, role = Role.Switch, onValueChange = onChange)
}

/** Prende il fuoco ma non fa nulla: tiene un punto d'appoggio al telecomando. */
@Composable
fun Modifier.indFocusable(shape: Shape, focusScale: Float = 1.04f): Modifier {
    val source = remember { MutableInteractionSource() }
    return interactive(shape, source, focusScale).focusable(interactionSource = source)
}

/**
 * Sulla TV dà il fuoco a questo elemento quando compare, quando cambia [key] e quando [enabled] diventa true.
 * Uno solo per schermata e fase. Sul touch non fa nulla: aprirebbe la tastiera.
 */
@Composable
fun Modifier.initialFocus(key: Any?, enabled: Boolean = true): Modifier {
    if (!LocalWindow.current.isTv) return this
    val requester = remember { FocusRequester() }
    val guard = remember { LandingGuard(SystemClock::uptimeMillis) }
    val input = LocalInputModeManager.current
    LaunchedEffect(key, enabled) {
        if (!enabled) return@LaunchedEffect
        // L'elemento può non essere ancora al suo posto: si riprova per qualche fotogramma.
        repeat(10) {
            withFrameNanos {}
            // Alcuni box partono in modalità touch, dove i bottoni rifiutano il fuoco.
            if (input.inputMode != InputMode.Keyboard) input.requestInputMode(InputMode.Keyboard)
            if (requester.requestFocus()) {
                guard.arrived()
                return@LaunchedEffect
            }
        }
    }
    return onPreviewKeyEvent(guard::stops).focusRequester(requester)
}

/**
 * Col telecomando viene spontaneo premere OK due volte. Se la prima cambia pagina, la seconda cadrebbe
 * sull'elemento che ha appena ricevuto il fuoco: per un attimo quell'elemento non risponde.
 */
internal class LandingGuard(private val clock: () -> Long) {
    private var landedAt: Long? = null

    /** Il tasto premuto adesso è partito da qui, e non è il resto di una pressione cominciata altrove. */
    private var started = false

    fun arrived() {
        landedAt = clock()
        started = false
    }

    fun stops(event: ComposeKeyEvent): Boolean = event.key in OK_KEYS && stops(event.type, event.nativeKeyEvent.repeatCount)

    fun stops(type: KeyEventType, repeats: Int): Boolean {
        if (type == KeyEventType.KeyDown && repeats == 0) {
            started = landedAt?.let { clock() - it >= LANDING_MS } ?: true
        }
        return !started
    }
}

private const val LANDING_MS = 400L
private val OK_KEYS = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)

/**
 * Tasti play e pausa del telecomando, dovunque sia il fuoco (sullo Schermo non c'è nulla da selezionare).
 * Se non li consumasse nessuno il sistema farebbe ripartire l'ultima app di musica, sopra il gioco.
 */
@Composable
fun MediaKeys(action: () -> Unit) {
    val run by rememberUpdatedState(action)
    val view = LocalView.current
    DisposableEffect(view) {
        val listener = ViewCompat.OnUnhandledKeyEventListenerCompat { _, event ->
            val media = when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_MEDIA_PLAY,
                KeyEvent.KEYCODE_MEDIA_PAUSE,
                -> true
                else -> false
            }
            if (media && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) run()
            media
        }
        ViewCompat.addOnUnhandledKeyEventListener(view, listener)
        onDispose { ViewCompat.removeOnUnhandledKeyEventListener(view, listener) }
    }
}

/** Per un testo lungo senza elementi da selezionare: su e giù lo scorrono, ai capi il fuoco esce. */
@Composable
fun Modifier.dpadScroll(state: ScrollState): Modifier {
    val scope = rememberCoroutineScope()
    return onKeyEvent { event ->
        val forward = when (event.nativeKeyEvent.keyCode) {
            KeyEvent.KEYCODE_DPAD_DOWN -> true
            KeyEvent.KEYCODE_DPAD_UP -> false
            else -> return@onKeyEvent false
        }
        if (!(if (forward) state.canScrollForward else state.canScrollBackward)) return@onKeyEvent false
        if (event.type == KeyEventType.KeyDown) {
            scope.launch { state.animateScrollBy(state.viewportSize * if (forward) .6f else -.6f) }
        }
        true
    }
}
