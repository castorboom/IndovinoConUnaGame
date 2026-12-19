package it.indovinoconuna.app.core.nearby

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import it.indovinoconuna.app.ui.detectTv
import java.net.InetAddress
import java.net.ServerSocket
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

private const val SERVICE_TYPE = "_indovino._tcp"

/**
 * mDNS del sistema. Tutto fuori dal thread principale: sui sistemi vecchi la sola creazione di NsdManager aspetta
 * il servizio. Ogni richiesta usa un listener nuovo, perché riusarne uno fa lanciare NsdManager.
 */
internal class NsdMdns(private val context: Context) : Mdns {
    override fun discover(): Flow<MdnsEvent> = callbackFlow {
        val nsd = manager()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String?) = Unit
            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit

            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {
                close(MdnsException("Ricerca rifiutata: $errorCode"))
            }

            override fun onDiscoveryStopped(serviceType: String?) {
                close(MdnsException("Ricerca interrotta"))
            }

            override fun onServiceFound(info: NsdServiceInfo?) {
                info?.serviceName?.let { trySend(MdnsEvent.Found(it)) }
            }

            override fun onServiceLost(info: NsdServiceInfo?) {
                info?.serviceName?.let { trySend(MdnsEvent.Lost(it)) }
            }
        }
        val lock = multicastLock()
        try {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
            awaitClose()
        } finally {
            // Lancia se la ricerca era già finita per conto suo.
            runCatching { nsd.stopServiceDiscovery(listener) }
            lock.free()
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun register(name: String): Nothing = withContext(Dispatchers.IO) {
        // Un servizio vuole una porta vera, ma qui non c'è nulla a cui collegarsi: la si prenota
        // sull'indirizzo interno, dove dalla rete non può arrivare nessuno.
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { socket ->
            val nsd = manager()
            val ended = CompletableDeferred<Nothing>()
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(info: NsdServiceInfo?) = Unit
                override fun onUnregistrationFailed(info: NsdServiceInfo?, errorCode: Int) = Unit

                override fun onRegistrationFailed(info: NsdServiceInfo?, errorCode: Int) {
                    ended.completeExceptionally(MdnsException("Annuncio rifiutato: $errorCode"))
                }

                override fun onServiceUnregistered(info: NsdServiceInfo?) {
                    ended.completeExceptionally(MdnsException("Annuncio interrotto"))
                }
            }
            val service = NsdServiceInfo().apply {
                serviceName = name
                serviceType = SERVICE_TYPE
                port = socket.localPort
            }
            val lock = multicastLock()
            try {
                nsd.registerService(service, NsdManager.PROTOCOL_DNS_SD, listener)
                ended.await()
            } finally {
                runCatching { nsd.unregisterService(listener) }
                lock.free()
            }
        }
    }

    private fun manager(): NsdManager =
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: throw MdnsException("mDNS assente")

    /** Le versioni recenti ci pensano da sole; sulle altre, senza, molti Wi-Fi scartano domande e annunci. */
    private fun multicastLock(): WifiManager.MulticastLock? = runCatching {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        wifi?.createMulticastLock("indovino")?.apply {
            setReferenceCounted(false)
            acquire()
        }
    }.getOrNull()

    private fun WifiManager.MulticastLock?.free() {
        runCatching { this?.release() }
    }
}

/**
 * Il nome con cui un dispositivo si presenta agli altri. Sulla TV quello scelto nelle impostazioni («Salotto»);
 * su telefoni e tablet solo il modello, perché lì il nome contiene spesso quello del proprietario.
 */
internal fun deviceLabel(context: Context): String {
    val chosen = if (Build.VERSION.SDK_INT >= 25 && context.detectTv()) {
        runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()
    } else {
        null
    }
    return chosen?.takeIf { it.isNotBlank() } ?: modelLabel(Build.MANUFACTURER.orEmpty(), Build.MODEL.orEmpty())
}
