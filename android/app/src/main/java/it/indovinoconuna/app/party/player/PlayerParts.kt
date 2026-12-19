package it.indovinoconuna.app.party.player

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.indovinoconuna.app.core.party.AVATARS
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.animBurst
import it.indovinoconuna.app.ui.animPop
import it.indovinoconuna.app.ui.animShake
import it.indovinoconuna.app.ui.animStamp
import it.indovinoconuna.app.ui.avatarImage
import it.indovinoconuna.app.ui.indClickable
import kotlinx.coroutines.delay

/** Due colpi: è uscita la domanda e il tempo corre. Avvisa chi sta guardando la TV. */
internal suspend fun View.buzzStart() {
    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    delay(130)
    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
}

internal fun View.buzzTap() {
    performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
}

/** Centra [content] nello spazio che c'è; se non basta (caratteri grandi, telefono di traverso) si scorre. */
@Composable
internal fun Centered(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
            Arrangement.spacedBy(Ind.dims.gapLarge, Alignment.CenterVertically),
            Alignment.CenterHorizontally,
            content,
        )
    }
}

internal enum class FeedbackKind { Sent, Correct, Wrong, Missed }

/** Pannello grande che dice com'è andata, leggibile con un'occhiata. [mark] e [content] ricevono il colore del testo. */
@Composable
internal fun FeedbackPanel(
    kind: FeedbackKind,
    title: String,
    mark: @Composable (Color) -> Unit,
    content: @Composable ColumnScope.(Color) -> Unit,
) {
    val colors = Ind.colors
    // Telefono di traverso: il segno va accanto alle parole, o non ci starebbero.
    val short = LocalWindow.current.heightDp < 480
    val (container, ink) = when (kind) {
        FeedbackKind.Sent -> colors.violaSoft to colors.ink
        FeedbackKind.Correct -> colors.acqua to colors.onAcqua
        FeedbackKind.Wrong -> colors.errore to colors.onErrore
        FeedbackKind.Missed -> colors.surfaceHigh to colors.ink
    }
    val vivid = kind == FeedbackKind.Correct || kind == FeedbackKind.Wrong
    val shape = RoundedCornerShape(32.dp)
    val panel = Modifier
        .widthIn(max = 720.dp)
        .fillMaxWidth()
        .background(container, shape)
        .border(2.dp, if (kind == FeedbackKind.Sent) colors.viola else Color.Transparent, shape)

    @Composable
    fun Disc() = Box(
        Modifier
            .animPop(title)
            .animShake(if (kind == FeedbackKind.Wrong) title else null)
            .size(if (short) 88.dp else 112.dp)
            .background(if (vivid) Color.White.copy(alpha = .22f) else colors.surfaceRaised, CircleShape),
        contentAlignment = Alignment.Center,
    ) { mark(ink) }

    @Composable
    fun ColumnScope.Words() {
        IndText(
            title,
            Ind.type.displayM,
            Modifier.animStamp(title).semantics {
                heading()
                liveRegion = LiveRegionMode.Assertive
            },
            color = ink,
            textAlign = TextAlign.Center,
        )
        content(ink)
    }
    if (short) {
        Row(panel.padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
            Disc()
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Words() }
        }
    } else {
        Column(
            panel.heightIn(min = 360.dp).padding(horizontal = 24.dp, vertical = 40.dp),
            Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            Alignment.CenterHorizontally,
        ) {
            Disc()
            Words()
        }
    }
}

@Composable
internal fun ScoreBurst(points: Int, label: String, ink: Color) {
    val colors = Ind.colors
    Column(
        Modifier.animBurst(points).semantics(mergeDescendants = true) {},
        Arrangement.spacedBy(2.dp),
        Alignment.CenterHorizontally,
    ) {
        IndText("+$points", Ind.type.displayL, color = ink, maxLines = 1)
        IndText(
            label.uppercase(),
            Ind.type.caps.copy(fontSize = 13.sp),
            Modifier.background(colors.corallo, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
            color = colors.onCorallo,
            maxLines = 1,
        )
    }
}

private val AVATAR_GAP = 4.dp

/** Due righe da otto; sugli schermi stretti quattro da quattro, o le caselle sarebbero troppo piccole per un dito. */
internal fun avatarColumns(width: Dp): Int = if ((width - AVATAR_GAP * 7) / 8 >= 48.dp) 8 else 4

@Composable
internal fun AvatarPicker(selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = Ind.colors
    val shape = RoundedCornerShape(14.dp)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = avatarColumns(maxWidth)
        Column(Modifier.selectableGroup(), Arrangement.spacedBy(AVATAR_GAP)) {
            AVATARS.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(AVATAR_GAP)) {
                    row.forEach { avatar ->
                        val on = avatar == selected
                        Box(
                            Modifier
                                .weight(1f)
                                .indClickable(shape, selected = on, role = Role.RadioButton) { onSelect(avatar) }
                                .semantics { contentDescription = avatar }
                                .height(52.dp)
                                .background(if (on) colors.acqua else colors.surfaceRaised, shape)
                                .border(2.dp, if (on) colors.ink else Color.Transparent, shape),
                            contentAlignment = Alignment.Center,
                        ) {
                            avatarImage(avatar)?.let { Image(painterResource(it), contentDescription = null, Modifier.size(30.dp)) }
                        }
                    }
                }
            }
        }
    }
}
