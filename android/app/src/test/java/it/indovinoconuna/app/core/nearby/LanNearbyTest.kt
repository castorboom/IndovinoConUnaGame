package it.indovinoconuna.app.core.nearby

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Una rete finta: gli eventi si mandano a mano, gli errori pure. */
private class FakeMdns : Mdns {
    var events = Channel<MdnsEvent>(Channel.UNLIMITED)
    var searches = 0
    var searching = false
    var refuse = false
    val registered = mutableListOf<String>()
    var active: String? = null
    var stop = CompletableDeferred<Nothing>()

    fun found(name: String) = events.trySend(MdnsEvent.Found(name))
    fun lost(name: String) = events.trySend(MdnsEvent.Lost(name))

    override fun discover(): Flow<MdnsEvent> = flow {
        searches++
        if (refuse) throw MdnsException("no")
        searching = true
        try {
            for (event in events) emit(event)
        } finally {
            searching = false
        }
    }

    override suspend fun register(name: String): Nothing {
        registered += name
        if (refuse) throw SecurityException("no")
        active = name
        try {
            stop.await()
        } finally {
            active = null
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LanNearbyTest {
    private val mdns = FakeMdns()
    private val rooms = mutableSetOf("AB2D", "KWM8")
    private var checks = 0
    private var answer: suspend (String) -> Boolean = { it in rooms }
    private val nearby = LanNearby(mdns, { "Salotto" }) { code ->
        checks++
        answer(code)
    }
    private val seen = mutableListOf<List<String>>()

    private fun TestScope.collect() = backgroundScope.launch { nearby.games().collect { list -> seen += list.map { it.code } } }

    private fun TestScope.wait(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test
    fun `mostra solo le stanze che esistono, una volta sola`() = runTest {
        collect()
        runCurrent()
        assertEquals(listOf(emptyList<String>()), seen)
        mdns.found("AB2D Salotto")
        mdns.found("AB2D Salotto (2)")
        mdns.found("ZZZZ Fantasma")
        mdns.found("Stampante HP")
        mdns.found("KWM8 Cucina")
        wait(SETTLE_MS)
        assertEquals(listOf("AB2D", "KWM8"), seen.last())
        assertEquals("un solo controllo per codice", 3, checks)
    }

    @Test
    fun `una partita sparisce quando l'ultimo suo annuncio sparisce`() = runTest {
        collect()
        mdns.found("AB2D Salotto")
        mdns.found("AB2D Salotto (2)")
        mdns.found("KWM8 Cucina")
        wait(SETTLE_MS)
        mdns.lost("AB2D Salotto")
        wait(SETTLE_MS)
        assertEquals(listOf("AB2D", "KWM8"), seen.last())
        mdns.lost("AB2D Salotto (2)")
        runCurrent()
        assertEquals("via subito, senza aspettare il server", listOf("KWM8"), seen.last())
    }

    @Test
    fun `un annuncio nuovo non fa sparire gli altri mentre si controlla`() = runTest {
        collect()
        mdns.found("AB2D Salotto")
        wait(SETTLE_MS)
        seen.clear()
        mdns.found("KWM8 Cucina")
        wait(SETTLE_MS)
        assertEquals(listOf(listOf("AB2D", "KWM8")), seen)
    }

    @Test
    fun `la stanza chiusa senza salutare sparisce al controllo successivo`() = runTest {
        collect()
        mdns.found("AB2D Salotto")
        wait(SETTLE_MS)
        rooms.clear()
        wait(RECHECK_MS)
        assertEquals(emptyList<String>(), seen.last())
        rooms += "AB2D"
        wait(RECHECK_MS)
        assertEquals(listOf("AB2D"), seen.last())
    }

    @Test
    fun `senza server la partita si mostra lo stesso`() = runTest {
        answer = { code -> if (code == "AB2D") awaitCancellation() else error("rete") }
        collect()
        mdns.found("AB2D Salotto")
        mdns.found("KWM8 Cucina")
        wait(SETTLE_MS + CHECK_MS)
        assertEquals(listOf("AB2D", "KWM8"), seen.last())
    }

    @Test
    fun `una rete che annuncia di tutto non riempie la schermata`() = runTest {
        answer = { true }
        collect()
        val letters = "ABCDEFGHJK"
        for (a in letters) for (b in letters) mdns.found("AA$a$b Rumore")
        wait(SETTLE_MS)
        assertEquals(MAX_GAMES, seen.last().size)
        assertEquals(MAX_GAMES, checks)
    }

    @Test
    fun `se il sistema rifiuta la ricerca si riprova`() = runTest {
        mdns.refuse = true
        collect()
        wait(RETRY_MS)
        assertEquals(2, mdns.searches)
        mdns.refuse = false
        mdns.found("AB2D Salotto")
        wait(RETRY_MS + SETTLE_MS)
        assertEquals(listOf("AB2D"), seen.last())
    }

    @Test
    fun `se il sistema interrompe la ricerca la lista si svuota e si riparte`() = runTest {
        collect()
        mdns.found("AB2D Salotto")
        wait(SETTLE_MS)
        val old = mdns.events
        mdns.events = Channel(Channel.UNLIMITED)
        old.close(MdnsException("Wi-Fi spento"))
        wait(RETRY_MS)
        assertEquals(emptyList<String>(), seen.last())
        assertTrue(mdns.searching)
    }

    @Test
    fun `senza chi guarda la ricerca si ferma`() = runTest {
        val job = collect()
        mdns.found("AB2D Salotto")
        wait(SETTLE_MS)
        assertTrue(mdns.searching)
        job.cancel()
        val before = checks
        wait(RECHECK_MS * 3)
        assertEquals(false, mdns.searching)
        assertEquals(before, checks)
    }

    @Test
    fun `annuncia finché serve e riprova dopo un errore`() = runTest {
        mdns.refuse = true
        val job = backgroundScope.launch { nearby.advertise("AB2D") }
        runCurrent()
        assertNull(mdns.active)
        mdns.refuse = false
        wait(RETRY_MS)
        assertEquals("AB2D Salotto", mdns.active)
        mdns.stop.completeExceptionally(MdnsException("interrotto"))
        mdns.stop = CompletableDeferred()
        runCurrent()
        assertNull(mdns.active)
        wait(RETRY_MS)
        assertEquals("AB2D Salotto", mdns.active)
        job.cancel()
        runCurrent()
        assertNull(mdns.active)
        assertEquals(3, mdns.registered.size)
    }
}
