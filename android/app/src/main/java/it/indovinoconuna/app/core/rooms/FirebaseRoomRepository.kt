package it.indovinoconuna.app.core.rooms

import android.content.Context
import android.os.SystemClock
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import it.indovinoconuna.app.core.model.Answer
import it.indovinoconuna.app.core.model.Player
import it.indovinoconuna.app.core.model.Reveal
import it.indovinoconuna.app.core.model.RoomState
import it.indovinoconuna.app.core.model.Score
import it.indovinoconuna.app.core.model.ScreenSnapshot
import it.indovinoconuna.app.core.party.makeCode
import it.indovinoconuna.app.core.party.parseAnswer
import it.indovinoconuna.app.core.party.parseAnswers
import it.indovinoconuna.app.core.party.parsePlayer
import it.indovinoconuna.app.core.party.parsePlayers
import it.indovinoconuna.app.core.party.parseScores
import it.indovinoconuna.app.core.party.parseSnapshot
import it.indovinoconuna.app.core.party.parseState
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

data class FirebaseConfig(
    val apiKey: String,
    val databaseUrl: String,
    val projectId: String,
    val appId: String,
    /** Vuoto = Firebase vero; altrimenti gli emulatori (auth 9099, database 9000) su questo host. */
    val emulatorHost: String,
) {
    val complete: Boolean
        get() = apiKey.isNotEmpty() && databaseUrl.isNotEmpty() && projectId.isNotEmpty() && appId.isNotEmpty()
}

class FirebaseRoomRepository(private val context: Context, private val config: FirebaseConfig) : RoomRepository {
    override val configured: Boolean = config.complete

    private val clock = ServerClock(System::currentTimeMillis, SystemClock::elapsedRealtime)
    override fun serverNow(): Long = clock.now()

    private class Services(val auth: FirebaseAuth, val database: FirebaseDatabase)

    /** Firebase parte solo entrando nel Party: aprire l'app non apre connessioni. */
    private val services: Services by lazy {
        if (!configured) throw RoomException(RoomErrorKind.NotConfigured)
        val app = FirebaseApp.getApps(context).firstOrNull() ?: FirebaseApp.initializeApp(
            context,
            FirebaseOptions.Builder()
                .setApiKey(config.apiKey)
                .setDatabaseUrl(config.databaseUrl)
                .setProjectId(config.projectId)
                .setApplicationId(config.appId)
                .build(),
        )
        val auth = FirebaseAuth.getInstance(app)
        val database = FirebaseDatabase.getInstance(app)
        if (config.emulatorHost.isNotEmpty()) {
            auth.useEmulator(config.emulatorHost, 9099)
            database.useEmulator(config.emulatorHost, 9000)
        }
        database.getReference(".info/serverTimeOffset").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                clock.onOffset((snapshot.value as? Number)?.toLong() ?: 0L)
            }

