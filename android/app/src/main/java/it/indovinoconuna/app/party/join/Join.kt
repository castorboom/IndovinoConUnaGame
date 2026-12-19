package it.indovinoconuna.app.party.join

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import it.indovinoconuna.app.LocalAppGraph
import it.indovinoconuna.app.ui.ButtonKind
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndButton
import it.indovinoconuna.app.ui.IndIcons
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.NavCard
import it.indovinoconuna.app.ui.Notice
import it.indovinoconuna.app.ui.animRise
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Partite in attesa sulla stessa rete: un tocco e [onPick] riceve il codice. Non mostra nulla se non ce ne sono. */
@Composable
fun NearbyGames(onPick: (code: String) -> Unit, modifier: Modifier = Modifier) {
    if (LocalWindow.current.isTv) return
    val nearby = LocalAppGraph.current.nearby
    // La ricerca si ferma quando la schermata non si vede.
    val games by remember(nearby) { nearby.games() }.collectAsStateWithLifecycle(emptyList())
    if (games.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Ind.dims.gap)) {
        IndText(
            (if (games.size == 1) "Partita qui vicino" else "Partite qui vicino").uppercase(),
            Ind.type.caps,
            Modifier.semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
            color = Ind.colors.inkMuted,
        )
        games.forEach { game ->
            key(game.code) {
                NavCard(
                    title = "Entra nella stanza ${game.code}",
                    subtitle = "Aperta da ${game.host}",
                    icon = IndIcons.Users,
                    onClick = { onPick(game.code) },
                    modifier = Modifier.fillMaxWidth().animRise(),
                    container = Ind.colors.acqua,
                    content = Ind.colors.onAcqua,
                )
            }
        }
    }
}

/** «Inquadra il QR»: [onCode] riceve il codice della stanza. Non mostra nulla dove non si può scansionare (TV compresa). */
@Composable
fun ScanQrButton(onCode: (code: String) -> Unit, modifier: Modifier = Modifier) {
    if (LocalWindow.current.isTv) return
    val context = LocalContext.current
    ScanQrButton(LocalQrScanner.current ?: remember(context) { GmsQrScanner(context) }, onCode, modifier)
}

/** Nei test prende il posto di quello di Google, che lì non c'è. */
internal val LocalQrScanner = staticCompositionLocalOf<QrScanner?> { null }

/** Tornati sulla pagina, l'esito della scansione arriva subito o non arriva più. */
private const val SCAN_RESULT_MS = 1_000L

@Composable
internal fun ScanQrButton(scanner: QrScanner, onCode: (code: String) -> Unit, modifier: Modifier = Modifier) {
    if (LocalWindow.current.isTv) return
    val available by produceState(false, scanner) { value = scanner.available() }
    if (!available) return
    val site = LocalAppGraph.current.config.publicHost
    val scope = rememberCoroutineScope()
    val currentOnCode by rememberUpdatedState(onCode)
    var scan by remember { mutableStateOf<Job?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    // Riaprendo l'app dalla sua icona Android chiude lo scanner senza che lui dica nulla: il tasto deve tornare buono.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val pending = scan ?: return@LifecycleEventEffect
        scope.launch {
            delay(SCAN_RESULT_MS)
            if (scan === pending) {
                scan = null
                pending.cancel()
            }
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Ind.dims.gap)) {
        IndButton(
            "Inquadra il QR",
            onClick = {
                if (scan == null) {
                    problem = null
                    scan = scope.launch {
                        val result = scanner.scan()
                        scan = null
                        val code = (result as? ScanResult.Read)?.let { roomCodeFromQr(it.content, site) }
                        if (code != null) currentOnCode(code) else problem = scanProblem(result)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            kind = ButtonKind.Muted,
            icon = QrIcon,
        )
        problem?.let { Notice(it) }
    }
}

/** Cosa dire quando dalla scansione non esce un codice; niente se è stato l'utente a chiuderla. */
internal fun scanProblem(result: ScanResult): String? = when (result) {
    is ScanResult.Read -> "Questo QR non è di una nostra partita. Inquadra quello mostrato da chi ospita."
    ScanResult.Cancelled -> null
    ScanResult.Preparing -> "Lo scanner si sta scaricando: riprova tra poco, oppure scrivi il codice della stanza."
    ScanResult.Failed -> "Non riesco a usare lo scanner. Scrivi il codice della stanza."
}

/** Annuncia la stanza sulla rete locale finché [code] non è null e la schermata è visibile. */
@Composable
fun AdvertiseGame(code: String?) {
    val nearby = LocalAppGraph.current.nearby
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(nearby, code, lifecycle) {
        if (code != null) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { nearby.advertise(code) }
    }
}

private val QrIcon: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
    ImageVector.Builder("Qr", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(
            pathData = addPathNodes("M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h3v3M21 14v3M14 21h3M21 21h.01M6.5 6.5h.01M17.5 6.5h.01M6.5 17.5h.01"),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }.build()
}
