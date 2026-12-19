package it.indovinoconuna.app.debug

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.KeyEvent
import android.view.Window
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import it.indovinoconuna.app.core.audio.onPlayerCreated
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val TAG = "IcuDebug"

/** Oltre questo scarto in un secondo il suono si è davvero fermato o ha saltato. */
private const val SLIP_MS = 40

/** Tasti che di solito il gioco non usa: servono a segnare il momento in cui si sente un difetto. */
private val MARK_KEYS = setOf(
    KeyEvent.KEYCODE_PROG_RED,
    KeyEvent.KEYCODE_PROG_GREEN,
    KeyEvent.KEYCODE_PROG_YELLOW,
    KeyEvent.KEYCODE_PROG_BLUE,
    KeyEvent.KEYCODE_CHANNEL_UP,
    KeyEvent.KEYCODE_CHANNEL_DOWN,
    KeyEvent.KEYCODE_MENU,
    KeyEvent.KEYCODE_INFO,
    KeyEvent.KEYCODE_GUIDE,
)

/**
 * Solo nelle build di debug: ogni secondo misura app, memoria, disegno e audio, lo scrive in fondo allo
 * schermo e nel log («adb logcat -s IcuDebug»). Va usato dal thread principale.
 */
@OptIn(UnstableApi::class)
internal class DebugProbe(private val context: Context) {
    var text by mutableStateOf("")
        private set
    var alarm by mutableStateOf(false)
        private set

    private val clock = SimpleDateFormat("HH:mm:ss", Locale.ITALY)
    /** Gli ultimi creati: la canzone e la musica di sottofondo hanno ciascuna il suo. */
    private val players = ArrayDeque<ExoPlayer>()
    private var underruns = 0
    private var rebuffers = 0
    private var slips = 0
    private var errors = 0
    private var marks = 0
    private var seekAt = 0L
    private var lastEvent = ""
    private var lastEventAt = -60_000L

    private val slowFrames = AtomicInteger()
    private val worstFrame = AtomicInteger()

    init {
        onPlayerCreated = ::watch
    }

    private fun event(text: String) {
        lastEvent = "${clock.format(Date())} $text"
        lastEventAt = SystemClock.elapsedRealtime()
        Log.w(TAG, "EVENTO $text")
    }

