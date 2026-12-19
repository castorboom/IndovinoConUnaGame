package it.indovinoconuna.app.party.host

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.indovinoconuna.app.core.audio.StopOnBackground
import it.indovinoconuna.app.core.audio.musicFor
import it.indovinoconuna.app.core.audio.rememberMusic
import it.indovinoconuna.app.core.catalog.TagIndex
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.ScreenAudio
import it.indovinoconuna.app.core.model.ScreenPlayer
import it.indovinoconuna.app.core.party.STEPS
import it.indovinoconuna.app.core.party.stepPoints
import it.indovinoconuna.app.core.party.stepSeconds
import it.indovinoconuna.app.ui.Avatar
import it.indovinoconuna.app.ui.ButtonKind
import it.indovinoconuna.app.ui.CoverImage
import it.indovinoconuna.app.ui.Equalizer
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndButton
import it.indovinoconuna.app.ui.IndIcons
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.LeaderboardList
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.MediaKeys
import it.indovinoconuna.app.ui.ProgressBar
import it.indovinoconuna.app.ui.RevealCard
import it.indovinoconuna.app.ui.animStamp
import it.indovinoconuna.app.ui.indClickable
import it.indovinoconuna.app.ui.initialFocus
import it.indovinoconuna.app.ui.rememberElapsed
import kotlinx.coroutines.flow.StateFlow

/** Regia in presenza: il presentatore fa ascoltare, rivela e assegna i punti. */
@Composable
internal fun OfflineHostScreen(host: OfflineHost, tags: StateFlow<TagIndex?>) {
    val ui by host.ui.collectAsStateWithLifecycle()
    val audio by host.audio.state.collectAsStateWithLifecycle()
    val failed by host.audio.failed.collectAsStateWithLifecycle()
    val lost by host.lost.collectAsStateWithLifecycle()
    val loaded by tags.collectAsStateWithLifecycle()
    val index = loaded ?: TagIndex.Empty
    var editing by rememberSaveable { mutableStateOf(false) }
    // L'avviso premuto sparisce: il fuoco torna sul comando principale.
    var nudge by remember { mutableIntStateOf(0) }

    val save = ui.save
    val phase = save.phase
    // Se l'audio esce dallo Schermo, anche la musica suona lì.
    val music = musicFor(phase).takeIf { !ui.screenAudio }
    val musicSwitch = rememberMusic(music)
    MediaKeys { if (music != null) musicSwitch.toggle() else host.toggleListen() }
    StopOnBackground(host::onBackground)

    val edit = { open: Boolean ->
        host.settle()
        editing = open
    }
    if (editing && phase == Phase.Final) {
        NextGameScreen(index, ui.next, host::setNext, onDone = { edit(false) })
        return
    }

    val window = LocalWindow.current
    val tv = window.isTv
    val focus = Triple(phase, save.index, nudge)
    KeepAudioOnTv(ui.screenAudio) { host.setScreenAudio(false) }
    val issue = hostIssue(
        ui.playlist,
        if (lost) LOST else null,
        failed,
        ui.screenAudio,
        host::retryPlaylist,
        host::retryAudio,
        { host.setScreenAudio(false) },
    )

    HostFrame(
        null,
        "Chiudere la partita? I punteggi andranno persi.",
        "Chiudi la partita",
        onClose = host::close,
        connectDialog = { dismiss ->
            ConnectScreenDialog(
                save.code,
                ui.screenAudio,
                host::setScreenAudio,
                dismiss,
                ui.codeBusy,
                ui.codeError,
                host::createCode,
            )
        },
        music = musicSwitch,
        scroll = true,
        maxWidth = if (tv) 1728.dp else if (window.wide && phase != Phase.Lobby && phase != Phase.Final) 1160.dp else 672.dp,
    ) { askClose ->
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Ind.dims.gap)) {
            if (phase != Phase.Final) {
                IndText(
                    if (tv) TV_WARNING else "Regia del presentatore · non mostrare questo schermo ai giocatori",
                    if (tv) Ind.type.caption else Ind.type.body,
                    Modifier.fillMaxWidth(),
                    color = if (tv) Ind.colors.corallo else Ind.colors.inkMuted,
                    textAlign = TextAlign.Center,
                )
            }
            if (issue != null) {
                HostNotice(
                    issue.text,
                    actionLabel = issue.actionLabel,
                    onAction = {
                        issue.onAction()
                        nudge++
                    },
                )
            }
            when (phase) {
                Phase.Lobby -> Lobby(ui, host, focus)
                Phase.Question -> Question(ui, host, audio, focus)
                Phase.Reveal -> Revealed(ui, host, focus)
                Phase.Final -> Final(ui, host, index, focus, { edit(true) }, askClose)
            }
        }
    }
}

