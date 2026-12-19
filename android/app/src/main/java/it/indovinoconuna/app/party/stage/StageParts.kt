package it.indovinoconuna.app.party.stage

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import it.indovinoconuna.app.core.model.ScreenPlayer
import it.indovinoconuna.app.core.party.STEPS
import it.indovinoconuna.app.core.party.stepSeconds
import it.indovinoconuna.app.ui.AnswerCard
import it.indovinoconuna.app.ui.AnswerState
import it.indovinoconuna.app.ui.Avatar
import it.indovinoconuna.app.ui.Equalizer
import it.indovinoconuna.app.ui.FormFactor
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndIcon
import it.indovinoconuna.app.ui.IndIconButton
import it.indovinoconuna.app.ui.IndIcons
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.LeaderboardList
import it.indovinoconuna.app.ui.LocalMotion
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.MotionLevel
import it.indovinoconuna.app.ui.animDrop
import it.indovinoconuna.app.ui.animPop
import it.indovinoconuna.app.ui.animStamp
import it.indovinoconuna.app.ui.indClickable
import it.indovinoconuna.app.ui.initialFocus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Etichetta di stato in maiuscolo (ROUND, CLASSIFICA…). */
@Composable
internal fun Caps(text: String, modifier: Modifier = Modifier) {
    IndText(text.uppercase(), Ind.type.caps, modifier.semantics { heading() }, color = Ind.colors.inkMuted)
}

