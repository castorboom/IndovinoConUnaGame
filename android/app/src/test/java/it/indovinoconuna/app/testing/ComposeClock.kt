package it.indovinoconuna.app.testing

import androidx.compose.ui.platform.AndroidUiDispatcher
import kotlin.coroutines.ContinuationInterceptor
import org.robolectric.util.ReflectionHelpers

/**
 * Compose ha un solo orologio dei fotogrammi per processo, ma fra un test e l'altro Robolectric svuota la coda del
 * thread principale. Se un lavoro in sottofondo finisce proprio lì in mezzo, l'orologio aspetta per sempre un
 * fotogramma che non arriva e tutte le schermate dei test seguenti restano ferme. Va chiamato prima di ognuno.
 */
fun resetComposeClock() {
    val clock = AndroidUiDispatcher.Main[ContinuationInterceptor]!!
    synchronized(ReflectionHelpers.getField<Any>(clock, "lock")) {
        ReflectionHelpers.getField<MutableCollection<*>>(clock, "toRunTrampolined").clear()
        ReflectionHelpers.getField<MutableCollection<*>>(clock, "toRunOnFrame").clear()
        ReflectionHelpers.setField(clock, "scheduledTrampolineDispatch", false)
        ReflectionHelpers.setField(clock, "scheduledFrameDispatch", false)
    }
}
