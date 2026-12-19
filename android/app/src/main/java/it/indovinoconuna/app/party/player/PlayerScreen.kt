package it.indovinoconuna.app.party.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import it.indovinoconuna.app.nav.AppNavigator
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndButton
import it.indovinoconuna.app.ui.IndScreen
import it.indovinoconuna.app.ui.IndText
import it.indovinoconuna.app.ui.initialFocus

@Composable
fun PlayerScreen(initialCode: String, nav: AppNavigator) {
    IndScreen(onBack = nav::back) {
        IndText("Questa parte arriverà con un prossimo aggiornamento.", Ind.type.body)
        IndButton("Torna all'inizio", nav::home, Modifier.initialFocus(Unit))
    }
}
