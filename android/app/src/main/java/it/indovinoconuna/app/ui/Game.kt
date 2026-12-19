package it.indovinoconuna.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.indovinoconuna.app.core.model.ScreenPlayer
import it.indovinoconuna.app.core.text.splitOption
import kotlin.math.PI
import kotlin.math.cos

enum class AnswerState { Idle, Selected, Correct, Wrong, Dimmed }

internal val LETTERS = listOf("A", "B", "C", "D")

/** Il colore spento dalla rivelazione, già calcolato: un velo trasparente per carta costerebbe uno strato in più. */
internal fun dimmed(color: Color, surface: Color): Color {
    val grey = .2126f * color.red + .7152f * color.green + .0722f * color.blue
    fun channel(c: Float) = (grey + (c - grey) * .4f).coerceIn(0f, 1f)
    return lerp(surface, Color(channel(color.red), channel(color.green), channel(color.blue)), .3f)
}

/**
 * Carta risposta A–D: la lettera resta sempre visibile, così chi non distingue i colori gioca leggendola.
 * [label] è «Artista – Titolo». Con [dealKey] la carta arriva distribuita a ogni nuovo valore.
 * Su Correct il distintivo prende da sé la spunta.
 * [compact] la rimpicciolisce: nei risultati il titolo giusto è già grande accanto alla copertina.
 * Con [onClick] null e [keepFocus] la carta, sulla TV, tiene il fuoco ma non fa nulla.
 */
@Composable
fun AnswerCard(
    index: Int,
    label: String,
    modifier: Modifier = Modifier,
    state: AnswerState = AnswerState.Idle,
    badge: String? = null,
    dealKey: Any? = null,
    keepFocus: Boolean = false,
    compact: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val colors = Ind.colors
    val dims = Ind.dims
    val tv = LocalWindow.current.isTv
    val small = compact && tv
    val tight = compact && !tv
    val motion = LocalMotion.current
    val shape = RoundedCornerShape(dims.answerRadius)
    val slot = index.coerceIn(0, 3)
    val (title, artist) = splitOption(label)

    val dealt = rememberProgress(dealKey, DEAL_MS, index * DEAL_STAGGER_MS)
    val shaken = rememberProgress(if (state == AnswerState.Wrong) dealKey ?: Unit else null, SHAKE_MS)
    val grown = animateFloatAsState(
        when (state) {
            AnswerState.Selected -> 1.02f
            AnswerState.Correct -> 1.03f
            else -> 1f
        },
        if (motion == MotionLevel.Reduced) snap() else tween(FAST_MS, easing = EaseOut),
        label = "stato",
    )
    val faded = animateFloatAsState(
        if (state == AnswerState.Dimmed) 1f else 0f,
        if (motion == MotionLevel.Full) tween(300) else snap(),
        label = "spenta",
    )
    val container = colors.risposte[slot]
    val containerOff = dimmed(container, colors.surface)
    val content = colors.onRisposte[slot]
    // Sempre chiaro: il testo scuro della carta gialla, sul fondo spento, non si leggerebbe più.
    val contentOff = lerp(colors.surface, Color.White, .45f)
    val ink = { lerp(content, contentOff, faded.value) }

    val source = remember { MutableInteractionSource() }
    // Lo stesso clickable prima e dopo la scelta: sostituirlo farebbe perdere il fuoco al telecomando.
    val interactive = onClick != null || (keepFocus && tv)
    Row(
        modifier
            .interactive(shape, source, focusScale = 1.02f, pressScale = if (onClick == null) 1f else .97f) {
                deal(dealt.value)
                shake(shaken.value)
                scaleX *= grown.value
                scaleY *= grown.value
            }
            .then(
                if (interactive) {
                    Modifier.clickable(source, indication = null, role = Role.Button) { onClick?.invoke() }
                } else {
                    Modifier
                },
            )
            .then(if (state == AnswerState.Correct) Modifier.glow(shape) else Modifier)
            .clip(shape)
            .drawBehind { drawRect(lerp(container, containerOff, faded.value)) }
            .border(
                if (tv) 4.dp else 3.dp,
                when (state) {
                    AnswerState.Selected -> colors.ink
                    AnswerState.Correct -> colors.acqua
                    AnswerState.Wrong -> colors.errore
                    else -> Color.Transparent
                },
                shape,
            )
            .heightIn(min = if (small) 64.dp else if (tight) 48.dp else dims.answerMinH)
            .padding(horizontal = if (small) 16.dp else dims.answerPadH, vertical = if (small) 10.dp else if (tight) 6.dp else dims.answerPadV),
        horizontalArrangement = Arrangement.spacedBy(if (small) 14.dp else if (tv) 23.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(if (small) 40.dp else if (tight) 32.dp else dims.answerDisc).drawBehind {
                drawCircle(lerp(Color.White, contentOff, faded.value))
            },
            contentAlignment = Alignment.Center,
        ) {
            IndText(
                LETTERS[slot],
                Ind.type.points.copy(fontSize = if (small) 24.sp else if (tv) 28.sp else if (tight) 16.sp else dims.answerDisc.value.sp * .45f, fontWeight = FontWeight.ExtraBold),
                color = Color(0xFF1A1405),
            )
        }
        Column(Modifier.weight(1f)) {
            BasicText(
                title,
                style = if (small) Ind.type.answerTitle.copy(fontSize = 24.sp, lineHeight = 29.sp) else Ind.type.answerTitle,
                overflow = TextOverflow.Ellipsis,
                maxLines = if (tv) 2 else Int.MAX_VALUE,
                color = ink,
            )
            if (artist != null) {
                BasicText(
                    artist,
                    style = Ind.type.answerArtist,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = if (tv) 1 else Int.MAX_VALUE,
                    color = ink,
                )
            }
        }
        if (badge != null) {
            Row(
                Modifier
                    .animStamp(key = badge, delayMs = 200)
                    .background(colors.surface, CircleShape)
                    .padding(horizontal = if (tv) 16.dp else 10.dp, vertical = if (tv) 8.dp else 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state == AnswerState.Correct) IndIcon(IndIcons.Check, size = if (tv) 28.dp else 16.dp)
                IndText(
                    badge.removePrefix("✓").trim().uppercase(),
                    Ind.type.caps.copy(fontSize = if (tv) 24.sp else 13.sp),
                    maxLines = 1,
                )
            }
        }
    }
}

