package it.indovinoconuna.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/**
 * Cornice di ogni schermata: sfondo, margini (bordi del telefono o overscan della TV), tastiera.
 * [onBack] gestisce anche il tasto Indietro; un BackHandler dentro [content] ha la precedenza.
 * La freccia compare solo sul touch: sulla TV c'è il tasto del telecomando.
 */
@Composable
fun IndScreen(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    scroll: Boolean = true,
    maxWidth: Dp = Ind.dims.contentMax,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dims = Ind.dims
    val tv = LocalWindow.current.isTv
    BackHandler(enabled = onBack != null) { onBack?.invoke() }
    Box(
        modifier
            .fillMaxSize()
            .background(Ind.colors.surface)
            .windowInsetsPadding(if (tv) WindowInsets.ime else WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                // Il margine sta dentro lo scorrimento: il contenuto può sfumare fino al bordo
                // e l'anello del fuoco non viene tagliato.
                .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier.fillMaxHeight())
                .padding(horizontal = dims.screenPadH, vertical = dims.screenPadV)
                .widthIn(max = maxWidth)
                .fillMaxWidth(),
        ) {
            if (onBack != null && !tv) IndIconButton(IndIcons.Back, "Indietro", onBack)
            content()
        }
    }
}

/**
 * Finestra separata: il fuoco non può uscirne, e alla chiusura torna dov'era nella schermata.
 * Indietro la chiude. La densità va ripassata, perché ogni finestra riparte da quella di sistema.
 */
@Composable
private fun DialogFrame(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val density = LocalDensity.current
    val colors = Ind.colors
    val dims = Ind.dims
    val shape = RoundedCornerShape(dims.cardRadius)
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(colors.scrim.alpha) }
        CompositionLocalProvider(LocalDensity provides density) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(onDismiss) { detectTapGestures { onDismiss() } }
                    .padding(horizontal = dims.screenPadH, vertical = dims.screenPadV),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier
                        .semantics { paneTitle = title }
                        .widthIn(max = dims.dialogMax)
                        .fillMaxWidth()
                        // I tocchi sul pannello non devono chiudere.
                        .pointerInput(Unit) { detectTapGestures {} }
                        .background(colors.surface, shape)
                        .border(dims.border / 2, colors.lineStrong, shape)
                        .verticalScroll(rememberScrollState())
                        .padding(dims.gapLarge),
                    verticalArrangement = Arrangement.spacedBy(dims.gap),
                    content = content,
                )
            }
        }
    }
}

/**
 * All'apertura il fuoco va sul tasto di chiusura, come sul sito: un initialFocus nel contenuto,
 * che arriva dopo, lo sposta dove serve.
 */
@Composable
fun IndDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DialogFrame(title, onDismiss) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IndText(
                title.uppercase(),
                Ind.type.caps,
                Modifier.weight(1f).padding(end = 8.dp).semantics { heading() },
                color = Ind.colors.inkMuted,
            )
            IndIconButton(IndIcons.Close, "Chiudi", onDismiss, Modifier.initialFocus(Unit))
        }
        content()
    }
}

/** Il fuoco parte da «Annulla»: una pressione di troppo non deve chiudere una stanza. */
@Composable
fun ConfirmDialog(message: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val dims = Ind.dims
    DialogFrame(message, onDismiss) {
        IndText(message, Ind.type.bodyL, Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Row(
            Modifier.fillMaxWidth().padding(top = dims.gap),
            horizontalArrangement = Arrangement.spacedBy(dims.gap),
        ) {
            IndButton("Annulla", onDismiss, Modifier.weight(1f).initialFocus(Unit), kind = ButtonKind.Muted)
            IndButton(confirmLabel, onConfirm, Modifier.weight(1f), kind = ButtonKind.Party)
        }
    }
}
