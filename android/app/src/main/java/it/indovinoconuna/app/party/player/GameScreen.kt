package it.indovinoconuna.app.party.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.indovinoconuna.app.core.model.Rank
import it.indovinoconuna.app.core.text.splitOption
import it.indovinoconuna.app.ui.AnswerCard
import it.indovinoconuna.app.ui.Avatar
import it.indovinoconuna.app.ui.ConfirmDialog
import it.indovinoconuna.app.ui.CounterText
import it.indovinoconuna.app.ui.Equalizer
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndButton
import it.indovinoconuna.app.ui.IndIcon
import it.indovinoconuna.app.ui.IndIcons
import it.indovinoconuna.app.ui.IndScreen
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.IndTextButton
import it.indovinoconuna.app.ui.LETTERS
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.Notice
import it.indovinoconuna.app.ui.TimerRing
import it.indovinoconuna.app.ui.rememberElapsed
import kotlin.math.ceil

/** Dentro la stanza. [onBack] lascia la pagina senza uscire dalla partita. */
@Composable
internal fun GameScreen(now: PlayerUi.Playing, vm: PlayerViewModel, onBack: () -> Unit) {
    val lost by vm.lost.collectAsStateWithLifecycle()
    var asking by remember { mutableStateOf(false) }
    val view = now.view
    val gone = view == RoomView.Closed || view == RoomView.Kicked
    BackHandler {
        when {
            gone -> vm.leave()
            view.joined -> asking = true
            else -> onBack()
        }
    }
    val question = (view as? RoomView.Question)?.takeIf { it.picked == null }
    val android = LocalView.current
    val asked = question?.let { it.roundId to it.startedAt }
    LaunchedEffect(asked) { if (asked != null) android.buzzStart() }

    IndScreen(scroll = false, maxWidth = 960.dp) {
        Header(now) { if (gone) vm.leave() else asking = true }
        if (lost) Notice("Connessione persa: provo a ricollegarmi…", Modifier.padding(top = Ind.dims.gap))
        val body = Modifier.weight(1f).padding(top = Ind.dims.gap)
        if (question != null) {
            Options(question, vm, body) { if (vm.pick(it)) android.buzzTap() }
        } else {
            Centered(body) { Status(now, lost, vm::leave) }
        }
    }
    // Chiusa la stanza non c'è più nulla da confermare.
    if (asking && !gone) ConfirmDialog("Vuoi uscire dalla partita?", "Esci", vm::leave) { asking = false }
}

@Composable
private fun Header(now: PlayerUi.Playing, onLeave: () -> Unit) {
    val (_, name, avatar) = now.session
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Ind.dims.gap), Alignment.CenterVertically) {
        Avatar(name, avatar)
        IndText(name, Ind.type.body.copy(fontWeight = FontWeight.Bold), Modifier.weight(1f), maxLines = 1)
        CounterText(now.rank?.score?.score ?: 0, Ind.type.points, suffix = " pt")
        IndTextButton("Esci", onLeave, Modifier.widthIn(min = Ind.dims.tapMin))
    }
}

