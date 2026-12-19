package it.indovinoconuna.app.party.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import it.indovinoconuna.app.core.party.MAX_NAME
import it.indovinoconuna.app.party.join.NearbyGames
import it.indovinoconuna.app.party.join.ScanQrButton
import it.indovinoconuna.app.ui.FormFactor
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndButton
import it.indovinoconuna.app.ui.IndScreen
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.IndTextButton
import it.indovinoconuna.app.ui.IndTextField
import it.indovinoconuna.app.ui.LocalWindow
import it.indovinoconuna.app.ui.Notice
import it.indovinoconuna.app.ui.RoomCodeInput

/** «Partecipa»: prima la partita (vicina, QR o codice), poi chi sei. */
@Composable
internal fun JoinScreen(form: JoinForm, vm: PlayerViewModel, onBack: () -> Unit) {
    val window = LocalWindow.current
    val gap = Arrangement.spacedBy(20.dp)
    val focus = LocalFocusManager.current
    val join = {
        focus.clearFocus()
        vm.join()
    }

    // Di traverso il codice da correggere e «Entra» non stanno insieme sullo schermo: l'avviso va accanto al codice.
    val notFound = form.error.takeIf { window.landscape && it == JoinError.NotFound }

    @Composable
    fun Enter() {
        if (notFound == null) form.error?.let { Notice(it.text) }
        IndButton(if (form.busy) "Entro…" else "Entra", join, Modifier.fillMaxWidth(), enabled = form.ready, large = true)
    }
    when {
        window.landscape -> IndScreen(onBack = onBack, maxWidth = 960.dp) {
            Title()
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(Ind.dims.gapLarge)) {
                Column(Modifier.weight(1f), gap) {
                    notFound?.let { Notice(it.text, Modifier.showOnArrival()) }
                    Game(form, vm)
                    // Accanto al codice già pronto si vede subito, anche col telefono di traverso.
                    if (form.given) Enter()
                }
                Column(Modifier.weight(1f), gap) {
                    Who(form, vm, join)
                    if (!form.given) Enter()
                }
            }
        }
        // «Entra» resta sempre a portata di pollice: con nome e codice già pronti è l'unico tocco che serve.
        window.form == FormFactor.Phone -> IndScreen(onBack = onBack, scroll = false) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp), gap) {
                Title()
                Game(form, vm)
                Who(form, vm, join)
            }
            Column(Modifier.padding(top = Ind.dims.gap), Arrangement.spacedBy(Ind.dims.gap)) { Enter() }
        }
        else -> IndScreen(onBack = onBack) {
            Column(verticalArrangement = gap) {
                Title()
                Game(form, vm)
                Who(form, vm, join)
                Enter()
            }
        }
    }
}

/** Porta in vista ciò che compare sopra il punto in cui si era arrivati scorrendo. */
@Composable
private fun Modifier.showOnArrival(): Modifier {
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(requester) {
        // La posizione si conosce solo dopo il primo fotogramma.
        withFrameNanos {}
        requester.bringIntoView()
    }
    return bringIntoViewRequester(requester)
}

@Composable
private fun Title() = IndText(
    "Partecipa",
    Ind.type.displayM,
    Modifier.fillMaxWidth().semantics { heading() },
    textAlign = TextAlign.Center,
)

@Composable
private fun Game(form: JoinForm, vm: PlayerViewModel) {
    if (form.given) {
        GivenCode(form.code, vm::changeCode)
        return
    }
    val focus = LocalFocusManager.current
    NearbyGames(vm::choose, Modifier.fillMaxWidth())
    ScanQrButton(vm::choose, Modifier.fillMaxWidth())
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        IndText("Codice della stanza", Ind.type.label)
        RoomCodeInput(
            form.code,
            vm::setCode,
            error = form.error == JoinError.NotFound,
            // Quattro lettere e la tastiera si toglie di mezzo.
            onComplete = { focus.clearFocus() },
        )
        IndText(
            "Lo trovi sullo schermo della partita.",
            Ind.type.answerArtist,
            color = Ind.colors.inkMuted,
            textAlign = TextAlign.Center,
        )
    }
}

/** Il codice c'è già: si controlla con un'occhiata e non si riscrive. */
@Composable
private fun GivenCode(code: String, onChange: () -> Unit) {
    val colors = Ind.colors
    val shape = RoundedCornerShape(Ind.dims.cardRadius)
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.acquaSoft, shape)
            .border(2.dp, colors.acqua, shape)
            .padding(start = 20.dp, top = 12.dp, end = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            IndText("Entri nella stanza", Ind.type.label, color = colors.inkMuted)
            IndText(
                code,
                Ind.type.displayM.copy(letterSpacing = .12f.em),
                // Letto lettera per lettera, come lo si confronta con la TV.
                Modifier.semantics { contentDescription = code.toList().joinToString(" ") },
                maxLines = 1,
            )
        }
        IndTextButton("Cambia", onChange)
    }
}

@Composable
private fun Who(form: JoinForm, vm: PlayerViewModel, onDone: () -> Unit) {
    val focus = LocalFocusManager.current
    IndTextField(
        form.name,
        vm::setName,
        "Il tuo nome",
        placeholder = "Come ti chiami?",
        maxLength = MAX_NAME,
        onImeAction = { if (form.ready) onDone() else focus.clearFocus() },
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        IndText("Avatar", Ind.type.label)
        AvatarPicker(form.avatar, vm::setAvatar)
    }
}
