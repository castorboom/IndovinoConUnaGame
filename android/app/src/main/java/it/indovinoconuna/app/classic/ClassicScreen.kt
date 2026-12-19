package it.indovinoconuna.app.classic

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import it.indovinoconuna.app.LocalAppGraph
import it.indovinoconuna.app.core.audio.KeepScreenOn
import it.indovinoconuna.app.core.audio.StopOnBackground
import it.indovinoconuna.app.core.catalog.CatalogErrorKind
import it.indovinoconuna.app.nav.AppNavigator
import it.indovinoconuna.app.ui.ButtonKind
import it.indovinoconuna.app.ui.CoverImage
import it.indovinoconuna.app.ui.Equalizer
import it.indovinoconuna.app.ui.GameLogo
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndButton
import it.indovinoconuna.app.ui.IndIcon
import it.indovinoconuna.app.ui.IndIconButton
import it.indovinoconuna.app.ui.IndIcons
import it.indovinoconuna.app.ui.IndScreen
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.IndTextButton
import it.indovinoconuna.app.ui.Notice
import it.indovinoconuna.app.ui.ProgressBar
import it.indovinoconuna.app.ui.indClickable
import it.indovinoconuna.app.ui.rememberElapsed

/** Sotto questa altezza i comandi non ci stanno tutti insieme: la pagina scorre, o cede il posto alla ricerca. */
private val SHORT = 480.dp
private val MARKS = BREAKS.dropLast(1).map { it.toFloat() / SONG_LENGTH }

/** Gioco classico per telefoni e tablet. Sulla TV la pagina non si apre (AppNavHost torna alla Home). */
@Composable
fun ClassicScreen(nav: AppNavigator) {
    val graph = LocalAppGraph.current
    val vm = viewModel<ClassicViewModel>(factory = remember(graph) { viewModelFactory { initializer { ClassicViewModel(graph) } } })
    var dialog by rememberSaveable { mutableStateOf(if (vm.firstTime) ClassicDialog.HowTo else null) }
    val playing by vm.playing.collectAsStateWithLifecycle()
    StopOnBackground(vm::stopAudio)
    KeepScreenOn(playing)
    BackHandler(onBack = nav::back)

    IndScreen(scroll = false, maxWidth = 640.dp) {
        when (val state = vm.state) {
            ClassicState.Loading -> Plain(nav, { dialog = it }) {
                Equalizer(playing = true)
                IndText("Caricamento…", Ind.type.bodyL, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            is ClassicState.Failed -> Plain(nav, { dialog = it }) {
                Notice(
                    if (state.kind == CatalogErrorKind.Rate) {
                        "Troppe richieste al catalogo musicale: riprova tra un minuto."
                    } else {
                        "Non riesco a caricare la canzone: controlla la connessione."
                    },
                    actionLabel = "Riprova",
                    onAction = vm::retry,
                )
            }
            is ClassicState.Ready ->
                if (state.game.finished) {
                    Result(state.game, vm, playing, nav, { dialog = it })
                } else {
                    Playing(state.game, vm, playing, nav, { dialog = it })
                }
        }
    }
    dialog?.let { open ->
        ClassicDialogs(open, vm.stats, nav) {
            dialog = null
            vm.helpSeen()
        }
    }
}

@Composable
private fun Header(nav: AppNavigator, open: (ClassicDialog) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IndIconButton(IndIcons.Back, "Indietro", nav::back)
        IndIconButton(IndIcons.Info, "Informazioni", { open(ClassicDialog.About) })
        Box(Modifier.weight(1f).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
            GameLogo(Modifier.heightIn(max = 48.dp).semantics { heading() })
        }
        IndIconButton(IndIcons.Heart, "Contatti", { open(ClassicDialog.Thanks) }, tint = Ind.colors.errore)
        IndIconButton(IndIcons.Stats, "Statistiche", { open(ClassicDialog.Stats) })
        IndIconButton(IndIcons.Help, "Come giocare", { open(ClassicDialog.HowTo) })
    }
}

/** Attesa ed errori. */
@Composable
private fun Plain(nav: AppNavigator, open: (ClassicDialog) -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Header(nav, open)
        Column(
            Modifier.fillMaxWidth().padding(vertical = Ind.dims.gapLarge),
            Arrangement.spacedBy(Ind.dims.gapLarge),
            Alignment.CenterHorizontally,
            content,
        )
    }
}

