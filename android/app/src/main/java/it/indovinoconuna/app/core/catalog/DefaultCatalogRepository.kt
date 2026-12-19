package it.indovinoconuna.app.core.catalog

import it.indovinoconuna.app.core.model.PublishedCatalog
import it.indovinoconuna.app.core.model.Round
import it.indovinoconuna.app.core.model.Track
import it.indovinoconuna.app.core.party.buildRounds
import it.indovinoconuna.app.core.rng.seeded
import it.indovinoconuna.app.core.rng.shuffle
import it.indovinoconuna.app.core.text.normalize
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DefaultCatalogRepository(
    private val published: PublishedSource,
    private val itunes: ItunesSource,
    private val work: CoroutineDispatcher = Dispatchers.Default,
) : CatalogRepository {

    override suspend fun pickTrack(seed: String, avoid: Set<Long>): Track {
        val catalog = published.load()
        if (catalog != null) withContext(work) { pickAvoiding(catalog, seed, avoid) }?.let { return it }
        val rnd = seeded(seed)
        val order = shuffle(ARTISTS, rnd)
        val pick = rnd()
        for (artist in order.take(5)) pickTop(itunes.tracksByArtist(artist), pick)?.let { return it }
        throw CatalogException(CatalogErrorKind.Empty)
    }

    override suspend fun searchTracks(term: String): List<Track> {
        if (normalize(term).length < 3) return emptyList()
        val catalog = published.load() ?: return itunes.search(term)
        return withContext(work) { searchPublished(catalog, term) }
    }

    override suspend fun gameTags(): TagIndex {
        val catalog = published.load(fresh = true)
        return withContext(work) { tagIndex(catalog) }
    }

    override suspend fun prepareRounds(total: Int, tags: List<String>, onProgress: (done: Int, all: Int) -> Unit): List<Round> {
        val catalog = published.load()
        val tagsOf = catalog?.tracks.orEmpty().associate { it.track.id to it.tags }
        val known = { track: Track -> tagsOf[track.id].orEmpty() }
        if (catalog != null) {
            // Col catalogo pubblicato è tutto già in memoria: niente richieste a iTunes.
            val rounds = withContext(work) {
                val pools = tagPools(catalog, tags)
                if (pools.isEmpty()) null else buildRounds(shuffle(pools), total, extra = catalog.tracks.map { it.track }, tags = known)
            }
            if (rounds != null) return rounds
        }
        // Come sul sito: se i tag scelti non trovano nulla si ripiega su tutti gli artisti, senza errori.
        val names = catalog?.artists?.map { it.name }?.ifEmpty { null } ?: ARTISTS
        val artists = shuffle(names).take(minOf(total, 15) + 2) // ogni artista è una richiesta a iTunes: nelle partite lunghe si ripetono
        val pools = mutableListOf<List<Track>>()
        var failure: CatalogException? = null
        for ((i, artist) in artists.withIndex()) {
            try {
                pools += tracksByArtist(catalog, artist)
            } catch (e: CatalogException) {
                failure = e
                break // usiamo ciò che abbiamo già scaricato
            }
            onProgress(i + 1, artists.size)
        }
        return try {
            withContext(work) { buildRounds(pools, total, tags = known) }
        } catch (e: CatalogException) {
            throw failure ?: e
        }
    }

    private suspend fun tracksByArtist(catalog: PublishedCatalog?, name: String): List<Track> {
        val wanted = normalize(name)
        val known = catalog?.artists?.firstOrNull { normalize(it.name) == wanted || it.id == name }
        return if (catalog != null && known != null) publishedByArtist(catalog, known.id) else itunes.tracksByArtist(name)
    }
}
