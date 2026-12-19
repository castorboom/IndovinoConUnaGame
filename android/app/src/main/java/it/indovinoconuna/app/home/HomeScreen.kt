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
import it.indovinoconuna.app.party.join.NearbyGames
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
            HomeEntry.Solo -> nav.open(Route.Classic)
            HomeEntry.Play -> nav.open(Route.PartyPlay())
            HomeEntry.Screen -> nav.open(Route.PartyScreen())
            HomeEntry.Host -> nav.open(Route.PartyHost)
            HomeEntry.Licenses -> nav.open(Route.Licenses)
            HomeEntry.About -> about = true
        }
    }

    @Composable
    fun Modifier.startHere(entry: HomeEntry): Modifier = if (entry == start) initialFocus(Unit) else this

    val cards = homeCards(tv)
    val footer = @Composable {
        if (!online) {
            IndText(
                if (tv) {
                    "Server di gioco non configurato: è disponibile solo la modalità in presenza."
                } else {
                    "Server di gioco non configurato: puoi giocare da solo oppure ospitare una partita in presenza."
                },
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
    if (tv) {
        // Tutto in una schermata, centrato.
        IndScreen(scroll = false, maxWidth = 1500.dp) {
            Column(
                Modifier.fillMaxWidth().weight(1f),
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
                Row(
                    Modifier.padding(vertical = dims.gap).height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(dims.gapLarge),
                ) {
                    cards.forEach { EntryCard(it, online, ::open, Modifier.weight(1f).fillMaxHeight().startHere(it)) }
                }
                footer()
            }
        }
    } else {
        // Due per riga appena c'è posto: tablet, e telefoni in orizzontale.
        val columns = if (LocalWindow.current.widthDp >= 600) 2 else 1
        IndScreen(maxWidth = if (columns == 2) 960.dp else dims.contentMax, centered = true) {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(dims.gap),
            ) {
                GameLogo()
                IndText(
                    "Indovina i più grandi successi italiani.",
                    Ind.type.body,
                    color = Ind.colors.inkMuted,
                    textAlign = TextAlign.Center,
                )
                // Chi è nella stessa stanza della partita entra con un tocco, senza cercare il codice.
                if (online) NearbyGames({ nav.open(Route.PartyPlay(it)) }, Modifier.fillMaxWidth())
                cards.chunked(columns).forEach { row ->
                    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(dims.gap)) {
                        row.forEach { EntryCard(it, online, ::open, Modifier.weight(1f).fillMaxHeight()) }
                    }
                }
                footer()
            }
        }
    }
    if (about) AboutDialog(nav) { about = false }
}

@Composable
private fun EntryCard(entry: HomeEntry, online: Boolean, onOpen: (HomeEntry) -> Unit, modifier: Modifier) {
    val colors = Ind.colors
    val enabled = homeEnabled(entry, online)
    when (entry) {
        HomeEntry.Solo -> NavCard(
            "Gioca da solo",
            "Sei ascolti, sempre più lunghi, per riconoscere la canzone.",
            IndIcons.Note,
            { onOpen(entry) },
            modifier,
            // Il colore pieno è delle partite vicine, che devono saltare all'occhio.
            container = colors.acquaSoft,
        )
        HomeEntry.Play -> NavCard(
            "Partecipa",
            "Inserisci il codice che vedi sullo schermo o inquadra il QR.",
            IndIcons.Phone,
            { onOpen(entry) },
            modifier,
            container = colors.violaSoft,
            enabled = enabled,
        )
        HomeEntry.Host -> NavCard(
            "Ospita una partita",
            "Online a risposta multipla, oppure in presenza con te come presentatore.",
            IndIcons.Tv,
            { onOpen(entry) },
            modifier,
            container = colors.corallo,
            content = colors.onCorallo,
        )
        else -> NavCard(
            "Schermo",
            "La vista per il pubblico: il gioco in grande, comandato dalla Regia col codice della stanza.",
            IndIcons.Cast,
            { onOpen(entry) },
            modifier,
            enabled = enabled,
        )
    }
}
