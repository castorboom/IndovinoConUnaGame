package it.indovinoconuna.app.core.catalog

import it.indovinoconuna.app.core.net.HttpResult
import it.indovinoconuna.app.core.storage.JsonFiles
import it.indovinoconuna.app.testing.FakeHttp
import java.io.File
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CatalogRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private var clock = 1_000_000_000L
    private var version = 1L
    private var offline = false

    private fun doc(json: String) = HttpResult(
        200,
        buildJsonObject {
            put("fields", JsonObject(mapOf("data" to JsonObject(mapOf("stringValue" to JsonPrimitive(json))))))
        }.toString(),
    )

    private fun track(id: Int, artist: String, rank: Int) =
        """{"id":$id,"title":"$artist canzone $id","artist":"$artist","previewUrl":"https://audio-ssl.itunes.apple.com/$id.m4a",
        "artwork":"","url":"","artistId":"${artist.lowercase()}","rank":$rank,"tags":["$artist"]}"""

    /** Firestore simulato: due artisti in due blocchi. */
    private suspend fun firestore(url: HttpUrl): HttpResult {
        delay(50)
        if (offline) throw IOException("senza rete")
        return when (url.pathSegments.last()) {
            "meta" -> doc("""{"version":$version,"chunks":2,"tracks":12,"artists":[{"id":"elisa","name":"Elisa"},{"id":"nek","name":"Nek"}]}""")
            "chunk-$version-0" -> doc((0..5).joinToString(",", "[", "]") { track(it, "Elisa", it) })
            "chunk-$version-1" -> doc((6..11).joinToString(",", "[", "]") { track(it, "Nek", it) })
            else -> HttpResult(404, "{}")
        }
    }

    private fun itunesResults(artist: String, count: Int = 6) = HttpResult(
        200,
        buildJsonObject {
            put("results", JsonArray(List(count) { i ->
                buildJsonObject {
                    put("kind", "song")
                    put("trackId", (artist.hashCode() and 0xFFFFFF) * 100L + i)
                    put("trackName", "$artist brano $i")
                    put("artistName", artist)
                    put("previewUrl", "https://audio-ssl.itunes.apple.com/$i.m4a")
                }
            }))
        }.toString(),
    )

    private fun TestScope.source(http: FakeHttp, projectId: String? = "demo", dir: File = tmp.root) = PublishedSource(
        projectId, http, JsonFiles(dir), backgroundScope, { clock }, StandardTestDispatcher(testScheduler),
    )

    private fun TestScope.repository(http: FakeHttp, projectId: String? = "demo"): DefaultCatalogRepository {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return DefaultCatalogRepository(source(http, projectId), ItunesSource(http, JsonFiles(tmp.root), { clock }, dispatcher), dispatcher)
    }

    private fun FakeHttp.paths() = urls.map { it.pathSegments.last() }.also { urls.clear() }

    @Test
    fun `scarica, tiene in cache e ricontrolla solo la versione`() = runTest {
        val http = FakeHttp(::firestore)
        val source = source(http)
        assertEquals(12, source.load()?.tracks?.size)
        assertEquals(
            "https://firestore.googleapis.com/v1/projects/demo/databases/(default)/documents/published/meta",
            http.urls[0].toString(),
        )
        assertEquals(listOf("meta", "chunk-1-0", "chunk-1-1"), http.paths())

        source.load()
        assertEquals(emptyList<String>(), http.paths())

        // Passati 5 minuti (o aprendo la Regia) si rilegge solo «meta».
        clock += 5 * 60 * 1000
        source.load()
        assertEquals(listOf("meta"), http.paths())
        source.load(fresh = true)
        assertEquals(listOf("meta"), http.paths())

        version = 2
        assertEquals(2L, source.load(fresh = true)?.version)
        assertEquals(listOf("meta", "chunk-2-0", "chunk-2-1"), http.paths())

        // Un altro avvio dell'app riparte dal file.
        assertEquals(2L, source(http).load()?.version)
        assertEquals(emptyList<String>(), http.paths())
    }

    @Test
    fun `più chiamate insieme fanno una sola richiesta`() = runTest {
        val http = FakeHttp(::firestore)
        val source = source(http)
        assertEquals(listOf(12, 12, 12), List(3) { async { source.load()?.tracks?.size } }.awaitAll())
        assertEquals(3, http.urls.size)
    }

    @Test
    fun `senza rete usa la copia salvata, altrimenti null`() = runTest {
        offline = true
        val http = FakeHttp(::firestore)
        assertEquals(null, source(http).load())
        offline = false
        source(http).load()
        offline = true
        clock += 24 * 60 * 60 * 1000
        val source = source(http)
        assertEquals(12, source.load()?.tracks?.size)
        http.urls.clear()
        source.load()
        assertEquals("subito dopo un errore non ritenta", 0, http.urls.size)
        clock += 60_000
        source.load()
        assertEquals(1, http.urls.size)
    }

    @Test
    fun `un blocco mancante non sostituisce il catalogo`() = runTest {
        val http = FakeHttp(::firestore)
        val source = source(http)
        source.load()
        version = 2
        http.respond = { if (it.pathSegments.last() == "chunk-2-1") HttpResult(404, "") else firestore(it) }
        assertEquals(1L, source.load(fresh = true)?.version)
    }

    @Test
    fun `con gli emulatori il catalogo pubblicato non si cerca`() = runTest {
        val http = FakeHttp { error("nessuna richiesta prevista") }
        assertEquals(null, source(http, projectId = null).load(fresh = true))
        assertEquals(0, repository(http, projectId = null).gameTags().total)
    }

    @Test
    fun `prepara i round dal catalogo pubblicato coi tag scelti`() = runTest {
        val rounds = repository(FakeHttp(::firestore)).prepareRounds(5, listOf("Nek"))
        assertEquals(5, rounds.size)
        assertTrue(rounds.all { it.track.artist == "Nek" })
    }

    @Test
    fun `se i tag non trovano nulla gioca con tutti gli artisti`() = runTest {
        val rounds = repository(FakeHttp(::firestore)).prepareRounds(5, listOf("Sparito"))
        assertEquals(5, rounds.size)
        assertEquals(setOf("Elisa", "Nek"), rounds.map { it.track.artist }.toSet())
    }

    @Test
    fun `con la riserva iTunes avanza un artista alla volta e tiene la cache`() = runTest {
        val http = FakeHttp { itunesResults(it.queryParameter("term")!!) }
        val repository = repository(http, projectId = null)
        val steps = mutableListOf<String>()
        assertEquals(5, repository.prepareRounds(5, emptyList()) { done, all -> steps += "$done/$all" }.size)
        assertEquals((1..7).map { "$it/7" }, steps)
        val url = http.urls[0]
        assertEquals(listOf("IT", "music", "song", "artistTerm", "200"), listOf("country", "media", "entity", "attribute", "limit").map(url::queryParameter))

        http.urls.clear()
        val itunes = ItunesSource(http, JsonFiles(tmp.root), { clock })
        itunes.tracksByArtist("nuovo artista")
        itunes.tracksByArtist("nuovo artista")
        assertEquals(1, http.urls.size)
        clock += 8L * 24 * 60 * 60 * 1000
        http.respond = { HttpResult(403, "") }
        assertEquals("meglio una cache scaduta", 6, itunes.tracksByArtist("nuovo artista").size)
    }

    @Test
    fun `se iTunes si blocca usa ciò che ha, o dice perché`() = runTest {
        var answers = 2
        val http = FakeHttp { if (answers-- > 0) itunesResults(it.queryParameter("term")!!) else HttpResult(429, "") }
        val repository = repository(http, projectId = null)
        assertEquals(10, repository.prepareRounds(10, emptyList()).size)

        tmp.root.listFiles()?.forEach { it.delete() }
        val failures = listOf(
            HttpResult(403, "") to CatalogErrorKind.Rate,
            HttpResult(500, "") to CatalogErrorKind.Network,
            null to CatalogErrorKind.Network,
            HttpResult(200, "{}") to CatalogErrorKind.Empty,
        )
        for ((result, kind) in failures) {
            http.respond = { result ?: throw IOException() }
            try {
                repository.prepareRounds(5, emptyList())
                fail("doveva fallire con $kind")
            } catch (e: CatalogException) {
                assertEquals(kind, e.kind)
            }
        }
    }

    @Test
    fun `non cerca sotto i tre caratteri`() = runTest {
        val http = FakeHttp { itunesResults("Elisa") }
        val repository = repository(http, projectId = null)
        assertEquals(0, repository.searchTracks(" è! ").size)
        assertEquals(0, http.urls.size)
        assertEquals(6, repository.searchTracks("elisa").size)
        repository.searchTracks("Elisa ")
        assertEquals(1, http.urls.size)
    }
}
