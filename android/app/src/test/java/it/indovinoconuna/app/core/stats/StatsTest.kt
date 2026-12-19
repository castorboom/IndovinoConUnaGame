package it.indovinoconuna.app.core.stats

import it.indovinoconuna.app.core.net.HttpResult
import it.indovinoconuna.app.testing.FakeHttp
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsTest {
    @Test
    fun `sceglie i contatori di una partita classica`() {
        assertEquals(listOf(StatField.cp), classicFields(-1))
        assertEquals(listOf(StatField.cp, StatField.cw, StatField.c2), classicFields(2))
        assertEquals(listOf(StatField.cp), classicFields(6))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `chiede al server di sommare uno`() = runTest {
        val http = FakeHttp { HttpResult(200, "{}") }
        val stats = HttpStatsReporter("https://esempio.firebaseio.com/", http, this)
        stats.record(42, listOf(StatField.pp, StatField.pg, StatField.pp))
        stats.record(-1, listOf(StatField.pp))
        stats.record(42, emptyList())
        advanceUntilIdle()
        val (url, body) = http.patches.single()
        assertEquals("https://esempio.firebaseio.com/stats/tracks/42.json", url.toString())
        assertEquals("""{"pp":{".sv":{"increment":1}},"pg":{".sv":{"increment":1}}}""", body)
    }

    @Test
    fun `ignora gli errori di rete`() = runTest {
        HttpStatsReporter("https://esempio.firebaseio.com", FakeHttp { throw IOException() }, this).record(1, listOf(StatField.cp))
    }
}
