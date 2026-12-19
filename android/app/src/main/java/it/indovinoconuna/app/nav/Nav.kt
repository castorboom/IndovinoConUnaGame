package it.indovinoconuna.app.nav

import it.indovinoconuna.app.core.party.CODE_LENGTH
import it.indovinoconuna.app.core.party.cleanCode
import kotlinx.serialization.Serializable

sealed interface Route {
    @Serializable
    data object Home : Route

    @Serializable
    data object Classic : Route

    @Serializable
    data object PartyHost : Route

    @Serializable
    data class PartyPlay(val code: String = "") : Route

    @Serializable
    data class PartyScreen(val code: String = "") : Route

    @Serializable
    data object Licenses : Route
}

interface AppNavigator {
    /** false sulla TV: lì non si apre mai un browser. */
    val canOpenLinks: Boolean

    /** Apre la schermata (una sola copia in cima alla pila). */
    fun open(route: Route)
    fun back()
    fun home()
    fun openUrl(url: String)
    fun share(text: String)
}

/** Percorso del sito → schermata: "/party/play/abcd" → PartyPlay("ABCD"). null se non è una pagina del gioco. */
fun routeForPath(path: String): Route? {
    val parts = path.substringBefore('?').substringBefore('#').split('/').filter { it.isNotEmpty() }
    val code = parts.getOrNull(2)?.let(::cleanCode)?.takeIf { it.length == CODE_LENGTH }.orEmpty()
    return when {
        parts.isEmpty() -> Route.Home
        parts[0] != "party" -> null
        parts.size == 1 -> Route.Home
        parts[1] == "host" -> Route.PartyHost
        parts[1] == "play" -> Route.PartyPlay(code)
        parts[1] == "screen" -> Route.PartyScreen(code)
        else -> Route.Home
    }
}

/** Sulla TV non c'è il gioco classico e non si risponde: si torna alla Home, da qualunque parte arrivi la richiesta. */
fun Route.forDevice(isTv: Boolean): Route =
    if (isTv && (this == Route.Classic || this is Route.PartyPlay)) Route.Home else this
