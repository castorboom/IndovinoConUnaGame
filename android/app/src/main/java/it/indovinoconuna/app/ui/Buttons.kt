package it.indovinoconuna.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class ButtonKind { Brand, Party, Muted }

@Composable
fun IndText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Ind.colors.ink,
    maxLines: Int = Int.MAX_VALUE,
    textAlign: TextAlign? = null,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = if (textAlign == null) style.copy(color = color) else style.copy(color = color, textAlign = textAlign),
        overflow = TextOverflow.Ellipsis,
        maxLines = maxLines,
    )
}

/** Icona decorativa: il nome, se serve, lo dice il controllo che la contiene. */
@Composable
fun IndIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = Ind.dims.icon,
    tint: Color = Ind.colors.ink,
) {
    Image(icon, contentDescription = null, modifier.size(size), colorFilter = ColorFilter.tint(tint))
}

@Composable
fun IndButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Brand,
    enabled: Boolean = true,
    large: Boolean = false,
    icon: ImageVector? = null,
) {
    val colors = Ind.colors
    val dims = Ind.dims
    val tv = LocalWindow.current.isTv
    val shape = RoundedCornerShape(dims.buttonRadius)
    val (container, content) = when (kind) {
        ButtonKind.Brand -> colors.acqua to colors.onAcqua
        ButtonKind.Party -> colors.corallo to colors.onCorallo
        ButtonKind.Muted -> colors.surfaceHigh to colors.ink
    }
    Row(
        modifier
            .indClickable(shape, enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else .4f)
            .background(container, shape)
            .border(dims.border, if (kind == ButtonKind.Muted) colors.lineStrong else Color.Transparent, shape)
            .heightIn(min = if (large) dims.tapMin + 8.dp else dims.tapMin)
            .padding(horizontal = dims.buttonPadX, vertical = if (large) 16.dp else 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) IndIcon(icon, tint = content)
        IndText(
            text,
            if (large && !tv) Ind.type.bodyL.copy(fontWeight = FontWeight.Bold) else Ind.type.button,
            color = content,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun IndTextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val dims = Ind.dims
    Box(
        modifier
            .indClickable(RoundedCornerShape(dims.buttonRadius), onClick = onClick)
            .heightIn(min = dims.tapMin)
            .padding(horizontal = dims.gap, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        IndText(
            text,
            Ind.type.body.copy(textDecoration = TextDecoration.Underline),
            color = Ind.colors.acqua,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun IndIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Ind.colors.acqua,
) {
    val dims = Ind.dims
    Box(
        modifier
            .indClickable(RoundedCornerShape(dims.buttonRadius), enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label }
            .alpha(if (enabled) 1f else .4f)
            .size(dims.tapMin),
        contentAlignment = Alignment.Center,
    ) {
        IndIcon(icon, tint = tint)
    }
}

@Composable
fun IndSwitchRow(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Ind.colors
    val dims = Ind.dims
    val knob = dims.icon
    val shape = RoundedCornerShape(dims.buttonRadius)
    Row(
        modifier
            .fillMaxWidth()
            .indToggle(shape, checked, onCheckedChange)
            .background(colors.surfaceRaised, shape)
            .border(dims.border, colors.line, shape)
            .heightIn(min = dims.tapMin)
            .padding(horizontal = dims.gap, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(dims.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IndText(text, Ind.type.body, Modifier.weight(1f))
        Box(
            Modifier
                .background(if (checked) colors.acqua else colors.surfaceHigh, CircleShape)
                .border(dims.border, if (checked) colors.acqua else colors.lineStrong, CircleShape)
                .padding(4.dp)
                .size(width = knob * 2, height = knob),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(Modifier.size(knob).background(if (checked) colors.onAcqua else colors.inkMuted, CircleShape)) {
                // Non solo il colore: la spunta dice che è acceso.
                if (checked) IndIcon(IndIcons.Check, tint = colors.acqua, size = knob)
            }
        }
    }
}

@Composable
fun NavCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    container: Color = Ind.colors.surfaceRaised,
    content: Color = Ind.colors.ink,
    enabled: Boolean = true,
) {
    val colors = Ind.colors
    val dims = Ind.dims
    val tv = LocalWindow.current.isTv
    val shape = RoundedCornerShape(dims.cardRadius)
    val neutral = container == colors.surfaceRaised
    Row(
        modifier
            .indClickable(shape, enabled = enabled, focusScale = 1.02f, onClick = onClick)
            .alpha(if (enabled) 1f else .4f)
            .background(container, shape)
            .border(if (neutral) dims.border / 2 else 0.dp, if (neutral) colors.lineStrong else Color.Transparent, shape)
            .padding(if (tv) 36.dp else 20.dp),
        horizontalArrangement = Arrangement.spacedBy(if (tv) 28.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IndIcon(icon, tint = content, size = if (tv) 80.dp else 44.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            IndText(title, if (tv) Ind.type.title else Ind.type.bodyL.copy(fontWeight = FontWeight.Bold), color = content)
            IndText(subtitle, if (tv) Ind.type.body else Ind.type.answerArtist, color = if (neutral) colors.inkMuted else content)
        }
    }
}

@Composable
fun Notice(
    text: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    val colors = Ind.colors
    val dims = Ind.dims
    val shape = RoundedCornerShape(dims.buttonRadius)
    Column(
        modifier
            .fillMaxWidth()
            .background(colors.coralloSoft, shape)
            .border(dims.border, colors.errore, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(dims.gap),
    ) {
        IndText(
            text,
            Ind.type.body,
            Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null) IndButton(actionLabel, onAction, kind = ButtonKind.Muted)
    }
}
