package it.indovinoconuna.app.party.host

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.indovinoconuna.app.core.party.MAX_NAME
import it.indovinoconuna.app.core.party.cleanName
import it.indovinoconuna.app.ui.Avatar
import it.indovinoconuna.app.ui.ButtonKind
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndIconButton
import it.indovinoconuna.app.ui.IndIcons
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.IndTextField
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.initialFocus

/** Giocatori o squadre. Con [focusField] sulla TV si parte dal campo del nome. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayerEditor(
    players: List<OfflinePlayer>,
    onChange: (List<OfflinePlayer>) -> Unit,
    modifier: Modifier = Modifier,
    focusField: Boolean = false,
) {
    val dims = Ind.dims
    var name by rememberSaveable { mutableStateOf("") }
    // Il bottone «Rimuovi» premuto sparisce col giocatore: il fuoco torna al campo.
    var removals by remember { mutableIntStateOf(0) }
    val clean = cleanName(name)
    val ready = clean.isNotEmpty() && players.size < MAX_OFFLINE_PLAYERS
    val add = {
        if (ready) {
            onChange(players + newOfflinePlayer(clean, players))
            name = ""
        }
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(dims.gap)) {
        val tv = LocalWindow.current.isTv
        val label = "Nome del giocatore o della squadra"
        // Sul touch l'etichetta sta sopra tutta la riga: solo sopra il campo andrebbe a capo.
        if (!tv) IndText(label, Ind.type.label, Modifier.clearAndSetSemantics {})
        Row(horizontalArrangement = Arrangement.spacedBy(dims.gap), verticalAlignment = Alignment.Bottom) {
            IndTextField(
                name,
                { name = it },
                label,
                Modifier.weight(1f).initialFocus(removals, enabled = focusField || removals > 0),
                maxLength = MAX_NAME,
                onImeAction = add,
                showLabel = tv,
            )
            ReadyButton(
                "Aggiungi",
                ready,
                add,
                // Alto come il campo.
                if (tv) Modifier else Modifier.heightIn(min = dims.tapMin + 8.dp),
                kind = ButtonKind.Muted,
                large = tv,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(dims.gap),
            verticalArrangement = Arrangement.spacedBy(dims.gap),
        ) {
            players.forEach { p ->
                key(p.id) {
                    Row(
                        Modifier.background(Ind.colors.surfaceRaised, CircleShape).padding(start = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(p.name, p.avatar)
                        IndText(
                            p.name,
                            Ind.type.body.copy(fontWeight = FontWeight.Bold),
                            if (tv) Modifier else Modifier.weight(1f, fill = false),
                            maxLines = 1,
                        )
                        IndIconButton(
                            IndIcons.Close,
                            "Rimuovi ${p.name}",
                            {
                                onChange(players.filter { it.id != p.id })
                                removals++
                            },
                            tint = Ind.colors.inkMuted,
                        )
                    }
                }
            }
        }
        val hint = when {
            players.isEmpty() -> "Aggiungi almeno un giocatore o una squadra."
            players.size >= MAX_OFFLINE_PLAYERS -> "Siete al completo: al massimo $MAX_OFFLINE_PLAYERS."
            else -> null
        }
        if (hint != null) IndText(hint, Ind.type.body, color = Ind.colors.inkMuted)
    }
}