private const val GLOW_STEPS = 6

/** Alone della risposta giusta: due respiri e poi resta acceso. Sui dispositivi deboli un anello fermo. */
@Composable
private fun Modifier.glow(shape: Shape): Modifier {
    val color = Ind.colors.acqua
    val full = LocalMotion.current == MotionLevel.Full
    val progress = rememberProgress(Unit, 2800)
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        if (!full) {
            val ring = outline.grown(2.dp.toPx()).toPath()
            val stroke = Stroke(4.dp.toPx())
            onDrawBehind { drawPath(ring, color, style = stroke) }
        } else {
            // Anelli concentrici sempre più deboli al posto della sfocatura, che costerebbe a ogni fotogramma.
            val step = 6.dp.toPx()
            val stroke = Stroke(step)
            val rings = List(GLOW_STEPS) { outline.grown(step * (it + .5f)).toPath() }
            onDrawBehind {
                val breath = (1 - cos(progress.value * 4 * PI.toFloat())) / 2
                rings.forEachIndexed { i, ring ->
                    val fall = 1 - i / GLOW_STEPS.toFloat()
                    drawPath(ring, color, (.35f + .45f * breath) * fall * fall, stroke)
                }
            }
        }
    }
}

/** Classifica: il primo in acqua, i punteggi che contano. Righe animate una a una, o in blocco sui dispositivi deboli. */
@Composable
fun LeaderboardList(
    rows: List<ScreenPlayer>,
    modifier: Modifier = Modifier,
    showDelta: Boolean = false,
    limit: Int = 8,
    me: String? = null,
) {
    val full = LocalMotion.current == MotionLevel.Full
    Column(
        modifier.then(if (full) Modifier else Modifier.animRise()).semantics { contentDescription = "Classifica" },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        rows.take(limit).forEachIndexed { i, row ->
            key(row.id) {
                // Oltre l'ottava le righe arrivano insieme: mai più di otto animazioni per volta.
                val rise = if (full && i < 8) Modifier.animRise(index = i) else Modifier
                BoardRow(row, showDelta, row.id == me, rise)
            }
        }
        if (rows.size > limit) {
            IndText(
                "…e altri ${rows.size - limit}",
                Ind.type.label.copy(fontWeight = FontWeight.Normal),
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                color = Ind.colors.inkMuted,
            )
        }
    }
}

