package it.indovinoconuna.app.party.join

import it.indovinoconuna.app.core.party.CODE_LENGTH
import it.indovinoconuna.app.core.party.cleanCode
import it.indovinoconuna.app.nav.Route
import it.indovinoconuna.app.nav.routeForPath
import java.net.URI

/** Un nostro link è molto più corto: il resto non si guarda nemmeno. */
private const val MAX_QR = 200

/**
 * Codice della stanza contenuto in un QR: il link «sito/party/play/CODICE» del nostro sito o il solo codice.
 * null per tutto il resto. Un QR può averlo fatto chiunque: il codice deve essere scritto per intero, non ricavato.
 */
internal fun roomCodeFromQr(content: String, publicHost: String): String? {
    if (content.length > MAX_QR) return null
    val text = content.trim()
    exactCode(text)?.let { return it }
    val uri = runCatching { URI(text) }.getOrNull() ?: return null
    if (uri.scheme?.lowercase() !in setOf("http", "https")) return null
    val site = uri.rawAuthority?.lowercase() ?: return null
    if (site != publicHost.lowercase() && site != "www.${publicHost.lowercase()}") return null
    val path = uri.rawPath?.trimEnd('/') ?: return null
    val code = exactCode(path.substringAfterLast('/')) ?: return null
    return code.takeIf { path.count { it == '/' } == 3 && routeForPath(path) == Route.PartyPlay(code) }
}

private fun exactCode(text: String): String? =
    cleanCode(text).takeIf { it.length == CODE_LENGTH && it.equals(text, ignoreCase = true) }
