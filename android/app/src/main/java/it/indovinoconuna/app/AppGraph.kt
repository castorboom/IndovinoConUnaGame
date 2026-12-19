package it.indovinoconuna.app

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import it.indovinoconuna.app.core.audio.ClipPlayer
import it.indovinoconuna.app.core.audio.DefaultClipPlayer
import it.indovinoconuna.app.core.audio.DefaultHostAudio
import it.indovinoconuna.app.core.audio.ExoMusicPlayer
import it.indovinoconuna.app.core.audio.ExoSoundEngine
import it.indovinoconuna.app.core.audio.HostAudio
import it.indovinoconuna.app.core.audio.MusicPlayer
import it.indovinoconuna.app.core.catalog.CatalogRepository
import it.indovinoconuna.app.core.catalog.DefaultCatalogRepository
import it.indovinoconuna.app.core.catalog.ItunesSource
import it.indovinoconuna.app.core.catalog.PublishedSource
import it.indovinoconuna.app.core.nearby.LanNearby
import it.indovinoconuna.app.core.nearby.Nearby
import it.indovinoconuna.app.core.nearby.NsdMdns
import it.indovinoconuna.app.core.nearby.deviceLabel
import it.indovinoconuna.app.core.net.OkHttpJson
import it.indovinoconuna.app.core.rooms.FirebaseConfig
import it.indovinoconuna.app.core.rooms.FirebaseRoomRepository
import it.indovinoconuna.app.core.rooms.RoomRepository
import it.indovinoconuna.app.core.stats.HttpStatsReporter
import it.indovinoconuna.app.core.stats.NoStats
import it.indovinoconuna.app.core.stats.StatsReporter
import it.indovinoconuna.app.core.storage.JsonFiles
import it.indovinoconuna.app.core.storage.LocalStore
import it.indovinoconuna.app.core.storage.PrefsStore
import java.io.File
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

interface AppGraph {
    val config: AppConfig
    val store: LocalStore
    val rooms: RoomRepository
    val catalog: CatalogRepository
    val stats: StatsReporter
    val nearby: Nearby

    /** Per le scritture che devono sopravvivere alla schermata (uscire, chiudere la stanza). Un errore qui non chiude l'app. */
    val appScope: CoroutineScope

    /** Orologio di sistema in ms, sostituibile nei test. */
    fun now(): Long

    /** Va rilasciato da chi lo crea. */
    fun newHostAudio(scope: CoroutineScope): HostAudio

    /** Va rilasciato da chi lo crea. */
    fun newClipPlayer(scope: CoroutineScope): ClipPlayer

    /** Va rilasciato da chi lo crea. */
    fun newMusicPlayer(): MusicPlayer
}

data class AppConfig(
    /** Indirizzo del sito senza barra finale: base dei link da condividere. */
    val publicUrl: String,
    /** Solo l'host, da leggere a voce o da digitare. */
    val publicHost: String,
    val firebaseConfigured: Boolean,
)

val LocalAppGraph: ProvidableCompositionLocal<AppGraph> = staticCompositionLocalOf { error("AppGraph mancante") }

class DefaultAppGraph(private val context: Context) : AppGraph {
    private val firebase = FirebaseConfig(
        apiKey = BuildConfig.FIREBASE_API_KEY,
        databaseUrl = BuildConfig.FIREBASE_DATABASE_URL,
        projectId = BuildConfig.FIREBASE_PROJECT_ID,
        appId = BuildConfig.FIREBASE_APP_ID,
        emulatorHost = BuildConfig.EMULATOR_HOST,
    )

    override val config = BuildConfig.PUBLIC_URL.trimEnd('/').let { url ->
        AppConfig(url, url.substringAfter("://"), firebase.complete)
    }

    override val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, e -> Log.w("Indovino", "Operazione in background non riuscita", e) },
    )

    private val http by lazy { OkHttpJson() }

    override val store: LocalStore by lazy { PrefsStore(context) }

    override val rooms: RoomRepository by lazy { FirebaseRoomRepository(context, firebase) }

    override val catalog: CatalogRepository by lazy {
        val published = PublishedSource(
            projectId = firebase.projectId.takeIf { it.isNotEmpty() && firebase.emulatorHost.isEmpty() },
            http = http,
            files = JsonFiles(File(context.filesDir, "catalog")),
            scope = appScope,
            now = ::now,
        )
        DefaultCatalogRepository(published, ItunesSource(http, JsonFiles(File(context.cacheDir, "itunes")), ::now))
    }

    override val stats: StatsReporter by lazy {
        if (BuildConfig.STATS) HttpStatsReporter(firebase.databaseUrl, http, appScope) else NoStats
    }

    override val nearby: Nearby by lazy {
        LanNearby(NsdMdns(context), host = { deviceLabel(context) }) { code ->
            rooms.signIn()
            rooms.roomExists(code)
        }
    }

    override fun now(): Long = System.currentTimeMillis()

    override fun newHostAudio(scope: CoroutineScope): HostAudio =
        DefaultHostAudio(ExoSoundEngine(context), scope, SystemClock::elapsedRealtime)

    override fun newClipPlayer(scope: CoroutineScope): ClipPlayer =
        DefaultClipPlayer(ExoSoundEngine(context), scope, SystemClock::elapsedRealtime)

    override fun newMusicPlayer(): MusicPlayer = ExoMusicPlayer(context)
}
