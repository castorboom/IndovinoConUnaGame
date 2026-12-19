package it.indovinoconuna.app.party.host

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.indovinoconuna.app.core.audio.KeepScreenOn
import it.indovinoconuna.app.core.audio.MusicSwitch
import it.indovinoconuna.app.core.catalog.TagIndex
import it.indovinoconuna.app.core.model.ScreenSnapshot
import it.indovinoconuna.app.core.party.AUTOPLAY_SECONDS
import it.indovinoconuna.app.party.music.RoundPicker
import it.indovinoconuna.app.party.music.TagPicker
import it.indovinoconuna.app.party.music.maxRounds
import it.indovinoconuna.app.party.music.roundsHint
import it.indovinoconuna.app.party.music.tagTitle
import it.indovinoconuna.app.party.stage.MusicButton
import it.indovinoconuna.app.party.stage.StageHeader
import it.indovinoconuna.app.ui.ButtonKind
import it.indovinoconuna.app.ui.ConfirmDialog
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndButton
import it.indovinoconuna.app.ui.IndIconButton
import it.indovinoconuna.app.ui.IndIcons
import it.indovinoconuna.app.ui.IndScreen
import it.indovinoconuna.app.ui.IndSwitchRow
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.IndTextButton
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.initialFocus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.onStart

/**
 * Bottone che può non essere ancora pronto: resta selezionabile ma non fa nulla. Un bottone
 * disabilitato sotto il fuoco lascerebbe il telecomando senza appoggio.
 */
@Composable
internal fun ReadyButton(
    text: String,
    ready: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Brand,
    large: Boolean = true,
) {
    IndButton(
        text,
        { if (ready) onClick() },
        // Sempre lo stesso modificatore, così diventare pronto non fa perdere il fuoco.
        modifier.semantics { if (!ready) disabled() },
        kind = if (ready) kind else ButtonKind.Muted,
        large = large,
    )
}

/** Avviso con un eventuale rimedio, su una riga sola per non rubare altezza al gioco. */
@Composable
internal fun HostNotice(text: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: () -> Unit = {}) {
    val tv = LocalWindow.current.isTv
    val colors = Ind.colors
    val shape = RoundedCornerShape(Ind.dims.buttonRadius)
    Row(
        modifier
            .fillMaxWidth()
            .background(colors.coralloSoft, shape)
            .border(Ind.dims.border, colors.errore, shape)
            .padding(horizontal = Ind.dims.gap, vertical = if (tv) 12.dp else 4.dp),
        horizontalArrangement = Arrangement.spacedBy(Ind.dims.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IndText(
            text,
            if (tv) Ind.type.caption else Ind.type.label,
            Modifier.weight(1f).padding(vertical = if (tv) 0.dp else 8.dp).semantics { liveRegion = LiveRegionMode.Assertive },
            maxLines = if (tv) 3 else Int.MAX_VALUE,
        )
        if (actionLabel != null) {
            if (tv) {
                IndButton(actionLabel, onAction, kind = ButtonKind.Muted)
            } else {
                val narrow = LocalWindow.current.narrow
                IndTextButton(actionLabel, onAction, if (narrow) Modifier.weight(.7f, fill = false) else Modifier)
            }
        }
    }
}

/** Un problema da mostrare nella Regia, col suo rimedio. */
internal class HostIssue(val text: String, val actionLabel: String? = null, val onAction: () -> Unit = {})

/** Uno per volta, dal più grave: gli altri ricompaiono appena risolto il primo. */
internal fun hostIssue(
    playlist: PlaylistStatus,
    error: String?,
    audioFailed: Boolean,
    screenAudio: Boolean,
    onRetryPlaylist: () -> Unit,
    onRetryAudio: () -> Unit,
    onLocalAudio: () -> Unit,
): HostIssue? = when {
    playlist.error != null -> HostIssue(playlist.error, "Riprova", onRetryPlaylist)
    error != null -> HostIssue(error)
    audioFailed -> HostIssue("L'audio non è partito.", "Riprova", onRetryAudio)
    // La scelta resta memorizzata: senza avviso una Regia muta sembra un guasto.
    screenAudio -> HostIssue("L'audio esce dallo Schermo, non da questo dispositivo.", "Fallo uscire da qui", onLocalAudio)
    else -> null
}

/** Sulla TV non c'è il comando per mandare l'audio a uno Schermo: una scelta rimasta memorizzata la lascerebbe muta. */
@Composable
internal fun KeepAudioOnTv(screenAudio: Boolean, onLocalAudio: () -> Unit) {
    val tv = LocalWindow.current.isTv
    LaunchedEffect(tv, screenAudio) { if (tv && screenAudio) onLocalAudio() }
}

/** Con una partita in corso si resta accesi a lungo, ma non per sempre: la Regia può essere stata abbandonata. */
private const val IDLE_PLAYING = 60 * 60_000L
private const val IDLE_WAITING = 10 * 60_000L

/**
 * Tiene acceso lo schermo finché succede qualcosa: cambia [change] o si preme un tasto. Poi lascia partire
 * il salvaschermo, che sulle TV protegge il pannello da un'immagine ferma per ore.
 */
@Composable
internal fun StayAwake(playing: Boolean, change: Any?, content: @Composable () -> Unit) {
    val keys = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    var awake by remember { mutableStateOf(true) }
    LaunchedEffect(playing, change) {
        keys.onStart { emit(Unit) }.collectLatest {
            awake = true
            delay(if (playing) IDLE_PLAYING else IDLE_WAITING)
            awake = false
        }
    }
    KeepScreenOn(awake)
    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent {
            keys.tryEmit(Unit)
            false
        },
        propagateMinConstraints = true,
    ) { content() }
}