/** Quattro carte alte uguali che riempiono lo schermo: si deve poter rispondere senza mirare. */
@Composable
private fun Options(question: RoomView.Question, vm: PlayerViewModel, modifier: Modifier, onPick: (Int) -> Unit) {
    val window = LocalWindow.current
    val gap = Arrangement.spacedBy(Ind.dims.gap)
    val deal = question.roundId to question.startedAt
    val columns = if (window.landscape || window.widthDp >= 768) 2 else 1
    Column(modifier.fillMaxSize(), gap) {
        Row(Modifier.fillMaxWidth(), gap, Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                IndText("ROUND ${question.round + 1} / ${question.total}", Ind.type.caps, color = Ind.colors.inkMuted)
                IndText("Che canzone è?", Ind.type.title, Modifier.semantics { heading() })
            }
            Countdown(question, deal, vm::timeLeft)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = minOf(maxHeight, 720.dp))
                    // Alte come la più alta, e mai meno dello spazio libero: i titoli lunghi si scorrono, non si tagliano.
                    .height(IntrinsicSize.Min),
                gap,
            ) {
                question.options.withIndex().chunked(columns).forEach { row ->
                    Row(Modifier.weight(1f).fillMaxWidth(), gap) {
                        row.forEach { (i, label) ->
                            AnswerCard(i, label, Modifier.weight(1f).fillMaxHeight(), dealKey = deal) { onPick(i) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Countdown(question: RoomView.Question, key: Any, left: () -> Float) {
    val fraction = rememberElapsed(key, running = true, left)
    val seconds by remember(fraction, question.durationMs) {
        derivedStateOf { ceil(fraction.value * question.durationMs / 1000).toInt() }
    }
    TimerRing({ fraction.value }, seconds, 64.dp)
}

@Composable
private fun Status(now: PlayerUi.Playing, lost: Boolean, onLeave: () -> Unit) {
    val rank = now.rank
    when (val view = now.view) {
        RoomView.Loading, RoomView.Waiting -> {
            Equalizer(playing = true)
            MessageText(if (view == RoomView.Loading) "Mi collego…" else "In attesa…")
        }
        RoomView.Closed -> {
            MessageText("La stanza è stata chiusa")
            IndButton("Torna indietro", onLeave, large = true)
        }
        RoomView.Kicked -> {
            MessageText("Non sei più in questa stanza")
            IndButton("Rientra", onLeave, large = true)
        }
        RoomView.Lobby -> FeedbackPanel(
            FeedbackKind.Sent,
            "Sei dentro!",
            { Avatar(now.session.name, now.session.avatar, size = 64.dp) },
        ) { ink ->
            Line("Guarda lo schermo: la partita sta per iniziare…", ink)
            Line("Stanza ${now.session.code}", ink, strong = true)
            Equalizer(playing = true, color = Ind.colors.viola)
        }
        is RoomView.Question -> view.picked?.let { Answered(view.options[it], it, lost) }
        is RoomView.Result -> Result(view, rank)
        RoomView.Final -> FeedbackPanel(
            if (rank?.position == 1) FeedbackKind.Correct else FeedbackKind.Sent,
            "Partita finita!",
            { ink -> Big(if (rank != null) "${rank.position}°" else "–", ink) },
        ) { ink ->
            if (rank != null) Line("${rank.position}° posto con ${rank.score.score} punti", ink, strong = true)
            Line("Resta qui: l'host può avviare una nuova partita.", ink)
        }
    }
}

@Composable
private fun Answered(label: String, choice: Int, lost: Boolean) {
    val (title, artist) = splitOption(label)
    FeedbackPanel(
        FeedbackKind.Sent,
        // Senza rete la risposta è ancora qui: parte da sola appena ci si ricollega.
        if (lost) "Risposta in attesa" else "Risposta inviata!",
        { ink -> Big(LETTERS[choice], ink) },
    ) { ink ->
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Line(title, ink, strong = true)
            if (artist != null) Line(artist, ink)
        }
        Equalizer(playing = !lost, color = Ind.colors.viola)
    }
}

@Composable
private fun Result(view: RoomView.Result, rank: Rank?) {
    val (kind, title) = when (view.outcome) {
        Outcome.Correct -> FeedbackKind.Correct to "Esatto!"
        Outcome.Wrong -> FeedbackKind.Wrong to "Sbagliato"
        Outcome.Missed -> FeedbackKind.Missed to "Tempo scaduto"
    }
    FeedbackPanel(
        kind,
        title,
        { ink ->
            when (view.outcome) {
                Outcome.Correct -> IndIcon(IndIcons.Check, size = 64.dp, tint = ink)
                Outcome.Wrong -> IndIcon(IndIcons.Close, size = 64.dp, tint = ink)
                Outcome.Missed -> Big("0", ink)
            }
        },
    ) { ink ->
        if (view.outcome == Outcome.Correct && rank != null) {
            ScoreBurst(rank.score.delta, if (rank.score.streak > 1) "Serie di ${rank.score.streak}" else "punti", ink)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Line("Era", ink)
            Line(view.reveal.title, ink, strong = true)
            Line(view.reveal.artist, ink)
        }
        if (rank != null) {
            IndText("Sei ${rank.position}° in classifica", Ind.type.points, color = ink, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun Big(text: String, ink: Color) = IndText(text, Ind.type.displayL, color = ink, maxLines = 1)

@Composable
private fun Line(text: String, ink: Color, strong: Boolean = false) = IndText(
    text,
    if (strong) Ind.type.bodyL.copy(fontWeight = FontWeight.Bold) else Ind.type.body,
    color = ink,
    textAlign = TextAlign.Center,
)
