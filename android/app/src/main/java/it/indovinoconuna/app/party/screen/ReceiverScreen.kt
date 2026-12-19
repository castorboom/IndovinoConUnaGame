package it.indovinoconuna.app.party.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import it.indovinoconuna.app.LocalAppGraph
import it.indovinoconuna.app.core.audio.KeepScreenOn
import it.indovinoconuna.app.core.audio.MusicSwitch
import it.indovinoconuna.app.core.audio.StopOnBackground
import it.indovinoconuna.app.core.audio.musicFor
import it.indovinoconuna.app.core.audio.rememberMusic
import it.indovinoconuna.app.core.model.ScreenSnapshot
import it.indovinoconuna.app.core.party.cleanCode
import it.indovinoconuna.app.nav.AppNavigator
import it.indovinoconuna.app.party.stage.MusicButton
import it.indovinoconuna.app.party.stage.StageHeader
import it.indovinoconuna.app.party.stage.StageView
import it.indovinoconuna.app.ui.ButtonKind
import it.indovinoconuna.app.ui.Equalizer
import it.indovinoconuna.app.ui.GameLogo
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndButton
import it.indovinoconuna.app.ui.IndIconButton
import it.indovinoconuna.app.ui.IndIcons
import it.indovinoconuna.app.ui.IndScreen
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.MediaKeys
import it.indovinoconuna.app.ui.RoomCodeInput
import it.indovinoconuna.app.ui.initialFocus

/**
 * Lo Schermo è la vista per il pubblico: non mostra mai i comandi né la risposta esatta,
 * che restano sulla Regia. A partita aperta non c'è nulla da premere, solo Indietro per uscire.
 */
