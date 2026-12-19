package it.indovinoconuna.app.core.audio

import android.content.Context
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackProvider
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector

/** Solo per il pannello delle build di debug. */
internal var onPlayerCreated: ((ExoPlayer) -> Unit)? = null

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

/**
 * Manda la musica sull'uscita audio principale, la stessa dei suoni del telecomando.
 * Di serie Media3 chiede l'uscita a risparmio energetico («deep buffer»): su alcuni box TV è un secondo
 * decoder, e ogni clic del menu che apre e chiude quello principale si sente come uno scatto nella musica.
 * Chiedere la bassa latenza basta a evitarla; il buffer resta quello lungo di Media3.
 */
@OptIn(UnstableApi::class)
private class MainOutputRenderers(context: Context) : DefaultRenderersFactory(context) {
    /**
     * Un decodificatore nuovo per ogni canzone. Di serie Media3 lo riusa, ma quello AAC di Android, passando da un
     * brano a certi altri, scarta pezzi del secondo per tutta la sua durata («substituting silence»): gracchia.
     */
    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        out += object : MediaCodecAudioRenderer(
            context,
            codecAdapterFactory,
            mediaCodecSelector,
            enableDecoderFallback,
            eventHandler,
            eventListener,
            audioSink,
        ) {
            override fun canReuseCodec(codecInfo: MediaCodecInfo, oldFormat: Format, newFormat: Format, sameStream: Boolean) =
                DecoderReuseEvaluation(
                    codecInfo.name,
                    oldFormat,
                    newFormat,
                    DecoderReuseEvaluation.REUSE_RESULT_NO,
                    DecoderReuseEvaluation.DISCARD_REASON_APP_OVERRIDE,
                )
        }
    }

    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
        DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
            .setAudioTrackProvider(object : DefaultAudioTrackProvider() {
                override fun customizeAudioTrackBuilder(builder: AudioTrack.Builder): AudioTrack.Builder =
                    if (Build.VERSION.SDK_INT >= 26) builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY) else builder
            })
            .build()
}

/** Lettore configurato per il gioco: uscita principale, pausa se un'altra app prende l'audio. */
@OptIn(UnstableApi::class, ExperimentalApi::class)
internal fun newGamePlayer(context: Context): ExoPlayer = ExoPlayer.Builder(context, MainOutputRenderers(context))
    .setAudioAttributes(
        AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
        true,
    )
    .setHandleAudioBecomingNoisy(true)
    // Si riascolta sempre dall'inizio: tenere tutta l'anteprima evita di riscaricarla.
    .setLoadControl(DefaultLoadControl.Builder().setBackBuffer(30_000, true).build())
    // Di serie la posizione si aggiorna solo ogni 280 ms circa: l'ascolto da 1 secondo durerebbe di più.
    .experimentalSetDynamicSchedulingEnabled(false)
    .build()
    .also { onPlayerCreated?.invoke(it) }

@OptIn(UnstableApi::class)
internal class ExoSoundEngine(private val context: Context) : SoundEngine {
    private var created: ExoPlayer? = null
    private var source: String? = null
    private var released = false
    override var listener: SoundEngine.Listener? = null

    override val position: Long get() = created?.currentPosition ?: 0L

    /** Creato al primo uso: su un box TV il decoder non va occupato prima che serva. */
    private fun player(): ExoPlayer = created ?: newGamePlayer(context).also {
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
