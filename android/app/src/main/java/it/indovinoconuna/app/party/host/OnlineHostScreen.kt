package it.indovinoconuna.app.party.host

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.indovinoconuna.app.core.audio.StopOnBackground
import it.indovinoconuna.app.core.audio.musicFor
import it.indovinoconuna.app.core.audio.rememberMusic
import it.indovinoconuna.app.core.catalog.TagIndex
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.party.join.AdvertiseGame
import it.indovinoconuna.app.party.stage.StageView
import it.indovinoconuna.app.ui.ButtonKind
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndButton
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.MediaKeys
import it.indovinoconuna.app.ui.initialFocus
import kotlinx.coroutines.flow.StateFlow

/** Regia online: lo stesso palco che vede il pubblico, con i comandi sotto. */
@Composable
internal fun OnlineHostScreen(host: OnlineHost, tags: StateFlow<TagIndex?>) {
    val ui by host.ui.collectAsStateWithLifecycle()
    val audio by host.audio.state.collectAsStateWithLifecycle()
    val failed by host.audio.failed.collectAsStateWithLifecycle()
    val lost by host.lost.collectAsStateWithLifecycle()
    val loaded by tags.collectAsStateWithLifecycle()
    val index = loaded ?: TagIndex.Empty
    var editing by rememberSaveable { mutableStateOf(false) }

    val save = ui.save
    val phase = save.phase
    // Se l'audio esce dallo Schermo, anche la musica suona lì.
    val music = musicFor(phase).takeIf { !ui.screenAudio }
    val musicSwitch = rememberMusic(music)
    MediaKeys { if (music != null) musicSwitch.toggle() else host.toggleAudio() }
    StopOnBackground(host::onBackground)
    AdvertiseGame(save.code.takeIf { phase == Phase.Lobby })
    LifecycleEventEffect(Lifecycle.Event.ON_START) { host.onForeground() }

    val edit = { open: Boolean ->
        host.settle()
        editing = open
    }
    if (editing && phase == Phase.Final) {
        NextGameScreen(index, ui.next, host::setNext, onDone = { edit(false) }) { AutoplayRow(save.autoplay, host::setAutoplay) }
        return
    }

    val snap = remember(ui, audio) { onlineSnapshot(ui, audio) }
    val picking = phase == Phase.Question && ui.plays(host.uid)
    val picked = ui.picked(host.uid)
    // L'avviso premuto sparisce: il fuoco torna sul comando principale.
    var nudge by remember(phase, save.index) { mutableIntStateOf(0) }
    // Riaprendo la Regia a risposta già data la carta A non prende il fuoco.
    val answered = remember(phase, save.index) { picked != null }
    val focus = Triple(phase, save.index, nudge)
    KeepAudioOnTv(ui.screenAudio) { host.setScreenAudio(false) }
    val window = LocalWindow.current
    val issue = hostIssue(
        ui.playlist,
        if (lost) LOST else ui.error,
        failed && phase == Phase.Question,
        // È una scelta, non un guasto: sul touch a chi sta rispondendo toglierebbe dalla vista le ultime carte.
        ui.screenAudio && (window.isTv || !picking),
        host::retryPlaylist,
        host::retryAudio,
        { host.setScreenAudio(false) },
    )

    HostFrame(
        snap,
        "Chiudere la stanza? La partita finirà per tutti.",
        "Chiudi la stanza",
        onClose = host::close,
        connectDialog = { dismiss -> ConnectScreenDialog(save.code, ui.screenAudio, host::setScreenAudio, dismiss) },
        music = musicSwitch,
    ) { askClose ->
        StageView(
            snap,
            host::elapsedSeconds,
            Modifier.weight(1f).fillMaxWidth(),
            onKick = if (phase == Phase.Lobby) host::kick else null,
            // Resta anche a risposta data (OnlineHost ignora la seconda): la carta deve tenere il fuoco.
            onPick = if (picking) host::pick else null,
            picked = picked,
        )
        val large = !window.compact
        Commands(
            // Accanto a due bottoni, su un telefono, l'avviso non ci starebbe.
            above = issue != null && phase != Phase.Lobby && phase != Phase.Question && !window.wide,
            info = {
                if (issue != null) {
                    HostNotice(
                        issue.text,
                        actionLabel = issue.actionLabel,
                        onAction = {
                            issue.onAction()
                            nudge++
                        },
                    )
                } else if (phase == Phase.Final) {
                    IndText(nextSummary(index, ui.next), Ind.type.caption, color = Ind.colors.inkMuted, maxLines = 2)
                }
            },
        ) { button ->
            when (phase) {
                Phase.Lobby -> ReadyButton(
                    startLabel(save.rounds.isEmpty(), ui.playlist),
                    ui.canStart,
                    host::start,
                    button.initialFocus(focus),
                    large = large,
                )
                Phase.Question -> IndButton(
                    "Rivela subito",
                    host::revealNow,
                    // Chi gioca parte dalla risposta A, che il fuoco se lo prende da sé.
                    button.initialFocus(focus, enabled = !picking || answered || nudge > 0),
                    kind = ButtonKind.Muted,
                    large = large,
                )
                Phase.Reveal -> {
                    IndButton(
                        if (save.autoplay) "Ferma autoplay" else "Attiva autoplay",
                        { host.setAutoplay(!save.autoplay) },
                        button,
                        kind = ButtonKind.Muted,
                        large = large,
                    )
                    IndButton(
                        (if (save.hasNext) "Prossima canzone" else "Classifica finale") + ui.countdown?.let { " · $it" }.orEmpty(),
                        host::next,
                        button.initialFocus(focus),
                        large = large,
                    )
                }
                Phase.Final -> {
                    IndButton("Musica e canzoni", { edit(true) }, button, kind = ButtonKind.Muted, large = large)
                    // Sul touch c'è già la crocetta in alto, sempre in vista.
                    if (window.isTv) IndButton("Chiudi la stanza", askClose, button, kind = ButtonKind.Muted, large = true)
                    ReadyButton("Gioca ancora", ui.next.ready(index), host::again, button.initialFocus(focus), large = large)
                }
            }
        }
    }
}

/** Finché mancano le canzoni il bottone dice che cosa si aspetta. */
internal fun startLabel(empty: Boolean, playlist: PlaylistStatus): String =
    if (empty && playlist.error == null) playlist.progress ?: "Preparo la playlist…" else "Inizia la partita"

/**
 * Una riga sola (avvisi a sinistra, comandi a destra) sulla TV e sul touch dove c'è larghezza, lì con gli avvisi
 * sopra i comandi se [above]; altrimenti uno sotto l'altro.
 */
@Composable
private fun Commands(above: Boolean, info: @Composable () -> Unit, buttons: @Composable (Modifier) -> Unit) {
    val gap = Arrangement.spacedBy(Ind.dims.gap)
    val window = LocalWindow.current
    if (!window.isTv && window.widthDp >= 600) {
        Column(Modifier.fillMaxWidth().padding(top = Ind.dims.gap), verticalArrangement = gap) {
            if (above) info()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = gap, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { if (!above) info() }
                buttons(Modifier)
            }
        }
    } else if (window.isTv) {
        Row(
            Modifier.fillMaxWidth().padding(top = 24.dp),
            horizontalArrangement = gap,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) { info() }
            buttons(Modifier)
        }
    } else {
        Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = gap) {
            info()
            buttons(Modifier.fillMaxWidth())
        }
    }
}
