package it.indovinoconuna.app.party.host

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.indovinoconuna.app.LocalAppGraph
import it.indovinoconuna.app.core.model.PartyMode
import it.indovinoconuna.app.core.party.MAX_NAME
import it.indovinoconuna.app.nav.AppNavigator
import it.indovinoconuna.app.ui.ButtonKind
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndButton
import it.indovinoconuna.app.ui.IndIcons
import it.indovinoconuna.app.ui.IndScreen
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.IndTextButton
import it.indovinoconuna.app.ui.IndTextField
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.NavCard
import it.indovinoconuna.app.ui.Notice
import it.indovinoconuna.app.ui.initialFocus

internal const val TV_WARNING =
    "Questa TV fa da Regia e la vedono tutti: la risposta resta nascosta finché non premi «Mostra la risposta»."

@Composable
internal fun HostSetup(model: HostViewModel, uid: String?, nav: AppNavigator) {
    val form by model.form.collectAsStateWithLifecycle()
    when (val mode = form.mode) {
        null -> ModeChoice(uid, model::setMode, model::connect, nav::back)
        else -> GameForm(model, form, mode)
    }
}

@Composable
private fun ModeChoice(uid: String?, onMode: (PartyMode) -> Unit, onRetry: () -> Unit, onBack: () -> Unit) {
    val colors = Ind.colors
    val configured = LocalAppGraph.current.config.firebaseConfigured
    IndScreen(onBack = onBack, centered = true) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Ind.dims.gap),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PageTitle("Ospita una partita")
            IndText("Come volete giocare?", Ind.type.bodyL, color = colors.inkMuted)
            NavCard(
                "Online",
                "Risposta multipla: ognuno risponde dal proprio dispositivo, anche tu se vuoi. Vince il più veloce.",
                IndIcons.Phone,
                { onMode(PartyMode.Online) },
                Modifier.fillMaxWidth().initialFocus(uid, enabled = uid != null),
                container = colors.violaSoft,
                enabled = uid != null,
            )
            NavCard(
                "In presenza",
                "Fai tu il presentatore: fai ascoltare il brano un pezzo alla volta, vedi la risposta esatta e assegni i " +
                    "punti. Nessun telefono per i giocatori.",
                IndIcons.Users,
                { onMode(PartyMode.Offline) },
                Modifier.fillMaxWidth().initialFocus(uid, enabled = uid == null),
            )
            if (uid == null) {
                IndText(
                    "Server di gioco non ${if (configured) "raggiungibile" else "configurato"}: " +
                        "è disponibile solo la modalità in presenza.",
                    Ind.type.body,
                    color = colors.inkMuted,
                    textAlign = TextAlign.Center,
                )
                if (configured) IndButton("Riprova", onRetry, kind = ButtonKind.Muted)
            }
        }
    }
}

@Composable
private fun GameForm(model: HostViewModel, form: SetupForm, mode: PartyMode) {
    val index by model.tagIndex.collectAsStateWithLifecycle()
    val last = remember(model) { model.lastTags }
    val lastAutoplay = remember(model) { model.lastAutoplay }
    val music = musicChoice(form, index, last)
    val online = mode == PartyMode.Online
    val waiting = if (index == null) "Preparo il catalogo…" else null
    IndScreen(onBack = { model.setMode(null) }, maxWidth = musicWidth(index)) {
        PageTitle(if (online) "Partita online" else "Partita in presenza")
        MusicForm(
            index,
            music.tags,
            { tags -> model.edit { it.copy(tags = tags) } },
            form.rounds,
            { rounds -> model.edit { it.copy(rounds = rounds) } },
        ) {
            if (online) {
                AutoplayRow(form.autoplay ?: lastAutoplay) { on -> model.edit { it.copy(autoplay = on) } }
                IndTextField(
                    form.name,
                    { name -> model.edit { it.copy(name = name) } },
                    "Giochi anche tu? (facoltativo)",
                    placeholder = if (LocalWindow.current.narrow) "Il tuo nome" else "Il tuo nome, se vuoi rispondere da qui",
                    maxLength = MAX_NAME,
                )
                form.error?.let { Notice(it) }
                ReadyButton(
                    if (form.busy) "Creo la stanza…" else waiting ?: "Crea la stanza",
                    ready = !form.busy && music.ready,
                    model::createOnline,
                    Modifier.fillMaxWidth().initialFocus(Unit),
                )
            } else {
                if (LocalWindow.current.isTv) IndText(TV_WARNING, Ind.type.body, color = Ind.colors.corallo)
                PlayerEditor(form.players, { players -> model.edit { it.copy(players = players) } }, focusField = true)
                ReadyButton(
                    waiting ?: "Avanti",
                    ready = form.players.isNotEmpty() && music.ready,
                    model::createOffline,
                    Modifier.fillMaxWidth(),
                )
            }
            IndTextButton("Cambia modalità", { model.setMode(null) }, Modifier.align(Alignment.CenterHorizontally))
        }
    }
}
