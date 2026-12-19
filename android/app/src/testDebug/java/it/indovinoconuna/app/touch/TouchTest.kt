package it.indovinoconuna.app.touch

import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import it.indovinoconuna.app.tv.FakeNavigator
import it.indovinoconuna.app.tv.SceneTest
import org.junit.Before
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Gli schermi su cui si guarda ogni pagina. [font] è la grandezza dei caratteri scelta nelle impostazioni. */
enum class Device(val width: Int, val height: Int, val font: Float = 1f, val dpi: Int = 320) {
    Phone(360, 740),
    PhoneShort(360, 640),
    PhoneBigText(360, 740, font = 1.3f),
    PhoneLand(740, 360),
    Tablet(800, 1280, dpi = 160),
    TabletLand(1280, 800, dpi = 160),
}

/** Telefoni e tablet finti, toccati col dito e con le barre di sistema al loro posto. */
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h740dp-port-xhdpi-finger")
abstract class TouchTest : SceneTest() {
    final override val nav = FakeNavigator(canOpenLinks = true)
    protected var device = Device.Phone
        private set
    private val density get() = device.dpi / 160f

    /** Altezza della tastiera in dp; 0 se è chiusa. */
    private var keyboard = 0

    @Before
    fun setUpTouch() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        use(Device.Phone)
    }

    protected fun use(next: Device) {
        close()
        device = next
        keyboard = 0
        RuntimeEnvironment.setQualifiers(
            "w${next.width}dp-h${next.height}dp-${if (next.width > next.height) "land" else "port"}-${if (next.dpi == 160) "mdpi" else "xhdpi"}-finger",
        )
        RuntimeEnvironment.setFontScale(next.font)
        shadowOf(RuntimeEnvironment.getApplication().packageManager).setSystemFeature(PackageManager.FEATURE_TOUCHSCREEN, true)
    }

    protected fun onEveryDevice(scene: () -> Unit) = Device.entries.forEach {
        use(it)
        scene()
    }

    override fun prepare(activity: ComponentActivity) = activity.enableEdgeToEdge()

    override fun shown(view: View) = bars(view)

    /** Barra di stato e tre tasti di navigazione: in orizzontale su un telefono i tasti stanno a destra e il foro a sinistra. */
    private fun barInsets(): Pair<Insets, Insets> {
        fun px(dp: Int) = (dp * density).toInt()
        return if (device == Device.PhoneLand) {
            Insets.of(0, px(24), 0, 0) to Insets.of(0, 0, px(48), 0)
        } else {
            Insets.of(0, px(32), 0, 0) to Insets.of(0, 0, 0, px(48))
        }
    }

    private fun bars(view: View) {
        val (status, navigation) = barInsets()
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), status)
            .setInsets(WindowInsetsCompat.Type.navigationBars(), navigation)
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, (keyboard * density).toInt()))
            .setVisible(WindowInsetsCompat.Type.ime(), keyboard > 0)
        if (device == Device.PhoneLand) {
            insets.setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of((32 * density).toInt(), 0, 0, 0))
        }
        val built = insets.build()
        // Al posto di quelle vere, che qui sono zero: così arrivano anche alle pagine aperte dopo.
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, _ -> ViewCompat.onApplyWindowInsets(v, built) }
        view.requestApplyInsets()
        ViewCompat.dispatchApplyWindowInsets(view, built)
    }

    /** Apre la tastiera finta. */
    protected fun keyboard(dp: Int) {
        keyboard = dp
        bars(topView())
        pass(500)
    }

    override fun overlay(canvas: Canvas) {
        val (status, navigation) = barInsets()
        val paint = Paint().apply { color = Color.argb(110, 255, 0, 255) }
        val w = screenWidth.toFloat()
        val h = screenHeight.toFloat()
        canvas.drawRect(0f, 0f, w, status.top.toFloat(), paint)
        canvas.drawRect(w - navigation.right, 0f, w, h, paint)
        canvas.drawRect(0f, h - navigation.bottom, w, h, paint)
        paint.color = Color.argb(200, 90, 90, 90)
        canvas.drawRect(0f, h - keyboard * density, w, h, paint)
    }

    private fun find(label: String): SemanticsNode = nodes().firstOrNull { it.label()?.startsWith(label) == true }
        ?: error("«$label» non c'è: ${labels()}")

    /** Un dito vero: porta l'elemento in vista scorrendo, poi tocca al centro. */
    protected fun tap(label: String) {
        reveal(label)
        val node = find(label)
        val x = node.positionInWindow.x + node.size.width / 2f
        val y = node.positionInWindow.y + node.size.height / 2f
        check(x in 0f..screenWidth.toFloat() && y in 0f..screenHeight.toFloat()) { "«$label» è fuori dallo schermo: $x, $y" }
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            topView().dispatchTouchEvent(event)
            event.recycle()
            pass(48)
        }
        pass(300)
        // Può essersi aperta una finestra nuova.
        bars(topView())
        pass(300)
    }

    protected fun enabled(label: String): Boolean = find(label).config.getOrNull(SemanticsProperties.Disabled) == null

    private fun scrollers() = nodes().filter {
        val range = it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
        range != null && range.maxValue() > 0f
    }

    protected fun scrolls(): Boolean = scrollers().isNotEmpty()

    private fun SemanticsNode.scrollBy(dy: Float) {
        config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, dy)
        pass(1_000)
    }

    protected fun reveal(label: String) {
        for (scroller in scrollers()) {
            val node = find(label)
            val area = scroller.boundsInWindow
            val top = node.positionInWindow.y
            if (top < area.top) scroller.scrollBy(top - area.top - 20)
            if (top + node.size.height > area.bottom) scroller.scrollBy(top + node.size.height - area.bottom + 20)
        }
    }

    /** La pagina com'è appena aperta e, se scorre, anche il fondo. */
    protected fun page(name: String) {
        shot("$name-${device.name}")
        if (!scrolls()) return
        scrollers().forEach { it.scrollBy(100_000f) }
        shot("$name-${device.name}-fondo")
        scrollers().forEach { it.scrollBy(-100_000f) }
    }

    /**
     * Ciò che un occhio noterebbe subito: testi tagliati, parole spezzate a metà, cose oltre i lati,
     * comandi troppo piccoli per un dito.
     */
    override fun troubles(): List<String> = roots(topView()).flatMap { root ->
        val texts = root.semanticsOwner.unmergedRootSemanticsNode.all().flatMap { node ->
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
            if (text.isEmpty()) return@flatMap emptyList()
            val results = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            buildList {
                for (r in results) {
                    if ((0 until r.lineCount).any(r::isLineEllipsized) || r.multiParagraph.height > r.size.height + 2) add("TAGLIATO «$text»")
                    for (line in 0 until r.lineCount - 1) {
                        val end = r.getLineEnd(line)
                        if (end in 1 until text.length && !text[end - 1].isWhitespace() && text[end - 1] !in "-–/" && !text[end].isWhitespace()) {
                            add("SPEZZATO «$text»")
                        }
                    }
                }
                val x = node.positionInWindow.x
                if (x < -1 || x + node.size.width > screenWidth + 1) add("FUORI «$text»")
            }
        }
        val controls = root.semanticsOwner.rootSemanticsNode.all()
            .filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
            .filter { it.size.width < 48 * density - 1 || it.size.height < 48 * density - 1 }
            .map { "PICCOLO «${it.label()}» ${it.size.width / density}×${it.size.height / density}" }
        texts + controls
    }
}
