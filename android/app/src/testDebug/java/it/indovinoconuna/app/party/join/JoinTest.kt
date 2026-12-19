package it.indovinoconuna.app.party.join

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import it.indovinoconuna.app.core.nearby.NearbyGame
import it.indovinoconuna.app.touch.TouchTest
import it.indovinoconuna.app.tv.TvTest
import it.indovinoconuna.app.ui.IndScreen
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class FakeScanner(var ready: Boolean = true) : QrScanner {
    var result = CompletableDeferred<ScanResult>()
    var scans = 0
    override suspend fun available() = ready
    override suspend fun scan(): ScanResult {
        scans++
        return result.await()
    }
}

/** Le partite vicine e il QR toccati col dito. */
class JoinTest : TouchTest() {
    private val picked = mutableListOf<String>()
    private val scanner = FakeScanner()

    private fun scan() = show { IndScreen { ScanQrButton(scanner, { picked += it }) } }

    private fun answer(result: ScanResult) {
        scanner.result.complete(result)
        pass(500)
        scanner.result = CompletableDeferred()
    }

    @Test
    fun `le partite vicine compaiono, si toccano e spariscono`() {
        show { IndScreen { NearbyGames({ picked += it }) } }
        assertEquals(emptyList<String>(), labels())
        graph.nearby.found.value = listOf(NearbyGame("KWM8", "TV del salotto"), NearbyGame("AB2D", "Samsung SM-A536B"))
        pass(1_000)
        tap("Entra nella stanza AB2D")
        assertEquals(listOf("AB2D"), picked)
        graph.nearby.found.value = emptyList()
        pass(500)
        assertEquals(emptyList<String>(), labels())
    }

    @Test
    fun `si leggono per intero su ogni dispositivo`() = onEveryDevice {
        graph.nearby.found.value = listOf(NearbyGame("KWM8", "Una televisione col nome lunghiss"))
        show {
            IndScreen {
                NearbyGames({})
                ScanQrButton(scanner, {})
            }
        }
        assertEquals(emptyList<String>(), troubles())
    }

    @Test
    fun `un QR buono dà il codice, uno estraneo un avviso`() {
        scan()
        tap("Inquadra il QR")
        tap("Inquadra il QR")
        assertEquals("un tocco di troppo non riapre lo scanner", 1, scanner.scans)
        answer(ScanResult.Read("https://example.com/party/play/AB2D"))
        assertTrue(labels().toString(), labels().any { it.startsWith("Questo QR non è") })
        tap("Inquadra il QR")
        assertFalse(labels().any { it.startsWith("Questo QR non è") })
        answer(ScanResult.Read("https://indovinoconuna.it/party/play/AB2D"))
        assertEquals(listOf("AB2D"), picked)
    }

    @Test
    fun `chiudere lo scanner non dice nulla, lo scaricamento sì`() {
        scan()
        tap("Inquadra il QR")
        answer(ScanResult.Cancelled)
        assertEquals(1, labels().size)
        tap("Inquadra il QR")
        answer(ScanResult.Preparing)
        assertTrue(labels().any { it.startsWith("Lo scanner si sta scaricando") })
        assertEquals(emptyList<String>(), picked)
    }

    @Test
    fun `se lo scanner sparisce senza un esito il tasto torna buono`() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        show { CompositionLocalProvider(LocalLifecycleOwner provides owner) { IndScreen { ScanQrButton(scanner, { picked += it }) } } }
        tap("Inquadra il QR")
        owner.lifecycle.currentState = Lifecycle.State.CREATED
        pass(5_000)
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        pass(100)
        // Le attese dentro Compose corrono in tempo reale.
        Thread.sleep(1_100)
        pass(100)
        tap("Inquadra il QR")
        assertEquals(2, scanner.scans)
        answer(ScanResult.Read("AB2D"))
        assertEquals(listOf("AB2D"), picked)
    }

    @Test
    fun `senza Google Play Services il tasto non c'è`() {
        scanner.ready = false
        scan()
        assertEquals(emptyList<String>(), labels())
        // Quello vero, su un dispositivo che non li ha.
        show { IndScreen { ScanQrButton({}) } }
        settle()
        assertEquals(emptyList<String>(), labels())
    }

    @Test
    fun `l'annuncio segue il codice e si ferma in background`() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        var code by mutableStateOf<String?>(null)
        show { CompositionLocalProvider(LocalLifecycleOwner provides owner) { AdvertiseGame(code) } }
        assertNull(graph.nearby.advertised)
        code = "AB2D"
        pass(100)
        assertEquals("AB2D", graph.nearby.advertised)
        owner.lifecycle.currentState = Lifecycle.State.CREATED
        pass(100)
        assertNull(graph.nearby.advertised)
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        pass(100)
        assertEquals("AB2D", graph.nearby.advertised)
        code = null
        pass(100)
        assertNull(graph.nearby.advertised)
    }
}

class JoinTvTest : TvTest() {
    @Test
    fun `sulla TV non c'è nulla da toccare ma la stanza si annuncia`() {
        graph.nearby.found.value = listOf(NearbyGame("KWM8", "Cucina"))
        show {
            IndScreen {
                NearbyGames({})
                ScanQrButton(FakeScanner(), {})
                ScanQrButton({})
            }
            AdvertiseGame("AB2D")
        }
        assertEquals(emptyList<String>(), labels())
        assertEquals("AB2D", graph.nearby.advertised)
    }
}
