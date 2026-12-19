package it.indovinoconuna.app.party.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.indovinoconuna.app.core.catalog.TagIndex
import it.indovinoconuna.app.core.party.ROUND_CHOICES
import it.indovinoconuna.app.ui.ButtonKind
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndButton
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.IndTextButton
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.indClickable

/** Card mostrate sul touch prima di «Mostra tutti» (4 righe da 3 su telefono, 3 da 4 su tablet). */
private const val COLLAPSED = 12
private const val TV_ROWS = 2

/** Colonne da almeno 200 unità sulla TV (5 nella larghezza normale di una pagina), 3 o 4 sul touch. */
internal fun albumColumns(tv: Boolean, windowDp: Int, width: Float, gap: Float): Int = when {
    tv -> ((width + gap) / (200 + gap)).toInt().coerceIn(3, 7)
    windowDp >= 600 -> 4
    else -> 3
}

@Composable
internal fun cardGap(): Dp = if (LocalWindow.current.isTv) 24.dp else 4.dp

/**
 * Scelta della musica a "album": ogni tag è una card con le copertine dei suoi brani più famosi.
 * Si gioca con i brani che hanno almeno uno dei tag scelti; senza tag si gioca con tutto il catalogo.
 * Non mostra nulla se il catalogo non ha tag.
 *
 * Sulla TV qui restano sempre due righe, perché la pagina stia in una schermata; il resto si sfoglia
 * a tutto schermo ([AlbumBrowser]) dall'ultima card.
 */
@Composable
fun TagPicker(
    index: TagIndex,
    selected: List<String>,
    onChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (index.tags.isEmpty()) return
    val dims = Ind.dims
    val window = LocalWindow.current
    val tv = window.isTv
    // Sulla TV è la finestra con tutti gli album, sul touch la griglia allungata.
    var expanded by rememberSaveable { mutableStateOf(false) }
    val summary = remember(index, selected) { choiceSummary(index, selected) }
    val count = @Composable {
        IndText(
            summary,
            Ind.type.body,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            textAlign = TextAlign.Center,
        )
    }

    Column(
        modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(dims.gap),
    ) {
        IndText("CHE MUSICA?", Ind.type.caps, Modifier.semantics { heading() }, color = Ind.colors.inkMuted)
        if (tv) {
            count()
        } else {
            IndText(
                "Scegli uno o più album, oppure gioca con tutto il catalogo.",
                Ind.type.body,
                color = Ind.colors.inkMuted,
                textAlign = TextAlign.Center,
            )
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = cardGap()
            val columns = albumColumns(tv, window.widthDp, maxWidth.value, gap.value)
            val cell = (maxWidth - gap * (columns - 1)) / columns
            val full = (if (tv) columns * TV_ROWS else COLLAPSED) - 1
            val more = index.tags.size > full
            val size = if (tv && more) full - 1 else full

            // La mensola si ricompone solo quando arriva una scelta da fuori (salvata, o fatta a tutto schermo):
            // togliendo un album da qui la sua card resta, o il fuoco sparirebbe con lei.
            var chosen by remember(index) { mutableStateOf(selected) }
            val shelf = remember(index, chosen, size, tv) { shelfTags(index.tags, chosen, size, fixed = tv) }
            if (selected.any { name -> name !in chosen && shelf.none { it.name == name } }) chosen = selected

            val visible = if (expanded && !tv) index.tags else shelf
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(dims.gap),
            ) {
                Column(
                    Modifier.fillMaxWidth().focusRestorer().focusGroup(),
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    // La prima casella (null) è «Tutti i brani».
                    (listOf(null) + visible).chunked(columns).forEachIndexed { i, row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            row.forEach { tag ->
                                key(tag?.name) {
                                    if (tag == null) {
                                        AllCard(selected.isEmpty(), index.total, cell, { onChange(emptyList()) })
                                    } else {
                                        TagCard(
                                            tag,
                                            tag.name in selected,
                                            cell,
                                            { onChange(toggled(selected, tag.name)) },
                                        )
                                    }
                                }
                            }
                            if (tv && more && i == TV_ROWS - 1) MoreCard(index.tags.size, cell) { expanded = true }
                        }
                    }
                }
                if (more && !tv) {
                    IndButton(
                        if (expanded) "Mostra meno" else "Mostra tutti gli album (${index.tags.size})",
                        { expanded = !expanded },
                        kind = ButtonKind.Muted,
                    )
                }
            }
        }
        if (!tv) count()
    }
    if (expanded && tv) AlbumBrowser(index, selected, onChange) { expanded = false }
}