@Composable
private fun BoardRow(row: ScreenPlayer, showDelta: Boolean, me: Boolean, modifier: Modifier) {
    val colors = Ind.colors
    val dims = Ind.dims
    val tv = LocalWindow.current.isTv
    val first = row.position == 1 && row.score > 0
    val content = if (first) colors.onAcqua else colors.ink
    val shape = RoundedCornerShape(dims.answerRadius)
    Row(
        modifier
            .semantics(mergeDescendants = true) {}
            .fillMaxWidth()
            .background(if (first) colors.acqua else if (me) colors.acquaSoft else colors.surfaceRaised, shape)
            .border(1.5.dp, if (first || me) colors.acqua else colors.line, shape)
            .heightIn(min = dims.boardRowMinH)
            .padding(horizontal = if (tv) 23.dp else 16.dp, vertical = if (tv) 9.dp else 8.dp),
        horizontalArrangement = Arrangement.spacedBy(if (tv) 18.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IndText(
            "${row.position}",
            Ind.type.points.copy(fontWeight = FontWeight.ExtraBold),
            Modifier.widthIn(min = dims.boardRankCol),
            color = if (first) content else colors.inkMuted,
            maxLines = 1,
        )
        Avatar(row.name, row.avatar)
        BoardName(
            Modifier.weight(1f),
            name = { modifier ->
                IndText(row.name, nameStyle(tv), modifier, color = content, maxLines = if (tv) 1 else 2, fit = !tv)
            },
        ) {
            if (showDelta && row.streak > 1) {
                IndText(
                    "Serie ×${row.streak}",
                    Ind.type.caps.copy(fontSize = if (tv) 24.sp else 12.sp, letterSpacing = 0.sp),
                    Modifier
                        .animPop(key = row.streak, delayMs = 900)
                        .background(colors.acquaSoft, CircleShape)
                        .border(1.5.dp, colors.acqua, CircleShape)
                        .padding(horizontal = if (tv) 12.dp else 8.dp, vertical = 2.dp),
                    maxLines = 1,
                )
            }
        }
        val delta = @Composable {
            if (showDelta && row.delta > 0) {
                IndText(
                    "+${row.delta}",
                    Ind.type.points.copy(fontSize = if (tv) 24.sp else 13.sp),
                    color = if (first) content else colors.acqua,
                    maxLines = 1,
                )
            }
        }
        if (LocalWindow.current.form == FormFactor.Phone) {
            // Uno sotto l'altro: su un telefono la larghezza serve al nome.
            Column(horizontalAlignment = Alignment.End) {
                CounterText(row.score, Ind.type.points, color = content)
                delta()
            }
        } else {
            CounterText(row.score, Ind.type.points, color = content)
            delta()
        }
    }
}

@Composable
private fun nameStyle(tv: Boolean): TextStyle =
    Ind.type.body.copy(fontWeight = FontWeight.Bold).let { if (tv) it.copy(fontSize = 29.sp) else it }

/** Su un telefono la serie va sotto il nome: accanto non gli lascerebbe posto. */
@Composable
private fun BoardName(modifier: Modifier, name: @Composable (Modifier) -> Unit, badge: @Composable () -> Unit) {
    if (LocalWindow.current.form == FormFactor.Phone) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            name(Modifier)
            badge()
        }
    } else {
        Row(
            modifier,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            name(Modifier.weight(1f, fill = false))
            badge()
        }
    }
}

/** Rivelazione del brano: la copertina gira come una carta, poi salgono titolo e artista. */
@Composable
fun RevealCard(title: String, artist: String, artwork: String?, modifier: Modifier = Modifier, kicker: String = "Era") {
    val colors = Ind.colors
    val dims = Ind.dims
    val tv = LocalWindow.current.isTv
    val song = "$title\u0000$artist"
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(if (tv) 36.dp else if (LocalWindow.current.form == FormFactor.Phone) 16.dp else 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.animFlip(song).clip(RoundedCornerShape(dims.answerRadius)).shine(song)) {
            CoverImage(artwork, dims.revealCover)
        }
        Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            IndText(kicker.uppercase(), Ind.type.caps, Modifier.animRise(song, 1), color = colors.acqua)
            IndText(
                title,
                Ind.type.displayM.copy(fontWeight = FontWeight.ExtraBold),
                Modifier.animRise(song, 2),
                maxLines = if (tv) 2 else Int.MAX_VALUE,
                fit = !tv,
            )
            IndText(
                artist,
                Ind.type.bodyL,
                Modifier.animRise(song, 3),
                color = colors.inkMuted,
                maxLines = if (tv) 2 else Int.MAX_VALUE,
            )
        }
    }
}

/** Riflesso che attraversa la copertina una volta sola: manca sui dispositivi deboli. */
@Composable
private fun Modifier.shine(key: Any): Modifier {
    if (LocalMotion.current != MotionLevel.Full) return this
    val progress: State<Float> = rememberProgress(key, 900, 500)
    return drawWithCache {
        val width = size.width * .4f
        val slant = size.height * .364f
        val bar = Path().apply {
            moveTo(slant / 2, 0f)
            lineTo(width + slant / 2, 0f)
            lineTo(width - slant / 2, size.height)
            lineTo(-slant / 2, size.height)
            close()
        }
        onDrawWithContent {
            drawContent()
            val p = progress.value
            if (p > 0f && p < 1f) {
                translate(left = width * (-1.2f + 3.4f * EaseOut.transform(p)) - slant / 2) {
                    drawPath(bar, Color.White, .35f)
                }
            }
        }
    }
}
