package it.indovinoconuna.app.ui

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window
import androidx.annotation.RequiresApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

val LocalWindow: ProvidableCompositionLocal<WindowInfo> = staticCompositionLocalOf { error("IndTheme mancante") }
val LocalMotion: ProvidableCompositionLocal<MotionLevel> = staticCompositionLocalOf { MotionLevel.Full }
private val LocalColors = staticCompositionLocalOf { Palco }
private val LocalType = staticCompositionLocalOf { TvType }
private val LocalDims = staticCompositionLocalOf { TvDims }

object Ind {
    val colors: IndColors
        @Composable @ReadOnlyComposable
        get() = LocalColors.current
    val type: IndType
        @Composable @ReadOnlyComposable
        get() = LocalType.current
    val dims: IndDims
        @Composable @ReadOnlyComposable
        get() = LocalDims.current
}

/** Riconosce il dispositivo e prepara misure, colori e livello di animazione. [motion] lo forza (prove). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IndTheme(motion: MotionLevel? = null, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val system = LocalDensity.current
    val tv = remember(context, LocalConfiguration.current) { context.detectTv() }
    val container = LocalWindowInfo.current.containerSize
    val screen = context.resources.displayMetrics
    val widthPx = container.width.takeIf { it > 0 } ?: screen.widthPixels
    val heightPx = container.height.takeIf { it > 0 } ?: screen.heightPixels
    val density = remember(tv, widthPx, heightPx, system) {
        if (tv) Density(tvDensity(widthPx, heightPx), fontScale = 1f) else system
    }
    val window = remember(tv, widthPx, heightPx, density) { windowInfo(tv, widthPx, heightPx, density.density) }
    val type = remember(window.form, density.fontScale) { indType(window.form, density.fontScale) }

    var detected by remember(tv) { mutableStateOf(context.detectMotion(tv)) }
    // L'utente può cambiare le animazioni di sistema e poi tornare nell'app.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { detected = context.detectMotion(tv) }
    var struggling by remember { mutableStateOf(false) }
    val level = motion ?: if (struggling && detected == MotionLevel.Full) MotionLevel.Lite else detected
    if (motion == null && tv && level == MotionLevel.Full && Build.VERSION.SDK_INT >= 24) {
        WatchFrames((context as? Activity)?.window) { struggling = true }
    }

    val margin = with(density) { (TvDims.screenPadV + TvDims.focusGap + TvDims.focusRing).toPx() }
    val systemSpec = LocalBringIntoViewSpec.current
    val bringIntoView = remember(tv, margin, systemSpec) {
        if (!tv) {
            systemSpec
        } else {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                    scrollToReveal(offset, size, containerSize, margin)
            }
        }
    }
    CompositionLocalProvider(
        LocalDensity provides density,
        LocalWindow provides window,
        LocalType provides type,
        LocalDims provides indDims(window),
        LocalMotion provides level,
        LocalBringIntoViewSpec provides bringIntoView,
        content = content,
    )
}

/** Le caratteristiche dichiarate non bastano a riconoscere una GPU debole: si guardano i fotogrammi veri. */
@RequiresApi(24)
@Composable
private fun WatchFrames(window: Window?, onStruggling: () -> Unit) {
    DisposableEffect(window) {
        val meter = JankMeter()
        val listener = Window.OnFrameMetricsAvailableListener { _, frame, _ ->
            if (frame.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 0L &&
                meter.add(frame.getMetric(FrameMetrics.TOTAL_DURATION))
            ) {
                onStruggling()
            }
        }
        window?.addOnFrameMetricsAvailableListener(listener, Handler(Looper.getMainLooper()))
        onDispose { window?.removeOnFrameMetricsAvailableListener(listener) }
    }
}
