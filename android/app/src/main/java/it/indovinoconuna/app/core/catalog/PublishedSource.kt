package it.indovinoconuna.app.core.catalog

import it.indovinoconuna.app.core.model.PublishedCatalog
import it.indovinoconuna.app.core.model.PublishedTrack
import it.indovinoconuna.app.core.net.HttpJson
import it.indovinoconuna.app.core.storage.JsonFiles
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl

/**
 * Catalogo curato dal backoffice e "pubblicato" in Firestore (`published/meta` più i blocchi di brani).
 * Si legge con la REST API (niente SDK) e si tiene su file: di solito si rilegge solo «meta».
 */
class PublishedSource(
    /** null = catalogo assente (emulatori): si gioca con iTunes. */
    private val projectId: String?,
    private val http: HttpJson,
    private val files: JsonFiles,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val work: CoroutineDispatcher = Dispatchers.IO,
) {
    @Serializable
    private data class Cached(val checkedAt: Long, val catalog: PublishedCatalog)

    private class Request(val fresh: Boolean, val result: Deferred<PublishedCatalog?>)

    private val mutex = Mutex()
    private var request: Request? = null

    @Volatile
    private var memory: Cached? = null

    /**
     * Il catalogo pubblicato, o null se non c'è (si usa allora iTunes). Non lancia mai.
     * La richiesta di rete è condivisa e vive nello scope dell'app: se chi l'ha avviata
     * se ne va, gli altri la ricevono comunque.
     */
    suspend fun load(fresh: Boolean = false): PublishedCatalog? {
        if (projectId == null) return null
        val current = mutex.withLock {
            memory?.takeIf { !fresh && isRecent(it.checkedAt) }?.let { return it.catalog }
            request?.takeIf { it.result.isActive && (it.fresh || !fresh) }
                ?: Request(fresh, scope.async(work) { refresh(fresh) }).also { request = it }
        }
        return current.result.await()
    }

    private fun isRecent(checkedAt: Long): Boolean = now() - checkedAt in 0 until CHECK_EVERY

    private suspend fun refresh(fresh: Boolean): PublishedCatalog? {
        val cached = memory ?: files.read(FILE, Cached.serializer())?.takeIf { it.catalog.tracks.isNotEmpty() }?.also { memory = it }
        if (!fresh && cached != null && isRecent(cached.checkedAt)) return cached.catalog
        val latest = try {
            download(cached?.catalog)
        } catch (_: IOException) {
            null
        }
        if (latest == null) {
            // Irraggiungibile ma con una copia in casa: si ritenta fra un minuto, non a ogni richiesta.
            if (cached != null) memory = cached.copy(checkedAt = now() - CHECK_EVERY + RETRY_AFTER)
            return cached?.catalog
        }
        val entry = Cached(now(), latest)
        memory = entry
        files.write(FILE, Cached.serializer(), entry)
        return latest
    }

    /** null se non c'è un catalogo valido; l'istanza in cache se la versione non è cambiata. */
    private suspend fun download(cached: PublishedCatalog?): PublishedCatalog? {
        val meta = parsePublishedMeta(readDoc("meta")) ?: return null
        if (cached != null && cached.version == meta.version) return cached
        val tracks = mutableListOf<PublishedTrack>()
        for (i in 0 until meta.chunks) {
            val chunk = readDoc("chunk-${meta.version}-$i") as? JsonArray ?: return null
            chunk.mapNotNullTo(tracks, ::parsePublishedTrack)
        }
        return if (tracks.isEmpty()) null else PublishedCatalog(meta.version, meta.artists, tracks)
    }

    private suspend fun readDoc(id: String): JsonElement? {
        val url = HttpUrl.Builder().scheme("https").host("firestore.googleapis.com")
            .addPathSegments("v1/projects").addPathSegment(projectId.orEmpty())
            .addPathSegments("databases/(default)/documents/published").addPathSegment(id)
            .build()
        val result = http.get(url)
        return if (result.ok) parsePublishedDoc(result.body) else null
    }

    private companion object {
        const val FILE = "published-v1.json"

        /** Ogni quanto ricontrollare se c'è una versione nuova (una lettura del solo «meta»). */
        const val CHECK_EVERY = 5 * 60 * 1000L
        const val RETRY_AFTER = 60 * 1000L
    }
}
