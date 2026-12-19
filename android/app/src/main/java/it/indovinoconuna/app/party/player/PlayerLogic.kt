package it.indovinoconuna.app.party.player

import it.indovinoconuna.app.core.model.Answer
import it.indovinoconuna.app.core.model.Loaded
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Player
import it.indovinoconuna.app.core.model.Rank
import it.indovinoconuna.app.core.model.Reveal
import it.indovinoconuna.app.core.model.RoomState
import it.indovinoconuna.app.core.party.CODE_LENGTH
import it.indovinoconuna.app.core.party.ROUND_MS
import it.indovinoconuna.app.core.party.cleanName
import kotlinx.serialization.Serializable

internal const val SESSION_KEY = "icu:player:v1"

/** Con [code] vuoto restano solo nome e avatar, pronti per la prossima partita. */
@Serializable
internal data class PlayerSession(val code: String, val name: String, val avatar: String)

internal enum class JoinError(val text: String) {
    NotFound("Stanza non trovata: controlla il codice sullo schermo."),
    Offline("Non riesco a collegarmi al server di gioco. Controlla la connessione e riprova."),
    Refused("Non riesco a entrare nella stanza. Riprova."),
}

internal data class JoinForm(
    val code: String,
    /** Il codice è arrivato da un link, da un QR o da una partita vicina: si mostra e basta. */
    val given: Boolean,
    val name: String,
    val avatar: String,
    val busy: Boolean = false,
    val error: JoinError? = null,
) {
    val ready: Boolean get() = !busy && code.length == CODE_LENGTH && cleanName(name).isNotEmpty()
}

internal sealed interface PlayerUi {
    /** Si controlla se la partita lasciata a metà c'è ancora. */
    data object Connecting : PlayerUi

    /** C'è una partita da riprendere, ma il server non risponde. */
    data object Unreachable : PlayerUi
    data class Join(val form: JoinForm) : PlayerUi
    data class Playing(val session: PlayerSession, val view: RoomView, val rank: Rank? = null) : PlayerUi
}

internal enum class Outcome { Correct, Wrong, Missed }

/** Ciò che vede il giocatore dentro la stanza. */
internal sealed interface RoomView {
    data object Loading : RoomView
    data object Closed : RoomView

    /** Rimosso dalla Regia. */
    data object Kicked : RoomView
    data object Lobby : RoomView
    data class Question(
        val roundId: String,
        val round: Int,
        val total: Int,
        val options: List<String>,
        val startedAt: Long?,
        val durationMs: Long,
        /** La risposta già data; null = si può ancora scegliere. */
        val picked: Int?,
    ) : RoomView

    data class Result(val outcome: Outcome, val reveal: Reveal) : RoomView
    data object Final : RoomView
    data object Waiting : RoomView
}

/** Finché la stanza esiste e ci si è dentro c'è qualcosa da perdere uscendo. */
internal val RoomView.joined: Boolean
    get() = this != RoomView.Loading && this != RoomView.Closed && this != RoomView.Kicked

/** Risposta appena toccata. L'orario d'inizio distingue il round dallo stesso round della rivincita. */
internal data class Sent(val roundId: String, val startedAt: Long?, val choice: Int) {
    fun fits(state: RoomState?): Boolean =
        state?.phase == Phase.Question && state.roundId == roundId && state.startedAt == startedAt
}

/** La risposta che il server ha per [roundId]. */
internal data class ServerAnswer(val roundId: String, val answer: Loaded<Answer?>)

private fun <T> Loaded<T>.orNull(): T? = (this as? Loaded.Value)?.value

internal fun roomView(
    host: Loaded<String?>,
    state: Loaded<RoomState?>,
    me: Loaded<Player?>,
    answer: ServerAnswer?,
    sent: Sent?,
): RoomView {
    if (host == Loaded.Loading || state == Loaded.Loading || me == Loaded.Loading) return RoomView.Loading
    val now = state.orNull()
    if (host.orNull() == null || now == null) return RoomView.Closed
    if (me.orNull() == null) return RoomView.Kicked
    val options = now.options
    val roundId = now.roundId
    val reveal = now.reveal
    // Può essere ancora quella del round prima: i due ascolti non arrivano insieme.
    val known: Loaded<Answer?> = answer?.takeIf { it.roundId == roundId }?.answer ?: Loaded.Loading
    return when {
        now.phase == Phase.Lobby -> RoomView.Lobby
        now.phase == Phase.Final -> RoomView.Final
        now.phase == Phase.Question && options != null && roundId != null -> RoomView.Question(
            roundId,
            now.round,
            now.total,
            options,
            now.startedAt,
            now.durationMs ?: ROUND_MS,
            known.orNull()?.choice ?: sent?.takeIf { it.fits(now) }?.choice,
        )
        // Solo la risposta accettata dal server fa punti: prima di conoscerla non si dà un esito.
        now.phase == Phase.Reveal && reveal != null && roundId != null ->
            if (known == Loaded.Loading) RoomView.Loading else RoomView.Result(outcome(known.orNull(), reveal), reveal)
        else -> RoomView.Waiting
    }
}

private fun outcome(answer: Answer?, reveal: Reveal): Outcome = when (answer?.choice) {
    null -> Outcome.Missed
    reveal.correct -> Outcome.Correct
    else -> Outcome.Wrong
}

/** Tempo che resta, da 1 a 0. */
internal fun timeLeft(question: RoomView.Question, now: Long): Float {
    val started = question.startedAt ?: return 1f
    return (1 - (now - started).toFloat() / question.durationMs).coerceIn(0f, 1f)
}
