package it.indovinoconuna.app.party.host

import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Round
import it.indovinoconuna.app.core.model.Score
import it.indovinoconuna.app.core.party.CODE_LENGTH
import it.indovinoconuna.app.core.party.cleanCode
import it.indovinoconuna.app.core.storage.LocalStore
import it.indovinoconuna.app.core.storage.read
import kotlinx.serialization.Serializable

/** Stato della partita online: vive solo sul dispositivo dell'host (risposte esatte comprese). */
@Serializable
data class OnlineSave(
    val code: String,
    val total: Int,
    val rounds: List<Round> = emptyList(),
    val index: Int = 0,
    val phase: Phase = Phase.Lobby,
    val scores: Map<String, Score> = emptyMap(),
    /** true se anche l'host gioca da questo dispositivo. */
    val plays: Boolean = false,
    /** Tag scelti per la musica (almeno uno dei tag); vuoto = tutto il catalogo. */
    val tags: List<String> = emptyList(),
    /**
     * Risposta dell'host nel round in corso. È salvata perché all'host le regole del database
     * lascerebbero cambiare risposta: dopo un riavvio dev'essere l'app a ricordarsela.
     */
    val choice: Int? = null,
    /** Dopo la rivelazione si va avanti da soli. */
    val autoplay: Boolean = false,
) {
    val round: Round? get() = rounds.getOrNull(index)
    val roundId: String get() = "r$index"
    val hasNext: Boolean get() = index + 1 < rounds.size
}

@Serializable
data class OfflinePlayer(val id: String, val name: String, val avatar: String, val score: Int = 0, val delta: Int = 0)

/** Partita «in presenza»: tutto resta su questo dispositivo, il presentatore assegna i punti. */
@Serializable
data class OfflineSave(
    val total: Int,
    val rounds: List<Round> = emptyList(),
    val index: Int = 0,
    val phase: Phase = Phase.Lobby,
    /** Quanti secondi di brano sono sbloccati (indice in STEPS). */
    val step: Int = 0,
    val players: List<OfflinePlayer> = emptyList(),
    /** Chi ha indovinato il round appena rivelato. */
    val winner: String? = null,
    /** Codice della stanza, solo se è stato collegato uno Schermo. */
    val code: String? = null,
    val tags: List<String> = emptyList(),
) {
    val round: Round? get() = rounds.getOrNull(index)
    val hasNext: Boolean get() = index + 1 < rounds.size
}

internal const val ONLINE_KEY = "icu:host:v1"
internal const val OFFLINE_KEY = "icu:presenter:v1"
internal const val AUTOPLAY_KEY = "icu:autoplay"
internal const val SCREEN_AUDIO_KEY = "icu:screen-audio"

private fun playable(phase: Phase, round: Round?) =
    (phase != Phase.Question && phase != Phase.Reveal) || round?.let { it.options.size == 4 && it.correct in 0..3 } == true

/** Un salvataggio incoerente vale come assente: meglio ricominciare che restare su una schermata vuota. */
internal fun LocalStore.onlineSave(): OnlineSave? = read<OnlineSave>(ONLINE_KEY)
    ?.takeIf { it.code.length == CODE_LENGTH && cleanCode(it.code) == it.code && playable(it.phase, it.round) }

internal fun LocalStore.offlineSave(): OfflineSave? = read<OfflineSave>(OFFLINE_KEY)
    ?.takeIf { playable(it.phase, it.round) }
