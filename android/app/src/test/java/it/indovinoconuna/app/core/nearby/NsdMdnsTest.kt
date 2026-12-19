package it.indovinoconuna.app.core.nearby

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow

/** Il servizio di sistema finto: annota le richieste e, come quello vero, lancia se si ferma ciò che non è attivo. */
@Implements(NsdManager::class)
class FakeNsdManager {
    @Implementation
    protected fun discoverServices(type: String, protocol: Int, listener: NsdManager.DiscoveryListener) {
        check(searches.add(listener))
        types += type
    }

    @Implementation
    protected fun stopServiceDiscovery(listener: NsdManager.DiscoveryListener) {
        require(searches.remove(listener))
    }

    @Implementation
    protected fun registerService(info: NsdServiceInfo, protocol: Int, listener: NsdManager.RegistrationListener) {
        require(info.port > 0)
        check(services.put(listener, info.serviceName) == null)
        types += info.serviceType
    }

    @Implementation
    protected fun unregisterService(listener: NsdManager.RegistrationListener) {
        requireNotNull(services.remove(listener))
    }

    companion object {
        val searches: MutableSet<NsdManager.DiscoveryListener> = java.util.concurrent.ConcurrentHashMap.newKeySet()
        val services = java.util.concurrent.ConcurrentHashMap<NsdManager.RegistrationListener, String>()
        val types: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, shadows = [FakeNsdManager::class])
class NsdMdnsTest {
    private val nsd = Shadow.newInstanceOf(NsdManager::class.java)

    private fun context(service: Any?) = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
        override fun getSystemService(name: String): Any? =
            if (name == Context.NSD_SERVICE) service else super.getSystemService(name)
    }

    private suspend fun until(condition: () -> Boolean) = withTimeout(5_000) { while (!condition()) delay(5) }

    private fun info(name: String) = NsdServiceInfo().apply { serviceName = name }

    @Test
    fun `la ricerca riporta gli annunci e si chiude con chi guarda`() = runBlocking {
        val events = java.util.concurrent.CopyOnWriteArrayList<MdnsEvent>()
        val job = launch(Dispatchers.Default) { NsdMdns(context(nsd)).discover().collect { events += it } }
        until { FakeNsdManager.searches.size == 1 }
        val listener = FakeNsdManager.searches.single()
        listener.onServiceFound(info("AB2D Salotto"))
        listener.onServiceFound(null)
        listener.onServiceLost(info("AB2D Salotto"))
        until { events.size == 2 }
        assertEquals(listOf(MdnsEvent.Found("AB2D Salotto"), MdnsEvent.Lost("AB2D Salotto")), events.toList())
        job.cancelAndJoin()
        assertTrue(FakeNsdManager.searches.isEmpty())
    }

    @Test
    fun `una ricerca rifiutata finisce con un errore`() = runBlocking {
        val failure = async(Dispatchers.Default) { runCatching { NsdMdns(context(nsd)).discover().collect() }.exceptionOrNull() }
        until { FakeNsdManager.searches.size == 1 }
        val listener = FakeNsdManager.searches.single()
        // Dopo il rifiuto il sistema ha già dimenticato il listener: fermarlo lancia.
        FakeNsdManager.searches.clear()
        listener.onStartDiscoveryFailed("", NsdManager.FAILURE_MAX_LIMIT)
        assertTrue(failure.await() is MdnsException)
    }

    @Test
    fun `l'annuncio dura finché serve`() = runBlocking {
        val job = launch(Dispatchers.Default) { NsdMdns(context(nsd)).register("AB2D Salotto") }
        until { FakeNsdManager.services.size == 1 }
        assertEquals("AB2D Salotto", FakeNsdManager.services.values.single())
        FakeNsdManager.services.keys.single().onServiceRegistered(info("AB2D Salotto (2)"))
        job.cancelAndJoin()
        assertTrue(FakeNsdManager.services.isEmpty())
        assertEquals(setOf("_indovino._tcp"), FakeNsdManager.types.toSet())
    }

    @Test
    fun `un annuncio rifiutato e un sistema senza mDNS danno un errore, non un crash`() = runBlocking {
        val refused = async(Dispatchers.Default) { runCatching { NsdMdns(context(nsd)).register("AB2D") }.exceptionOrNull() }
        until { FakeNsdManager.services.size == 1 }
        FakeNsdManager.services.keys.single().onRegistrationFailed(null, NsdManager.FAILURE_INTERNAL_ERROR)
        assertTrue(refused.await() is MdnsException)
        val missing = NsdMdns(context(null))
        assertTrue(runCatching { missing.discover().collect() }.exceptionOrNull() is MdnsException)
        assertTrue(runCatching { missing.register("AB2D") }.exceptionOrNull() is MdnsException)
    }

    @Test
    fun `telefoni e tablet si presentano col modello`() {
        assertTrue(deviceLabel(RuntimeEnvironment.getApplication()).isNotBlank())
    }
}
