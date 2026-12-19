@file:OptIn(ExperimentalCoroutinesApi::class)

package it.indovinoconuna.app.core.audio

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SRC = "https://audio-ssl.itunes.apple.com/a.m4a"

/** Suona dopo [latency] ms di caricamento, sul tempo virtuale del test. */
private class FakeEngine(private val scope: TestScope) : SoundEngine {
    var latency = 0L
    var sounds = true
    var active = false
    val loads = mutableListOf<String>()
    private var from = 0L
    override var listener: SoundEngine.Listener? = null
    override val position: Long
        get() = if (active && sounds) (scope.currentTime - from - latency).coerceAtLeast(0) else 0

    override fun load(src: String) {
        loads += src
    }

    override fun playFromStart() {
        active = true
        from = scope.currentTime
    }

    override fun pause() {
        active = false
    }

    override fun rewind() = Unit
    override fun release() = Unit
}

class PlayersTest {
    @Test
    fun `il limite parte quando il suono esce davvero`() = runTest {
        val engine = FakeEngine(this).apply { latency = 700 }
        val audio = DefaultHostAudio(engine, backgroundScope, ::currentTime)
        audio.play(SRC, 2)
        advanceTimeBy(2_600)
        assertTrue(audio.state.value!!.playing)
        assertEquals(1.9f, audio.elapsedSeconds(), .02f)
        advanceTimeBy(130)
        assertFalse(audio.state.value!!.playing)
        assertFalse(engine.active)
        assertEquals(0f, audio.elapsedSeconds())
    }

    @Test
    fun `se il suono non parte si chiude dopo il limite più sei secondi`() = runTest {
        val audio = DefaultHostAudio(FakeEngine(this).apply { sounds = false }, backgroundScope, ::currentTime)
        audio.play(SRC, 2)
        advanceTimeBy(7_900)
        assertTrue(audio.state.value!!.playing)
        advanceTimeBy(200)
        assertFalse(audio.state.value!!.playing)
    }

    @Test
    fun `con l'audio sullo Schermo tiene solo il tempo`() = runTest {
        val engine = FakeEngine(this)
        val audio = DefaultHostAudio(engine, backgroundScope, ::currentTime)
        audio.setLocal(false)
        audio.preload(SRC)
        audio.play(SRC, 4)
        assertEquals(emptyList<String>(), engine.loads)
        assertFalse(engine.active)
        advanceTimeBy(3_000)
        assertEquals(3f, audio.elapsedSeconds())
        advanceTimeBy(1_390)
        assertTrue(audio.state.value!!.playing)
        assertEquals(4f, audio.elapsedSeconds())
        advanceTimeBy(20)
        assertFalse(audio.state.value!!.playing)
    }

    @Test
    fun `passando allo Schermo tace ma il tempo continua`() = runTest {
        val engine = FakeEngine(this)
        val audio = DefaultHostAudio(engine, backgroundScope, ::currentTime)
        audio.play(SRC, 8)
        advanceTimeBy(3_000)
        audio.setLocal(false)
        assertFalse(engine.active)
        advanceTimeBy(2_000)
        assertEquals(5f, audio.elapsedSeconds(), .02f)
        advanceTimeBy(3_500)
        assertFalse(audio.state.value!!.playing)
    }

    @Test
    fun `ogni ascolto ha un id nuovo e lo stop conserva lo stato`() = runTest {
        val audio = DefaultHostAudio(FakeEngine(this), backgroundScope, ::currentTime)
        audio.play(SRC, 1)
        val first = audio.state.value!!
        assertTrue(first.id.length <= 40)
        audio.play(SRC, 1)
        assertNotEquals(first.id, audio.state.value!!.id)
        audio.stop()
        assertEquals(SRC, audio.state.value!!.src)
        assertFalse(audio.state.value!!.playing)
    }

    @Test
    fun `dopo un errore si può riprovare`() = runTest {
        val engine = FakeEngine(this)
        val audio = DefaultHostAudio(engine, backgroundScope, ::currentTime)
        audio.play(SRC, 30)
        engine.listener!!.onFailed()
        assertTrue(audio.failed.value)
        assertTrue(audio.state.value!!.playing)
        audio.retry()
        assertFalse(audio.failed.value)
        assertEquals(30, audio.state.value!!.limit)
    }

    @Test
    fun `l'anteprima del gioco si ferma al limite e riparte da capo`() = runTest {
        val engine = FakeEngine(this)
        val clip = DefaultClipPlayer(engine, backgroundScope, ::currentTime)
        clip.play(1)
        assertFalse("senza brano non suona", clip.playing.value)
        clip.load(SRC)
        clip.play(1)
        advanceTimeBy(500)
        assertEquals(.5f, clip.positionSeconds(), .02f)
        advanceTimeBy(520)
        assertFalse(clip.playing.value)
        clip.play(2)
        assertEquals(0f, clip.positionSeconds())
        engine.listener!!.onFailed()
        assertTrue(clip.failed.value)
        assertFalse(clip.playing.value)
    }
}
