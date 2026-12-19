package it.indovinoconuna.app.classic

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.indovinoconuna.app.R
import it.indovinoconuna.app.home.AboutDialog
import it.indovinoconuna.app.nav.AppNavigator
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndButton
import it.indovinoconuna.app.ui.IndDialog
import it.indovinoconuna.app.ui.IndIcon
import it.indovinoconuna.app.ui.IndIcons
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.IndTextButton

internal enum class ClassicDialog { HowTo, Stats, About, Thanks }

private const val INSTAGRAM = "https://www.instagram.com/il_laurice.exe/"
private const val APPLE_PRIVACY = "https://www.apple.com/it/legal/privacy/"

@Composable
internal fun ClassicDialogs(dialog: ClassicDialog, stats: ClassicStats, nav: AppNavigator, onClose: () -> Unit) {
    when (dialog) {
        ClassicDialog.HowTo -> HowToPlay(nav, onClose)
        ClassicDialog.Stats -> StatsDialog(stats, onClose)
        ClassicDialog.About -> AboutDialog(nav, onClose)
        ClassicDialog.Thanks -> Thanks(nav, onClose)
    }
}

@Composable
private fun HowToPlay(nav: AppNavigator, onClose: () -> Unit) {
    val muted = Ind.colors.inkMuted
    IndDialog("Come giocare", onClose) {
        listOf(
            IndIcons.Note to "Indovina la canzone ascoltando solo una piccola parte.",
            IndIcons.Volume to "I tentativi sbagliati o saltati sbloccano la parte successiva del brano.",
            IndIcons.Thumb to "Indovina nel minor numero di tentativi possibile e condividi il tuo punteggio.",
        ).forEach { (icon, text) ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                IndIcon(icon, tint = muted)
                IndText(text, Ind.type.body, Modifier.weight(1f))
            }
        }
        IndButton("Inizia", onClose, Modifier.align(Alignment.CenterHorizontally))
        IndText(
            "Le anteprime audio e le copertine sono fornite da Apple Music.",
            Ind.type.caption,
            Modifier.fillMaxWidth(),
            color = muted,
            textAlign = TextAlign.Center,
        )
        IndTextButton("Privacy di Apple", { nav.openUrl(APPLE_PRIVACY) }, Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun StatsDialog(stats: ClassicStats, onClose: () -> Unit) {
    val colors = Ind.colors
    val columns = stats.wins.mapIndexed { i, n -> "${i + 1}°" to n } + ("✕" to stats.fails)
    val max = columns.maxOf { it.second }.coerceAtLeast(1)
    val spoken = stats.wins.mapIndexed { i, n -> "$n al ${i + 1}° tentativo" }.joinToString(", ")
    IndDialog("Statistiche", onClose) {
        Row(
            Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Vittorie: $spoken. Perse: ${stats.fails}." },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            columns.forEachIndexed { i, (label, value) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    IndText("$value", Ind.type.caption, maxLines = 1)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(if (value == 0) 0.dp else (128.dp * value / max).coerceAtLeast(4.dp))
                            .background(
                                if (i < MAX_GUESSES) colors.acqua else colors.errore,
                                RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                            ),
                    )
                    IndText(label, Ind.type.caption, color = colors.inkMuted, maxLines = 1)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "Partite" to "${stats.played}",
                "Vittorie" to "${stats.won}",
                "Percentuale di vittoria" to "${stats.winRate}%",
            ).forEach { (label, value) ->
                Column(
                    Modifier.weight(1f).semantics(mergeDescendants = true) {},
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    IndText(value, Ind.type.points)
                    IndText(label, Ind.type.caption, color = colors.inkMuted, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun Thanks(nav: AppNavigator, onClose: () -> Unit) {
    IndDialog("Grazie!", onClose) {
        listOf(
            "Grazie per giocare a \"L'Indovino con Una!\"",
            "Hai qualche domanda o riscontri qualche bug? Scrivimi su Instagram!",
        ).forEach { IndText(it, Ind.type.body, Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(painterResource(R.drawable.ic_instagram), contentDescription = null, Modifier.size(Ind.dims.icon))
            IndTextButton("@il_laurice.exe", { nav.openUrl(INSTAGRAM) })
        }
    }
}
