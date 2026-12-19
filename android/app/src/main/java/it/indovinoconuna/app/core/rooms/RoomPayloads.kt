package it.indovinoconuna.app.core.rooms

import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Reveal
import it.indovinoconuna.app.core.model.Score
import it.indovinoconuna.app.core.net.ruleSafeArtwork
import it.indovinoconuna.app.core.party.MAX_OPTION
import it.indovinoconuna.app.core.party.MAX_TITLE
import it.indovinoconuna.app.core.party.ROUND_MS

/*
 * Ciò che si scrive nel database, con mappe esplicite: le regole rifiutano ogni chiave
 * in più, quindi niente classi convertite in automatico. Il segnaposto dell'orario del
 * server arriva da fuori, così i contenuti si possono provare senza Firebase.
 */

internal fun roundId(round: Int) = "r$round"

internal fun roomPayload(uid: String, total: Int, serverTime: Any): Map<String, Any> = mapOf(
    "meta" to mapOf("host" to uid, "createdAt" to serverTime),
    "state" to lobbyPayload(total),
)

internal fun lobbyPayload(total: Int): Map<String, Any> =
    mapOf("phase" to Phase.Lobby.wire, "round" to 0, "total" to total)

internal fun questionPayload(round: Int, total: Int, options: List<String>, serverTime: Any): Map<String, Any> = mapOf(
    "phase" to Phase.Question.wire,
    "round" to round,
    "roundId" to roundId(round),
    "total" to total,
    "options" to options.map { it.take(MAX_OPTION) },
    "startedAt" to serverTime,
    "durationMs" to ROUND_MS,
)

/** Stato e punteggi cambiano insieme, in un solo aggiornamento della stanza. */
internal fun revealPayload(
    round: Int,
    total: Int,
    options: List<String>,
    reveal: Reveal,
    scores: Map<String, Score>,
): Map<String, Any> = mapOf(
    "state" to mapOf(
        "phase" to Phase.Reveal.wire,
        "round" to round,
        "roundId" to roundId(round),
        "total" to total,
        "options" to options.map { it.take(MAX_OPTION) },
        "reveal" to buildMap {
            put("correct", reveal.correct)
            put("title", reveal.title.take(MAX_TITLE))
            put("artist", reveal.artist.take(MAX_TITLE))
            // Una copertina non conforme farebbe rifiutare tutto l'aggiornamento: meglio senza.
            ruleSafeArtwork(reveal.artwork)?.let { put("artwork", it) }
        },
    ),
    "scores" to scores.mapValues { (_, s) ->
        mapOf("score" to s.score, "delta" to s.delta, "correct" to s.correct, "streak" to s.streak)
    },
)

internal fun finalPayload(round: Int, total: Int): Map<String, Any> =
    mapOf("phase" to Phase.Final.wire, "round" to round, "total" to total)

internal fun resetPayload(total: Int): Map<String, Any?> =
    mapOf("state" to lobbyPayload(total), "scores" to null, "answers" to null)

internal fun kickPayload(uid: String): Map<String, Any?> = mapOf("players/$uid" to null, "scores/$uid" to null)

internal fun playerPayload(name: String, avatar: String, serverTime: Any): Map<String, Any> =
    mapOf("name" to name, "avatar" to avatar, "joinedAt" to serverTime)

internal fun answerPayload(choice: Int, serverTime: Any): Map<String, Any> = mapOf("choice" to choice, "at" to serverTime)
