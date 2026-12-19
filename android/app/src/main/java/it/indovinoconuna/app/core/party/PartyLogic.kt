package it.indovinoconuna.app.core.party

import it.indovinoconuna.app.core.catalog.CatalogErrorKind
import it.indovinoconuna.app.core.catalog.CatalogException
import it.indovinoconuna.app.core.model.Answer
import it.indovinoconuna.app.core.model.Player
import it.indovinoconuna.app.core.model.Rank
import it.indovinoconuna.app.core.model.Round
import it.indovinoconuna.app.core.model.Score
import it.indovinoconuna.app.core.model.ScreenPlayer
import it.indovinoconuna.app.core.model.Track
import it.indovinoconuna.app.core.rng.Rng
import it.indovinoconuna.app.core.rng.shuffle
import it.indovinoconuna.app.core.rng.systemRng
import it.indovinoconuna.app.core.text.baseTitle
import it.indovinoconuna.app.core.text.collapseSpaces
import it.indovinoconuna.app.core.text.jsTrim
import it.indovinoconuna.app.core.text.languageOf
import it.indovinoconuna.app.core.text.normalize
import it.indovinoconuna.app.core.text.primaryArtist
import java.security.SecureRandom
import java.util.Locale
import kotlin.math.abs

const val ROUND_MS = 30_000L
const val MAX_POINTS = 1000
const val MIN_POINTS = 100
const val STREAK_BONUS = 50
const val CODE_LENGTH = 4
const val MAX_NAME = 16

/** Niente 0/O e 1/I: i codici si leggono a voce e da lontano. */
const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

val ROUND_CHOICES: List<Int> = listOf(5, 10, 15, 30)
const val MIN_ROUNDS = 5

/** Con l'autoplay, secondi fra la rivelazione e la canzone successiva. */
const val AUTOPLAY_SECONDS = 5

/** Le regole del database non accettano stanze più lunghe. */
const val MAX_ROUNDS = 50
val AVATARS: List<String> =
    listOf("🎤", "🎸", "🥁", "🎹", "🎷", "🎺", "🎻", "🎧", "🪩", "🦄", "🐙", "🦊", "🐸", "🐼", "🍕", "🚀")

/** Secondi ascoltabili a ogni passo, come nel gioco classico. */
val STEPS: List<Int> = listOf(1, 2, 4, 8, 16, 30)

/** Punti per chi indovina al passo i: prima si indovina, più si guadagna. */
val STEP_POINTS: List<Int> = listOf(6, 5, 4, 3, 2, 1)

private val random = SecureRandom()

fun makeCode(): String {
    val bytes = ByteArray(CODE_LENGTH).also(random::nextBytes)
    return bytes.map { CODE_ALPHABET[(it.toInt() and 0xFF) % CODE_ALPHABET.length] }.joinToString("")
}

fun cleanCode(input: String): String =
    input.uppercase(Locale.ROOT).filter { it in CODE_ALPHABET }.take(CODE_LENGTH)

/** Niente caratteri di controllo o di formattazione invisibili nei nomi mostrati sulla TV. */
fun cleanName(input: String): String {
    val visible = StringBuilder(input.length)
    var i = 0
    while (i < input.length) {
        val cp = input.codePointAt(i)
        when (Character.getType(cp)) {
            Character.CONTROL.toInt(), Character.FORMAT.toInt() -> visible.append(' ')
            else -> visible.appendCodePoint(cp)
        }
        i += Character.charCount(cp)
    }
    val cut = visible.toString().collapseSpaces().jsTrim().take(MAX_NAME)
    // Il taglio conta unità UTF-16: non deve lasciare mezzo emoji in coda.
    return (if (cut.lastOrNull()?.isHighSurrogate() == true) cut.dropLast(1) else cut).jsTrim()
}

/** Più veloce rispondi, più punti fai; le serie di risposte giuste danno un bonus. */
fun points(elapsedMs: Long, streak: Int): Int {
    val t = (elapsedMs.toDouble() / ROUND_MS).coerceIn(0.0, 1.0)
    val bonus = (streak - 1).coerceIn(0, 4) * STREAK_BONUS
    return Math.round(MAX_POINTS - (MAX_POINTS - MIN_POINTS) * t).toInt() + bonus
}

fun scoreRound(
    previous: Map<String, Score>,
    uids: Collection<String>,
    answers: Map<String, Answer>,
    correct: Int,
    startedAt: Long,
): Map<String, Score> = (previous.keys + uids).associateWith { uid ->
    val prev = previous[uid] ?: Score()
    val answer = answers[uid]
    if (answer != null && answer.choice == correct) {
        val streak = prev.streak + 1
        val delta = points(answer.at - startedAt, streak)
        Score(prev.score + delta, delta, true, streak)
    } else {
        Score(prev.score)
    }
}

fun ranking(players: Map<String, Player>, scores: Map<String, Score>): List<Rank> {
    val rows = players.map { (uid, player) -> Rank(uid, player, scores[uid] ?: Score(), 0) }
        .sortedWith(compareByDescending<Rank> { it.score.score }.thenBy { it.player.joinedAt })
    return rows.map { row -> row.copy(position = rows.indexOfFirst { it.score.score == row.score.score } + 1) }
}

