package it.indovinoconuna.app.core.audio

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import it.indovinoconuna.app.LocalAppGraph
import it.indovinoconuna.app.R
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.storage.read
import it.indovinoconuna.app.core.storage.write
import kotlinx.coroutines.delay

/** Deve restare sotto le voci: 65% del volume delle canzoni da indovinare. */
internal const val MUSIC_VOLUME = .65f

private const val FADE_STEPS = 10
private const val FADE_STEP_MS = 25L
private const val MUSIC_OFF_KEY = "icu:music-off"

enum class Music(internal val tracks: List<Int>) {
    Waiting(listOf(R.raw.attesa1, R.raw.attesa2)),
    Final(listOf(R.raw.classificafinale1, R.raw.classificafinale2, R.raw.classificafinale3)),
}

/** Durante le domande e le rivelazioni si sente solo la canzone. */
fun musicFor(phase: Phase): Music? = when (phase) {
    Phase.Lobby -> Music.Waiting
    Phase.Final -> Music.Final
    else -> null
}

/** Musica di sottofondo. Solo dal thread principale. */
interface MusicPlayer {
    /** Passa a [music] in ordine casuale e a ripetizione, o sfuma fino al silenzio con null. */
    suspend fun play(music: Music?)
    fun release()
}

@OptIn(UnstableApi::class)
internal class ExoMusicPlayer(private val context: Context) : MusicPlayer {
    private var created: ExoPlayer? = null
    private var current: Music? = null

    override suspend fun play(music: Music?) {
        if (music == current) return
        current = music
        created?.let { player ->
            val from = player.volume
            if (player.isPlaying) {
                for (i in FADE_STEPS - 1 downTo 0) {
                    player.volume = from * i / FADE_STEPS
                    delay(FADE_STEP_MS)
                }
            }
            player.pause()
        }
        if (music == null) return
        val player = created ?: newGamePlayer(context).also { created = it }
        player.volume = MUSIC_VOLUME
        player.repeatMode = Player.REPEAT_MODE_ALL
        player.setMediaItems(music.tracks.shuffled().map { MediaItem.fromUri("android.resource://${context.packageName}/$it") })
        player.prepare()
        player.play()
    }

    override fun release() {
        created?.release()
        created = null
    }
}

/** Musica di sottofondo di una pagina: [available] quando qui ce n'è una da sentire. */
class MusicSwitch(val available: Boolean, val on: Boolean, val toggle: () -> Unit)

/**
 * Suona [music] finché la schermata è in primo piano. Restituisce il comando per spegnerla e riaccenderla:
 * la scelta resta memorizzata.
 */
@Composable
fun rememberMusic(music: Music?): MusicSwitch {
    val graph = LocalAppGraph.current
    val player = remember(graph) { graph.newMusicPlayer() }
    DisposableEffect(player) { onDispose { player.release() } }
    var visible by remember { mutableStateOf(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { visible = true }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { visible = false }
    var off by remember(graph) { mutableStateOf(graph.store.read<Boolean>(MUSIC_OFF_KEY) ?: false) }
    val now = music.takeIf { visible && !off }
    LaunchedEffect(player, now) { player.play(now) }
    return MusicSwitch(music != null, !off) {
        off = !off
        graph.store.write(MUSIC_OFF_KEY, off)
    }
}
