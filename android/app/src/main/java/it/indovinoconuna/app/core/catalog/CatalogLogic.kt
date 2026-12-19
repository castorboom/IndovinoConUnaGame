package it.indovinoconuna.app.core.catalog

import it.indovinoconuna.app.core.model.PublishedArtist
import it.indovinoconuna.app.core.model.PublishedCatalog
import it.indovinoconuna.app.core.model.PublishedTrack
import it.indovinoconuna.app.core.model.Track
import it.indovinoconuna.app.core.net.ARTWORK_HOSTS
import it.indovinoconuna.app.core.net.PREVIEW_HOSTS
import it.indovinoconuna.app.core.net.httpsUrl
import it.indovinoconuna.app.core.net.thumb
import it.indovinoconuna.app.core.party.songKey
import it.indovinoconuna.app.core.rng.seeded
import it.indovinoconuna.app.core.rng.shuffle
import it.indovinoconuna.app.core.text.baseTitle
import it.indovinoconuna.app.core.text.isAlternateVersion
import it.indovinoconuna.app.core.text.jsTrim
import it.indovinoconuna.app.core.text.normalize
import it.indovinoconuna.app.core.text.primaryArtist
import java.text.Collator
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val MAX_PER_ARTIST = 40
private const val MAX_SEARCH = 12
private const val TOP_TRACKS = 15

/** I tag con meno brani di così non bastano per un round. */
private const val MIN_TAG_TRACKS = 4