/** Fra una partita e l'altra: riconferma gli album usati oppure apri la scelta per cambiarli. */
@Composable
fun RematchTags(
    index: TagIndex,
    selected: List<String>,
    onChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (index.tags.isEmpty()) return
    val dims = Ind.dims
    val tv = LocalWindow.current.isTv
    var editing by rememberSaveable { mutableStateOf(false) }
    if (editing && !tv) {
        Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            TagPicker(index, selected, onChange)
            IndTextButton("Fatto", { editing = false })
        }
        return
    }
    val cover = if (tv) 48.dp else 28.dp
    // Sulla TV la riga deve restare corta: nella stessa pagina c'è la classifica finale.
    val shown = if (tv && selected.size > 4) selected.take(3) else selected
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(dims.gap, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        IndText("Musica:", Ind.type.body, color = Ind.colors.inkMuted)
        if (selected.isEmpty()) Chip("Tutto il catalogo") { AllCover(cover) }
        shown.forEach { name ->
            Chip(tagTitle(name)) {
                TagCover(name, index.tags.find { it.name == name }?.covers.orEmpty(), cover, compact = true)
            }
        }
        if (shown.size < selected.size) IndText("e altri ${selected.size - shown.size}", Ind.type.body)
        IndButton("Cambia album", { editing = true }, kind = ButtonKind.Muted)
    }
    if (editing) AlbumBrowser(index, selected, onChange) { editing = false }
}

@Composable
private fun Chip(label: String, cover: @Composable () -> Unit) {
    Row(
        Modifier
            .background(Ind.colors.surfaceRaised, RoundedCornerShape(12.dp))
            .padding(start = 4.dp, top = 4.dp, bottom = 4.dp, end = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.clip(RoundedCornerShape(8.dp))) { cover() }
        IndText(label, Ind.type.label, maxLines = 1)
    }
}

/** 5, 10 o 15 canzoni. Il titolo e il motivo dei numeri spenti ([roundsHint]) li mette chi lo usa. */
@Composable
fun RoundPicker(selected: Int, allowed: List<Int>, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = Ind.colors
    val dims = Ind.dims
    val shape = RoundedCornerShape(dims.buttonRadius)
    val current = remember { FocusRequester() }
    Row(
        modifier
            // Arrivando dall'alto o dal basso il fuoco va sul numero scelto, non sul più vicino.
            .focusRestorer(if (selected in allowed) current else FocusRequester.Default)
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(dims.gap),
    ) {
        ROUND_CHOICES.forEach { n ->
            val on = n == selected
            val enabled = n in allowed
            Box(
                (if (on) Modifier.focusRequester(current) else Modifier)
                    .indClickable(shape, enabled = enabled, selected = on) { onSelect(n) }
                    .semantics { contentDescription = "$n canzoni" }
                    .alpha(if (enabled) 1f else .35f)
                    .background(if (on) colors.acqua else colors.surfaceRaised, shape)
                    .border(dims.border, if (on) colors.ink else Color.Transparent, shape)
                    .size(dims.tapMin + 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                IndText("$n", Ind.type.title, color = if (on) colors.onAcqua else colors.ink)
            }
        }
    }
}