/** Al massimo 30 giocatori sullo Schermo. */
fun toScreenPlayers(rows: List<Rank>): List<ScreenPlayer> = rows.take(MAX_SCREEN_PLAYERS).map {
    ScreenPlayer(it.uid, it.player.name, it.player.avatar, it.score.score, it.score.delta, it.score.streak, it.position)
}

fun stepSeconds(step: Int): Int = STEPS[step.coerceIn(STEPS.indices)]

fun stepPoints(step: Int): Int = STEP_POINTS[step.coerceIn(STEP_POINTS.indices)]

fun trackLabel(track: Track): String = "${track.artist} – ${track.title}"

/** Chiave di una canzone: artista principale + titolo senza suffissi, normalizzati. */
fun songKey(track: Track): String = "${normalize(primaryArtist(track.artist))}|${normalize(baseTitle(track.title))}"

/** Stessa canzone anche se in edizioni diverse (album, remaster, …). */
fun sameSong(a: Track, b: Track): Boolean = a.id == b.id || songKey(a) == songKey(b)

/** Un brano con le sue chiavi già calcolate: sui box TV le regex su tutto il catalogo pesano. */
private class Song(val track: Track) {
    val artist by lazy(LazyThreadSafetyMode.NONE) { primaryArtist(track.artist) }
    val key by lazy(LazyThreadSafetyMode.NONE) { songKey(track) }
    val label by lazy(LazyThreadSafetyMode.NONE) { trackLabel(track) }

    fun same(other: Song) = track.id == other.track.id || key == other.key
}

/**
 * Costruisce i round: una canzone da indovinare e tre alternative plausibili.
 * Per rendere il gioco più difficile le alternative sono prima di tutto altri
 * titoli dello stesso artista, presi da tutto il catalogo: così bisogna
 * riconoscere il titolo giusto, non solo la voce. Se l'artista non ne ha
 * abbastanza si completano con artisti diversi e, se l'anno è noto, dello
 * stesso periodo. Finché bastano sono tutte nella lingua della canzone: un
 * titolo straniero fra tre italiani si troverebbe per esclusione. `extra`
 * allarga la scelta delle alternative oltre ai brani in gioco (es. tutto il
 * catalogo per un tema piccolo); `tags` dà i tag di un brano, se si conoscono.
 *
 * @throws CatalogException ([CatalogErrorKind.Empty]) se i brani non bastano.
 */
fun buildRounds(
    pools: List<List<Track>>,
    total: Int,
    rnd: Rng = systemRng,
    extra: List<Track> = emptyList(),
    tags: (Track) -> List<String> = { emptyList() },
): List<Round> {
    val songs = HashMap<Track, Song>()
    fun song(track: Track) = songs.getOrPut(track) { Song(track) }

    val usable = pools.filter { it.isNotEmpty() }.map { pool -> pool.map(::song) }
    val playable = usable.flatten()
    val inPlay = playable.toHashSet()
    val all = playable + extra.map(::song).filter { it !in inPlay }
    if (all.size < 4) throw CatalogException(CatalogErrorKind.Empty)
    val language = languageOf(all.map { it.track }, tags)

    val used = mutableListOf<Song>()
    fun fresh(list: List<Song>) = list.filter { t -> used.none { it.same(t) } }
    val rounds = mutableListOf<Round>()

    for (i in 0 until total) {
        val pool = if (usable.isEmpty()) emptyList() else usable[i % usable.size]
        val candidates = fresh(pool.take(25)).ifEmpty { fresh(playable) }
        if (candidates.isEmpty()) break
        val picked = candidates[(rnd() * candidates.size).toInt()]
        used += picked

        val chosen = mutableListOf(picked)
        // La lista si mescola anche quando le alternative sono già tre: il seme deve avanzare come sul sito.
        fun add(list: List<Song>) {
            for (t in shuffle(list, rnd)) {
                if (chosen.size >= 4) return
                if (chosen.none { it.same(t) || it.label == t.label }) chosen += t
            }
        }
        val inPool = pool.toHashSet()
        val others = all.filter { it !in inPool && it.artist != picked.artist }
        val year = picked.track.year
        val own = pool + all.filter { it.artist == picked.artist }
        val near = others.filter { t -> year != null && t.track.year != null && abs(t.track.year - year) <= 5 }
        val spoken = language(picked.track)
        fun alike(list: List<Song>) = list.filter { language(it.track) == spoken }
        add(alike(own))
        add(alike(near))
        add(alike(others))
        // Nella stessa lingua non ce n'è abbastanza: va bene qualunque brano.
        add(own)
        add(near)
        add(others)
        add(all)
        if (chosen.size < 4) break

        val options = shuffle(chosen, rnd)
        rounds += Round(picked.track, options.map { it.label }, options.indexOf(picked))
    }
    if (rounds.isEmpty()) throw CatalogException(CatalogErrorKind.Empty)
    return rounds
}