@Composable
internal fun QrCode(text: String, modifier: Modifier = Modifier) {
    val image by produceState<ImageBitmap?>(null, text) {
        value = withContext(Dispatchers.Default) {
            val matrix = qrMatrix(text)
            val pixels = IntArray(matrix.width * matrix.height) { i ->
                if (matrix.get(i % matrix.width, i / matrix.width)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
            Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }
    Box(modifier.aspectRatio(1f)) {
        image?.let {
            Image(
                it,
                contentDescription = "Codice QR per entrare nella stanza",
                Modifier
                    .fillMaxSize()
                    .animPop()
                    .background(Color.White, RoundedCornerShape(Ind.dims.answerRadius))
                    .padding(if (LocalWindow.current.isTv) 12.dp else 8.dp),
                filterQuality = FilterQuality.None,
            )
        }
    }
}

@Composable
internal fun RoomCodeTiles(code: String, modifier: Modifier = Modifier) {
    val colors = Ind.colors
    val tv = LocalWindow.current.isTv
    val tablet = LocalWindow.current.form == FormFactor.Tablet
    val shape = RoundedCornerShape(if (tv) 20.dp else 14.dp)
    Row(
        // Letta una lettera alla volta, non come una parola.
        modifier.clearAndSetSemantics { contentDescription = "Codice " + code.toList().joinToString(" ") },
        horizontalArrangement = Arrangement.spacedBy(if (tv) 16.dp else 12.dp),
    ) {
        code.forEachIndexed { i, char ->
            Box(
                Modifier
                    .animDrop(code, i)
                    .size(if (tv) 108.dp else if (tablet) 70.dp else 52.dp, if (tv) 122.dp else if (tablet) 88.dp else 62.dp)
                    .background(colors.surfaceRaised, shape)
                    .border(Ind.dims.border, colors.acqua, shape),
                contentAlignment = Alignment.Center,
            ) {
                // Il corpo lo decide la W, larga quasi una volta e mezza: più grande finirebbe in «…».
                val letter = when {
                    tv -> Ind.type.displayL.copy(fontSize = 66.sp)
                    tablet -> Ind.type.displayL.copy(fontSize = 44.dp.asSp(), lineHeight = 50.dp.asSp())
                    else -> Ind.type.displayL.copy(fontSize = 33.dp.asSp(), lineHeight = 38.dp.asSp())
                }
                IndText("$char", letter, maxLines = 1)
            }
        }
    }
}

/** Oltre questo numero i nomi si stringono: sulla TV devono starci tutti e 30. */
private const val CROWD = 12

/** Con [onKick], sulla TV è tutta la targhetta a premersi; sul touch solo la crocetta, per non sbagliare. */
@Composable
internal fun LobbyPlayers(
    players: List<ScreenPlayer>,
    modifier: Modifier = Modifier,
    centered: Boolean = false,
    onKick: ((String) -> Unit)? = null,
) {
    val tv = LocalWindow.current.isTv
    val full = LocalMotion.current == MotionLevel.Full
    val gap = if (tv && players.size <= CROWD) 18.dp else 12.dp
    val heir = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    // La targhetta a fuoco (id e posto). Non serve ricomporre quando cambia, quindi non è uno stato.
    val held = remember { arrayOfNulls<Pair<String, Int>>(1) }
    // Letto componendo l'elenco nuovo: a targhetta sparita il fuoco è già caduto e non si saprebbe più dov'era.
    val gone = remember(players) { held[0]?.takeIf { (id) -> players.none { it.id == id } } }
    LaunchedEffect(players) {
        if (gone == null) return@LaunchedEffect
        // Rimosso o uscito da solo, il telecomando resterebbe senza appoggio: si passa al vicino o, se non c'è
        // più nessuno, all'ultimo comando della pagina («Inizia la partita»).
        withFrameNanos {}
        if (players.isEmpty() || !heir.requestFocus()) focus.moveFocus(FocusDirection.Previous)
    }
    FlowRow(
        modifier
            .then(if (onKick != null && tv) Modifier.focusGroup() else Modifier)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = if (centered) Arrangement.spacedBy(gap, Alignment.CenterHorizontally) else Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        if (players.isEmpty()) WaitingChip()
        players.forEachIndexed { i, player ->
            key(player.id) {
                val arrival = Modifier.animPop(if (full || i < 8) Unit else null, minOf(i, 6))
                val kick: (() -> Unit)? = onKick?.let { run -> { run(player.id) } }
                val isHeir = gone != null && i == minOf(gone.second, players.lastIndex)
                val watched = if (tv && onKick != null) {
                    arrival.onFocusChanged {
                        if (it.hasFocus) held[0] = player.id to i else if (held[0]?.first == player.id) held[0] = null
                    }
                } else {
                    arrival
                }
                PlayerChip(player, players.size > CROWD, kick, if (isHeir) watched.focusRequester(heir) else watched)
            }
        }
    }
}

@Composable
private fun PlayerChip(player: ScreenPlayer, small: Boolean, onKick: (() -> Unit)?, modifier: Modifier) {
    val colors = Ind.colors
    val tv = LocalWindow.current.isTv
    val inset = if (tv && !small) 9.dp else 6.dp
    val end = if (onKick != null) inset * 2 else if (tv && !small) 27.dp else 16.dp
    Row(
        modifier
            .then(
                if (tv && onKick != null) {
                    Modifier.indClickable(CircleShape, onClick = onKick).semantics { contentDescription = "Rimuovi ${player.name}" }
                } else {
                    Modifier
                },
            )
            .background(colors.surfaceRaised, CircleShape)
            .border(if (tv) 2.dp else 1.5.dp, colors.line, CircleShape)
            .padding(start = inset, top = inset, bottom = inset, end = end),
        horizontalArrangement = Arrangement.spacedBy(if (tv) 12.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(player.name, player.avatar, size = if (!tv) 36.dp else if (small) 40.dp else 59.dp)
        IndText(
            player.name,
            Ind.type.body.copy(fontWeight = FontWeight.Bold, fontSize = if (!tv) 17.sp else if (small) 24.sp else 29.sp),
            // Sul touch un nome lunghissimo si accorcia, la crocetta resta intera.
            if (tv) Modifier else Modifier.weight(1f, fill = false),
            maxLines = 1,
        )
        if (onKick != null) {
            if (tv) {
                IndIcon(IndIcons.Close, size = 28.dp, tint = colors.inkMuted)
            } else {
                IndIconButton(IndIcons.Close, "Rimuovi ${player.name}", onKick, tint = colors.inkMuted)
            }
        }
    }
}

@Composable
private fun WaitingChip() {
    val colors = Ind.colors
    val tv = LocalWindow.current.isTv
    Row(
        Modifier
            .drawBehind {
                val width = 2.dp.toPx()
                val dash = 8.dp.toPx()
                drawRoundRect(
                    colors.lineStrong,
                    Offset(width / 2, width / 2),
                    Size(size.width - width, size.height - width),
                    CornerRadius(size.height / 2),
                    Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))),
                )
            }
            .padding(horizontal = if (tv) 28.dp else 16.dp, vertical = if (tv) 14.dp else 8.dp),
        horizontalArrangement = Arrangement.spacedBy(if (tv) 18.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Equalizer(playing = true, Modifier.height(if (tv) 40.dp else 20.dp), color = colors.viola)
        IndText("In attesa dei giocatori…", Ind.type.body, color = colors.inkMuted)
    }
}

/** Una carta più stretta di così spezzerebbe le parole dei titoli. */
private const val OPTION_MIN = 270

/**
 * Sulla TV sempre 2×2: le quattro risposte devono stare tutte nello schermo. Sul touch una per riga dove lo spazio
 * è stretto. [dealKey] cambia a ogni round e ridistribuisce le carte.
 */
@Composable
internal fun OptionsGrid(
    options: List<String>,
    modifier: Modifier = Modifier,
    correct: Int? = null,
    picked: Int? = null,
    onPick: ((Int) -> Unit)? = null,
    dealKey: Any? = null,
    tight: Boolean = false,
) {
    if (LocalWindow.current.isTv) {
        Options(2, options, modifier, correct, picked, onPick, dealKey, tight)
    } else {
        BoxWithConstraints(modifier) {
            val least = OPTION_MIN.dp * LocalDensity.current.fontScale
            Options(if (maxWidth / 2 >= least) 2 else 1, options, Modifier, correct, picked, onPick, dealKey, tight)
        }
    }
}

@Composable
private fun Options(
    columns: Int,
    options: List<String>,
    modifier: Modifier,
    correct: Int?,
    picked: Int?,
    onPick: ((Int) -> Unit)?,
    dealKey: Any?,
    tight: Boolean,
) {
    val tv = LocalWindow.current.isTv
    val playing = correct == null && (onPick != null || picked != null)
    // Alla rivelazione il timbro sporge dalla carta: serve un po' di aria in più.
    val gap = if (!tv) (if (columns == 1) 8.dp else Ind.dims.gap) else if (correct != null) 26.dp else 20.dp
    Column(
        modifier.fillMaxWidth().then(if (playing) Modifier.focusGroup() else Modifier),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        options.withIndex().chunked(columns).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(gap)) {
                pair.forEach { (i, label) ->
                    var focused by remember { mutableStateOf(false) }
                    // L'anello del fuoco esce dalla carta: deve passare sopra la vicina.
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .zIndex(if (focused) 1f else 0f)
                            .onFocusChanged { focused = it.hasFocus },
                    ) {
                        AnswerCard(
                            i,
                            label,
                            Modifier
                                .fillMaxSize()
                                .then(if (i == 0 && playing) Modifier.initialFocus(dealKey, enabled = picked == null) else Modifier),
                            state = when {
                                correct != null -> if (correct == i) AnswerState.Correct else AnswerState.Dimmed
                                picked != null -> if (picked == i) AnswerState.Selected else AnswerState.Dimmed
                                else -> AnswerState.Idle
                            },
                            badge = if (tv && correct == null && picked == i) "La tua" else null,
                            dealKey = if (correct == null) dealKey else null,
                            keepFocus = playing,
                            compact = correct != null || tight,
                            onClick = onPick?.takeIf { playing && picked == null }?.let { pick -> { pick(i) } },
                        )
                        if (correct == i) Stamp("GIUSTA", IndIcons.Check, Ind.colors.acqua, Modifier.align(Alignment.TopEnd))
                        // Sul touch dentro la carta ruberebbe mezzo titolo.
                        if (!tv && correct == null && picked == i) {
                            Stamp("LA TUA", null, Ind.colors.ink, Modifier.align(Alignment.TopEnd))
                        }
                    }
                }
            }
        }
    }
}