private val roster: Set<String> by lazy { ARTISTS.mapTo(HashSet(), ::normalize) }

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.number(key: String): Double? =
    (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull()?.takeIf { it.isFinite() }

private fun JsonObject.long(key: String): Long? =
    (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toLongOrNull() ?: number(key)?.toLong()

/** Valida un risultato di iTunes: tutto ciò che arriva dalla rete è non fidato. */
fun parseItunesTrack(raw: JsonElement?): Track? {
    val o = raw as? JsonObject ?: return null
    if (o.string("kind") != "song") return null
    val id = o.long("trackId") ?: return null
    val title = o.string("trackName") ?: return null
    val artist = o.string("artistName") ?: return null
    if (title.length > 200 || artist.length > 200 || title.jsTrim().isEmpty() || artist.jsTrim().isEmpty()) return null
    return Track(
        id = id,
        title = title.jsTrim(),
        artist = artist.jsTrim(),
        previewUrl = httpsUrl(o.string("previewUrl"), PREVIEW_HOSTS) ?: return null,
        artwork = httpsUrl(o.string("artworkUrl100"), ARTWORK_HOSTS)?.let { thumb(it, 600) }.orEmpty(),
        url = httpsUrl(o.string("trackViewUrl"), listOf("apple.com")).orEmpty(),
    )
}

/** I brani di una risposta di iTunes (vuoto se il corpo non è quello atteso). */
internal fun parseItunesResults(body: String): List<Track> =
    ((parseJson(body) as? JsonObject)?.get("results") as? JsonArray).orEmpty().mapNotNull(::parseItunesTrack)

/** Brano del catalogo pubblicato. Il sito affida il controllo degli host alla CSP; qui va fatto a mano. */
fun parsePublishedTrack(raw: JsonElement?): PublishedTrack? {
    val o = raw as? JsonObject ?: return null
    val artwork = o.string("artwork") ?: return null
    val url = o.string("url") ?: return null
    return PublishedTrack(
        track = Track(
            id = o.long("id") ?: return null,
            title = o.string("title") ?: return null,
            artist = o.string("artist") ?: return null,
            previewUrl = httpsUrl(o.string("previewUrl"), PREVIEW_HOSTS) ?: return null,
            artwork = httpsUrl(artwork, ARTWORK_HOSTS).orEmpty(),
            url = httpsUrl(url, listOf("apple.com")).orEmpty(),
            year = o.long("year")?.toInt()?.takeIf { it > 0 },
        ),
        artistId = o.string("artistId") ?: return null,
        rank = o.number("rank")?.toInt() ?: return null,
        tags = (o["tags"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { t -> t.isString }?.content },
    )
}

internal class PublishedMeta(val version: Long, val chunks: Int, val artists: List<PublishedArtist>)

internal fun parsePublishedMeta(raw: JsonElement?): PublishedMeta? {
    val o = raw as? JsonObject ?: return null
    if (o.number("tracks") == null) return null
    val rawArtists = o["artists"] as? JsonArray ?: return null
    val artists = rawArtists.map { item ->
        val artist = item as? JsonObject ?: return null
        PublishedArtist(artist.string("id") ?: return null, artist.string("name") ?: return null)
    }
    return PublishedMeta(o.long("version") ?: return null, o.number("chunks")?.toInt() ?: return null, artists)
}

/** Ogni documento pubblicato ha un solo campo `data`: il JSON come stringa. */
internal fun parsePublishedDoc(body: String): JsonElement? {
    val fields = (parseJson(body) as? JsonObject)?.get("fields") as? JsonObject
    return (fields?.get("data") as? JsonObject)?.string("stringValue")?.let(::parseJson)
}

private fun parseJson(text: String): JsonElement? = runCatching { Json.parseToJsonElement(text) }.getOrNull()

private fun dedupe(tracks: List<Track>): List<Track> = tracks.distinctBy(::songKey)

private fun byArtist(track: Track, artist: String): Boolean {
    val wanted = normalize(artist)
    return normalize(track.artist) == wanted || normalize(primaryArtist(track.artist)) == wanted
}

/** Brani più popolari di un artista fra i risultati di iTunes: versioni originali, senza doppioni. */
internal fun artistTracks(found: List<Track>, artist: String): List<Track> =
    dedupe(found.filter { byArtist(it, artist) && !isAlternateVersion(it.title) }).take(MAX_PER_ARTIST)

/** Sceglie fra i primi brani del primo artista che ne ha, con lo stesso sorteggio per tutti. */
internal fun pickTop(tracks: List<Track>, pick: Double): Track? {
    val top = tracks.take(TOP_TRACKS)
    return top.getOrNull((pick * top.size).toInt())
}

internal fun publishedByArtist(catalog: PublishedCatalog, artistId: String): List<Track> =
    catalog.tracks.filter { it.artistId == artistId }
        .sortedWith(compareBy<PublishedTrack> { it.rank }.thenBy { it.track.id })
        .map { it.track }

/** Scelta deterministica dal catalogo pubblicato (indipendente dall'ordine di pubblicazione). */
fun pickFromCatalog(catalog: PublishedCatalog, seed: String): Track? {
    val rnd = seeded(seed)
    val order = shuffle(catalog.artists.sortedBy { it.id }, rnd)
    val pick = rnd()
    return order.take(10).firstNotNullOfOrNull { pickTop(publishedByArtist(catalog, it.id), pick) }
}

/** Come [pickFromCatalog], ma con altri semi finché non esce un brano fuori da [avoid]. */
internal fun pickAvoiding(catalog: PublishedCatalog, seed: String, avoid: Set<Long>): Track? {
    var first: Track? = null
    for (n in 0 until 20) {
        val track = pickFromCatalog(catalog, if (n == 0) seed else "$seed:$n") ?: break
        if (track.id !in avoid) return track
        if (first == null) first = track
    }
    return first
}

/** Ricerca nel catalogo pubblicato: ogni parola digitata deve comparire in titolo o artista. */
fun searchPublished(catalog: PublishedCatalog, term: String): List<Track> {
    val words = normalize(term).split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    val scored = catalog.tracks.mapNotNull { t ->
        val title = normalize(t.track.title)
        val hay = "$title ${normalize(t.track.artist)}"
        if (!words.all { it in hay }) return@mapNotNull null
        t.track to (if (title.startsWith(words[0])) 0 else 1000) + t.rank
    }
    return cleanRows(scored.sortedBy { it.second }.map { it.first })
}

/**
 * Una sola riga per canzone: album, remaster e versioni live diverse dello stesso brano
 * vengono fuse e mostrate col titolo "pulito", così non serve azzeccare anche l'edizione
 * giusta. Restano solo gli artisti del gioco.
 */
fun dedupeSearch(found: List<Track>): List<Track> = cleanRows(
    found.filter { normalize(it.artist) in roster || normalize(primaryArtist(it.artist)) in roster },
)

private fun cleanRows(tracks: List<Track>): List<Track> =
    dedupe(tracks).take(MAX_SEARCH).map { it.copy(title = baseTitle(it.title)) }

/** Copertine dei brani più popolari, una per artista: il mosaico della card di un tag. */
private fun pickCovers(tracks: List<PublishedTrack>): List<String> = tracks.asSequence()
    .filter { it.track.artwork.isNotEmpty() }
    .sortedBy { it.rank }
    .fold(LinkedHashMap<String, String>()) { covers, t ->
        if (covers.size < 4 && t.artistId !in covers && !covers.containsValue(t.track.artwork)) covers[t.artistId] = t.track.artwork
        covers
    }.values.toList()

internal fun tagIndex(catalog: PublishedCatalog?): TagIndex {
    val tracks = catalog?.tracks.orEmpty()
    if (tracks.isEmpty()) return TagIndex.Empty
    val byTag = LinkedHashMap<String, MutableList<PublishedTrack>>()
    for (t in tracks) for (name in t.tags) byTag.getOrPut(name) { mutableListOf() } += t
    val italian = Collator.getInstance(Locale.ITALIAN)
    val tags = byTag.filterValues { it.size >= MIN_TAG_TRACKS }
        .map { (name, list) ->
            val years = list.mapNotNull { it.track.year }
            GameTag(name, list.size, years.minOrNull(), years.maxOrNull(), pickCovers(list))
        }
        .sortedWith { a, b -> italian.compare(a.name, b.name) }
    return TagIndex(tags, tracks.size, pickCovers(tracks)) { selected -> tracks.count { t -> t.tags.any { it in selected } } }
}

/** Brani raggruppati per artista: quelli con almeno uno dei tag scelti (nessun tag = tutto il catalogo). */
internal fun tagPools(catalog: PublishedCatalog, selected: List<String>): List<List<Track>> = catalog.tracks
    .filter { t -> selected.isEmpty() || t.tags.any { it in selected } }
    .groupBy { it.artistId }
    .values.map { list -> list.sortedBy { it.rank }.map { it.track } }
