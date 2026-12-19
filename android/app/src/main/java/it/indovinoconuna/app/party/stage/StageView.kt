package it.indovinoconuna.app.party.stage

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.indovinoconuna.app.LocalAppGraph
import it.indovinoconuna.app.core.model.PartyMode
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Reveal
import it.indovinoconuna.app.core.model.ScreenSnapshot
import it.indovinoconuna.app.core.party.STEPS
import it.indovinoconuna.app.core.party.stepPoints
import it.indovinoconuna.app.core.party.stepSeconds
import it.indovinoconuna.app.ui.Equalizer
import it.indovinoconuna.app.ui.FormFactor
import it.indovinoconuna.app.ui.GameLogo
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.LocalMotion
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.MotionLevel
import it.indovinoconuna.app.ui.RevealCard
import it.indovinoconuna.app.ui.TimerRing
import it.indovinoconuna.app.ui.animPop
import it.indovinoconuna.app.ui.animStamp
import it.indovinoconuna.app.ui.rememberElapsed

/**
 * Ciò che vede il pubblico: usato dallo Schermo e dalla Regia online. È passivo: non suona nulla e prende
 * il fuoco solo se riceve [onKick] o [onPick]; con [onPick] il fuoco iniziale va sulla risposta A.
 *
 * Va messo in uno spazio di altezza definita (es. `weight(1f)` in un IndScreen senza scorrimento):
 * sulla TV ci sta tutto, sul touch scorre da sé. [elapsed] sono i secondi dall'inizio dell'ascolto.
 */
@Composable
fun StageView(
    snap: ScreenSnapshot,
    elapsed: () -> Float,
    modifier: Modifier = Modifier,
    onKick: ((String) -> Unit)? = null,
    onPick: ((Int) -> Unit)? = null,
    picked: Int? = null,
) {
    val tv = LocalWindow.current.isTv
    val online = snap.mode == PartyMode.Online
    // room è l'altezza visibile: sul touch serve a riempire la pagina e a dare al QR la misura giusta.
    val page = @Composable { room: Dp ->
        val reveal = snap.reveal
        when {
            snap.phase == Phase.Lobby -> if (online) OnlineLobby(snap, onKick, room) else OfflineLobby(snap)
            snap.phase == Phase.Question ->
                if (online) OnlineQuestion(snap, elapsed, onPick, picked, room) else OfflineQuestion(snap, elapsed)
            snap.phase == Phase.Reveal && reveal != null -> RevealStage(snap, reveal)
            snap.phase == Phase.Final -> FinalStage(snap.players)
            else -> IndText("In attesa…", Ind.type.title, color = Ind.colors.inkMuted)
        }
    }
    Box(modifier.fillMaxSize()) {
        if (tv) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { page(Dp.Unspecified) }
        } else {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val room = maxHeight
                // A ogni fase si riparte dall'alto.
                val scroll = rememberSaveable(snap.phase, snap.round, saver = ScrollState.Saver) { ScrollState(0) }
                Box(Modifier.fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.Center) { page(room) }
            }
        }
        if (snap.phase == Phase.Final) Confetti(Modifier.matchParentSize())
    }
}

/** Due colonne sulla TV e in orizzontale, altrimenti una sotto l'altra. */
@Composable
private fun Panes(firstWeight: Float, first: @Composable ColumnScope.() -> Unit, second: @Composable ColumnScope.() -> Unit) {
    val window = LocalWindow.current
    val dims = Ind.dims
    if (window.isTv || window.landscape) {
        Row(Modifier.fillMaxSize(), Arrangement.spacedBy(if (window.isTv) 48.dp else 24.dp)) {
            Column(Modifier.weight(firstWeight).fillMaxHeight(), Arrangement.spacedBy(dims.gap), content = first)
            Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(dims.gap), content = second)
        }
    } else {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(dims.gapLarge)) {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(dims.gap), content = first)
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(dims.gap), content = second)
        }
    }
}

