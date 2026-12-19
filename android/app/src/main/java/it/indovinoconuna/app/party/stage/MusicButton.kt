package it.indovinoconuna.app.party.stage

import androidx.compose.runtime.Composable
import it.indovinoconuna.app.core.audio.MusicSwitch
import it.indovinoconuna.app.ui.Ind
import it.indovinoconuna.app.ui.IndIconButton
import it.indovinoconuna.app.ui.IndIcons
import it.indovinoconuna.app.ui.LocalWindow

/** Accende e spegne la musica di sottofondo. Sulla TV non c'è: lì basta il tasto play/pausa del telecomando. */
@Composable
internal fun MusicButton(music: MusicSwitch) {
    if (LocalWindow.current.isTv || !music.available) return
    IndIconButton(
        if (music.on) IndIcons.Note else IndIcons.NoteOff,
        if (music.on) "Spegni la musica di sottofondo" else "Accendi la musica di sottofondo",
        music.toggle,
        tint = if (music.on) Ind.colors.acqua else Ind.colors.inkMuted,
    )
}
