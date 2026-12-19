package it.indovinoconuna.app.ui

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.runtime.Immutable
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class FormFactor { Phone, Tablet, Tv }

/** Misure della finestra: dp sul touch, pixel di progetto (1920×1080) sulla TV. */
@Immutable
data class WindowInfo(val form: FormFactor, val widthDp: Int, val heightDp: Int) {
    val isTv: Boolean get() = form == FormFactor.Tv
    val landscape: Boolean get() = widthDp > heightDp

    /** Telefono in orizzontale: l'altezza è poca, conviene affiancare. */
    val compact: Boolean get() = !isTv && landscape && heightDp < 480

    /** Telefono in verticale: un elemento per riga. */
    val narrow: Boolean get() = form == FormFactor.Phone && !landscape

    /** Posto per due colonne di comandi: i tablet in orizzontale. */
    val wide: Boolean get() = !isTv && widthDp >= 840
}

enum class MotionLevel {
    Full,

    /** Dispositivi deboli: meno animazioni e niente ritocchi decorativi. */
    Lite,

    /** Animazioni disattivate nelle impostazioni di sistema. */
    Reduced,
}

/** I box generici spesso non dichiarano «leanback»: senza touchscreen si guida comunque col telecomando. */
internal fun isTvDevice(leanback: Boolean, televisionMode: Boolean, touchscreen: Boolean): Boolean =
    leanback || televisionMode || !touchscreen

/**
 * Sulla TV 1.dp = 1 pixel del progetto a 1080p, a 720p come in 4K. Si guarda anche la larghezza:
 * su uno schermo che non è 16:9 la pagina deve starci comunque tutta.
 */
internal fun tvDensity(widthPx: Int, heightPx: Int): Float = min(heightPx / 1080f, widthPx / 1920f)

internal fun windowInfo(tv: Boolean, widthPx: Int, heightPx: Int, density: Float): WindowInfo {
    val width = (widthPx / density).roundToInt()
    val height = (heightPx / density).roundToInt()
    val form = when {
        tv -> FormFactor.Tv
        min(width, height) >= 600 -> FormFactor.Tablet
        else -> FormFactor.Phone
    }
    return WindowInfo(form, width, height)
}

/** Un box venduto come «2 GB» ne dichiara meno, perché una parte è riservata: con 2 GB esatti finirebbero qui tutti. */
private const val WEAK_TV_RAM = 1_700_000_000L

internal fun motionLevel(animatorScale: Float, lowRam: Boolean, tv: Boolean, totalRam: Long): MotionLevel = when {
    animatorScale == 0f -> MotionLevel.Reduced
    lowRam || (tv && totalRam < WEAK_TV_RAM) -> MotionLevel.Lite
    else -> MotionLevel.Full
}

/** Scorrimento minimo che porta l'elemento a fuoco dentro lo schermo, fuori dal margine di overscan. */
internal fun scrollToReveal(offset: Float, size: Float, container: Float, margin: Float): Float {
    val room = min(margin, max(0f, (container - size) / 2))
    val before = offset - room
    val after = offset + size + room - container
    return when {
        before < 0 && after > 0 -> 0f
        before < 0 -> before
        after > 0 -> after
        else -> 0f
    }
}

/** Riconosce gli scatti prolungati: metà degli ultimi fotogrammi oltre il doppio del tempo a 60 Hz. */
internal class JankMeter(private val frames: Int = 180, private val slowNanos: Long = 34_000_000) {
    private val slow = BooleanArray(frames)
    private var seen = 0
    private var count = 0

    /** true quando il dispositivo non regge le animazioni complete. */
    fun add(durationNanos: Long): Boolean {
        val i = seen % frames
        if (slow[i]) count--
        slow[i] = durationNanos > slowNanos
        if (slow[i]) count++
        seen++
        return seen >= frames && count * 2 >= frames
    }
}

internal fun Context.detectTv(): Boolean {
    val pm = packageManager
    val mode = resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
    return isTvDevice(
        leanback = pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK),
        televisionMode = mode == Configuration.UI_MODE_TYPE_TELEVISION,
        touchscreen = pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN),
    )
}

internal fun Context.detectMotion(tv: Boolean): MotionLevel {
    val activities = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val memory = ActivityManager.MemoryInfo().also(activities::getMemoryInfo)
    return motionLevel(
        animatorScale = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f),
        lowRam = activities.isLowRamDevice,
        tv = tv,
        totalRam = memory.totalMem,
    )
}