@Composable
private fun OnlineLobby(snap: ScreenSnapshot, onKick: ((String) -> Unit)?, room: Dp) {
    val window = LocalWindow.current
    val tv = window.isTv
    val colors = Ind.colors
    val config = LocalAppGraph.current.config
    val code = snap.code.orEmpty()
    val link = "${config.publicUrl}/party/play/$code"
    if (window.compact) {
        // Su un telefono in orizzontale il QR prende tutta l'altezza e il codice gli sta accanto.
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(24.dp), Alignment.Top) {
            if (code.isNotEmpty()) QrCode(link, Modifier.height(room.coerceIn(140.dp, 240.dp)))
            Column(Modifier.weight(1f), Arrangement.spacedBy(Ind.dims.gap)) {
                IndText("Inquadra il QR oppure vai su ${config.publicHost}/party", Ind.type.body, color = colors.inkMuted)
                if (code.isNotEmpty()) RoomCodeTiles(code)
                PlayersTitle(snap)
                LobbyPlayers(snap.players, onKick = onKick)
            }
        }
        return
    }
    // Sul touch quanto basta perché sotto il QR restino in vista il codice e il titolo dei giocatori.
    val qr = if (window.landscape) (room - 260.dp).coerceIn(180.dp, 400.dp) else (room * .42f).coerceIn(160.dp, 380.dp)
    Panes(
        firstWeight = if (tv) .45f else .7f,
        first = {
            Column(
                Modifier.fillMaxWidth().then(if (tv) Modifier.weight(1f) else Modifier),
                Arrangement.Center,
                Alignment.CenterHorizontally,
            ) {
                IndText("Inquadra il QR oppure vai su", Ind.type.bodyL, color = colors.inkMuted, textAlign = TextAlign.Center)
                IndText("${config.publicHost}/party", Ind.type.title, textAlign = TextAlign.Center)
                if (code.isNotEmpty()) {
                    val space = Modifier.padding(top = if (tv) 20.dp else 12.dp)
                    // Se i comandi della Regia tolgono altezza è il QR a stringersi, non il codice a uscire.
                    QrCode(
                        link,
                        if (tv) Modifier.weight(1f, fill = false).then(space).heightIn(max = 380.dp) else space.height(qr),
                    )
                    Caps("Codice", Modifier.padding(top = if (tv) 24.dp else 16.dp, bottom = 12.dp))
                    RoomCodeTiles(code)
                }
            }
        },
        second = {
            PlayersTitle(snap)
            LobbyPlayers(snap.players, onKick = onKick)
        },
    )
}

@Composable
private fun PlayersTitle(snap: ScreenSnapshot) {
    val space = if (LocalWindow.current.isTv) 14.dp else 8.dp
    Row(Modifier.semantics(mergeDescendants = true) { heading() }, Arrangement.spacedBy(space)) {
        IndText("Giocatori", Ind.type.displayM)
        IndText("(${snap.players.size})", Ind.type.displayM, color = Ind.colors.inkMuted)
    }
}

@Composable
private fun OfflineLobby(snap: ScreenSnapshot) {
    val tv = LocalWindow.current.isTv
    Column(
        Modifier.fillMaxSize(),
        Arrangement.spacedBy(Ind.dims.gapLarge, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        Equalizer(
            playing = true,
            if (tv) Modifier.weight(1f, fill = false).height(113.dp) else Modifier.height(64.dp),
        )
        IndText(
            "Pronti a indovinare?",
            Ind.type.displayL,
            Modifier.animPop().semantics { heading() },
            textAlign = TextAlign.Center,
        )
        IndText(
            "Ascoltate il frammento e dite il titolo ad alta voce: prima indovinate, più punti fate. A ogni tentativo il " +
                "brano si allunga.",
            Ind.type.bodyL,
            Modifier.widthIn(max = if (tv) 1100.dp else 680.dp),
            color = Ind.colors.inkMuted,
            textAlign = TextAlign.Center,
        )
        LobbyPlayers(snap.players, centered = true)
    }
}

@Composable
private fun Heading(snap: ScreenSnapshot) = Caps("Round ${snap.round + 1} / ${snap.total}")

@Composable
private fun OnlineQuestion(
    snap: ScreenSnapshot,
    elapsed: () -> Float,
    onPick: ((Int) -> Unit)?,
    picked: Int?,
    room: Dp,
) {
    val window = LocalWindow.current
    val tv = window.isTv
    val time = rememberElapsed(snap.round, running = true, elapsed)
    // Su un telefono basso si stringono le carte, poi spariscono punti ed equalizzatore: conta vedere tutte le risposte.
    val scale = LocalDensity.current.fontScale
    val tight = window.narrow && room < TIGHT_ROOM * scale
    val short = window.narrow && room < SHORT_ROOM * scale
    Column(
        if (tv) Modifier.fillMaxSize() else Modifier.fillMaxWidth().heightIn(min = room),
        // Sul touch le risposte stanno in fondo, sotto il pollice, e il resto si distribuisce sopra.
        if (tv) Arrangement.spacedBy(Ind.dims.gap) else Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Heading(snap)
                // Su un telefono in verticale un corpo in meno, per stare su una riga accanto al timer.
                IndText("Che canzone è?", if (window.narrow) Ind.type.displayM * .82f else Ind.type.displayM)
            }
            if (window.compact) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Points(time)
                    Answered(snap, Ind.type.label)
                }
            }
            RoundTimer(time)
        }
        if (tv) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (maxHeight >= LISTENING_HEIGHT) {
                    Column(Modifier, Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                        Listening(snap, time, Modifier.weight(1f, fill = false).height(108.dp))
                    }
                } else {
                    // Comandi e avvisi della Regia prendono spazio: le risposte devono restare intere.
                    Row(Modifier, Arrangement.spacedBy(48.dp), Alignment.CenterVertically) {
                        Listening(snap, time, Modifier.height(60.dp))
                    }
                }
            }
        } else if (window.compact) {
            Spacer(Modifier.height(4.dp))
        } else {
            val phone = window.form == FormFactor.Phone
            Column(
                Modifier.fillMaxWidth().padding(vertical = if (phone) 4.dp else Ind.dims.gap),
                Arrangement.spacedBy(if (phone) 4.dp else 12.dp),
                Alignment.CenterHorizontally,
            ) {
                if (short) {
                    // Resta solo quanti hanno risposto.
                } else if (phone || room < 680.dp) {
                    // Su una riga sola: devono restare in vista tutte e quattro le risposte.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Equalizer(playing = snap.audio?.playing != false, Modifier.height(if (phone) 40.dp else 56.dp))
                        Points(time)
                    }
                } else {
                    Equalizer(playing = snap.audio?.playing != false, Modifier.height(96.dp))
                    Points(time)
                }
                Answered(snap, Ind.type.bodyL)
            }
        }
        snap.options?.let { OptionsGrid(it, picked = picked, onPick = onPick, dealKey = snap.round, tight = tight) }
    }
}

