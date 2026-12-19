package it.indovinoconuna.app.core.rooms

import it.indovinoconuna.app.core.model.Answer
import it.indovinoconuna.app.core.model.Loaded
import it.indovinoconuna.app.core.model.Player
import it.indovinoconuna.app.core.model.Reveal
import it.indovinoconuna.app.core.model.RoomState
import it.indovinoconuna.app.core.model.Score
import it.indovinoconuna.app.core.model.ScreenSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/** «Non sei il proprietario» e «non riesco a saperlo» sono diversi: solo il primo cancella il salvataggio. */
enum class HostCheck { Owner, NotOwner, Unreachable }

enum class RoomErrorKind {
    NotConfigured,
    Timeout,
    Denied,
    Unavailable,

    /** Scrittura in coda annullata da un'altra operazione scaduta. */
    Canceled,
}

/** L'unica eccezione lanciata da [RoomRepository] (oltre alla cancellazione della coroutine). */
class RoomException(val kind: RoomErrorKind, cause: Throwable? = null) : Exception(kind.name, cause)

/**
 * Le stanze del Party sul Realtime Database.
 *
 * Senza rete le scritture restano in coda e **non si completano**: chi le chiama le lancia in una
 * coroutine (di solito nell'appScope) e non aspetta mai il loro esito per cambiare fase. Si completano
 * con [RoomException] se le regole le rifiutano. Fanno eccezione [createRoom] e [joinRoom], che dopo
 * 10 secondi rinunciano e annullano la scrittura. Anche letture singole e accesso durano al massimo 10 secondi.
 */
interface RoomRepository {
    /** false = senza Firebase resta disponibile la sola modalità «in presenza». */
    val configured: Boolean

    /** Collegamento col server (.info/connected). */
    val connected: Flow<Boolean>

    /** Ora del server in ms. Scorre regolare anche se il dispositivo corregge il suo orologio. */
    fun serverNow(): Long

    /** Accesso anonimo: restituisce l'uid di questo dispositivo. */
    suspend fun signIn(): String

    suspend fun createRoom(uid: String, total: Int): String

    /** Non lancia mai [RoomException]. */
    suspend fun checkHost(code: String, uid: String): HostCheck
    suspend fun startQuestion(code: String, round: Int, total: Int, options: List<String>)
    suspend fun publishReveal(
        code: String,
        round: Int,
        total: Int,
        options: List<String>,
        reveal: Reveal,
        scores: Map<String, Score>,
    )

    suspend fun publishFinal(code: String, round: Int, total: Int)

    /** Riporta la stanza in sala d'attesa azzerando punteggi e risposte. */
    suspend fun resetRoom(code: String, total: Int)
    suspend fun kickPlayer(code: String, uid: String)

    /** Istantanea (JSON) di ciò che deve mostrare lo Schermo collegato tramite codice. */
    suspend fun publishScreen(code: String, json: String)
    suspend fun closeRoom(code: String)

    suspend fun roomExists(code: String): Boolean

    /** Come sul sito, false anche quando non si riesce a saperlo. */
    suspend fun hasJoined(code: String, uid: String): Boolean
    suspend fun joinRoom(code: String, uid: String, name: String, avatar: String)
    suspend fun leaveRoom(code: String, uid: String)

    /** Le regole accettano una sola risposta per round, con l'orario del server. */
    suspend fun sendAnswer(code: String, roundId: String, uid: String, choice: Int)

    // Valori in tempo reale: il primo arriva quando è caricato; un ascolto rifiutato vale come nodo assente.
    fun host(code: String): Flow<String?>
    fun state(code: String): Flow<RoomState?>
    fun player(code: String, uid: String): Flow<Player?>
    fun players(code: String): Flow<Map<String, Player>>
    fun scores(code: String): Flow<Map<String, Score>>
    fun answers(code: String, roundId: String): Flow<Map<String, Answer>>
    fun answer(code: String, roundId: String, uid: String): Flow<Answer?>
    fun screen(code: String): Flow<ScreenSnapshot?>
}

/** Ripete [write] quando viene annullata solo perché era in coda insieme a un'altra. */
internal suspend fun untilSent(write: suspend () -> Unit) {
    while (true) {
        try {
            return write()
        } catch (e: RoomException) {
            if (e.kind != RoomErrorKind.Canceled) throw e
        }
    }
}

/** Comincia con [Loaded.Loading], poi ogni valore. */
fun <T> Flow<T>.asLoaded(): Flow<Loaded<T>> = map<T, Loaded<T>> { Loaded.Value(it) }.onStart { emit(Loaded.Loading) }
