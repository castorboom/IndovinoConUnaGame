package it.indovinoconuna.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.indovinoconuna.app.core.party.CODE_ALPHABET
import it.indovinoconuna.app.core.party.CODE_LENGTH
import it.indovinoconuna.app.core.party.cleanCode

/** Al massimo [max] unità UTF-16, senza lasciare mezza emoji in fondo. */
internal fun clip(text: String, max: Int): String =
    if (text.length <= max) text else text.take(max).let { if (it.last().isHighSurrogate()) it.dropLast(1) else it }

private fun keyboardActions(run: () -> Unit) =
    KeyboardActions(onDone = { run() }, onGo = { run() }, onNext = { run() }, onSearch = { run() }, onSend = { run() })

@Composable
fun IndTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    maxLength: Int = 80,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: () -> Unit = {},
    showLabel: Boolean = true,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (LocalWindow.current.isTv) 16.dp else 8.dp)) {
        if (showLabel && label.isNotEmpty()) IndText(label, Ind.type.label)
        if (LocalWindow.current.isTv) {
            TvField(value, { onValueChange(clip(it, maxLength)) }, label, placeholder, imeAction, onImeAction)
        } else {
            var focused by remember { mutableStateOf(false) }
            EditField(
                value,
                { onValueChange(clip(it, maxLength)) },
                label,
                placeholder,
                imeAction,
                onImeAction,
                focused,
                Modifier.onFocusChanged { focused = it.isFocused },
            )
        }
    }
}

@Composable
private fun EditField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    imeAction: ImeAction,
    onImeAction: () -> Unit,
    active: Boolean,
    modifier: Modifier,
) {
    val colors = Ind.colors
    // Riaprendo un campo già scritto si continua dalla fine, non davanti alla prima lettera.
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    BasicTextField(
        value = if (field.text == value) field else TextFieldValue(value, TextRange(value.length)),
        onValueChange = {
            field = it
            if (it.text != value) onValueChange(it.text)
        },
        modifier = modifier.fillMaxWidth().semantics { contentDescription = label },
        singleLine = true,
        textStyle = Ind.type.bodyL.copy(color = colors.ink),
        cursorBrush = SolidColor(colors.acqua),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = imeAction),
        keyboardActions = keyboardActions(onImeAction),
        decorationBox = { inner -> FieldBox(active, value, placeholder, inner) },
    )
}

@Composable
private fun FieldBox(active: Boolean, value: String, placeholder: String, content: @Composable () -> Unit) {
    val colors = Ind.colors
    val dims = Ind.dims
    val shape = RoundedCornerShape(dims.buttonRadius)
    Box(
        Modifier
            .fillMaxWidth()
            .background(colors.surfaceRaised, shape)
            .border(dims.border, if (active) colors.acqua else colors.lineStrong, shape)
            .heightIn(min = dims.tapMin + 8.dp)
            .padding(horizontal = dims.gap, vertical = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty() && placeholder.isNotEmpty()) {
            IndText(placeholder, Ind.type.bodyL, color = colors.inkFaint, maxLines = 1)
        }
        content()
    }
}

/**
 * Col telecomando il fuoco passa di qui anche solo per andare oltre: la tastiera si apre con OK,
 * non al passaggio. Finita la scrittura il fuoco torna sul campo.
 */
@Composable
private fun TvField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    imeAction: ImeAction,
    onImeAction: () -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    var restore by remember { mutableStateOf(false) }
    val field = remember { FocusRequester() }
    val button = remember { FocusRequester() }
    if (editing) {
        var entered by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            withFrameNanos {}
            field.requestFocus()
        }
        BackHandler {
            restore = true
            editing = false
        }
        EditField(
            value,
            onValueChange,
            label,
            placeholder,
            imeAction,
            {
                restore = true
                editing = false
                onImeAction()
            },
            active = true,
            Modifier.focusRequester(field).onFocusChanged {
                if (it.isFocused) entered = true else if (entered) editing = false
            },
        )
    } else {
        LaunchedEffect(Unit) {
            if (restore) {
                restore = false
                withFrameNanos {}
                button.requestFocus()
            }
        }
        Box(
            Modifier
                .focusRequester(button)
                .indClickable(RoundedCornerShape(Ind.dims.buttonRadius), focusScale = 1.02f) { editing = true }
                .semantics { contentDescription = label },
        ) {
            FieldBox(active = false, value, placeholder) { IndText(value, Ind.type.bodyL, maxLines = 1) }
        }
    }
}