/** Una misura che non segue i caratteri ingranditi, per ciò che sta in una casella di grandezza fissa. */
@Composable
private fun Dp.asSp(): TextUnit = with(LocalDensity.current) { toSp() }

/** A cavallo del bordo e non dentro la carta, dove in mezza schermata ruberebbe il posto al titolo. */
@Composable
private fun Stamp(text: String, icon: ImageVector?, edge: Color, modifier: Modifier) {
    val colors = Ind.colors
    val tv = LocalWindow.current.isTv
    Row(
        modifier
            .offset(x = if (tv) 10.dp else 4.dp, y = if (tv) (-28).dp else (-14).dp)
            .animStamp(delayMs = 200)
            .background(colors.surface, CircleShape)
            .border(Ind.dims.border, edge, CircleShape)
            .padding(horizontal = if (tv) 16.dp else 10.dp, vertical = if (tv) 5.dp else 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) IndIcon(icon, size = if (tv) 28.dp else 16.dp)
        IndText(text, Ind.type.caps.copy(fontSize = if (tv) 24.sp else 12.sp), maxLines = 1)
    }
}

/** Classifica: sulla TV con le righe che entrano nello spazio dato, sul touch scorre con la pagina. */
@Composable
internal fun Board(rows: List<ScreenPlayer>, modifier: Modifier = Modifier, showDelta: Boolean = false, limit: Int = 8) {
    if (LocalWindow.current.isTv) {
        BoxWithConstraints(modifier) {
            LeaderboardList(rows, showDelta = showDelta, limit = fitRows(maxHeight.value.toInt(), rows.size, limit))
        }
    } else {
        LeaderboardList(rows, modifier, showDelta, limit)
    }
}

