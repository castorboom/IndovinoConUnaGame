package it.indovinoconuna.app.core.audio

import it.indovinoconuna.app.core.model.ScreenAudio
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Ogni quanto si controlla il limite: 1 secondo deve essere 1 secondo. */
private const val TICK = 15L

/** Se il suono non parte mai, l'ascolto si chiude comunque dopo il limite più questo margine. */
private const val SAFETY = 6_000L

/** Anticipo concesso allo Schermo remoto, che riceve il comando via rete. */
private const val REMOTE_MARGIN = 400L

internal class DefaultClipPlayer(
    private val engine: SoundEngine,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
) : ClipPlayer {
    private val _playing = MutableStateFlow(false)
    private val _failed = MutableStateFlow(false)
    override val playing: StateFlow<Boolean> = _playing.asStateFlow()
    override val failed: StateFlow<Boolean> = _failed.asStateFlow()
    private var src: String? = null
    private var timer: Job? = null

    init {
        engine.listener = object : SoundEngine.Listener {
            override fun onEnded() = stop()
            override fun onFailed() {
                _failed.value = true
                stop()
            }
        }
    }

    override fun load(src: String) {
        if (src == this.src) return
        stop()
        this.src = src
        _failed.value = false
        engine.load(src)
    }

    override fun play(limitSeconds: Int) {
        val src = src ?: return
        timer?.cancel()
        _failed.value = false
        engine.load(src)
        engine.playFromStart()
        _playing.value = true
        timer = scope.launch {
            awaitLimit(engine, clock, limitSeconds)
            stop()
        }
    }

    override fun stop() {
        timer?.cancel()
        if (!_playing.value) return
        _playing.value = false
        engine.pause()
        engine.rewind()
    }

    override fun positionSeconds(): Float = if (_playing.value) engine.position / 1000f else 0f

    override fun release() {
        stop()
        engine.release()
    }
}

/** Torna quando sono stati suonati [limitSeconds] secondi, contati da quando il suono esce davvero. */
private suspend fun awaitLimit(engine: SoundEngine, clock: () -> Long, limitSeconds: Int) {
    val start = clock()
    while (engine.position < limitSeconds * 1000L && clock() - start < limitSeconds * 1000L + SAFETY) delay(TICK)
}

internal class DefaultHostAudio(
    private val engine: SoundEngine,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
) : HostAudio {
    private val _state = MutableStateFlow<ScreenAudio?>(null)
    private val _failed = MutableStateFlow(false)
    override val state: StateFlow<ScreenAudio?> = _state.asStateFlow()
    override val failed: StateFlow<Boolean> = _failed.asStateFlow()

    private var local = true

    /** L'ascolto corrente esce da questo dispositivo. */
    private var audible = false
    private var startedAt = 0L
    private var timer: Job? = null

    init {
        engine.listener = object : SoundEngine.Listener {
            override fun onEnded() {
                if (audible) stop()
            }

            // Lo stato resta «in ascolto»: il round va avanti e l'utente può riprovare.
            override fun onFailed() {
                if (local) _failed.value = true
            }
        }
    }

    override fun setLocal(local: Boolean) {
        this.local = local
        if (local) return
        _failed.value = false
        val current = _state.value
        if (audible && current?.playing == true) {
            audible = false
            startedAt = clock() - engine.position
            timer?.cancel()
            timer = scope.launch { awaitRemote(current.limit) }
        }
        engine.pause()
    }

    override fun preload(src: String) {
        if (!local) return
        if (_state.value?.let { it.playing && it.src != src } == true) stop()
        _failed.value = false
        engine.load(src)
    }

    override fun play(src: String, limitSeconds: Int) {
        timer?.cancel()
        _failed.value = false
        startedAt = clock()
        audible = local
        if (local) {
            engine.load(src)
            engine.playFromStart()
        }
        _state.value = ScreenAudio(newId(), src, limitSeconds, playing = true)
        timer = scope.launch {
            if (audible) {
                awaitLimit(engine, clock, limitSeconds)
                stop()
            } else {
                awaitRemote(limitSeconds)
            }
        }
    }

    private suspend fun awaitRemote(limitSeconds: Int) {
        delay((startedAt + limitSeconds * 1000L + REMOTE_MARGIN - clock()).coerceAtLeast(0))
        stop()
    }

    override fun stop() {
        timer?.cancel()
        if (audible) engine.pause()
        audible = false
        _state.value = _state.value?.copy(playing = false)
    }

    override fun retry() {
        _state.value?.let { play(it.src, it.limit) }
    }

    override fun elapsedSeconds(): Float {
        val current = _state.value?.takeIf { it.playing } ?: return 0f
        val ms = if (audible) engine.position else clock() - startedAt
        return (ms / 1000f).coerceIn(0f, current.limit.toFloat())
    }

    override fun release() {
        stop()
        engine.release()
    }

    private fun newId(): String =
        System.currentTimeMillis().toString(36) + Random.nextInt(36 * 36 * 36 * 36).toString(36).padStart(4, '0')
}
