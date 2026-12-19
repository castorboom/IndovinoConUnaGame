package it.indovinoconuna.app.core.catalog

import it.indovinoconuna.app.core.model.Track
import it.indovinoconuna.app.core.net.HttpJson
import it.indovinoconuna.app.core.net.HttpResult
import it.indovinoconuna.app.core.storage.JsonFiles
import it.indovinoconuna.app.core.text.jsTrim
import it.indovinoconuna.app.core.text.normalize
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl

/** Riserva su iTunes, quando non c'è un catalogo pubblicato. */
class ItunesSource(
    private val http: HttpJson,
    private val files: JsonFiles,
    private val now: () -> Long,
    private val work: CoroutineDispatcher = Dispatchers.IO,
) {
    @Serializable
    private data class CacheEntry(val t: Long, val tracks: List<Track>)

    private val searches = ConcurrentHashMap<String, List<Track>>()

    /** Brani più popolari di un artista (versioni originali, senza doppioni). */
    suspend fun tracksByArtist(artist: String): List<Track> = withContext(work) {
        val file = "itunes-v1-${normalize(artist).replace(' ', '-')}.json"
        val cached = files.read(file, CacheEntry.serializer())
        if (cached != null && now() - cached.t in 0 until CACHE_TTL) return@withContext cached.tracks
        val tracks = try {
            artistTracks(query("term" to artist.replace('_', ' '), "attribute" to "artistTerm", "limit" to "200"), artist)
        } catch (e: CatalogException) {
            // Meglio una cache scaduta che nessuna canzone.
            return@withContext cached?.tracks ?: throw e
        }
        if (tracks.isNotEmpty()) files.write(file, CacheEntry.serializer(), CacheEntry(now(), tracks))
        tracks
    }

    suspend fun search(term: String): List<Track> {
        val key = normalize(term)
        searches[key]?.let { return it }
        return withContext(work) {
            dedupeSearch(query("term" to term.jsTrim().take(80), "limit" to "50")).also { searches[key] = it }
        }
    }

    private suspend fun query(vararg params: Pair<String, String>): List<Track> {
        val url = HttpUrl.Builder().scheme("https").host("itunes.apple.com").addPathSegment("search")
            .addQueryParameter("country", "IT")
            .addQueryParameter("media", "music")
            .addQueryParameter("entity", "song")
            .apply { for ((name, value) in params) addQueryParameter(name, value) }
            .build()
        val result: HttpResult = try {
            http.get(url)
        } catch (_: IOException) {
            throw CatalogException(CatalogErrorKind.Network)
        }
        if (result.code == 403 || result.code == 429) throw CatalogException(CatalogErrorKind.Rate)
        if (!result.ok) throw CatalogException(CatalogErrorKind.Network)
        return parseItunesResults(result.body)
    }

    private companion object {
        const val CACHE_TTL = 7 * 24 * 60 * 60 * 1000L
    }
}
