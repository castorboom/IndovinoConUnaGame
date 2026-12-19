package it.indovinoconuna.app.core.nearby

import kotlinx.coroutines.flow.Flow

/**
 * Gli annunci sulla rete locale, ridotti al solo nome: basta quello per sapere codice e dispositivo.
 * Così non si «risolve» mai un servizio, che prima di Android 14 riesce uno alla volta e spesso fallisce.
 */
internal interface Mdns {
    /** I nomi trovati e persi finché si raccoglie. Fallisce se il sistema rifiuta o interrompe la ricerca. */
    fun discover(): Flow<MdnsEvent>

    /** Annuncia [name] finché non viene annullata. Fallisce se il sistema rifiuta o interrompe l'annuncio. */
    suspend fun register(name: String): Nothing
}

internal sealed interface MdnsEvent {
    val name: String

    data class Found(override val name: String) : MdnsEvent
    data class Lost(override val name: String) : MdnsEvent
}

internal class MdnsException(message: String) : Exception(message)
