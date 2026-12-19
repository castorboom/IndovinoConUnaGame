package it.indovinoconuna.app.party.music

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import it.indovinoconuna.app.core.catalog.TagIndex
import it.indovinoconuna.app.ui.ButtonKind
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndButton
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.initialFocus

/**
 * Tutti gli album a tutto schermo, solo per la TV. La griglia compone solo le righe in vista, e la colonna
 * a sinistra resta ferma: «Fatto» è sempre a portata di freccia, anche in fondo a un catalogo lungo.
 * Le scelte valgono subito; Indietro chiude come «Fatto».
 */
@Composable
internal fun AlbumBrowser(
    index: TagIndex,
    selected: List<String>,
    onChange: (List<String>) -> Unit,
    onClose: () -> Unit,
) {
    val density = LocalDensity.current
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // Ogni finestra riparte dalla densità di sistema: va ripassata quella della TV.
        CompositionLocalProvider(LocalDensity provides density) {
            val dims = Ind.dims
            Row(
                Modifier
                    .semantics { paneTitle = "Scegli la musica" }
                    .fillMaxSize()
                    .background(Ind.colors.surface),
            ) {
                Summary(
                    index,
                    selected,
                    onClear = { onChange(emptyList()) },
                    onClose,
                    Modifier
                        .padding(start = dims.screenPadH, top = dims.screenPadV, bottom = dims.screenPadV)
                        .width(380.dp),
                )
                AlbumGrid(index, selected, onChange, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Summary(
    index: TagIndex,
    selected: List<String>,
    onClear: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val colors = Ind.colors
    val type = Ind.type
    val summary = remember(index, selected) { choiceSummary(index, selected) }
    val hint = remember(index, selected) { roundsHint(index, selected) }
    Column(
        modifier.fillMaxHeight().focusRestorer().focusGroup(),
        verticalArrangement = Arrangement.spacedBy(Ind.dims.gap, Alignment.CenterVertically),
    ) {
        IndText("Che musica?", type.title, Modifier.semantics { heading() })
        IndText(summary, type.body, color = colors.inkMuted)
        if (selected.isNotEmpty()) IndText(selected.joinToString { tagTitle(it) }, type.label, maxLines = 6)
        if (hint != null) IndText(hint, type.body, color = colors.corallo)
        IndButton("Fatto", onClose, Modifier.fillMaxWidth())
        // Sempre attivo: spegnendosi mentre ha il fuoco lo farebbe perdere.
        IndButton("Togli tutti", onClear, Modifier.fillMaxWidth(), kind = ButtonKind.Muted)
    }
}

@Composable
private fun AlbumGrid(
    index: TagIndex,
    selected: List<String>,
    onChange: (List<String>) -> Unit,
    modifier: Modifier,
) {
    val dims = Ind.dims
    val window = LocalWindow.current
    val gap = cardGap()
    // Solo all'apertura: la prima card si ricompone tornando in cima, e si riprenderebbe il fuoco.
    var entered by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier.fillMaxHeight()) {
        val start = dims.gapLarge * 2
        val width = maxWidth - start - dims.screenPadH
        val columns = albumColumns(window.isTv, window.widthDp, width.value, gap.value)
        val cell = (width - gap * (columns - 1)) / columns
        LazyVerticalGrid(
            GridCells.Fixed(columns),
            Modifier.fillMaxSize().onFocusChanged { if (it.hasFocus) entered = true }.focusRestorer().focusGroup(),
            contentPadding = PaddingValues(
                start = start,
                end = dims.screenPadH,
                top = dims.screenPadV,
                bottom = dims.screenPadV,
            ),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            item(contentType = "tutti") {
                AllCard(
                    selected.isEmpty(),
                    index.total,
                    cell,
                    { onChange(emptyList()) },
                    Modifier.initialFocus(Unit, enabled = !entered),
                )
            }
            items(index.tags, key = { it.name }, contentType = { "album" }) { tag ->
                TagCard(tag, tag.name in selected, cell, { onChange(toggled(selected, tag.name)) })
            }
        }
    }
}