    private fun watch(created: ExoPlayer) {
        players.addLast(created)
        if (players.size > 4) players.removeFirst()
        created.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioUnderrun(time: AnalyticsListener.EventTime, bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
                underruns++
                event("buffer audio vuoto (ultimi dati $elapsedSinceLastFeedMs ms fa)")
            }

            override fun onPositionDiscontinuity(
                time: AnalyticsListener.EventTime,
                old: Player.PositionInfo,
                new: Player.PositionInfo,
                reason: Int,
            ) {
                seekAt = SystemClock.elapsedRealtime()
            }

            override fun onPlaybackStateChanged(time: AnalyticsListener.EventTime, state: Int) {
                // Subito dopo un riavvio dall'inizio è normale.
                if (state != Player.STATE_BUFFERING || !created.playWhenReady || SystemClock.elapsedRealtime() - seekAt < 500) return
                rebuffers++
                event("in attesa della rete")
            }

            override fun onAudioSinkError(time: AnalyticsListener.EventTime, error: Exception) {
                errors++
                event("errore uscita audio: ${error.javaClass.simpleName} ${error.message}")
            }

            override fun onAudioCodecError(time: AnalyticsListener.EventTime, error: Exception) {
                errors++
                event("errore decodifica: ${error.javaClass.simpleName}")
            }
        })
    }

    /** true se il tasto è servito a segnare un difetto. */
    fun onKey(e: KeyEvent): Boolean {
        if (e.keyCode !in MARK_KEYS) return false
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) {
            marks++
            event("SEGNATO DA TE n. $marks | $text")
        }
        return true
    }

    suspend fun run(window: Window?) {
        val thread = HandlerThread("icu-debug").apply { start() }
        val frames = if (Build.VERSION.SDK_INT >= 24 && window != null) {
            Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
                val ms = (metrics.getMetric(FrameMetrics.TOTAL_DURATION) / 1_000_000).toInt()
                if (ms > 50) slowFrames.incrementAndGet()
                worstFrame.accumulate(ms)
            }.also { window.addOnFrameMetricsAvailableListener(it, Handler(thread.looper)) }
        } else {
            null
        }
        try {
            loop()
        } finally {
            if (Build.VERSION.SDK_INT >= 24 && frames != null) window?.removeOnFrameMetricsAvailableListener(frames)
            thread.quitSafely()
        }
    }

    private suspend fun loop() {
        val cores = Runtime.getRuntime().availableProcessors()
        var at = SystemClock.elapsedRealtime()
        var cpu = Process.getElapsedCpuTime()
        var gc = gcTime()
        var position = -1L
        var positionAt = 0L
        var last: ExoPlayer? = null
        while (true) {
            delay(1000)
            val now = SystemClock.elapsedRealtime()
            val dt = (now - at).coerceAtLeast(1)
            val cpuNow = Process.getElapsedCpuTime()
            val gcNow = gcTime()
            val late = dt - 1000

            val p = players.lastOrNull { it.isPlaying } ?: players.lastOrNull()
            if (p !== last) position = -1
            last = p
            val playing = p?.isPlaying == true
            val here = p?.currentPosition ?: 0
            val buffered = p?.totalBufferedDuration ?: 0
            // Il primo secondo dopo ogni avvio non conta: l'uscita audio si sta ancora svegliando.
            val steady = playing && position >= 0 && here > position && now - seekAt > 1500
            val slip = if (steady) (here - position) - (now - positionAt) else 0L
            if (slip !in -SLIP_MS..SLIP_MS) {
                slips++
                event("suono ${if (slip < 0) "fermo" else "saltato"} per ${kotlin.math.abs(slip)} ms")
            }
            position = if (playing) here else -1
            positionAt = now

            val system = withContext(Dispatchers.Default) { systemLine() }
            val heap = Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) shr 20 }
            val slow = slowFrames.getAndSet(0)
            val worst = worstFrame.getAndSet(0)
            val audio = when {
                p == null -> "AUDIO spento"
                playing -> "AUDIO suona ${here / 1000}s riserva ${buffered / 1000}s scarto ${slip}ms"
                else -> "AUDIO fermo"
            }
            text = "${clock.format(Date())} | CPU app ${(cpuNow - cpu) * 100 / dt / cores}% | $system | heap ${heap}MB gc ${gcNow - gc}ms | " +
                "VIDEO lenti $slow max ${worst}ms | coda ${late}ms\n" +
                "$audio | vuoti $underruns rete $rebuffers stacchi $slips errori $errors segnati $marks" +
                if (lastEvent.isEmpty()) " | Se gracchia: CH+, MENU o tasto colorato" else " | $lastEvent".take(90)
            alarm = now - lastEventAt < 10_000
            if (playing) Log.i(TAG, text.replace('\n', ' '))
            at = now
            cpu = cpuNow
            gc = gcNow
        }
    }

    private fun systemLine(): String {
        val info = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        val low = if (info.lowMemory) " SCARSA" else ""
        val heat = if (Build.VERSION.SDK_INT >= 29) {
            (context.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus.let { if (it > 0) " | CALDO $it" else "" }
        } else {
            ""
        }
        return "RAM libera ${info.availMem shr 20}/${info.totalMem shr 20}MB$low$heat"
    }

    private fun gcTime(): Long = Debug.getRuntimeStat("art.gc.blocking-gc-time")?.toLongOrNull() ?: 0
}

private fun AtomicInteger.accumulate(value: Int) {
    while (true) {
        val old = get()
        if (value <= old || compareAndSet(old, value)) return
    }
}

@Composable
internal fun DebugFooter(probe: DebugProbe, window: Window?, modifier: Modifier = Modifier) {
    LaunchedEffect(probe, window) { probe.run(window) }
    BasicText(
        probe.text,
        modifier
            .fillMaxWidth()
            .background(if (probe.alarm) Color(0xE6A01020) else Color(0xB3000000))
            .padding(horizontal = 24.dp, vertical = 4.dp)
            .clearAndSetSemantics {},
        style = TextStyle(Color.White, 17.sp, fontFamily = FontFamily.Monospace),
        maxLines = 2,
    )
}