@Composable
fun ReceiverScreen(initialCode: String, nav: AppNavigator) {
    val graph = LocalAppGraph.current
    if (!graph.config.firebaseConfigured) {
        Message("Schermo", "Non riesco a collegarmi al server di gioco.", "Torna all'inizio", nav::home, onBack = nav::back)
        return
    }
    val vm = viewModel<ReceiverViewModel>(factory = remember(graph) { viewModelFactory { initializer { ReceiverViewModel(graph) } } })
    val state by vm.state.collectAsStateWithLifecycle()
    val awake by vm.keepAwake.collectAsStateWithLifecycle()
    KeepScreenOn(awake)
    val music = (state as? ReceiverState.Stage)?.snap?.takeIf { it.screenAudio }?.let { musicFor(it.phase) }
    val musicSwitch = rememberMusic(music)
    MediaKeys { if (music != null) musicSwitch.toggle() else vm.toggleAudio() }
    StopOnBackground { vm.onForeground(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.onForeground(true) }

    val linked = cleanCode(initialCode)
    // Il codice scritto a mano sopravvive alla chiusura del processo, come nell'indirizzo del sito.
    var typed by rememberSaveable(linked) { mutableStateOf("") }
    var input by rememberSaveable(linked) { mutableStateOf(linked) }
    LaunchedEffect(vm, linked) { vm.open(typed.ifEmpty { linked }) }

    val askCode = {
        typed = ""
        input = ""
        vm.connect("")
    }
    // Da una stanza scelta a mano si torna a scegliere; da un link alla pagina di prima.
    val leave = { if (typed.isNotEmpty()) askCode() else nav.back() }

    when (val now = state) {
        ReceiverState.Enter, is ReceiverState.NotFound -> CodeEntry(
            input,
            { input = it },
            notFound = now is ReceiverState.NotFound && now.code == input,
            onComplete = {
                typed = input
                vm.connect(input)
            },
            onBack = nav::back,
        )
        ReceiverState.Connecting -> Message("Schermo", "Mi collego…", "Annulla", leave, onBack = leave, busy = true)
        ReceiverState.Unreachable -> Message(
            "Schermo",
            "Non riesco a collegarmi al server di gioco. Controlla la connessione.",
            "Riprova",
            { vm.connect(typed.ifEmpty { linked }) },
            onBack = leave,
        )
        ReceiverState.Waiting -> Message("Schermo", "In attesa della Regia…", "Cambia codice", askCode, onBack = leave, busy = true)
        ReceiverState.Closed -> Message(
            "La stanza è stata chiusa",
            "Per giocare ancora scrivi il codice di una nuova stanza.",
            "Nuovo codice",
            askCode,
            onBack = leave,
        )
        is ReceiverState.Stage -> Stage(now.snap, vm, musicSwitch, leave)
    }
}

@Composable
private fun Stage(snap: ScreenSnapshot, vm: ReceiverViewModel, music: MusicSwitch, onLeave: () -> Unit) {
    val offline by vm.offline.collectAsStateWithLifecycle()
    val audioFailed by vm.audioFailed.collectAsStateWithLifecycle()
    val elapsed = remember(vm) { vm::elapsed }
    val warning = if (offline) "Connessione persa" else if (audioFailed && snap.screenAudio) "Audio non riuscito" else null
    // Su un telefono in verticale, fra codice e comandi, l'avviso schiaccerebbe la crocetta: va sotto.
    val narrow = LocalWindow.current.narrow
    BackHandler(onBack = onLeave)
    IndScreen(scroll = false, maxWidth = Dp.Unspecified) {
        StageHeader(snap) {
            if (!narrow) warning?.let { Warning(it) }
            MusicButton(music)
            if (!LocalWindow.current.isTv) IndIconButton(IndIcons.Close, "Chiudi lo Schermo", onLeave)
        }
        if (narrow) warning?.let { Warning(it, Modifier.align(Alignment.CenterHorizontally).padding(bottom = Ind.dims.gap)) }
        StageView(snap, elapsed, Modifier.weight(1f))
    }
}

@Composable
private fun Warning(text: String, modifier: Modifier = Modifier) {
    val colors = Ind.colors
    val tv = LocalWindow.current.isTv
    IndText(
        text,
        Ind.type.label,
        modifier
            .semantics { liveRegion = LiveRegionMode.Polite }
            .background(colors.coralloSoft, CircleShape)
            .border(Ind.dims.border, colors.errore, CircleShape)
            .padding(horizontal = if (tv) 22.dp else 12.dp, vertical = if (tv) 8.dp else 4.dp),
        maxLines = 1,
    )
}

@Composable
private fun CodeEntry(code: String, onChange: (String) -> Unit, notFound: Boolean, onComplete: () -> Unit, onBack: () -> Unit) {
    val colors = Ind.colors
    IndScreen(onBack = onBack, centered = true) {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Ind.dims.gap), Alignment.CenterHorizontally) {
            IndText("Schermo", if (LocalWindow.current.compact) Ind.type.displayM else Ind.type.displayL, Modifier.semantics { heading() })
            // Un solo testo che cambia: un errore aggiunto sotto sposterebbe la griglia delle lettere.
            IndText(
                if (notFound) {
                    "Stanza non trovata: controlla il codice sulla Regia."
                } else {
                    "Questo schermo è ciò che il pubblico vede. Scrivi il codice della stanza che trovi sulla Regia."
                },
                Ind.type.bodyL,
                Modifier
                    .heightIn(min = if (LocalWindow.current.isTv) 84.dp else 56.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                color = if (notFound) colors.errore else colors.inkMuted,
                textAlign = TextAlign.Center,
            )
            RoomCodeInput(code, onChange, Modifier.initialFocus(Unit), error = notFound, onComplete = onComplete)
        }
    }
}

@Composable
private fun Message(
    title: String,
    text: String,
    action: String,
    onAction: () -> Unit,
    onBack: () -> Unit,
    busy: Boolean = false,
) {
    val window = LocalWindow.current
    IndScreen(onBack = onBack, scroll = !window.isTv, centered = true) {
        Column(
            if (window.isTv) Modifier.fillMaxSize() else Modifier.fillMaxWidth(),
            Arrangement.spacedBy(Ind.dims.gapLarge, Alignment.CenterVertically),
            Alignment.CenterHorizontally,
        ) {
            // Su un telefono in orizzontale il logo spingerebbe il bottone fuori dalla vista.
            if (!window.compact) GameLogo()
            IndText(title, if (window.compact) Ind.type.displayM else Ind.type.displayL, Modifier.semantics { heading() }, textAlign = TextAlign.Center)
            if (busy) Equalizer(playing = true)
            IndText(
                text,
                Ind.type.bodyL,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = Ind.colors.inkMuted,
                textAlign = TextAlign.Center,
            )
            IndButton(action, onAction, Modifier.initialFocus(action), kind = if (busy) ButtonKind.Muted else ButtonKind.Brand)
        }
    }
}
