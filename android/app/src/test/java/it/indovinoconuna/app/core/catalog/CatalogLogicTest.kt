package it.indovinoconuna.app.core.catalog

import it.indovinoconuna.app.core.model.PublishedArtist
import it.indovinoconuna.app.core.model.PublishedCatalog
import it.indovinoconuna.app.core.model.PublishedTrack
import it.indovinoconuna.app.core.party.sameSong
import it.indovinoconuna.app.core.party.trackLabel
import it.indovinoconuna.app.testing.testTrack
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogLogicTest {
    private val raw = Json.parseToJsonElement(
        """{"kind":"song","trackId":1,"trackName":"Luce (Tramonti a nord est)","artistName":"Elisa",
        "previewUrl":"https://audio-ssl.itunes.apple.com/itunes-assets/a.m4a",
        "artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/x/100x100bb.jpg",
        "trackViewUrl":"https://music.apple.com/it/album/luce/1?i=1"}""",
    ).jsonObject

    private fun JsonObject.with(key: String, value: JsonElement) = JsonObject(this + (key to value))
    private fun JsonObject.with(key: String, value: String) = with(key, JsonPrimitive(value))

    @Test
    fun `accetta un brano iTunes valido e ingrandisce la copertina`() {
        val track = parseItunesTrack(raw)!!
        assertEquals(1L, track.id)
        assertEquals("Elisa", track.artist)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/x/600x600bb.jpg", track.artwork)
        assertEquals("https://music.apple.com/it/album/luce/1?i=1", track.url)
    }

    @Test
    fun `scarta URL non https o di host inattesi`() {
        for (bad in listOf("http://audio-ssl.itunes.apple.com/a.m4a", "https://evil.example/a.m4a", "https://apple.com.evil.example/a.m4a", "javascript:alert(1)")) {
            assertNull(bad, parseItunesTrack(raw.with("previewUrl", bad)))
        }
        assertEquals("", parseItunesTrack(raw.with("artworkUrl100", "https://evil.example/x.jpg"))?.artwork)
        assertEquals("", parseItunesTrack(raw.with("trackViewUrl", "javascript:alert(1)"))?.url)
    }

    @Test
    fun `scarta risultati malformati`() {
        assertNull(parseItunesTrack(null))
        assertNull(parseItunesTrack(JsonNull))
        assertNull(parseItunesTrack(raw.with("kind", "music-video")))
        assertNull(parseItunesTrack(raw.with("trackId", "1")))
        assertNull(parseItunesTrack(raw.with("trackName", "  ")))
        assertEquals(emptyList<Any>(), parseItunesResults("<html>"))
    }

    @Test
    fun `controlla gli host anche nel catalogo pubblicato`() {
        val published = Json.parseToJsonElement(
            """{"id":7,"title":"Luce","artist":"Elisa","previewUrl":"https://audio-ssl.itunes.apple.com/a.m4a","artwork":"https://evil.example/a.jpg",
            "url":"","artistId":"elisa","rank":0,"year":2001,"tags":["Sanremo",3],"difficulty":"facile"}""",
        ).jsonObject
        val track = parsePublishedTrack(published)!!
        assertEquals("", track.track.artwork)
        assertEquals(2001, track.track.year)
        assertEquals(listOf("Sanremo"), track.tags)
        assertNull(parsePublishedTrack(published.with("previewUrl", "https://evil.example/a.m4a")))
        assertNull(parsePublishedTrack(JsonObject(published - "artistId")))
    }

    @Test
    fun `mostra una sola riga per canzone anche se è in più album o versioni`() {
        val editions = listOf(
            testTrack(1, "Vasco Rossi", "Albachiara"),
            testTrack(2, "Vasco Rossi", "Albachiara"),
            testTrack(3, "Vasco Rossi", "Albachiara (Remastered 2017)"),
            testTrack(4, "Vasco Rossi", "Albachiara - Live"),
        )
        // «Sally» esiste solo dal vivo: deve restare selezionabile.
        val found = dedupeSearch(editions + testTrack(5, "Vasco Rossi", "Sally (Live)") + testTrack(6, "Artista Fuori Elenco", "Albachiara"))
        assertEquals(listOf("Vasco Rossi – Albachiara", "Vasco Rossi – Sally"), found.map(::trackLabel))
        for (edition in editions) assertTrue(sameSong(found[0], edition))
    }

    private fun published(id: Long, title: String, artist: String, artistId: String, rank: Int) =
        PublishedTrack(testTrack(id, artist, title), artistId, rank)

    private val catalog = PublishedCatalog(
        version = 1,
        artists = listOf(PublishedArtist("vasco-rossi", "Vasco Rossi"), PublishedArtist("elisa", "Elisa")),
        tracks = listOf(
            published(1, "Albachiara", "Vasco Rossi", "vasco-rossi", 0),
            published(2, "Albachiara (Live)", "Vasco Rossi", "vasco-rossi", 1),
            published(3, "Vita spericolata", "Vasco Rossi", "vasco-rossi", 2),
            published(4, "Luce (Tramonti a nord est)", "Elisa", "elisa", 0),
        ),
    )

    @Test
    fun `cerca per parole in titolo e artista, una riga per canzone`() {
        assertEquals(listOf("Albachiara"), searchPublished(catalog, "alba").map { it.title })
        assertEquals(listOf("Vita spericolata"), searchPublished(catalog, "vasco vita").map { it.title })
        assertEquals(listOf("Luce"), searchPublished(catalog, "luce elisa").map { it.title })
        assertEquals(emptyList<Any>(), searchPublished(catalog, " !"))
    }

    @Test
    fun `sceglie la stessa canzone con lo stesso seme, qualunque sia l'ordine di pubblicazione`() {
        val reversed = catalog.copy(artists = catalog.artists.reversed(), tracks = catalog.tracks.reversed())
        val seeds = listOf("20261213", "20261214", "20270101")
        assertEquals(listOf(1L, 3L, 1L), seeds.map { pickFromCatalog(catalog, it)?.id })
        assertEquals(listOf(1L, 3L, 1L), seeds.map { pickFromCatalog(reversed, it)?.id })
    }

    @Test
    fun `evita i brani ascoltati di recente finché può`() {
        repeat(10) { assertEquals(4L, pickAvoiding(catalog, "seme$it", setOf(1, 2, 3))?.id) }
        assertEquals(1L, pickAvoiding(catalog, "20261213", setOf(1, 2, 3, 4))?.id)
    }

    @Test
    fun `raccoglie i tag con almeno quattro brani, in ordine italiano`() {
        val covers = (1..6).map { "https://a.mzstatic.com/$it.jpg" }
        fun song(id: Int, artistId: String, tags: List<String>, year: Int?) =
            PublishedTrack(testTrack(id.toLong(), artistId, "Brano $id", year).copy(artwork = covers[id - 1]), artistId, 10 - id, tags)
        val tagged = PublishedCatalog(
            1, emptyList(),
            listOf(
                song(1, "a", listOf("Zeta", "Èra", "Pochi"), 1990),
                song(2, "a", listOf("Zeta", "Èra"), null),
                song(3, "b", listOf("Zeta", "Èra"), 1984),
                song(4, "c", listOf("Zeta", "Èra"), 2001),
                song(5, "d", listOf("Zeta"), null),
                song(6, "e", listOf("Pochi"), null),
            ),
        )
        val index = tagIndex(tagged)
        assertEquals(listOf("Èra", "Zeta"), index.tags.map { it.name })
        assertEquals(GameTag("Èra", 4, 1984, 2001, listOf(covers[3], covers[2], covers[1])), index.tags[0])
        assertEquals(6, index.total)
        assertEquals(6, index.count(listOf("Zeta", "Pochi")))
        assertEquals(0, index.count(emptyList()))
        assertEquals(4, index.covers.size)
        assertEquals(listOf(listOf(2L, 1L), listOf(3L), listOf(4L)), tagPools(tagged, listOf("Èra")).map { p -> p.map { it.id } })
        assertEquals(5, tagPools(tagged, emptyList()).size)
        assertEquals(0, tagIndex(null).total)
    }
}
