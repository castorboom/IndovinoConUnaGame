package it.indovinoconuna.app.party.host

import it.indovinoconuna.app.core.model.PartyMode
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Reveal
import it.indovinoconuna.app.core.model.ScreenAudio
import it.indovinoconuna.app.core.model.ScreenPlayer
import it.indovinoconuna.app.core.model.ScreenSnapshot
import it.indovinoconuna.app.core.party.AVATARS
import it.indovinoconuna.app.core.party.STEPS
import it.indovinoconuna.app.core.party.stepPoints
import java.util.UUID

internal const val MAX_OFFLINE_PLAYERS = 12

/** Avatar diversi finché ce ne sono di liberi. */
internal fun newOfflinePlayer(name: String, taken: List<OfflinePlayer>): OfflinePlayer {
    val free = AVATARS.filter { avatar -> taken.none { it.avatar == avatar } }
    return OfflinePlayer(UUID.randomUUID().toString(), name, free.ifEmpty { AVATARS }.random())
}

internal fun offlineRanking(players: List<OfflinePlayer>): List<ScreenPlayer> {
    val sorted = players.sortedByDescending { it.score }
    return sorted.map { p ->
        ScreenPlayer(p.id, p.name, p.avatar, p.score, p.delta, position = sorted.indexOfFirst { it.score == p.score } + 1)
    }
}

private fun List<OfflinePlayer>.reset() = map { it.copy(score = 0, delta = 0) }

internal fun OfflineSave.started() =
    copy(index = 0, step = 0, phase = Phase.Question, winner = null, players = players.reset())

internal val OfflineSave.lastStep: Boolean get() = step >= STEPS.lastIndex

/** [winnerId] null = nessuno ha indovinato. */
internal fun OfflineSave.revealed(winnerId: String?): OfflineSave {
    val gain = stepPoints(step)
    return copy(
        phase = Phase.Reveal,
        winner = winnerId,
        players = players.map { if (it.id == winnerId) it.copy(score = it.score + gain, delta = gain) else it.copy(delta = 0) },
    )
}

internal fun OfflineSave.advanced() =
    if (hasNext) copy(index = index + 1, step = 0, phase = Phase.Question, winner = null) else copy(phase = Phase.Final)

/** Correzione a mano del presentatore: mai sotto zero. */
internal fun OfflineSave.adjusted(id: String, by: Int) =
    copy(players = players.map { if (it.id == id) it.copy(score = (it.score + by).coerceAtLeast(0)) else it })

/** Stessi giocatori, punteggi azzerati, canzoni nuove. */
internal fun OfflineSave.rematch(total: Int, tags: List<String>) = copy(
    rounds = emptyList(),
    total = total,
    index = 0,
    step = 0,
    phase = Phase.Lobby,
    winner = null,
    tags = tags,
    players = players.reset(),
)

/** La canzone compare solo dalla rivelazione in poi: prima lo Schermo non deve conoscerla. */
internal fun offlineSnapshot(save: OfflineSave, audio: ScreenAudio?, screenAudio: Boolean) = ScreenSnapshot(
    mode = PartyMode.Offline,
    phase = save.phase,
    round = save.index,
    total = save.total,
    players = offlineRanking(save.players),
    screenAudio = screenAudio,
    code = save.code,
    step = save.step,
    reveal = save.round?.track?.takeIf { save.phase == Phase.Reveal }?.let { track ->
        val winner = save.players.firstOrNull { it.id == save.winner }?.name
        Reveal(0, track.title, track.artist, track.artwork.ifEmpty { null }, winner)
    },
    audio = audio,
)