@Composable
private fun Lobby(ui: OfflineUi, host: OfflineHost, focus: Any) {
    Heading("Chi gioca?")
    PlayerEditor(ui.save.players, host::setPlayers)
    ReadyButton(
        startLabel(ui.save.rounds.isEmpty(), ui.playlist),
        ui.canStart,
        host::start,
        Modifier.fillMaxWidth().initialFocus(focus),
    )
}

@Composable
private fun Question(ui: OfflineUi, host: OfflineHost, audio: ScreenAudio?, focus: Any) {
    val save = ui.save
    Panes(
        left = {
            Listen(save, host, audio, focus)
            HiddenAnswer(ui, host)
        },
        right = {
            Column(verticalArrangement = Arrangement.spacedBy(Ind.dims.gap)) {
                Heading("Chi ha indovinato?")
                Pairs(save.players) { p, modifier ->
                    WinnerButton(p, stepPoints(save.step), { host.reveal(p.id) }, modifier)
                }
                IndButton(
                    "Nessuno: rivela la canzone",
                    { host.reveal(null) },
                    Modifier.fillMaxWidth(),
                    kind = ButtonKind.Muted,
                )
            }
        },
    )
    val window = LocalWindow.current
    Scores(save, host, columns = if (window.isTv || window.wide) 2 else 1)
}

@Composable
private fun Listen(save: OfflineSave, host: OfflineHost, audio: ScreenAudio?, focus: Any) {
    val playing = audio?.playing == true
    val seconds = stepSeconds(save.step)
    val points = stepPoints(save.step)
    val gap = Arrangement.spacedBy(Ind.dims.gap)
    Column(verticalArrangement = gap) {
        RoundLabel(save)
        Row(horizontalArrangement = gap, verticalAlignment = Alignment.CenterVertically) {
            IndText(if (playing) "In ascolto…" else "Che canzone è?", Ind.type.displayM, Modifier.weight(1f))
            Equalizer(playing, color = if (playing) Ind.colors.acqua else Ind.colors.lineStrong)
        }
        val listen = @Composable { modifier: Modifier ->
            IndButton(
                if (playing) "Ferma" else "Fai ascoltare $seconds s",
                host::toggleListen,
                // All'ultimo passo «Allunga» non serve più: il fuoco torna qui.
                modifier.initialFocus(focus to save.lastStep),
                large = true,
                icon = if (playing) IndIcons.Stop else IndIcons.Play,
            )
        }
        val extend = @Composable { modifier: Modifier ->
            ReadyButton(
                if (save.lastStep) "Ultimo ascolto" else "Allunga a ${stepSeconds(save.step + 1)} s",
                !save.lastStep,
                host::extend,
                modifier,
                kind = ButtonKind.Muted,
            )
        }
        if (LocalWindow.current.narrow) {
            listen(Modifier.fillMaxWidth())
            extend(Modifier.fillMaxWidth())
        } else {
            Row(horizontalArrangement = gap) {
                listen(Modifier.weight(1f))
                extend(Modifier)
            }
        }
        val elapsed = rememberElapsed(audio?.id, playing, host.audio::elapsedSeconds)
        ProgressBar({ elapsed.value / seconds })
        IndText(
            "Ascolto ${save.step + 1} di ${STEPS.size} · chi indovina ora guadagna $points ${if (points == 1) "punto" else "punti"}",
            Ind.type.body,
            Modifier.fillMaxWidth(),
            color = Ind.colors.inkMuted,
            textAlign = TextAlign.Center,
        )
    }
}

