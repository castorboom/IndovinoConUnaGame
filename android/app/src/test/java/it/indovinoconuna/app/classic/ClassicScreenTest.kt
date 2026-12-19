package it.indovinoconuna.app.classic

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import it.indovinoconuna.app.LocalAppGraph
import it.indovinoconuna.app.R
import it.indovinoconuna.app.core.catalog.CatalogErrorKind
import it.indovinoconuna.app.core.catalog.CatalogException
import it.indovinoconuna.app.core.storage.read
import it.indovinoconuna.app.core.storage.write
import it.indovinoconuna.app.nav.AppNavigator
import it.indovinoconuna.app.nav.Route
import it.indovinoconuna.app.testing.FakeGraph
import it.indovinoconuna.app.testing.resetComposeClock
import it.indovinoconuna.app.testing.testPool
import it.indovinoconuna.app.testing.testTrack
import it.indovinoconuna.app.ui.IndTheme
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowDialog

private const val FRAME_MS = 16L
private const val PHONE = "w360dp-h640dp-port-mdpi-finger"
private const val PHONE_WIDE = "w640dp-h360dp-land-mdpi-finger"
private const val TABLET = "w800dp-h1280dp-port-mdpi-finger"

/** La pagina vera su telefoni e tablet finti. Con `-Pshots=cartella` salva le immagini. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = PHONE)
class ClassicScreenTest {
    private lateinit var graph: FakeGraph
    private var controller: ActivityController<ComponentActivity>? = null
    private val activity get() = controller!!.get()
    private val done = mutableListOf<String>()
    private val nav = object : AppNavigator {
        override val canOpenLinks = true
        override fun open(route: Route) = Unit
        override fun back() {
            done += "indietro"
        }

        override fun home() {
            done += "inizio"
        }

        override fun openUrl(url: String) {
            done += url
        }

        override fun share(text: String) {
            done += text
        }
    }

    @Before
    fun setUp() {
        resetComposeClock()
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS))
        graph = FakeGraph(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) { FakeGraph.EPOCH + SystemClock.uptimeMillis() }
        graph.store.write(PLAYED_KEY, true)
        graph.catalog.picks = listOf(testTrack(1, "Elisa", "Luce (Tramonti a nord est)"))
        graph.catalog.results = testPool("Elisa", 10) + testPool("Nek", 20)
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
    }

    /** Un fotogramma ancora prenotato fermerebbe le animazioni dei test successivi. */
    @After
    fun close() {
        controller?.pause()?.stop()?.destroy()
        controller = null
        pass(100)
    }

    private fun show() {
        controller = Robolectric.buildActivity(ComponentActivity::class.java)
        activity.setTheme(R.style.Theme_Indovino)
        controller!!.setup()
        activity.setContent {
            CompositionLocalProvider(LocalAppGraph provides graph) { IndTheme { ClassicScreen(nav) } }
        }
        pass(100)
        controller!!.windowFocusChanged(true)
        pass(500)
    }

    private fun pass(ms: Long) = repeat((ms / FRAME_MS).toInt()) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME_MS))
        if (controller != null) roots(top()).forEach { it.measureAndLayoutForTest() }
    }

    private fun dialog() = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window

    /** La finestra in primo piano. */
    private fun top(): View = (dialog() ?: activity.window).decorView

    private fun roots(view: View): List<RootForTest> = buildList {
        if (view is RootForTest) add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) addAll(roots(view.getChildAt(i)))
    }

    private fun SemanticsNode.all(): List<SemanticsNode> = listOf(this) + children.flatMap { it.all() }
    private fun SemanticsNode.label() =
        (config.getOrNull(SemanticsProperties.ContentDescription) ?: config.getOrNull(SemanticsProperties.Text)?.map { it.text })
            ?.joinToString(" | ")

    private fun find(label: String) =
        roots(top()).flatMap { it.semanticsOwner.rootSemanticsNode.all() }.firstOrNull { it.label() == label }

    private fun node(label: String): SemanticsNode = find(label).also { assertNotNull("Manca «$label»", it) }!!

    private fun click(label: String) {
        assertTrue(node(label).config[SemanticsActions.OnClick].action!!())
        pass(300)
    }

    private fun write(text: String) {
        node(FIELD).config[SemanticsActions.RequestFocus].action!!()
        pass(100)
        node(FIELD).config[SemanticsActions.SetText].action!!(AnnotatedString(text))
        pass(600)
    }

    /** La tastiera copre [height] pixel dal fondo; con 0 si chiude. */
    private fun keyboard(height: Int) {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 24, 0, 0))
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height))
            .setVisible(WindowInsetsCompat.Type.ime(), height > 0)
            .build()
        ViewCompat.dispatchApplyWindowInsets(activity.window.decorView, insets)
        pass(300)
    }

    /** Tutto l'elemento si vede, sopra [bottom]. */
    private fun assertShown(label: String, bottom: Int) {
        val node = node(label)
        val full = Rect(node.positionInRoot, Size(node.size.width.toFloat(), node.size.height.toFloat()))
        assertEquals("«$label» è tagliato", full, node.boundsInRoot)
        assertTrue("«$label» finisce a ${full.bottom}, oltre $bottom", full.bottom <= bottom && full.height > 0)
    }

    private fun shot(name: String) {
        val view = top()
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        val dir = System.getProperty("shots") ?: return
        File(dir).mkdirs()
        File(dir, "classico-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `una partita intera sul telefono piccolo`() {
        show()
        listOf("Indietro", "Come giocare", "Tentativo 1: in corso", "Ascolta 1 secondo", FIELD, "Salta", "Conferma")
            .forEach { assertShown(it, 640) }
        shot("telefono")
        click("Salta")
        write("elisa")
        assertShown("Elisa – Elisa canzone 0", 640)
        shot("telefono-ricerca")
        click("Elisa – Elisa canzone 0")
        click("Conferma")
        assertShown("Tentativo 2: sbagliato, Elisa – Elisa canzone 0", 640)
        click("Ascolta 4 secondi")
        assertTrue(graph.clipPlayer.playing.value)
        graph.clipPlayer.position = 2.5f
        pass(100)
        shot("telefono-ascolto")
        controller!!.pause().stop()
        assertFalse("In background l'audio deve fermarsi", graph.clipPlayer.playing.value)
        controller!!.restart().start().resume()
        graph.catalog.results = graph.catalog.picks
        write("luce")
        click("Elisa – Luce (Tramonti a nord est)")
        click("Conferma")
        node("Indovinata al tentativo 3 di 6")
        shot("telefono-risultato")
        click("Condividi il risultato")
        assertTrue(done.single(), "⬛️🟥🟩" in done.single())
    }

    @Test
    fun `con la tastiera aperta si vedono campo, suggerimenti e bottoni`() {
        show()
        write("elisa")
        keyboard(270)
        listOf(FIELD, "Elisa – Elisa canzone 0", "Elisa – Elisa canzone 1", "Salta").forEach { assertShown(it, 640 - 270) }
        assertEquals("Il campo deve restare a fuoco", true, node(FIELD).config.getOrNull(SemanticsProperties.Focused))
        shot("telefono-tastiera")
        click("Elisa – Elisa canzone 1")
        keyboard(0)
        assertShown("Conferma", 640)
        node("Ascolta 1 secondo")
    }

    @Test
    @Config(qualifiers = PHONE_WIDE)
    fun `in orizzontale scorre, e con la tastiera resta la ricerca`() {
        show()
        shot("orizzontale")
        assertShown("Ascolta 1 secondo", 360)
        write("elisa")
        keyboard(180)
        listOf(FIELD, "Elisa – Elisa canzone 0").forEach { assertShown(it, 360 - 180) }
        shot("orizzontale-tastiera")
        click("Elisa – Elisa canzone 0")
        keyboard(0)
        click("Conferma")
        node("Tentativo 1: sbagliato, Elisa – Elisa canzone 0")
        repeat(5) { click(if (it == 4) "Non la so" else "Salta") }
        node("Non indovinata")
        shot("orizzontale-risultato")
    }

    @Test
    @Config(qualifiers = TABLET)
    fun `sul tablet la colonna è larga al massimo 640`() {
        show()
        assertEquals(640, node("Tentativo 1: in corso").size.width)
        shot("tablet")
        write("elisa")
        assertShown("Elisa – Elisa canzone 2", 1280)
        assertShown("Ascolta 1 secondo", 1280)
        shot("tablet-ricerca")
    }

    @Test
    fun `alla prima apertura spiega come si gioca, poi non più`() {
        graph.store.remove(PLAYED_KEY)
        show()
        node("COME GIOCARE")
        shot("istruzioni")
        click("Inizia")
        assertNull(dialog())
        assertEquals(true, graph.store.read<Boolean>(PLAYED_KEY))
    }

    @Test
    fun `le finestre si aprono dai tasti in alto`() {
        graph.store.write(STATS_KEY, ClassicStats(listOf(1, 4, 12, 7, 3, 2), 5))
        show()
        click("Statistiche")
        node("85% | Percentuale di vittoria")
        shot("statistiche")
        click("Chiudi")
        click("Contatti")
        click("@il_laurice.exe")
        assertTrue("instagram.com" in done.single())
        click("Chiudi")
        click("Informazioni")
        assertNotNull(dialog())
    }

    @Test
    fun `se il catalogo non risponde si può riprovare`() {
        graph.catalog.failure = CatalogException(CatalogErrorKind.Network)
        show()
        node("Non riesco a caricare la canzone: controlla la connessione.")
        shot("errore")
        graph.catalog.failure = null
        click("Riprova")
        node("Tentativo 1: in corso")
    }

    private companion object {
        const val FIELD = "Cerca la canzone"
    }
}
