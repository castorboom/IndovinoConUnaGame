package it.indovinoconuna.app.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val previewUrl: String,
    val artwork: String = "",
    val url: String = "",
    /** Anno di uscita, quando il catalogo pubblicato lo conosce. */
    val year: Int? = null,
)

@Serializable
data class PublishedTrack(
    val track: Track,
    /** Chiave dell'artista nel backoffice (es. "vasco-rossi"). */
    val artistId: String,
    /** Posizione nella popolarità dell'artista: 0 = più popolare. */
    val rank: Int,
    val tags: List<String> = emptyList(),
)

@Serializable
data class PublishedArtist(val id: String, val name: String)

@Serializable
data class PublishedCatalog(val version: Long, val artists: List<PublishedArtist>, val tracks: List<PublishedTrack>)

enum class Phase(val wire: String) {
    Lobby("lobby"),
    Question("question"),
    Reveal("reveal"),
    Final("final");

    companion object {
        fun of(wire: String?): Phase? = entries.firstOrNull { it.wire == wire }
    }
}

enum class PartyMode(val wire: String) {
    Online("online"),
    Offline("offline"),
}

data class Reveal(
    val correct: Int,
    val title: String,
    val artist: String,
    val artwork: String? = null,
    /** Solo nelle istantanee «in presenza»: chi ha indovinato. */
    val winner: String? = null,
)

/** Stato pubblico della stanza: è tutto ciò che i giocatori possono vedere. */
data class RoomState(
    val phase: Phase,
    val round: Int,
    val total: Int,
    val roundId: String? = null,
    val options: List<String>? = null,
    val startedAt: Long? = null,
    val durationMs: Long? = null,
    val reveal: Reveal? = null,
)

data class Player(val name: String, val avatar: String, val joinedAt: Long)

@Serializable
data class Score(val score: Int = 0, val delta: Int = 0, val correct: Boolean = false, val streak: Int = 0)

data class Answer(val choice: Int, val at: Long)

@Serializable
data class Round(val track: Track, val options: List<String>, val correct: Int)

data class Rank(val uid: String, val player: Player, val score: Score, val position: Int)

data class ScreenPlayer(
    val id: String,
    val name: String,
    val avatar: String,
    val score: Int,
    val delta: Int = 0,
    val streak: Int = 0,
    val position: Int,
)

data class ScreenAudio(
    /** Cambia a ogni nuovo ascolto. */
    val id: String,
    val src: String,
    /** Secondi da riprodurre. */
    val limit: Int,
    val playing: Boolean,
)

/**
 * Tutto ciò che lo Schermo deve mostrare. Lo produce la Regia:
 * mai la risposta esatta prima della rivelazione.
 */
data class ScreenSnapshot(
    val mode: PartyMode,
    val phase: Phase,
    val round: Int,
    val total: Int,
    val players: List<ScreenPlayer>,
    /** true = l'audio deve uscire dallo Schermo (e non dal dispositivo della Regia). */
    val screenAudio: Boolean,
    val code: String? = null,
    val options: List<String>? = null,
    val answered: Int? = null,
    val step: Int? = null,
    val reveal: Reveal? = null,
    val audio: ScreenAudio? = null,
)

/** Distingue «non ancora caricato» da «caricato e assente» (null). */
sealed interface Loaded<out T> {
    data object Loading : Loaded<Nothing>
    data class Value<T>(val value: T) : Loaded<T>
}