/** Un solo bottone che cambia scritta: premendolo il fuoco non si perde. */
@Composable
private fun HiddenAnswer(ui: OfflineUi, host: OfflineHost) {
    val colors = Ind.colors
    val dims = Ind.dims
    val track = ui.save.round?.track ?: return
    val shape = RoundedCornerShape(dims.buttonRadius)
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.surfaceSunken, shape)
            .border(dims.border, colors.lineStrong, shape)
            .padding(dims.gap),
        verticalArrangement = Arrangement.spacedBy(dims.gap),
    ) {
        val place = when {
            !LocalWindow.current.isTv -> "NASCOSTA AL PUBBLICO"
            ui.showAnswer -> "ORA LA VEDONO TUTTI"
            else -> "NASCOSTA"
        }
        IndText("RISPOSTA ESATTA · $place", Ind.type.caps, color = colors.inkMuted)
        if (ui.showAnswer) {
            Row(horizontalArrangement = Arrangement.spacedBy(dims.gap), verticalAlignment = Alignment.CenterVertically) {
                if (track.artwork.isNotEmpty()) CoverImage(track.artwork, dims.tapMin)
                Column(Modifier.weight(1f)) {
                    IndText(track.title, Ind.type.title, maxLines = if (LocalWindow.current.isTv) 2 else Int.MAX_VALUE)
                    IndText(track.artist, Ind.type.body, color = colors.inkMuted, maxLines = if (LocalWindow.current.isTv) 1 else 2)
                }
            }
        }
        IndButton(
            if (ui.showAnswer) "Nascondi la risposta" else "Mostra la risposta",
            { host.showAnswer(!ui.showAnswer) },
            Modifier.fillMaxWidth(),
            kind = ButtonKind.Muted,
        )
    }
}