/**
 * Il campo di ricerca deve restare lo stesso elemento in ogni disposizione, o scrivendo si chiuderebbe
 * la tastiera: cambiano solo i modificatori e ciò che gli sta intorno.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.Playing(
    game: Game,
    vm: ClassicViewModel,
    playing: Boolean,
    nav: AppNavigator,
    open: (ClassicDialog) -> Unit,
) {
    val dims = Ind.dims
    val search = vm.search
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val keyboard = WindowInsets.isImeVisible
    val page = rememberScrollState()
    val rows = rememberScrollState()
    // Con la tastiera già chiusa, Indietro esce dalla ricerca prima che dalla partita.
    BackHandler(enabled = focused) { focus.clearFocus() }
    // Se le righe non ci stanno tutte si vede comunque quella in corso.
    LaunchedEffect(game.guesses.size, rows.maxValue) { rows.scrollTo(rows.maxValue * game.step / (MAX_GUESSES - 1)) }

    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val height = maxHeight
        val short = height < SHORT
        // Poco spazio e tastiera aperta: restano solo campo, suggerimenti e, se ci stanno, i due bottoni.
        val typing = short && focused && keyboard
        val scrolls = short && !typing
        val results = focused && search.active
        // I suggerimenti allungano la pagina solo un fotogramma dopo: si segue anche la sua altezza.
        LaunchedEffect(scrolls, results, page.maxValue) { if (scrolls && results) page.animateScrollTo(page.maxValue) }
        Column(
            Modifier.fillMaxSize().then(if (scrolls) Modifier.verticalScroll(page) else Modifier),
            // Con la tastiera aperta il campo resta appoggiato lì, anche se i suggerimenti sono pochi.
            verticalArrangement = Arrangement.spacedBy(dims.gap, if (typing) Alignment.Bottom else Alignment.Top),
        ) {
            if (!typing) Header(nav, open)
            if (!typing || !results) {
                Box(if (scrolls) Modifier else Modifier.weight(1f).verticalScroll(rows)) {
                    GuessRows(game.guesses, columns = if (scrolls && this@BoxWithConstraints.maxWidth >= 480.dp) 2 else 1)
                }
            }
            if (!typing) PlayerBar(game, vm, playing)
            if (results) {
                SearchResults(
                    search,
                    { focus.clearFocus() },
                    if (typing) Modifier.weight(1f, fill = false) else Modifier.heightIn(max = 224.dp),
                )
            }
            SearchField(search, focused, { focus.clearFocus() }, Modifier.onFocusChanged { focused = it.hasFocus })
            if (search.tooShort && !typing) {
                IndText("Inserisci almeno 3 caratteri per cercare", Ind.type.caption, color = Ind.colors.inkMuted)
            }
            if (!typing || height >= 240.dp) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    IndButton(
                        if (game.step == MAX_GUESSES - 1) "Non la so" else "Salta",
                        {
                            focus.clearFocus()
                            vm.skip()
                        },
                        kind = ButtonKind.Muted,
                    )
                    IndButton(
                        "Conferma",
                        {
                            focus.clearFocus()
                            vm.confirm()
                        },
                        enabled = search.picked != null,
                    )
                }
            }
        }
    }
}

@Composable
private fun GuessRows(guesses: List<Guess>, columns: Int) {
    val gap = 8.dp
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(gap)) {
        (0 until MAX_GUESSES).chunked(MAX_GUESSES / columns).forEach { indexes ->
            Column(Modifier.weight(1f), Arrangement.spacedBy(gap)) {
                indexes.forEach { GuessRow(it, guesses.getOrNull(it), current = it == guesses.size) }
            }
        }
    }
}

@Composable
private fun GuessRow(index: Int, guess: Guess?, current: Boolean) {
    val colors = Ind.colors
    val shape = RoundedCornerShape(8.dp)
    val spoken = when (guess) {
        null -> if (current) "in corso" else "da giocare"
        Guess.Skip -> "saltato"
        is Guess.Wrong -> "sbagliato, ${guess.label}"
        is Guess.Correct -> "giusto, ${guess.label}"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = "Tentativo ${index + 1}: $spoken" }
            .border(1.dp, if (current) colors.acqua else colors.lineStrong, shape)
            .heightIn(min = 44.dp)
            .padding(8.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        when (guess) {
            null -> Unit
            Guess.Skip -> {
                IndIcon(IndIcons.Square, tint = colors.lineStrong)
                IndText("SALTATO", Ind.type.label, color = colors.inkMuted)
            }
            is Guess.Wrong -> {
                IndIcon(IndIcons.Close, tint = colors.errore)
                IndText(guess.label, Ind.type.label)
            }
            is Guess.Correct -> {
                IndIcon(IndIcons.Check, tint = colors.acqua)
                IndText(guess.label, Ind.type.label)
            }
        }
    }
}

@Composable
private fun PlayerBar(game: Game, vm: ClassicViewModel, playing: Boolean) {
    val colors = Ind.colors
    val failed by vm.audioFailed.collectAsStateWithLifecycle()
    val elapsed = rememberElapsed(game, playing, vm::position)
    val second by remember(elapsed) { derivedStateOf { elapsed.value.toInt().coerceIn(0, SONG_LENGTH) } }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        ProgressBar(
            { elapsed.value.coerceAtMost(game.limit.toFloat()) / SONG_LENGTH },
            unlocked = game.limit.toFloat() / SONG_LENGTH,
            marks = MARKS,
            height = 12.dp,
        )
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            IndText(clockText(second), Ind.type.points, Modifier.clearAndSetSemantics {})
            Box(
                Modifier
                    .indClickable(CircleShape, onClick = vm::togglePlay)
                    .semantics { contentDescription = if (playing) "Ferma" else "Ascolta ${seconds(game.limit)}" }
                    .size(56.dp)
                    .border(Ind.dims.border, colors.ink, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                IndIcon(if (playing) IndIcons.Stop else IndIcons.Play, Modifier.padding(start = if (playing) 0.dp else 2.dp))
            }
            IndText(clockText(SONG_LENGTH), Ind.type.points, Modifier.clearAndSetSemantics {})
        }
        // Il bottone resta acceso: premendolo si riprova a caricare.
        if (failed) {
            IndText(
                "Anteprima audio non disponibile.",
                Ind.type.answerArtist,
                Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                color = colors.errore,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun seconds(n: Int) = if (n == 1) "1 secondo" else "$n secondi"

@Composable
private fun ColumnScope.Result(
    game: Game,
    vm: ClassicViewModel,
    playing: Boolean,
    nav: AppNavigator,
    open: (ClassicDialog) -> Unit,
) {
    val dims = Ind.dims
    val colors = Ind.colors
    val text = shareText(game, LocalAppGraph.current.config.publicUrl)
    val page = rememberScrollState()
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val short = maxHeight < SHORT
        Column(
            Modifier.fillMaxSize().then(if (short) Modifier.verticalScroll(page) else Modifier),
            verticalArrangement = Arrangement.spacedBy(dims.gap),
        ) {
            Header(nav, open)
            Column(
                if (short) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                Arrangement.spacedBy(dims.gap),
                Alignment.CenterHorizontally,
            ) {
                SongCard(game, nav)
                GuessDots(game)
                IndText(
                    resultMessage(game),
                    Ind.type.bodyL,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = colors.inkMuted,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.size(4.dp))
                IndButton("Condividi il risultato", { nav.share(text) })
                IndButton(
                    "Condividi su X",
                    { nav.openUrl("https://twitter.com/intent/tweet?text=${Uri.encode(text)}") },
                    kind = ButtonKind.Muted,
                )
                IndButton("Un'altra canzone", vm::another, kind = ButtonKind.Muted)
                IndButton("Sfida gli amici in Party", nav::home, kind = ButtonKind.Party, icon = IndIcons.Users)
            }
            PlayerBar(game, vm, playing)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SongCard(game: Game, nav: AppNavigator) {
    val colors = Ind.colors
    val track = game.track
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.surfaceRaised, RoundedCornerShape(Ind.dims.cardRadius))
            .padding(12.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        CoverImage(track.artwork.ifEmpty { null }, 112.dp, Modifier.clip(RoundedCornerShape(8.dp)))
        Column(Modifier.weight(1f)) {
            IndText(track.title, Ind.type.bodyL.copy(fontWeight = FontWeight.Bold), Modifier.semantics { heading() })
            IndText(track.artist, Ind.type.body, color = colors.inkMuted)
            FlowRow {
                if (track.url.isNotEmpty()) IndTextButton("Apple Music", { nav.openUrl(track.url) })
                IndTextButton(
                    "Cerca su Spotify",
                    { nav.openUrl("https://open.spotify.com/search/${Uri.encode("${track.artist} ${track.title}")}") },
                )
            }
        }
    }
}

@Composable
private fun GuessDots(game: Game) {
    val colors = Ind.colors
    val spoken = if (game.won) "Indovinata al tentativo ${game.wonAt + 1} di $MAX_GUESSES" else "Non indovinata"
    Row(
        Modifier.padding(vertical = 8.dp).clearAndSetSemantics { contentDescription = spoken },
        Arrangement.spacedBy(4.dp),
    ) {
        repeat(MAX_GUESSES) { i ->
            val color = when (game.guesses.getOrNull(i)) {
                null -> colors.ink
                Guess.Skip -> colors.lineStrong
                is Guess.Correct -> colors.acqua
                is Guess.Wrong -> colors.errore
            }
            Box(Modifier.size(16.dp, 4.dp).background(color))
        }
    }
}