/** Sotto questa altezza equalizzatore, punti e risposte arrivate stanno su una riga sola. */
private val LISTENING_HEIGHT = 190.dp

/** Altezze sotto cui, su un telefono in verticale, la domanda va stretta per stare tutta in vista. */
private val TIGHT_ROOM = 540.dp
private val SHORT_ROOM = 450.dp

@Composable
private fun Listening(snap: ScreenSnapshot, time: State<Float>, modifier: Modifier) {
    Equalizer(playing = snap.audio?.playing != false, modifier)
    Points(time)
    Answered(snap, Ind.type.bodyL)
}

@Composable
private fun Answered(snap: ScreenSnapshot, style: TextStyle) {
    IndText(
        "${snap.answered ?: 0}/${snap.players.size} hanno risposto",
        style.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = Ind.colors.inkMuted,
        maxLines = 1,
    )
}

/** Solo il secondo intero ricompone il numero; l'anello legge il tempo in fase di disegno. */
@Composable
private fun RoundTimer(time: State<Float>) {
    val seconds by remember(time) { derivedStateOf { secondsLeft(time.value) } }
    TimerRing({ timeLeft(time.value) }, seconds, Ind.dims.stageTimer)
}

@Composable
private fun Points(time: State<Float>) {
    val step = if (LocalMotion.current == MotionLevel.Full) .1f else .25f
    val window = LocalWindow.current
    val value by remember(time, step) { derivedStateOf { livePoints(time.value, step) } }
    IndText(
        "$value",
        Ind.type.displayL,
        // Larghezza fissa: il cambio di cifre non deve far ricalcolare la pagina.
        Modifier.width(if (window.isTv) 360.dp else if (window.form == FormFactor.Phone) 160.dp else 240.dp),
        color = Ind.colors.acqua,
        maxLines = 1,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun OfflineQuestion(snap: ScreenSnapshot, elapsed: () -> Float) {
    val tv = LocalWindow.current.isTv
    val colors = Ind.colors
    val step = (snap.step ?: 0).coerceIn(STEPS.indices)
    val playing = snap.audio?.playing == true
    val time = rememberElapsed(snap.audio?.id, playing, elapsed)
    Panes(
        firstWeight = 1.5f,
        first = {
            Heading(snap)
            Column(
                Modifier.fillMaxWidth().then(if (tv) Modifier.weight(1f) else Modifier),
                Arrangement.spacedBy(if (tv) 24.dp else 16.dp, Alignment.CenterVertically),
                Alignment.CenterHorizontally,
            ) {
                Equalizer(
                    playing,
                    if (tv) Modifier.weight(1f, fill = false).height(181.dp) else Modifier.height(96.dp),
                    color = if (playing) colors.acqua else colors.lineStrong,
                )
                IndText(if (playing) "In ascolto…" else "Che canzone è?", Ind.type.displayM, textAlign = TextAlign.Center)
                val seconds = stepSeconds(step)
                IndText(
                    "Ascolto ${step + 1} di ${STEPS.size} · $seconds ${if (seconds == 1) "secondo" else "secondi"}",
                    Ind.type.bodyL,
                    color = colors.inkMuted,
                    textAlign = TextAlign.Center,
                )
                val worth = stepPoints(step)
                IndText(
                    "Vale $worth ${if (worth == 1) "punto" else "punti"}",
                    Ind.type.displayM.copy(fontWeight = FontWeight.ExtraBold),
                    Modifier
                        .animPop(step)
                        .background(colors.acqua, CircleShape)
                        .padding(horizontal = if (tv) 34.dp else 24.dp, vertical = if (tv) 12.dp else 8.dp),
                    color = colors.onAcqua,
                )
            }
            StepBar(step, { time.value })
        },
        second = {
            Caps("Classifica")
            Board(snap.players, if (tv) Modifier.weight(1f) else Modifier)
        },
    )
}

@Composable
private fun RevealStage(snap: ScreenSnapshot, reveal: Reveal) {
    val tv = LocalWindow.current.isTv
    Panes(
        firstWeight = 1f,
        first = {
            Heading(snap)
            RevealCard(reveal.title, reveal.artist, reveal.artwork)
            if (snap.mode == PartyMode.Online) {
                snap.options?.let { OptionsGrid(it, Modifier.padding(top = if (tv) 24.dp else 12.dp), correct = reveal.correct) }
            } else {
                IndText(
                    reveal.winner?.let { "Indovinata da $it!" } ?: "Nessuno l’ha indovinata",
                    Ind.type.displayM.copy(fontWeight = FontWeight.ExtraBold),
                    Modifier.padding(top = if (tv) 24.dp else 8.dp).animStamp(delayMs = 700),
                    color = if (reveal.winner != null) Ind.colors.acqua else Ind.colors.inkMuted,
                    fit = !tv,
                )
            }
        },
        second = {
            Caps("Classifica")
            Board(snap.players, if (tv) Modifier.weight(1f) else Modifier, showDelta = true)
        },
    )
}

/** Logo e, a partita iniziata, il codice per chi arriva tardi. [actions] sono i comandi di chi la usa. */
@Composable
fun StageHeader(
    snap: ScreenSnapshot?,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val window = LocalWindow.current
    val colors = Ind.colors
    val tv = window.isTv
    Row(
        modifier.fillMaxWidth().padding(bottom = Ind.dims.gap),
        Arrangement.spacedBy(if (tv) 24.dp else if (window.form == FormFactor.Phone) 4.dp else 12.dp),
        Alignment.CenterVertically,
    ) {
        if (tv) {
            GameLogo(Modifier.width(190.dp))
            Spacer(Modifier.weight(1f))
        } else {
            // Su un telefono, con codice e tre comandi, è il logo a stringersi.
            Box(Modifier.weight(1f)) { GameLogo(Modifier.widthIn(max = if (window.form == FormFactor.Phone) 106.dp else 150.dp)) }
        }
        val code = snap?.code
        if (code != null && snap.mode == PartyMode.Online && snap.phase != Phase.Lobby) {
            val style = if (tv) Ind.type.caps.copy(fontSize = 24.sp) else Ind.type.caps
            Row(
                Modifier
                    .semantics(mergeDescendants = true) {}
                    .background(colors.violaSoft, CircleShape)
                    .border(1.5.dp, colors.viola, CircleShape)
                    .padding(horizontal = if (tv) 22.dp else 12.dp, vertical = if (tv) 10.dp else 6.dp),
                Arrangement.spacedBy(if (tv) 12.dp else 6.dp),
            ) {
                // Su un telefono non c'è posto per l'indirizzo.
                if (tv || window.form == FormFactor.Tablet) {
                    IndText("${LocalAppGraph.current.config.publicHost}/party ·".uppercase(), style, maxLines = 1)
                }
                IndText(code, style, color = colors.acqua, maxLines = 1)
            }
        }
        actions()
    }
}

private operator fun TextStyle.times(k: Float): TextStyle = copy(fontSize = fontSize * k, lineHeight = lineHeight * k)
