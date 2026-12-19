package it.indovinoconuna.app.core.audio

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer

/** Il minimo che serve per suonare un'anteprima: permette di provare la logica dei tempi senza Android. */
internal interface SoundEngine {
    /** Posizione in ms: avanza solo quando il suono esce davvero. */
    val position: Long

    var listener: Listener?

    /** Prepara [src]; se è già caricato non fa nulla, se era fallito ricarica. */
    fun load(src: String)
    fun playFromStart()
    fun pause()
    fun rewind()
    fun release()

    interface Listener {
        /** Anteprima finita, oppure interrotta dal sistema (audio preso da un'altra app, cuffie staccate). */
        fun onEnded()
        fun onFailed()
    }
}

@OptIn(UnstableApi::class)
internal class ExoSoundEngine(private val context: Context) : SoundEngine {
    private var created: ExoPlayer? = null
    private var source: String? = null
    private var released = false
    override var listener: SoundEngine.Listener? = null

    override val position: Long get() = created?.currentPosition ?: 0L

    /** Creato al primo uso: su un box TV il decoder non va occupato prima che serva. */
    private fun player(): ExoPlayer = created ?: ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        // Si riascolta sempre dall'inizio: tenere tutta l'anteprima evita di riscaricarla.
        .setLoadControl(DefaultLoadControl.Builder().setBackBuffer(30_000, true).build())
        .build()
        .also {
            it.addListener(events)
            created = it
        }

    private val events = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) listener?.onEnded()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            val interrupted = reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
            if (!playWhenReady && interrupted) listener?.onEnded()
        }

        override fun onPlayerError(error: PlaybackException) {
            listener?.onFailed()
        }
    }

    override fun load(src: String) {
        if (released) return
        val player = player()
        if (src != source) {
            source = src
            player.playWhenReady = false
            player.setMediaItem(MediaItem.fromUri(src))
            player.prepare()
        } else if (player.playbackState == Player.STATE_IDLE) {
            player.prepare()
        }
    }

    override fun playFromStart() {
        val player = created ?: return
        player.seekTo(0)
        player.play()
    }

    override fun pause() {
        created?.pause()
    }

    override fun rewind() {
        created?.seekTo(0)
    }

    override fun release() {
        released = true
        created?.release()
        created = null
    }
}
