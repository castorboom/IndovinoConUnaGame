package it.indovinoconuna.app.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.indovinoconuna.app.BuildConfig
import it.indovinoconuna.app.LocalAppGraph
import it.indovinoconuna.app.R
import it.indovinoconuna.app.nav.AppNavigator
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndDialog
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.IndTextButton

private const val INSTAGRAM = "https://www.instagram.com/il_laurice.exe/"
private const val INSTAGRAM_NAME = "@il_laurice.exe"

@Composable
internal fun AboutDialog(nav: AppNavigator, onClose: () -> Unit) {
    val type = Ind.type
    val muted = Ind.colors.inkMuted
    IndDialog("L'Indovino con Una! - Music Game", onClose) {
        IndText(
            "L'Indovino con Una!, indovina i più grandi successi italiani.",
            type.body,
            Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(painterResource(R.drawable.ic_instagram), contentDescription = "Instagram", Modifier.size(Ind.dims.icon))
            // Sulla TV non c'è un browser da aprire: il nome basta per trovarlo dal telefono.
            if (nav.canOpenLinks) {
                IndTextButton(INSTAGRAM_NAME, { nav.openUrl(INSTAGRAM) })
            } else {
                IndText(INSTAGRAM_NAME, type.body)
            }
        }
        IndText(
            "Piattaforme utilizzate: Apple Music, Firebase, Jetpack Compose, Media3 ExoPlayer, Coil, OkHttp, ZXing.",
            type.body,
            color = muted,
        )
        val config = LocalAppGraph.current.config
        if (nav.canOpenLinks) {
            IndTextButton("Informativa sulla privacy", { nav.openUrl("${config.publicUrl}/privacy") }, Modifier.fillMaxWidth())
        } else {
            IndText("Privacy: ${config.publicHost}/privacy", type.body)
        }
        IndText("Sviluppatori: Loris Castorani @ GitHub.com", type.caption, color = muted)
        IndText("Versione ${BuildConfig.VERSION_NAME}", type.caption, color = muted)
    }
}
