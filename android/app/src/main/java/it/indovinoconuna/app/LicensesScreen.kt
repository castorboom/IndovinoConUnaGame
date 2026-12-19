package it.indovinoconuna.app

import androidx.annotation.RawRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import it.indovinoconuna.app.nav.AppNavigator
import it.indovinoconuna.app.ui.ButtonKind
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndButton
import it.indovinoconuna.app.ui.IndScreen
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.dpadScroll
import it.indovinoconuna.app.ui.indFocusable
import it.indovinoconuna.app.ui.initialFocus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class License(val title: String, val what: String, @param:RawRes val text: Int)

private val licenses = listOf(
    License(
        "Librerie",
        "AndroidX e Jetpack Compose, Media3 ExoPlayer, Kotlin e le sue librerie, Coil, OkHttp, Firebase, ZXing: " +
            "Apache License 2.0.",
        R.raw.apache_2_0,
    ),
    License("Atkinson Hyperlegible Next", "Il carattere dei testi: SIL Open Font License 1.1.", R.raw.ofl_atkinson),
    License("Unbounded", "Il carattere dei titoli: SIL Open Font License 1.1.", R.raw.ofl_unbounded),
    License("Noto Emoji", "Le figure dei giocatori: SIL Open Font License 1.1.", R.raw.ofl_noto_emoji),
)

@Composable
fun LicensesScreen(nav: AppNavigator) {
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    var last by rememberSaveable { mutableStateOf(0) }
    val shown = open
    if (shown == null) {
        LicenseList(nav::back, focused = last) {
            last = it
            open = it
        }
    } else {
        LicenseText(licenses[shown]) { open = null }
    }
}

@Composable
private fun LicenseList(onBack: () -> Unit, focused: Int, onOpen: (Int) -> Unit) {
    val dims = Ind.dims
    IndScreen(onBack = onBack) {
        IndText("Licenze", Ind.type.displayM, Modifier.semantics { heading() })
        IndText(
            "Le anteprime audio e le copertine sono fornite da iTunes.",
            Ind.type.body,
            Modifier.padding(vertical = dims.gap),
            color = Ind.colors.inkMuted,
        )
        Column(verticalArrangement = Arrangement.spacedBy(dims.gapLarge)) {
            licenses.forEachIndexed { i, license ->
                Column(verticalArrangement = Arrangement.spacedBy(if (LocalWindow.current.isTv) 20.dp else 8.dp)) {
                    IndText(license.what, Ind.type.body)
                    IndButton(
                        license.title,
                        { onOpen(i) },
                        if (i == focused) Modifier.initialFocus(Unit) else Modifier,
                        kind = ButtonKind.Muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun LicenseText(license: License, onBack: () -> Unit) {
    val context = LocalContext.current
    val text by produceState("", license) {
        value = withContext(Dispatchers.IO) {
            context.resources.openRawResource(license.text).bufferedReader().use { it.readText() }
        }
    }
    val scroll = rememberScrollState()
    IndScreen(onBack = onBack, scroll = false) {
        IndText(license.title, Ind.type.displayM, Modifier.semantics { heading() })
        Box(
            Modifier
                .padding(top = Ind.dims.gapLarge)
                .weight(1f)
                .fillMaxWidth()
                .initialFocus(Unit)
                .dpadScroll(scroll)
                .indFocusable(RoundedCornerShape(Ind.dims.buttonRadius), focusScale = 1f)
                .clipToBounds()
                .verticalScroll(scroll),
        ) {
            IndText(text, Ind.type.body, Modifier.padding(Ind.dims.gap))
        }
    }
}
