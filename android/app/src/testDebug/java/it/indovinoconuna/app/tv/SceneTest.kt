package it.indovinoconuna.app.tv

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import it.indovinoconuna.app.LocalAppGraph
import it.indovinoconuna.app.R
import it.indovinoconuna.app.nav.AppNavigator
import it.indovinoconuna.app.nav.Route
import it.indovinoconuna.app.testing.FakeGraph
import it.indovinoconuna.app.testing.resetComposeClock
import it.indovinoconuna.app.ui.IndTheme
import it.indovinoconuna.app.ui.MotionLevel
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers

private const val FRAME_MS = 16L

/**
 * Un dispositivo finto sulla JVM: schermate vere, dati finti. Non tocca mai la rete.
 * Le misure e i comandi (telecomando o dito) li decide chi la estende.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class SceneTest {
    protected open val nav = FakeNavigator()
    protected lateinit var graph: FakeGraph
    private var controller: ActivityController<ComponentActivity>? = null
    private val activity get() = controller!!

    /** Grandezza dello schermo in pixel. */
    protected val screenWidth get() = RuntimeEnvironment.getApplication().resources.displayMetrics.widthPixels
    protected val screenHeight get() = RuntimeEnvironment.getApplication().resources.displayMetrics.heightPixels

    @Before
    fun setUpScene() {
        resetComposeClock()
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS))
        graph = FakeGraph(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) { FakeGraph.EPOCH + SystemClock.uptimeMillis() }
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(app).components { add(fakeCovers) }.build())
    }

    /**
     * Compose ha un solo orologio dei fotogrammi per processo: se un test finisce con un fotogramma ancora
     * prenotato, in quelli dopo le animazioni non partono più.
     */
    @After
    fun close() {
        controller?.pause()?.stop()?.destroy()
        controller = null
        pass(100)
    }

    protected fun show(motion: MotionLevel = MotionLevel.Full, content: @Composable () -> Unit) {
        close()
        controller = Robolectric.buildActivity(ComponentActivity::class.java)
        activity.get().setTheme(R.style.Theme_Indovino)
        prepare(activity.get())
        activity.setup()
        activity.get().setContent {
            CompositionLocalProvider(LocalAppGraph provides graph) { IndTheme(motion, content) }
        }
        pass(100)
        activity.windowFocusChanged(true)
        shown(activity.get().window.decorView)
        pass(1_000)
    }

    /** Prima che la schermata esista. */
    protected open fun prepare(activity: ComponentActivity) = Unit

    /** Appena la schermata è comparsa. */
    protected open fun shown(view: View) = Unit

    /** Disegnato sopra la schermata salvata, per esempio le barre di sistema. */
    protected open fun overlay(canvas: Canvas) = Unit

    /** A passi di un fotogramma: con un salto solo il Choreographer finto ne disegnerebbe uno. */
    protected fun pass(ms: Long) {
        val looper = shadowOf(Looper.getMainLooper())
        repeat((ms / FRAME_MS).toInt().coerceAtLeast(1)) {
            looper.idleFor(Duration.ofMillis(FRAME_MS))
            // Qui nessuno disegna, ed è disegnando che Compose misura ciò che è cambiato.
            if (controller != null) roots(topView()).forEach { it.measureAndLayoutForTest() }
        }
    }

    /** Il lavoro su altri thread (QR, testi letti dal disco) avanza in tempo reale. */
    protected fun settle() = repeat(6) {
        Thread.sleep(30)
        pass(500)
    }

    private fun dialog() = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window

    protected fun topView(): View = (dialog() ?: activity.get().window).decorView

    /** Come fa il sistema: prima di ogni tasto si preparano gli ascoltatori dei tasti che nessuno usa (MediaKeys). */
    private fun send(event: KeyEvent): Boolean {
        val view = topView()
        val root = ReflectionHelpers.callInstanceMethod<Any>(view, "getViewRootImpl")
        val unhandled = ReflectionHelpers.getField<Any>(root, "mUnhandledKeyManager")
        val taken = ReflectionHelpers.callInstanceMethod<Boolean>(
            unhandled,
            "preViewDispatch",
            ReflectionHelpers.ClassParameter.from(KeyEvent::class.java, event),
        )
        return taken || view.dispatchKeyEvent(event)
    }

    /** true se l'app ha usato il tasto. */
    protected fun press(key: Int, times: Int = 1, gap: Long = 500): Boolean {
        var used = false
        repeat(times) {
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                val now = SystemClock.uptimeMillis()
                used = send(KeyEvent(now, now, action, key, 0)) || used
                pass(16)
            }
            pass(gap)
        }
        return used
    }

    protected fun ok(times: Int = 1, gap: Long = 500) = press(KeyEvent.KEYCODE_DPAD_CENTER, times, gap)

    /** Le due pressioni nervose di chi ha il telecomando in mano. */
    protected fun doubleOk() {
        ok(2, gap = 100)
        pass(600)
    }

    /** Da una tastiera vera: quella sullo schermo sulla JVM non c'è. */
    protected fun type(text: String) {
        val keys = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(text.toCharArray())
        keys.forEach {
            send(it)
            pass(16)
        }
    }

    /** Etichetta dell'elemento a fuoco nella finestra in primo piano; null se il telecomando è senza appoggio. */
    protected fun focused(): String? = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true }?.label()

    protected fun labels(): List<String> = nodes().mapNotNull { it.label() }

    protected fun nodes(): List<SemanticsNode> = roots(topView()).flatMap { it.semanticsOwner.rootSemanticsNode.all() }

    protected fun roots(view: View): List<RootForTest> = buildList {
        if (view is RootForTest) add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) addAll(roots(view.getChildAt(i)))
    }

    protected fun SemanticsNode.all(): List<SemanticsNode> = listOf(this) + children.flatMap { it.all() }

    protected fun SemanticsNode.label(): String? =
        (config.getOrNull(SemanticsProperties.ContentDescription) ?: config.getOrNull(SemanticsProperties.Text)?.map { it.text })
            ?.joinToString(" | ")?.ifEmpty { null }

    /** Testi tagliati e testi fuori dallo schermo, con l'area in cui stanno. Fra i secondi ci sono anche quelli raggiungibili scorrendo. */
    protected open fun troubles(): List<String> = roots(topView()).flatMap { root ->
        root.semanticsOwner.unmergedRootSemanticsNode.all().mapNotNull { node ->
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: return@mapNotNull null
            val results = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            val full = node.positionInRoot.let { p -> listOf(p.x, p.y, p.x + node.size.width, p.y + node.size.height) }
            val shown = node.boundsInRoot
            val cut = shown.width + 1 < node.size.width || shown.height + 1 < node.size.height
            when {
                results.any { r ->
                    (0 until r.lineCount).any(r::isLineEllipsized) || r.multiParagraph.height > r.size.height + 2
                } -> "TAGLIATO «$text» $full"
                text.isNotEmpty() && (cut || full[0] < 0 || full[1] < 0 || full[2] > screenWidth || full[3] > screenHeight) -> "FUORI «$text» $full"
                else -> null
            }
        }
    }

    /** Salva la schermata se il build è partito con `-Pshots=cartella`; in ogni caso la disegna. */
    protected fun shot(name: String) {
        val image = Bitmap.createBitmap(screenWidth, screenHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        activity.get().window.decorView.draw(canvas)
        dialog()?.let { window ->
            canvas.drawColor(Color.argb((window.attributes.dimAmount * 255).toInt(), 0, 0, 0))
            window.decorView.draw(canvas)
        }
        overlay(canvas)
        val dir = System.getProperty("shots") ?: return
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        File(dir, "$name.txt").writeText((listOf("fuoco: ${focused()}") + troubles()).joinToString("\n"))
    }
}

/** Copertine a tinta unita, diverse per indirizzo. */
private val fakeCovers = Interceptor { chain ->
    val hue = (chain.request.data.toString().hashCode() and 0xffff) % 360
    val image = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
    image.eraseColor(Color.HSVToColor(floatArrayOf(hue.toFloat(), .6f, .8f)))
    SuccessResult(image.asImage(), chain.request, DataSource.MEMORY)
}

class FakeNavigator(override val canOpenLinks: Boolean = false) : AppNavigator {
    /** Le pagine chieste, in ordine; "indietro" e "inizio" per gli altri spostamenti. */
    val visited = mutableListOf<Any>()
    override fun open(route: Route) {
        visited += route
    }

    override fun back() {
        visited += "indietro"
    }

    override fun home() {
        visited += "inizio"
    }

    override fun openUrl(url: String) {
        check(canOpenLinks) { "Sulla TV non si aprono link" }
        visited += url
    }

    override fun share(text: String) {
        check(canOpenLinks) { "Sulla TV non si condivide" }
        visited += text
    }
}
