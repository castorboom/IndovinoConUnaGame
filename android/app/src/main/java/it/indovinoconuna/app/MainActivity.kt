package it.indovinoconuna.app

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import it.indovinoconuna.app.debug.DebugFooter
import it.indovinoconuna.app.debug.DebugProbe
import it.indovinoconuna.app.nav.AppNavHost
import it.indovinoconuna.app.nav.Route
import it.indovinoconuna.app.nav.routeForPath
import it.indovinoconuna.app.ui.IndTheme
import it.indovinoconuna.app.ui.LocalWindow

class MainActivity : ComponentActivity() {
    private val probe by lazy { if (BuildConfig.DEBUG) DebugProbe(applicationContext) else null }
    private var link by mutableStateOf<Route?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        super.onCreate(savedInstanceState)
        // Dopo un ripristino la pila delle schermate c'è già: il link è stato aperto allora.
        if (savedInstanceState == null) link = intent.link()
        val graph = (application as App).graph
        setContent {
            CompositionLocalProvider(LocalAppGraph provides graph) {
                IndTheme {
                    if (LocalWindow.current.isTv) LaunchedEffect(Unit) { hideSystemBars() }
                    Box(Modifier.fillMaxSize()) {
                        AppNavHost(link, onLinkOpened = { link = null })
                        probe?.let { DebugFooter(it, window, Modifier.align(Alignment.BottomCenter)) }
                    }
                }
            }
        }
    }

    @SuppressLint("RestrictedApi") // falso allarme: è il metodo pubblico di Activity
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = probe?.onKey(event) == true || super.dispatchKeyEvent(event)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.link()?.let { link = it }
    }

    private fun Intent.link(): Route? = data?.takeIf { action == Intent.ACTION_VIEW }?.path?.let(::routeForPath)

    /** I box generici mostrano la barra di navigazione del tablet, inutile col telecomando. */
    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