/** Codice dopo la pressione di [key]: dopo un errore la lettera ricomincia da capo. */
internal fun typeCode(code: String, key: Char, error: Boolean): String =
    cleanCode(if (error && code.length == CODE_LENGTH) key.toString() else code + key)

/**
 * Sul touch quattro caselle con la tastiera di sistema; sulla TV le stesse caselle e una griglia
 * di lettere, che col telecomando è più veloce. [onComplete] arriva dopo [onCodeChange],
 * quando il codice raggiunge le quattro lettere. Per partire dalla griglia passare Modifier.initialFocus.
 */
@Composable
fun RoomCodeInput(
    code: String,
    onCodeChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: Boolean = false,
    onComplete: () -> Unit = {},
) {
    fun change(next: String) {
        if (next == code) return
        onCodeChange(next)
        if (next.length == CODE_LENGTH) onComplete()
    }
    if (LocalWindow.current.isTv) {
        TvCodeInput(code, error, ::change, modifier)
    } else {
        BasicTextField(
            value = TextFieldValue(code, TextRange(code.length)),
            onValueChange = { change(cleanCode(it.text)) },
            modifier = modifier.semantics { contentDescription = "Codice della stanza" },
            singleLine = true,
            cursorBrush = SolidColor(Color.Transparent),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done,
            ),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.Center) {
                    // Il campo vero resta invisibile: le lettere si leggono nelle caselle.
                    Box(Modifier.size(1.dp).alpha(0f)) { inner() }
                    CodeCells(code, error)
                }
            },
        )
    }
}

@Composable
private fun CodeCells(code: String, error: Boolean) {
    val colors = Ind.colors
    val dims = Ind.dims
    val tv = LocalWindow.current.isTv
    val shape = RoundedCornerShape(if (tv) 14.dp else 8.dp)
    Row(horizontalArrangement = Arrangement.spacedBy(if (tv) 16.dp else 8.dp)) {
        repeat(CODE_LENGTH) { i ->
            val active = i == code.length
            Box(
                Modifier
                    .size(if (tv) 96.dp else 56.dp, if (tv) 116.dp else 68.dp)
                    .background(colors.surfaceRaised, shape)
                    .border(
                        if (active) dims.border * 2 else dims.border,
                        if (error) colors.errore else if (active) colors.acqua else colors.lineStrong,
                        shape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                val char = code.getOrNull(i)?.toString().orEmpty()
                IndText(
                    char,
                    Ind.type.displayL.copy(fontSize = if (tv) 60.sp else 32.sp),
                    Modifier.animDrop(key = char.ifEmpty { null }),
                    maxLines = 1,
                )
            }
        }
    }
}

private const val KEY_COLUMNS = 8

@Composable
private fun TvCodeInput(code: String, error: Boolean, change: (String) -> Unit, modifier: Modifier) {
    val gap = 16.dp
    Column(
        modifier
            // Chi ha una tastiera collegata scrive direttamente.
            .onPreviewKeyEvent { event ->
                val char = event.utf16CodePoint.takeIf { it in 33..126 }?.toChar()
                val typed = char != null && cleanCode(char.toString()).isNotEmpty()
                val delete = event.key == Key.Backspace || event.key == Key.Delete
                if (event.type == KeyEventType.KeyDown) {
                    if (typed) change(typeCode(code, char, error)) else if (delete) change(code.dropLast(1))
                }
                typed || delete
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Ind.dims.gapLarge),
    ) {
        CodeCells(code, error)
        Column(
            Modifier.focusRestorer().focusGroup(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            CODE_ALPHABET.chunked(KEY_COLUMNS).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { char -> CodeKey(char.toString(), char.toString()) { change(typeCode(code, char, error)) } }
                }
            }
            // Resta attivo anche a caselle vuote: un tasto che si spegne sotto il fuoco lo farebbe perdere.
            IndButton("Cancella", { change(code.dropLast(1)) }, kind = ButtonKind.Muted, icon = IndIcons.Back)
        }
    }
}

@Composable
private fun CodeKey(text: String, label: String, onClick: () -> Unit) {
    val colors = Ind.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .indClickable(shape, onClick = onClick)
            .semantics { contentDescription = label }
            .size(96.dp, 72.dp)
            .background(colors.surfaceHigh, shape)
            .border(Ind.dims.border, colors.lineStrong, shape),
        contentAlignment = Alignment.Center,
    ) {
        IndText(text, Ind.type.bodyL.copy(fontWeight = FontWeight.Bold))
    }
}
