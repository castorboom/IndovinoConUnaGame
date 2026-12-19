package it.indovinoconuna.app.party.player

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import it.indovinoconuna.app.LocalAppGraph
import it.indovinoconuna.app.core.party.CODE_LENGTH
import it.indovinoconuna.app.core.party.cleanCode
import it.indovinoconuna.app.nav.AppNavigator
import it.indovinoconuna.app.nav.Route
import it.indovinoconuna.app.party.host.StayAwake
import it.indovinoconuna.app.ui.ButtonKind
import it.indovinoconuna.app.ui.Equalizer
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndButton
import it.indovinoconuna.app.ui.IndScreen
import it.indovinoconuna.app.ui.IndText

/** Il telefono di chi gioca (mai la TV: vedi forDevice). [initialCode] viene da un link, o è vuoto. */
@Composable
fun PlayerScreen(initialCode: String, nav: AppNavigator) {
    val graph = LocalAppGraph.current
    if (!graph.config.firebaseConfigured) {
        Message("Non riesco a collegarmi al server di gioco.", nav::back) { IndButton("Torna all'inizio", nav::home) }
        return
    }
    val vm = viewModel<PlayerViewModel>(factory = remember(graph) { viewModelFactory { initializer { PlayerViewModel(graph) } } })
    val ui by vm.ui.collectAsStateWithLifecycle()
    val address by vm.address.collectAsStateWithLifecycle()
    val linked = cleanCode(initialCode).takeIf { it.length == CODE_LENGTH }.orEmpty()
    LaunchedEffect(vm, linked) { vm.open(linked) }
    // Come l'indirizzo del sito: inquadrare di nuovo lo stesso QR dopo essere usciti deve riaprire la stanza.
    LaunchedEffect(address) { address?.let { if (it != linked) nav.open(Route.PartyPlay(it)) } }

    when (val now = ui) {
        PlayerUi.Connecting -> Message("Mi collego…", nav::back, busy = true)
        PlayerUi.Unreachable -> Message("Non riesco a riprendere la partita. Controlla la connessione.", nav::back) {
            IndButton("Riprova", vm::resume, Modifier.fillMaxWidth(), large = true)
            IndButton("Scegli un'altra partita", vm::chooseAnother, Modifier.fillMaxWidth(), kind = ButtonKind.Muted, large = true)
        }
        is PlayerUi.Join -> JoinScreen(now.form, vm, nav::back)
        is PlayerUi.Playing -> {
            val playing = now.view is RoomView.Question || now.view is RoomView.Result
            StayAwake(playing, change = now) { GameScreen(now, vm, nav::back) }
        }
    }
}

@Composable
private fun Message(text: String, onBack: () -> Unit, busy: Boolean = false, actions: @Composable () -> Unit = {}) {
    IndScreen(onBack = onBack, scroll = false) {
        Centered(Modifier.weight(1f)) {
            if (busy) Equalizer(playing = true)
            MessageText(text)
            actions()
        }
    }
}

@Composable
internal fun MessageText(text: String) = IndText(
    text,
    Ind.type.title,
    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    textAlign = TextAlign.Center,
)
