package it.indovinoconuna.app.debug

import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import it.indovinoconuna.app.App
import it.indovinoconuna.app.LocalAppGraph
import it.indovinoconuna.app.party.stage.StageHeader
import it.indovinoconuna.app.party.stage.StageView
import it.indovinoconuna.app.ui.IndScreen
import it.indovinoconuna.app.ui.IndTheme
import it.indovinoconuna.app.ui.MotionLevel

/**
 * Le sette schermate del palco con dati finti e senza rete. Destra e sinistra passano dall'una all'altra,
 * OK fa ripartire le animazioni.
 *
 * `adb shell am start -S -n it.indovinoconuna.app/.debug.GalleryActivity --es phase question --es motion lite --ei players 30`
 *
 * phase: lobby, lobby-offline, question, question-offline, reveal, reveal-offline, final. motion: full, lite, reduced.
 */
class GalleryActivity : ComponentActivity() {
    private var page by mutableIntStateOf(0)
    private var run by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val motion = MotionLevel.entries.firstOrNull { it.name.equals(intent.getStringExtra("motion"), ignoreCase = true) }
        val pages = galleryPages(intent.getIntExtra("players", 8).coerceIn(0, 30))
        page = pages.keys.indexOf(intent.getStringExtra("phase")).coerceAtLeast(0)
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        setContent {
            CompositionLocalProvider(LocalAppGraph provides (application as App).graph) {
                IndTheme(motion) {
                    key(page, run) {
                        val snap = pages.values.elementAt(page.mod(pages.size))
                        val start = remember { SystemClock.elapsedRealtime() }
                        val limit = snap.audio?.limit ?: 1
                        IndScreen(scroll = false, maxWidth = Dp.Unspecified) {
                            StageHeader(snap)
                            StageView(
                                snap,
                                { (SystemClock.elapsedRealtime() - start) / 1000f % limit },
                                Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }

    // Il palco non ha nulla che prenda il fuoco: i tasti si leggono qui.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT -> page++
            KeyEvent.KEYCODE_DPAD_LEFT -> page--
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> run++
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }
}
