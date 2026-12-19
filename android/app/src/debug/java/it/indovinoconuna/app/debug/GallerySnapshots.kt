package it.indovinoconuna.app.debug

import it.indovinoconuna.app.core.model.PartyMode
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Reveal
import it.indovinoconuna.app.core.model.ScreenAudio
import it.indovinoconuna.app.core.model.ScreenPlayer
import it.indovinoconuna.app.core.model.ScreenSnapshot
import it.indovinoconuna.app.core.party.AVATARS

/** Nomi e titoli lunghi apposta: sono quelli che mettono alla prova la pagina. */
private val names = listOf("Anna", "Massimiliano G.", "Squadra Blu", "Zoe", "I Tre Moschettie", "Luca", "Nonna Pina", "WWWWWWWWWWWWWWWW")

private val options = listOf(
    "Lucio Battisti – Il mio canto libero",
    "Adriano Celentano – Azzurro",
    "Francesco De Gregori – La donna cannone",
    "Elio e le Storie Tese – La terra dei cachi e altre storie dal festival",
)

internal fun galleryPages(count: Int): Map<String, ScreenSnapshot> {
    fun players(scale: Int) = List(count) { i ->
        ScreenPlayer(
            id = "p$i",
            name = if (i < names.size) names[i] else "${names[i % names.size].take(12)} ${i + 1}",
            avatar = AVATARS[i % AVATARS.size],
            score = (count - i) * scale,
            delta = if (i % 2 == 0) scale else 0,
            streak = if (i % 4 == 0) 3 else 0,
            position = i + 1,
        )
    }
    val online = ScreenSnapshot(
        mode = PartyMode.Online,
        phase = Phase.Lobby,
        round = 3,
        total = 10,
        players = players(950),
        screenAudio = false,
        code = "KWM8",
    )
    val offline = online.copy(mode = PartyMode.Offline, code = null, players = players(1))
    fun audio(limit: Int) = ScreenAudio("galleria", "https://audio-ssl.itunes.apple.com/nessuno.m4a", limit, playing = true)
    val reveal = Reveal(2, "La donna cannone", "Francesco De Gregori")
    return linkedMapOf(
        "lobby" to online,
        "lobby-offline" to offline,
        "question" to online.copy(phase = Phase.Question, options = options, answered = count / 2, audio = audio(30)),
        "question-offline" to offline.copy(phase = Phase.Question, step = 3, audio = audio(8)),
        "reveal" to online.copy(phase = Phase.Reveal, options = options, reveal = reveal),
        "reveal-offline" to offline.copy(phase = Phase.Reveal, reveal = reveal.copy(winner = "Massimiliano G.")),
        "final" to online.copy(phase = Phase.Final),
    )
}
