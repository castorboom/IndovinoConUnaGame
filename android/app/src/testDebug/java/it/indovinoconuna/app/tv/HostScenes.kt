package it.indovinoconuna.app.tv

import it.indovinoconuna.app.core.catalog.GameTag
import it.indovinoconuna.app.core.catalog.TagIndex
import it.indovinoconuna.app.core.model.Answer
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Player
import it.indovinoconuna.app.core.model.RoomState
import it.indovinoconuna.app.core.model.Round
import it.indovinoconuna.app.core.model.Score
import it.indovinoconuna.app.core.model.Track
import it.indovinoconuna.app.core.party.AVATARS
import it.indovinoconuna.app.core.party.encodeSnapshot
import it.indovinoconuna.app.core.storage.write
import it.indovinoconuna.app.debug.galleryPages
import it.indovinoconuna.app.party.host.OFFLINE_KEY
import it.indovinoconuna.app.party.host.ONLINE_KEY
import it.indovinoconuna.app.party.host.OfflinePlayer
import it.indovinoconuna.app.party.host.OfflineSave
import it.indovinoconuna.app.party.host.OnlineSave
import it.indovinoconuna.app.testing.FakeGraph

private const val COVER = "https://is1-ssl.mzstatic.com/image/thumb/prova"

private val names = listOf(
    "Anna", "Massimiliano G.", "Squadra Blu", "Zoe", "I Tre Moschettie", "Luca", "Nonna Pina", "WWWWWWWWWWWWWWWW",
    "Gli Stonati", "Elena", "Zio Franco", "Tavolo Sei",
)

private val songs = listOf(
    "Elio e le Storie Tese" to "La terra dei cachi e altre storie dal festival",
    "Francesco De Gregori" to "La donna cannone",
    "Adriano Celentano" to "Azzurro",
    "Lucio Battisti" to "Il mio canto libero",
    "Antonello Venditti" to "Notte prima degli esami (versione dell'anniversario)",
)

/** Titoli veri e lunghi: sono quelli che mettono alla prova la pagina. */
val sceneRounds: List<Round> = songs.mapIndexed { i, (artist, title) ->
    val track = Track(i + 1L, title, artist, "https://audio-ssl.itunes.apple.com/$i.m4a", "$COVER$i/100x100bb.jpg")
    val options = List(4) { k -> songs[(i + k) % songs.size].let { "${it.first} – ${it.second}" } }
    Round(track, options, 0)
}

val sceneTags: TagIndex = listOf(
    "anni 60", "anni 70", "anni 80", "anni 90", "anni 2000", "cantautori", "sanremo", "rock", "estate", "rap", "indie",
    "colonne sonore", "dance", "disney in italiano", "napoletane", "sigle tv", "zecchino d'oro", "duetti",
).let { all ->
    TagIndex(all.mapIndexed { i, name -> GameTag(name, 7 + i * 9, 1960 + i, 1969 + i, List(4) { "$COVER$i$it/100x100bb.jpg" }) }, 640, List(4) { "$COVER$it/100x100bb.jpg" }) { chosen ->
        chosen.size * 7
    }
}

fun FakeGraph.online(phase: Phase, players: Int, plays: Boolean = false, index: Int = 0, code: String = "KWM8") {
    val uids = List(players) { if (it == 0 && plays) "io" else "p$it" }
    val save = OnlineSave(
        code,
        sceneRounds.size,
        sceneRounds,
        index,
        phase,
        uids.mapIndexed { i, uid -> uid to Score((players - i) * 950, if (i % 2 == 0) 950 else 0, i % 2 == 0, if (i % 4 == 0) 3 else 0) }.toMap(),
        plays,
    )
    store.write(ONLINE_KEY, save)
    catalog.rounds = sceneRounds
    rooms.update(code) { room ->
        room.copy(
            host = "io",
            state = RoomState(phase, index, sceneRounds.size, "r$index", sceneRounds[index].options, now() - 8_000, 30_000),
            players = uids.mapIndexed { i, uid -> uid to Player(sceneName(i), AVATARS[i % AVATARS.size], i.toLong()) }.toMap(),
            answers = mapOf("r$index" to mapOf("p1" to Answer(0, now()))),
        )
    }
}

/** Una stanza altrui già in corso, vista da uno Schermo da cui esce l'audio. */
fun FakeGraph.receiver(phase: Phase, code: String = "KWM8") = rooms.update(code) {
    val page = when (phase) {
        Phase.Lobby -> "lobby"
        Phase.Question -> "question"
        Phase.Reveal -> "reveal"
        else -> "final"
    }
    it.copy(host = "regia", screen = encodeSnapshot(galleryPages(8).getValue(page).copy(screenAudio = true, code = code)))
}

fun sceneName(i: Int): String = if (i < names.size) names[i] else "${names[i % names.size].take(12)} ${i + 1}"

fun scenePlayers(count: Int): List<OfflinePlayer> =
    List(count) { OfflinePlayer("p$it", sceneName(it), AVATARS[it % AVATARS.size], score = count - it, delta = 0) }

fun FakeGraph.offline(phase: Phase, players: Int, step: Int = 2, code: String? = null) {
    catalog.rounds = sceneRounds
    store.write(
        OFFLINE_KEY,
        OfflineSave(sceneRounds.size, sceneRounds, 0, phase, step, scenePlayers(players), "p1".takeIf { phase == Phase.Reveal }, code),
    )
}
