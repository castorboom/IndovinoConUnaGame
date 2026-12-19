package it.indovinoconuna.app.classic

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import it.indovinoconuna.app.core.catalog.CatalogErrorKind
import it.indovinoconuna.app.core.catalog.CatalogException
import it.indovinoconuna.app.core.model.Track
import it.indovinoconuna.app.core.party.trackLabel
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndIconButton
import it.indovinoconuna.app.ui.IndIcons
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.clip
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val SEARCH_MIN = 3
internal const val SEARCH_DEBOUNCE = 350L
private const val SEARCH_MAX_LENGTH = 80

internal enum class SearchStatus { Idle, Loading, Done, Rate, Network }

internal fun searchMessage(status: SearchStatus, found: Int): String? = when (status) {
    SearchStatus.Loading -> "Ricerca…"
    SearchStatus.Rate -> "Troppe ricerche: riprova tra qualche secondo."
    SearchStatus.Network -> "Ricerca non disponibile: controlla la connessione."
    SearchStatus.Done -> if (found == 0) "Nessuna corrispondenza" else null
    SearchStatus.Idle -> null
}

/** Casella di ricerca con suggerimenti: cerca da tre caratteri, quando si smette di scrivere per un attimo. */
internal class SongSearchState(private val scope: CoroutineScope, private val find: suspend (String) -> List<Track>) {
    var text by mutableStateOf("")
        private set
    var picked by mutableStateOf<Track?>(null)
        private set
    var options by mutableStateOf<List<Track>>(emptyList())
        private set
    var status by mutableStateOf(SearchStatus.Idle)
        private set

    private var job: Job? = null
    private val term get() = text.trim()

    /** I suggerimenti (o il messaggio al loro posto) vanno mostrati. */
    val active: Boolean get() = picked == null && term.length >= SEARCH_MIN
    val tooShort: Boolean get() = term.length in 1 until SEARCH_MIN

    fun type(value: String) {
        val next = clip(value, SEARCH_MAX_LENGTH)
        if (next == text) return
        val before = term.takeIf { picked == null }
        text = next
        picked = null
        // Uno spazio in fondo non cambia la ricerca in corso.
        if (term == before) return
        job?.cancel()
        if (!active) {
            options = emptyList()
            status = SearchStatus.Idle
            return
        }
        // I risultati di prima restano finché arrivano i nuovi: l'elenco non sfarfalla a ogni lettera.
        status = SearchStatus.Loading
        val wanted = term
        job = scope.launch {
            delay(SEARCH_DEBOUNCE)
            try {
                options = find(wanted)
                status = SearchStatus.Done
            } catch (e: CatalogException) {
                options = emptyList()
                status = if (e.kind == CatalogErrorKind.Rate) SearchStatus.Rate else SearchStatus.Network
            }
        }
    }

    fun choose(track: Track) {
        job?.cancel()
        picked = track
        text = trackLabel(track)
        options = emptyList()
        status = SearchStatus.Idle
    }

    fun clear() = type("")
}

@Composable
internal fun SearchField(search: SongSearchState, focused: Boolean, onChosen: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Ind.colors
    val dims = Ind.dims
    val shape = RoundedCornerShape(dims.buttonRadius)
    val text = search.text
    // Quando il testo lo cambia il gioco (canzone scelta, campo svuotato) il cursore va in fondo.
    var field by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    BasicTextField(
        value = if (field.text == text) field else TextFieldValue(text, TextRange(text.length)),
        onValueChange = {
            field = it
            search.type(it.text)
        },
        modifier = modifier.fillMaxWidth().semantics { contentDescription = "Cerca la canzone" },
        singleLine = true,
        textStyle = Ind.type.body.copy(color = colors.ink),
        cursorBrush = SolidColor(colors.acqua),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(
            onSearch = {
                val first = search.options.firstOrNull()
                if (first != null && search.status == SearchStatus.Done) {
                    search.choose(first)
                    onChosen()
                }
            },
        ),
        decorationBox = { inner ->
            Row(
                Modifier
                    .background(colors.surfaceRaised, shape)
                    .border(dims.border, if (focused) colors.acqua else colors.lineStrong, shape)
                    .heightIn(min = dims.tapMin + 8.dp)
                    .padding(start = dims.gap, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) IndText("Inserisci il titolo della canzone", Ind.type.body, color = colors.inkFaint, maxLines = 1)
                    inner()
                }
                if (text.isNotEmpty()) IndIconButton(IndIcons.Close, "Cancella la ricerca", search::clear, tint = colors.inkMuted)
            }
        },
    )
}

/** Suggerimenti: stanno sopra il campo, perché sotto c'è la tastiera. */
@Composable
internal fun SearchResults(search: SongSearchState, onChosen: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Ind.colors
    val dims = Ind.dims
    val shape = RoundedCornerShape(dims.buttonRadius)
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceRaised)
            .border(dims.border / 2, colors.lineStrong, shape),
    ) {
        val options = search.options
        if (options.isEmpty()) {
            IndText(
                searchMessage(search.status, 0).orEmpty(),
                Ind.type.answerArtist,
                Modifier.padding(horizontal = dims.gap, vertical = 14.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.inkMuted,
            )
        } else {
            LazyColumn {
                items(options) { track ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) {
                                search.choose(track)
                                onChosen()
                            }
                            .heightIn(min = dims.tapMin)
                            .padding(horizontal = dims.gap, vertical = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        IndText(trackLabel(track), Ind.type.body, maxLines = 2)
                    }
                }
            }
        }
    }
}
