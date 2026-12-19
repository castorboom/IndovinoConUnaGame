package it.indovinoconuna.app.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.indovinoconuna.app.LocalAppGraph
import it.indovinoconuna.app.nav.AppNavigator
import it.indovinoconuna.app.nav.Route
import it.indovinoconuna.app.ui.GameLogo
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndIcons
import it.indovinoconuna.app.ui.IndScreen
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.IndTextButton
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.NavCard
import it.indovinoconuna.app.ui.initialFocus

@Composable
fun HomeScreen(nav: AppNavigator) {
    val dims = Ind.dims
    val tv = LocalWindow.current.isTv
    val online = LocalAppGraph.current.config.firebaseConfigured
    var last by rememberSaveable { mutableStateOf<HomeEntry?>(null) }
    var about by rememberSaveable { mutableStateOf(false) }
    // Deciso una volta per visita: tornando indietro il fuoco riparte dalla voce da cui si era usciti.
    val start = remember { homeFocus(last, online) }

    fun open(entry: HomeEntry) {
        last = entry
        when (entry) {
            HomeEntry.Screen -> nav.open(Route.PartyScreen())
            HomeEntry.Host -> nav.open(Route.PartyHost)
            HomeEntry.Licenses -> nav.open(Route.Licenses)
            HomeEntry.About -> about = true
        }
    }

    @Composable
    fun Modifier.startHere(entry: HomeEntry): Modifier = if (entry == start) initialFocus(Unit) else this

    // Sulla TV tutto sta in una schermata, centrato.
    IndScreen(scroll = !tv, maxWidth = if (tv) 1500.dp else dims.contentMax) {
        Column(
            Modifier.fillMaxWidth().then(if (tv) Modifier.weight(1f) else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(dims.gap, Alignment.CenterVertically),
        ) {
            GameLogo()
            IndText("Modalità Party", Ind.type.displayM, Modifier.semantics { heading() }, textAlign = TextAlign.Center)
            IndText(
                "Uno schermo condiviso fa ascoltare la canzone, tutti rispondono dal proprio dispositivo. " +
                    "Vince chi la riconosce per primo!",
                Ind.type.body,
                Modifier.widthIn(max = 1000.dp),
                color = Ind.colors.inkMuted,
                textAlign = TextAlign.Center,
            )
            val cards = homeCards(tv)
            if (tv) {
                Row(
                    Modifier.padding(vertical = dims.gap).height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(dims.gapLarge),
                ) {
                    cards.forEach { EntryCard(it, online, ::open, Modifier.weight(1f).fillMaxHeight().startHere(it)) }
                }
            } else {
                cards.forEach { EntryCard(it, online, ::open, Modifier.fillMaxWidth()) }
            }
            if (!online) {
                IndText(
                    "Server di gioco non configurato: è disponibile solo la modalità in presenza.",
                    Ind.type.body,
                    color = Ind.colors.inkMuted,
                    textAlign = TextAlign.Center,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(dims.gapLarge)) {
                IndTextButton("Informazioni", { open(HomeEntry.About) }, Modifier.startHere(HomeEntry.About))
                IndTextButton("Licenze", { open(HomeEntry.Licenses) }, Modifier.startHere(HomeEntry.Licenses))
            }
        }
    }
    if (about) AboutDialog(nav) { about = false }
}

@Composable
private fun EntryCard(entry: HomeEntry, online: Boolean, onOpen: (HomeEntry) -> Unit, modifier: Modifier) {
    if (entry == HomeEntry.Host) {
        NavCard(
            "Ospita una partita",
            "Online a risposta multipla, oppure in presenza con te come presentatore.",
            IndIcons.Tv,
            { onOpen(entry) },
            modifier,
            container = Ind.colors.corallo,
            content = Ind.colors.onCorallo,
        )
    } else {
        NavCard(
            "Schermo",
            "La vista per il pubblico: il gioco in grande, comandato dalla Regia col codice della stanza.",
            IndIcons.Cast,
            { onOpen(entry) },
            modifier,
            enabled = online,
        )
    }
}
