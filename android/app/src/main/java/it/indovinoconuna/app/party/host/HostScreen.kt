package it.indovinoconuna.app.party.host

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import it.indovinoconuna.app.LocalAppGraph
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.nav.AppNavigator
import it.indovinoconuna.app.ui.ButtonKind
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndButton
import it.indovinoconuna.app.ui.IndScreen
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.Notice
import it.indovinoconuna.app.ui.indFocusable
import it.indovinoconuna.app.ui.initialFocus

/** Regia: il dispositivo dell'host. Sceglie la modalità e riprende le partite in corso. */
@Composable
fun HostScreen(nav: AppNavigator) {
    val graph = LocalAppGraph.current
    val model = viewModel<HostViewModel>(factory = viewModelFactory { initializer { HostViewModel(graph) } })
    val stage by model.stage.collectAsStateWithLifecycle()
    when (val now = stage) {
        HostStage.Connecting -> IndScreen(onBack = nav::back) {
            IndText(
                "Mi collego…",
                Ind.type.bodyL,
                // Un appoggio per il telecomando anche mentre si aspetta.
                Modifier
                    .fillMaxWidth()
                    .initialFocus(Unit)
                    .indFocusable(RoundedCornerShape(Ind.dims.buttonRadius), focusScale = 1f),
                textAlign = TextAlign.Center,
            )
        }
        HostStage.Unreachable -> IndScreen(onBack = nav::back) {
            Column(verticalArrangement = Arrangement.spacedBy(Ind.dims.gap)) {
                PageTitle("Ospita una partita")
                Notice("Server di gioco non raggiungibile: non riesco a riprendere la partita online.")
                IndButton("Riprova", model::connect, Modifier.fillMaxWidth().initialFocus(Unit), large = true)
                IndButton(
                    "Gioca in presenza",
                    model::playInPerson,
                    Modifier.fillMaxWidth(),
                    kind = ButtonKind.Muted,
                    large = true,
                )
            }
        }
        is HostStage.Setup -> HostSetup(model, now.uid, nav)
        is HostStage.Online -> {
            val ui by now.host.ui.collectAsStateWithLifecycle()
            StayAwake(playing = ui.save.phase == Phase.Question || ui.save.phase == Phase.Reveal, change = ui) {
                OnlineHostScreen(now.host, model.tagIndex)
            }
        }
        is HostStage.Offline -> {
            val ui by now.host.ui.collectAsStateWithLifecycle()
            // Un ascolto dura al massimo 30 secondi: basta contare dall'ultima cosa successa.
            StayAwake(playing = false, change = ui) { OfflineHostScreen(now.host, model.tagIndex) }
        }
    }
}
