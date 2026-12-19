package it.indovinoconuna.app.core.audio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import it.indovinoconuna.app.core.model.ScreenAudio
import kotlinx.coroutines.flow.StateFlow

/** Riproduce i primi secondi di un'anteprima (Classica e Schermo). Solo dal thread principale. */
interface ClipPlayer {
    val playing: StateFlow<Boolean>

    /** true se l'anteprima non si riesce a caricare; si azzera al tentativo successivo. */
    val failed: StateFlow<Boolean>
    fun load(src: String)

    /** Sempre dall'inizio. */
    fun play(limitSeconds: Int)

    /** Ferma e riavvolge. */
    fun stop()
    fun positionSeconds(): Float
    fun release()
}

/**
 * Audio della Regia. Con `local` l'audio esce da questo dispositivo, altrimenti si limita
 * a scandire i tempi e sarà lo Schermo collegato a riprodurlo. Solo dal thread principale.
 */
interface HostAudio {
    /** Ascolto corrente (finisce nell'istantanea per lo Schermo). */
    val state: StateFlow<ScreenAudio?>
    val failed: StateFlow<Boolean>

    /** Di partenza true. Passando a false durante un ascolto tace subito, ma il tempo continua. */
    fun setLocal(local: Boolean)
    fun preload(src: String)

    /** Sempre dall'inizio e con un id nuovo. */
    fun play(src: String, limitSeconds: Int)

    /** Lo stato resta, con `playing = false`. */
    fun stop()

    /** Ripete l'ultimo ascolto dopo un errore. */
    fun retry()

    /** Secondi dall'inizio dell'ascolto corrente (0 se fermo). */
    fun elapsedSeconds(): Float
    fun release()
}

/** In background l'audio si ferma: lo chiedono anche i requisiti di Google TV. */
@Composable
fun StopOnBackground(onStop: () -> Unit) {
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onStop() }
}

@Composable
fun KeepScreenOn(active: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, active) {
        view.keepScreenOn = active
        onDispose { view.keepScreenOn = false }
    }
}
