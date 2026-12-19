package it.indovinoconuna.app.party.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.indovinoconuna.app.core.catalog.GameTag
import it.indovinoconuna.app.ui.CoverImage
import it.indovinoconuna.app.ui.FormFactor
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndIcon
import it.indovinoconuna.app.ui.IndIcons
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.LocalMotion
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.MotionLevel
import it.indovinoconuna.app.ui.animPop
import it.indovinoconuna.app.ui.indClickable

private val CARD_PAD = 8.dp

/** Mosaico 2×2 con 4 copertine, una sola altrimenti, colore e nome se non ce ne sono. */
@Composable
internal fun TagCover(name: String, covers: List<String>, size: Dp, compact: Boolean = false) {
    // Sui box deboli una sola immagine per album: sono quattro volte meno da scaricare e disegnare.
    val mosaic = !compact && covers.size >= 4 && LocalMotion.current != MotionLevel.Lite
    when {
        mosaic -> Column {
            covers.take(4).chunked(2).forEach { pair -> Row { pair.forEach { CoverImage(it, size / 2) } } }
        }
        covers.isNotEmpty() -> CoverImage(covers[0], size)
        else -> {
            val h = hue(name)
            val brush = remember(h) {
                Brush.linearGradient(listOf(Color.hsl(h.toFloat(), .65f, .48f), Color.hsl((h + 50) % 360f, .6f, .22f)))
            }
            Box(Modifier.size(size).background(brush).padding(12.dp), contentAlignment = Alignment.BottomStart) {
                if (!compact) IndText(tagTitle(name), Ind.type.title, maxLines = 2)
            }
        }
    }
}

/** Copertina di «Tutto il catalogo»: colore del brand e nota musicale. */
@Composable
internal fun AllCover(size: Dp) {
    val colors = Ind.colors
    val brush = remember(colors) { Brush.linearGradient(listOf(colors.acqua, colors.acquaBrand, colors.surface)) }
    Box(Modifier.size(size).background(brush), contentAlignment = Alignment.Center) {
        IndIcon(IndIcons.Note, size = size * .44f)
    }
}

/** Una card "album" larga [width]: copertina quadrata, titolo e righe sotto; premuta = scelta. */
@Composable
private fun AlbumCard(
    on: Boolean,
    width: Dp,
    title: String,
    details: List<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    role: Role = Role.Checkbox,
    cover: @Composable (Dp) -> Unit,
) {
    val colors = Ind.colors
    val dims = Ind.dims
    val type = Ind.type
    val window = LocalWindow.current
    val tv = window.isTv
    val coverShape = RoundedCornerShape(if (tv) 18.dp else 12.dp)
    val shape = RoundedCornerShape(if (tv) 26.dp else 18.dp)
    val side = width - CARD_PAD * 2
    // Il bollo salta solo quando si sceglie, non quando la card ricompare scorrendo.
    var pressed by remember { mutableStateOf(false) }
    Column(
        modifier
            .width(width)
            .indClickable(shape, selected = if (role == Role.Checkbox) on else null, role = role) {
                pressed = true
                onClick()
            }
            .background(if (on) colors.surfaceHigh else Color.Transparent, shape)
            .padding(CARD_PAD),
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Box(Modifier.clip(coverShape)) { cover(side) }
            if (on) {
                Box(Modifier.size(side).border(dims.border * 1.5f, colors.ink, coverShape))
                Box(
                    Modifier
                        .padding(dims.border * 3)
                        .animPop(if (pressed) Unit else null)
                        .background(colors.acqua, CircleShape)
                        .padding(4.dp),
                ) {
                    IndIcon(IndIcons.Check, size = if (tv) 36.dp else 20.dp, tint = colors.onAcqua)
                }
            }
        }
        IndText(title, type.label, Modifier.padding(top = 8.dp), maxLines = 2)
        // Sulla TV i testi sono grandi e sui telefoni le card strette: brani e anni vanno su due righe, o si taglierebbero.
        if (tv || window.form == FormFactor.Phone) {
            details.forEach { IndText(it, type.caption, color = colors.inkMuted, maxLines = 1) }
        } else {
            IndText(details.joinToString(" · "), type.caption, color = colors.inkMuted, maxLines = 1)
        }
    }
}

@Composable
internal fun AllCard(on: Boolean, total: Int, width: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) =
    AlbumCard(on, width, "Tutti i brani", if (LocalWindow.current.isTv) listOf(songs(total), "tutto il catalogo") else listOf(songs(total)), onClick, modifier) { AllCover(it) }

/** Sulla TV il passaggio all'elenco completo è l'ultima card: un bottone sotto la griglia uscirebbe dallo schermo. */
@Composable
internal fun MoreCard(total: Int, width: Dp, onClick: () -> Unit) =
    AlbumCard(on = false, width, "Mostra tutti", listOf("$total album"), onClick, role = Role.Button) {
        Box(Modifier.size(it).background(Ind.colors.surfaceHigh), contentAlignment = Alignment.Center) {
            IndIcon(IndIcons.Expand, size = it * .36f)
        }
    }

@Composable
internal fun TagCard(tag: GameTag, on: Boolean, width: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) =
    AlbumCard(on, width, tagTitle(tag.name), listOfNotNull(songs(tag.count), years(tag)), onClick, modifier) {
        TagCover(tag.name, tag.covers, it)
    }
