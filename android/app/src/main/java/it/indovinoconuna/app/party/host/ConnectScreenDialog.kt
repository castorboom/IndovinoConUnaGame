package it.indovinoconuna.app.party.host

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import it.indovinoconuna.app.LocalAppGraph
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndDialog
import it.indovinoconuna.app.ui.IndSwitchRow
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.Notice
import it.indovinoconuna.app.ui.initialFocus

/** Il posto di «Proietta sulla TV»: lo Schermo è sempre un altro dispositivo, collegato col codice. */
@Composable
internal fun ConnectScreenDialog(
    code: String?,
    screenAudio: Boolean,
    onScreenAudio: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    busy: Boolean = false,
    error: String? = null,
    onNeedCode: () -> Unit = {},
) {
    val type = Ind.type
    // Creato il codice il bottone sparisce: il fuoco deve passare alla riga che resta.
    val missing = remember { code == null }
    IndDialog("Collega uno Schermo", onDismiss) {
        IndText(
            "Lo Schermo è ciò che vede il pubblico; questo dispositivo resta la Regia.",
            type.body,
            color = Ind.colors.inkMuted,
        )
        if (code != null) {
            IndText(code, type.displayL, Modifier.fillMaxWidth(), color = Ind.colors.acqua, textAlign = TextAlign.Center)
            IndText(
                "Apri l'app sulla TV e scegli Schermo, oppure vai su ${LocalAppGraph.current.config.publicHost}/party/screen. " +
                    "Poi inserisci il codice.",
                type.body,
            )
        } else {
            ReadyButton(
                if (busy) "Creo il codice…" else "Genera un codice per lo Schermo",
                ready = !busy,
                onNeedCode,
                Modifier.fillMaxWidth().initialFocus(Unit),
            )
        }
        IndSwitchRow(
            "Fai uscire l'audio dallo Schermo collegato (e non da questo dispositivo)",
            screenAudio,
            onScreenAudio,
            Modifier.initialFocus(code, enabled = missing && code != null),
        )
        if (error != null) Notice(error)
    }
}