@Composable
private fun WinnerButton(player: OfflinePlayer, points: Int, onClick: () -> Unit, modifier: Modifier) {
    val colors = Ind.colors
    val dims = Ind.dims
    val shape = RoundedCornerShape(dims.buttonRadius)
    val narrow = LocalWindow.current.narrow
    val bold = (if (narrow) Ind.type.label else Ind.type.body).copy(fontWeight = FontWeight.Bold)
    Row(
        modifier
            .indClickable(shape, onClick = onClick)
            .background(colors.verdeMenta, shape)
            .heightIn(min = if (narrow) 56.dp else dims.tapMin)
            .padding(horizontal = if (narrow) 8.dp else dims.gap, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tv = LocalWindow.current.isTv
        Avatar(player.name, player.avatar)
        IndText(player.name, bold, Modifier.weight(1f), colors.onMenta, maxLines = if (tv) 1 else 2, fit = !tv)
        // Su un telefono il posto serve al nome: i punti in palio sono già scritti sotto l'ascolto.
        if (!narrow) IndText("+$points", bold, color = colors.onMenta)
    }
}

@Composable
private fun Revealed(ui: OfflineUi, host: OfflineHost, focus: Any) {
    val save = ui.save
    val track = save.round?.track ?: return
    val winner = save.players.firstOrNull { it.id == save.winner }
    Panes(
        left = {
            RoundLabel(save)
            RevealCard(track.title, track.artist, track.artwork.ifEmpty { null }, Modifier.fillMaxWidth())
            IndText(
                if (winner != null) "Indovinata da ${winner.name} (+${winner.delta})" else "Nessuno l’ha indovinata",
                Ind.type.title,
                Modifier.fillMaxWidth().animStamp(save.index, delayMs = 700),
                color = if (winner != null) Ind.colors.acqua else Ind.colors.inkMuted,
                textAlign = TextAlign.Center,
            )
            IndButton(
                if (save.hasNext) "Prossima canzone" else "Classifica finale",
                host::next,
                Modifier.fillMaxWidth().initialFocus(focus),
                large = true,
            )
        },
        right = { Scores(save, host, columns = 1) },
    )
}

/** Punteggi con le correzioni a mano. */
@Composable
private fun Scores(save: OfflineSave, host: OfflineHost, columns: Int) {
    // L'ordine si aggiorna solo cambiando fase: se la riga si spostasse a ogni «+» il fuoco andrebbe perso.
    val order = remember(save.phase, save.index) { offlineRanking(save.players).map { it.id } }
    val byId = offlineRanking(save.players).associateBy { it.id }
    val rows = order.mapNotNull(byId::get)
    Column(verticalArrangement = Arrangement.spacedBy(Ind.dims.gap)) {
        Heading("Punteggi")
        if (columns == 1) {
            rows.forEach { ScoreRow(it, host::adjust, Modifier.fillMaxWidth()) }
        } else {
            Pairs(rows) { p, modifier -> ScoreRow(p, host::adjust, modifier) }
        }
    }
}

@Composable
private fun ScoreRow(player: ScreenPlayer, onAdjust: (String, Int) -> Unit, modifier: Modifier) {
    val dims = Ind.dims
    val window = LocalWindow.current
    val tv = window.isTv
    Row(
        modifier
            .background(Ind.colors.surfaceRaised, RoundedCornerShape(dims.buttonRadius))
            .padding(horizontal = if (window.narrow) 8.dp else 12.dp, vertical = if (tv) 12.dp else 8.dp),
        horizontalArrangement = Arrangement.spacedBy(if (window.narrow) 6.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(player.name, player.avatar)
        IndText(
            player.name,
            Ind.type.body.copy(fontWeight = FontWeight.Bold),
            Modifier.weight(1f),
            maxLines = if (tv) 1 else 2,
            fit = !tv,
        )
        PointButton("−", "Togli un punto a ${player.name}") { onAdjust(player.id, -1) }
        IndText(
            "${player.score}",
            Ind.type.points,
            Modifier.widthIn(min = if (tv) 72.dp else if (window.narrow) 32.dp else 40.dp),
            textAlign = TextAlign.Center,
        )
        PointButton("+", "Aggiungi un punto a ${player.name}") { onAdjust(player.id, 1) }
    }
}

@Composable
private fun PointButton(text: String, label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .indClickable(shape, onClick = onClick)
            .semantics { contentDescription = label }
            .size(if (LocalWindow.current.isTv) 72.dp else 48.dp)
            .background(Ind.colors.surfaceHigh, shape),
        contentAlignment = Alignment.Center,
    ) {
        IndText(text, Ind.type.title)
    }
}

@Composable
private fun Final(
    ui: OfflineUi,
    host: OfflineHost,
    index: TagIndex,
    focus: Any,
    onEdit: () -> Unit,
    askClose: () -> Unit,
) {
    val tv = LocalWindow.current.isTv
    val gap = Arrangement.spacedBy(Ind.dims.gap)
    val rows = offlineRanking(ui.save.players)
    IndText(
        "Classifica finale",
        Ind.type.displayM,
        Modifier.fillMaxWidth().animStamp().semantics { heading() },
        textAlign = TextAlign.Center,
    )
    // Sulla TV niente righe oltre il bordo: non essendo selezionabili non ci si potrebbe arrivare.
    val columns = if (tv) rows.chunked(6) else listOf(rows)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Ind.dims.gapLarge, Alignment.CenterHorizontally),
    ) {
        columns.forEach { part ->
            LeaderboardList(
                part,
                Modifier.weight(1f, fill = columns.size > 1).widthIn(max = 840.dp),
                limit = MAX_OFFLINE_PLAYERS,
            )
        }
    }
    IndText(
        nextSummary(index, ui.next),
        Ind.type.caption,
        Modifier.fillMaxWidth(),
        color = Ind.colors.inkMuted,
        maxLines = 2,
        textAlign = TextAlign.Center,
    )
    val buttons: @Composable (Modifier) -> Unit = { modifier ->
        ReadyButton("Gioca ancora", ui.next.ready(index), host::again, modifier.initialFocus(focus))
        IndButton("Musica e canzoni", onEdit, modifier, kind = ButtonKind.Muted, large = true)
        IndButton("Chiudi la partita", askClose, modifier, kind = ButtonKind.Muted, large = true)
    }
    if (tv || LocalWindow.current.widthDp >= 700) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) { buttons(Modifier.weight(1f)) }
    } else {
        Column(verticalArrangement = gap) { buttons(Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun RoundLabel(save: OfflineSave) {
    IndText(
        "ROUND ${save.index + 1} / ${save.total}",
        Ind.type.caps,
        Modifier.semantics { heading() },
        color = Ind.colors.inkMuted,
    )
}

@Composable
private fun Heading(text: String) {
    IndText(text, Ind.type.title, Modifier.semantics { heading() })
}

/** Griglia a due colonne. */
@Composable
private fun <T> Pairs(items: List<T>, cell: @Composable (T, Modifier) -> Unit) {
    val gap = Arrangement.spacedBy(Ind.dims.gap)
    Column(verticalArrangement = gap) {
        items.chunked(2).forEach { pair ->
            Row(horizontalArrangement = gap) {
                pair.forEach { cell(it, Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