/** I sei ascolti della modalità in presenza: segmenti che si aprono e si riempiono. */
@Composable
internal fun StepBar(step: Int, elapsed: () -> Float, modifier: Modifier = Modifier) {
    val colors = Ind.colors
    val tv = LocalWindow.current.isTv
    val gap = if (tv) 8.dp else 6.dp
    val height = if (tv) 18.dp else 12.dp
    Column(modifier.fillMaxWidth().clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(if (tv) 12.dp else 8.dp)) {
        Box(
            Modifier.fillMaxWidth().height(height).drawWithCache {
                val outline = Stroke(3.dp.toPx())
                val bars = stepSegments(size.width, gap.toPx()).map { segment ->
                    val corner = CornerRadius(minOf(8.dp.toPx(), segment.width / 2, size.height / 2))
                    val shape = RoundRect(Rect(Offset(segment.x, 0f), Size(segment.width, size.height)), corner)
                    segment to Path().apply { addRoundRect(shape) }
                }
                onDrawBehind {
                    val now = elapsed()
                    bars.forEach { (segment, path) ->
                        val open = segment.to <= stepSeconds(step)
                        drawPath(path, if (open) colors.acquaSoft else colors.line)
                        if (open) {
                            clipPath(path) {
                                // Metà del tratto cade fuori dal ritaglio: il bordo resta interno.
                                drawPath(path, colors.acqua, style = outline)
                                val fill = segmentFill(segment, step, now)
                                if (fill > 0) drawRect(colors.acqua, Offset(segment.x, 0f), Size(segment.width * fill, size.height))
                            }
                        }
                    }
                }
            },
        )
        Layout(
            content = {
                STEPS.forEach { seconds ->
                    IndText(
                        "${seconds}s",
                        Ind.type.caps.copy(fontSize = if (tv) 24.sp else 12.sp, letterSpacing = 0.sp),
                        color = if (seconds == stepSeconds(step)) colors.ink else colors.inkMuted,
                        maxLines = 1,
                    )
                }
            },
            Modifier.fillMaxWidth(),
        ) { measurables, constraints ->
            val labels = measurables.map { it.measure(Constraints()) }
            val centers = stepSegments(constraints.maxWidth.toFloat(), gap.toPx()).map { it.x + it.width / 2 }
            val xs = labelPositions(centers, labels.map { it.width }, gap.roundToPx())
            layout(constraints.maxWidth, labels.maxOf { it.height }) {
                labels.forEachIndexed { i, label -> label.place(xs[i], 0) }
            }
        }
    }
}