            override fun onCancelled(error: DatabaseError) = Unit
        })
        Services(auth, database)
    }

    private fun room(code: String, path: String = ""): DatabaseReference =
        services.database.getReference("rooms/$code" + if (path.isEmpty()) "" else "/$path")

    override val connected: Flow<Boolean> by lazy {
        if (configured) observe({ services.database.getReference(".info/connected") }) { it == true } else flowOf(false)
    }

    override suspend fun signIn(): String {
        val auth = services.auth
        return auth.currentUser?.uid ?: request { auth.signInAnonymously().await().user?.uid }
    }

    // ---- Regia -----------------------------------------------------------------

    override suspend fun createRoom(uid: String, total: Int): String {
        var denied: RoomException? = null
        repeat(CREATE_ATTEMPTS) {
            val code = makeCode()
            try {
                writeOrPurge { done -> room(code).setValue(roomPayload(uid, total, ServerValue.TIMESTAMP), done) }
                return code
            } catch (e: RoomException) {
                // Le regole rifiutano la scrittura se il codice è già di un'altra stanza attiva.
                if (e.kind != RoomErrorKind.Denied) throw e
                denied = e
            }
        }
        throw denied ?: RoomException(RoomErrorKind.Denied)
    }

    override suspend fun checkHost(code: String, uid: String): HostCheck = try {
        if (read(room(code, "meta/host")) == uid) HostCheck.Owner else HostCheck.NotOwner
    } catch (_: RoomException) {
        HostCheck.Unreachable
    }

    override suspend fun startQuestion(code: String, round: Int, total: Int, options: List<String>) =
        write { done -> room(code, "state").setValue(questionPayload(round, total, options, ServerValue.TIMESTAMP), done) }

    override suspend fun publishReveal(
        code: String,
        round: Int,
        total: Int,
        options: List<String>,
        reveal: Reveal,
        scores: Map<String, Score>,
    ) = write { done -> room(code).updateChildren(revealPayload(round, total, options, reveal, scores), done) }

    override suspend fun publishFinal(code: String, round: Int, total: Int) =
        write { done -> room(code, "state").setValue(finalPayload(round, total), done) }

    override suspend fun resetRoom(code: String, total: Int) =
        write { done -> room(code).updateChildren(resetPayload(total), done) }

    override suspend fun kickPlayer(code: String, uid: String) =
        write { done -> room(code).updateChildren(kickPayload(uid), done) }

    override suspend fun publishScreen(code: String, json: String) =
        write { done -> room(code, "screen").setValue(json, done) }

    // Chiusa una stanza il codice non lo ricorda più nessuno: la rimozione non deve perdersi con writeOrPurge.
    override suspend fun closeRoom(code: String) = untilSent { write { done -> room(code).removeValue(done) } }

    // ---- Giocatore ---------------------------------------------------------------

    override suspend fun roomExists(code: String): Boolean = read(room(code, "meta/host")) != null

    override suspend fun hasJoined(code: String, uid: String): Boolean = try {
        read(room(code, "players/$uid")) != null
    } catch (_: RoomException) {
        false
    }

    override suspend fun joinRoom(code: String, uid: String, name: String, avatar: String) = writeOrPurge { done ->
        room(code, "players/$uid").setValue(playerPayload(name, avatar, ServerValue.TIMESTAMP), done)
    }

    override suspend fun leaveRoom(code: String, uid: String) =
        untilSent { write { done -> room(code, "players/$uid").removeValue(done) } }

    override suspend fun sendAnswer(code: String, roundId: String, uid: String, choice: Int) = write { done ->
        room(code, "answers/$roundId/$uid").setValue(answerPayload(choice, ServerValue.TIMESTAMP), done)
    }

    // ---- Sottoscrizioni ------------------------------------------------------------

    override fun host(code: String): Flow<String?> = node(code, "meta/host") { it as? String }
    override fun state(code: String): Flow<RoomState?> = node(code, "state", ::parseState)
    override fun player(code: String, uid: String): Flow<Player?> = node(code, "players/$uid", ::parsePlayer)
    override fun players(code: String): Flow<Map<String, Player>> = node(code, "players", ::parsePlayers)
    override fun scores(code: String): Flow<Map<String, Score>> = node(code, "scores", ::parseScores)
    override fun answers(code: String, roundId: String): Flow<Map<String, Answer>> =
        node(code, "answers/$roundId", ::parseAnswers)

    override fun answer(code: String, roundId: String, uid: String): Flow<Answer?> =
        node(code, "answers/$roundId/$uid", ::parseAnswer)

    override fun screen(code: String): Flow<ScreenSnapshot?> = node(code, "screen") { parseSnapshot(it as? String) }

    private fun <T> node(code: String, path: String, parse: (Any?) -> T): Flow<T> =
        if (configured) observe({ room(code, path) }, parse) else flowOf(parse(null))

    /** Un ascolto rifiutato emette il valore di un nodo assente, come sul sito. */
    private fun <T> observe(ref: () -> DatabaseReference, parse: (Any?) -> T): Flow<T> = callbackFlow {
        val target = ref()
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(parse(snapshot.value))
            }

            override fun onCancelled(error: DatabaseError) {
                trySend(parse(null))
            }
        }
        target.addValueEventListener(listener)
        awaitClose { target.removeEventListener(listener) }
    }.conflate().distinctUntilChanged()

    // ---- Richieste ------------------------------------------------------------------

    private suspend fun read(ref: DatabaseReference): Any? = request { Result.success(ref.get().await().value) }.getOrNull()

    private suspend fun <T : Any> request(block: suspend () -> T?): T = try {
        withTimeoutOrNull(TIMEOUT) { block() ?: throw RoomException(RoomErrorKind.Unavailable) }
            ?: throw RoomException(RoomErrorKind.Timeout)
    } catch (e: CancellationException) {
        throw e
    } catch (e: RoomException) {
        throw e
    } catch (e: FirebaseException) {
        throw RoomException(RoomErrorKind.Unavailable, e)
    } catch (e: Exception) {
        // `get` senza rete fallisce con una semplice Exception («Client is offline»).
        throw RoomException(RoomErrorKind.Unavailable, e)
    }

    private suspend fun write(send: (DatabaseReference.CompletionListener) -> Unit): Unit =
        suspendCancellableCoroutine { cont -> send(listener(cont)) }

    /**
     * Per creare ed entrare: se scade il tempo la scrittura non deve arrivare più tardi, quando nessuno l'aspetta.
     * L'SDK però sa solo svuotare l'intera coda: le rimozioni si rimettono in coda da sé ([untilSent]).
     */
    private suspend fun writeOrPurge(send: (DatabaseReference.CompletionListener) -> Unit) {
        withTimeoutOrNull(TIMEOUT) { write(send) } ?: run {
            services.database.purgeOutstandingWrites()
            throw RoomException(RoomErrorKind.Timeout)
        }
    }

    private fun listener(cont: CancellableContinuation<Unit>) = DatabaseReference.CompletionListener { error, _ ->
        if (!cont.isActive) return@CompletionListener
        if (error == null) {
            cont.resume(Unit)
        } else {
            val kind = when (error.code) {
                DatabaseError.PERMISSION_DENIED -> RoomErrorKind.Denied
                DatabaseError.WRITE_CANCELED -> RoomErrorKind.Canceled
                else -> RoomErrorKind.Unavailable
            }
            cont.resumeWithException(RoomException(kind, error.toException()))
        }
    }

    private companion object {
        const val TIMEOUT = 10_000L
        const val CREATE_ATTEMPTS = 6
    }
}