/** Entro quanto vale la seconda pressione di Indietro. */
private const val BACK_AGAIN_MS = 3_000L

/** Cornice delle due Regie: intestazione, collegamento dello Schermo, chiusura con conferma (anche da Indietro). */
@Composable
internal fun HostFrame(
    snap: ScreenSnapshot?,
    closeMessage: String,
    closeLabel: String,
    onClose: () -> Unit,
    connectDialog: @Composable (onDismiss: () -> Unit) -> Unit,
    music: MusicSwitch,
    modifier: Modifier = Modifier,
    scroll: Boolean = false,
    maxWidth: Dp = Dp.Infinity,
    content: @Composable ColumnScope.(askClose: () -> Unit) -> Unit,
) {
    var closing by rememberSaveable { mutableStateOf(false) }
    var connecting by rememberSaveable { mutableStateOf(false) }
    val tv = LocalWindow.current.isTv
    // Sulla TV non c'è il tasto Chiudi: si preme Indietro due volte, e poi si conferma.
    var armed by remember { mutableStateOf(false) }
    if (armed) {
        LaunchedEffect(Unit) {
            delay(BACK_AGAIN_MS)
            armed = false
        }
    }
    BackHandler {
        if (tv && !armed) {
            armed = true
        } else {
            armed = false
            closing = true
        }
    }
    IndScreen(modifier, scroll = scroll, maxWidth = maxWidth) {
        StageHeader(snap) {
            // La TV è già lo Schermo: non serve collegarne un altro.
            if (tv) {
                if (armed) {
                    IndText(
                        "Premi ancora Indietro per chiudere",
                        Ind.type.label,
                        Modifier
                            .semantics { liveRegion = LiveRegionMode.Assertive }
                            .background(Ind.colors.coralloSoft, CircleShape)
                            .border(Ind.dims.border, Ind.colors.errore, CircleShape)
                            .padding(horizontal = 22.dp, vertical = 8.dp),
                        maxLines = 1,
                    )
                }
            } else {
                MusicButton(music)
                IndIconButton(IndIcons.Cast, "Collega uno Schermo", { connecting = true })
                IndIconButton(IndIcons.Close, "Chiudi la partita", { closing = true })
            }
        }
        content { closing = true }
    }
    if (connecting) connectDialog { connecting = false }
    if (closing) ConfirmDialog(closeMessage, closeLabel, onConfirm = onClose, onDismiss = { closing = false })
}

/** Sulla TV e sui tablet in orizzontale due colonne affiancate, altrimenti una sotto l'altra. */
@Composable
internal fun Panes(
    left: @Composable ColumnScope.() -> Unit,
    right: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    leftWeight: Float = 1f,
) {
    val gap = Arrangement.spacedBy(Ind.dims.gapLarge)
    val window = LocalWindow.current
    if (window.isTv || window.wide) {
        Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (window.isTv) 64.dp else 40.dp)) {
            Column(Modifier.weight(leftWeight), verticalArrangement = gap, content = left)
            Column(Modifier.weight(1f), verticalArrangement = gap, content = right)
        }
    } else {
        Column(modifier.fillMaxWidth(), verticalArrangement = gap) {
            left()
            right()
        }
    }
}

