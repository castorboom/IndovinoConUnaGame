package it.indovinoconuna.app.core.catalog

import it.indovinoconuna.app.core.model.Round
import it.indovinoconuna.app.core.model.Track

enum class CatalogErrorKind { Rate, Network, Empty }

class CatalogException(val kind: CatalogErrorKind) : Exception(kind.name)

data class GameTag(
    val name: String,
    val count: Int,
    /** Primo e ultimo anno dei brani col tag, se noti. */
    val from: Int?,
    val to: Int?,
    /** Fino a 4 copertine dei brani più popolari col tag (artisti diversi), per la card "album". */
    val covers: List<String>,
)

class TagIndex(
    val tags: List<GameTag>,
    /** Brani in tutto il catalogo: si gioca con questi quando non si sceglie alcun tag. */
    val total: Int,
    /** Copertine per la card «Tutto il catalogo». */
    val covers: List<String>,
    private val counter: (Collection<String>) -> Int,
) {
    /** Quanti brani hanno almeno uno dei tag scelti. */
    fun count(selected: Collection<String>): Int = counter(selected)

    companion object {
        val Empty = TagIndex(emptyList(), 0, emptyList()) { 0 }
    }
}

/**
 * Catalogo musicale.
 * 1. Catalogo curato dal backoffice e pubblicato.
 * 2. Riserva: iTunes Search API, pubblica e senza chiavi, con anteprime da 30 s.
 */
interface CatalogRepository {
    /**
     * Sceglie una canzone a partire dal seme, evitando i brani in [avoid] quando possibile.
     * @throws CatalogException
     */
    suspend fun pickTrack(seed: String, avoid: Set<Long> = emptySet()): Track

    /**
     * Ricerca per il completamento automatico (vuota sotto i 3 caratteri).
     * @throws CatalogException
     */
    suspend fun searchTracks(term: String): List<Track>

    /** Tag del catalogo pubblicato. Ricontrolla sempre se c'è una versione nuova; non lancia mai. */
    suspend fun gameTags(): TagIndex

    /**
     * Prepara i round del Party con i brani che hanno almeno uno dei [tags] (nessuno = tutto il catalogo).
     * [onProgress] arriva solo con la riserva iTunes, nel contesto del chiamante.
     * @throws CatalogException
     */
    suspend fun prepareRounds(
        total: Int,
        tags: List<String>,
        onProgress: (done: Int, all: Int) -> Unit = { _, _ -> },
    ): List<Round>
}
