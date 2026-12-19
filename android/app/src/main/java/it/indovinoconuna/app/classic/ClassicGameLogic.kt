package it.indovinoconuna.app.classic

import it.indovinoconuna.app.core.model.Track
import it.indovinoconuna.app.core.storage.LocalStore
import it.indovinoconuna.app.core.storage.read
import it.indovinoconuna.app.core.storage.write
import kotlin.math.roundToInt
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Secondi di brano ascoltabili a ogni tentativo. */
internal val BREAKS = listOf(1, 2, 4, 8, 16, 30)
internal val MAX_GUESSES = BREAKS.size
internal val SONG_LENGTH = BREAKS.last()

/** Quanti brani ascoltati di recente evitare nelle partite successive. */
internal const val RECENT_MAX = 50

@Serializable
internal sealed interface Guess {
    @Serializable
    @SerialName("skip")
    data object Skip : Guess

    @Serializable
    @SerialName("wrong")
    data class Wrong(val label: String) : Guess

    @Serializable
    @SerialName("correct")
    data class Correct(val label: String) : Guess
}

/** La canzone è salvata con la partita: riaprendo l'app si ritrova sempre la stessa. */
@Serializable
internal data class Game(val track: Track, val guesses: List<Guess> = emptyList()) {
    /** Indice del tentativo vincente, -1 se (ancora) non indovinata. */
    val wonAt: Int get() = guesses.indexOfFirst { it is Guess.Correct }
    val won: Boolean get() = wonAt >= 0
    val finished: Boolean get() = won || guesses.size >= MAX_GUESSES
    val step: Int get() = guesses.size.coerceAtMost(MAX_GUESSES - 1)

    /** Secondi ascoltabili adesso: a partita finita tutta l'anteprima. */
    val limit: Int get() = if (finished) SONG_LENGTH else BREAKS[step]
}

@Serializable
internal data class ClassicStats(
    /** wins[i] = vittorie al tentativo i+1. */
    val wins: List<Int> = List(MAX_GUESSES) { 0 },
    val fails: Int = 0,
) {
    val won: Int get() = wins.sum()
    val played: Int get() = won + fails
    val winRate: Int get() = if (played == 0) 0 else (won * 100f / played).roundToInt()
}

internal fun addGuess(game: Game, guess: Guess): Game =
    if (game.finished) game else game.copy(guesses = game.guesses + guess)

internal fun recordResult(stats: ClassicStats, game: Game): ClassicStats =
    if (!game.won) {
        stats.copy(fails = stats.fails + 1)
    } else {
        stats.copy(wins = stats.wins.mapIndexed { i, n -> if (i == game.wonAt) n + 1 else n })
    }

/** Gli errori non costano nulla, i salti sì: meno quanto più tardi si salta. */
internal fun score(game: Game): Int {
    if (!game.won) return 0
    return 100 - game.guesses.withIndex().filter { it.value == Guess.Skip }.sumOf { (MAX_GUESSES - it.index) * 2 }
}

internal fun shareText(game: Game, siteUrl: String): String {
    val points = score(game)
    val speaker = when {
        points == 100 -> "🔊"
        points == 0 -> "🔇"
        points < 50 -> "🔈"
        else -> "🔉"
    }
    val boxes = List(MAX_GUESSES) { i ->
        when (game.guesses.getOrNull(i)) {
            null -> "⬜"
            Guess.Skip -> "⬛️"
            is Guess.Correct -> "🟩"
            is Guess.Wrong -> "🟥"
        }
    }.joinToString("")
    return "$speaker$boxes\n#LIndovinoConUnaGame\n\nGioca su: $siteUrl"
}

private val WIN_MESSAGES = listOf(
    "Qualcuno ha detto orecchio assoluto?",
    "Wow! Congratulazioni per averla riconosciuta così presto.",
    "Ooooh, sei stato velocissimo!",
    "Ottimo, sei un vero asso delle hit!",
    "E anche questa ce la siamo portata a casa!",
    "Per un pelo… La prossima andrà sicuramente meglio.",
)

internal fun resultMessage(game: Game): String =
    WIN_MESSAGES.getOrNull(game.wonAt) ?: "Non ti preoccupare, chiedi ai tuoi amici, magari loro la sanno!"

internal fun clockText(seconds: Int): String = "00:" + seconds.toString().padStart(2, '0')

// ---- Salvataggi ------------------------------------------------------------

internal const val GAME_KEY = "icu:game:v3"
internal const val STATS_KEY = "icu:stats:v3"
internal const val RECENT_KEY = "icu:recent:v1"
internal const val PLAYED_KEY = "icu:played"

internal fun LocalStore.classicGame(): Game? = read<Game>(GAME_KEY)?.takeIf { it.guesses.size <= MAX_GUESSES }

internal fun LocalStore.classicStats(): ClassicStats =
    read<ClassicStats>(STATS_KEY)?.takeIf { s -> s.wins.size == MAX_GUESSES && s.fails >= 0 && s.wins.all { it >= 0 } } ?: ClassicStats()

internal fun LocalStore.recentTracks(): List<Long> = read<List<Long>>(RECENT_KEY).orEmpty()

internal fun LocalStore.rememberTrack(id: Long) =
    write(RECENT_KEY, (listOf(id) + recentTracks().filter { it != id }).take(RECENT_MAX))