/**
 * Album (se il catalogo ne ha) e numero di canzoni; [rest] sta sotto il numero di canzoni.
 * [index] null = catalogo in arrivo. I comandi restano sempre nello stesso posto della composizione: quando
 * arriva il catalogo, chi sta scrivendo un nome non deve perdere né il testo né la tastiera.
 */
@Composable
internal fun MusicForm(
    index: TagIndex?,
    tags: List<String>,
    onTags: (List<String>) -> Unit,
    rounds: Int,
    onRounds: (Int) -> Unit,
    rest: @Composable ColumnScope.() -> Unit,
) {
    val known = index ?: TagIndex.Empty
    val max = maxRounds(known, tags)
    val gap = Arrangement.spacedBy(Ind.dims.gapLarge)
    val albums: @Composable () -> Unit = {
        if (index == null) {
            IndText(
                "Preparo il catalogo…",
                Ind.type.bodyL,
                Modifier.fillMaxWidth(),
                color = Ind.colors.inkMuted,
                textAlign = TextAlign.Center,
            )
        } else {
            TagPicker(index, tags, onTags, Modifier.fillMaxWidth())
        }
    }
    val side: @Composable ColumnScope.() -> Unit = {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Ind.dims.gap),
        ) {
            IndText("QUANTE CANZONI?", Ind.type.caps, Modifier.semantics { heading() }, color = Ind.colors.inkMuted)
            RoundPicker(effectiveRounds(rounds, max), max, onRounds)
            if (known.tags.isNotEmpty()) {
                roundsHint(known, tags)?.let {
                    IndText(it, Ind.type.body, color = Ind.colors.corallo, textAlign = TextAlign.Center)
                }
            }
        }
        rest()
    }
    val split = index == null || index.tags.isNotEmpty()
    val window = LocalWindow.current
    if (window.isTv) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(64.dp)) {
            if (split) Column(Modifier.weight(1.7f)) { albums() }
            Column(Modifier.weight(1f), verticalArrangement = gap, content = side)
        }
    } else if (window.wide && split) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
            Column(Modifier.weight(1.35f)) { albums() }
            Column(Modifier.weight(1f), verticalArrangement = gap, content = side)
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = gap) {
            if (split) albums()
            side()
        }
    }
}

/**
 * Larghezza per una pagina con gli album: sulla TV serve tutto lo schermo, su un tablet in orizzontale
 * gli stanno accanto i comandi. [index] null = catalogo in arrivo.
 */
@Composable
internal fun musicWidth(index: TagIndex?): Dp {
    val window = LocalWindow.current
    return when {
        index != null && index.tags.isEmpty() -> Ind.dims.contentMax
        window.isTv -> Dp.Infinity
        window.wide -> 1160.dp
        else -> Ind.dims.contentMax
    }
}

/** Musica e durata della partita successiva, in una pagina a parte: nella classifica finale non ci starebbero. */
@Composable
internal fun NextGameScreen(
    index: TagIndex,
    next: NextGame,
    onChange: (NextGame) -> Unit,
    onDone: () -> Unit,
    options: @Composable () -> Unit = {},
) {
    IndScreen(onBack = onDone, maxWidth = musicWidth(index)) {
        PageTitle("Prossima partita")
        MusicForm(index, next.tags, { onChange(next.copy(tags = it)) }, next.rounds, { onChange(next.copy(rounds = it)) }) {
            options()
            IndButton("Fatto", onDone, Modifier.fillMaxWidth().initialFocus(Unit), large = true)
        }
    }
}

@Composable
internal fun AutoplayRow(on: Boolean, onChange: (Boolean) -> Unit) =
    IndSwitchRow("Autoplay: dopo $AUTOPLAY_SECONDS secondi parte la canzone successiva", on, onChange)

/** «10 canzoni · Anni 80, Rock» */
internal fun nextSummary(index: TagIndex, next: NextGame): String =
    "${next.total(index)} canzoni · " + if (next.tags.isEmpty()) "tutto il catalogo" else next.tags.joinToString { tagTitle(it) }

@Composable
internal fun PageTitle(text: String) {
    IndText(
        text,
        Ind.type.displayM,
        Modifier.fillMaxWidth().padding(bottom = Ind.dims.gapLarge).semantics { heading() },
        textAlign = TextAlign.Center,
    )
}
