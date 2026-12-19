package it.indovinoconuna.app.home

/**
 * Le voci già pronte. Gioca da solo e Partecipa arrivano con telefoni e tablet;
 * sulla TV il gioco classico non c'è e non ci sarà.
 */
internal enum class HomeEntry { Screen, Host, About, Licenses }

/** Le card del gioco: sulla TV prima lo Schermo, sul touch prima la Regia, come sul sito. */
internal fun homeCards(isTv: Boolean): List<HomeEntry> =
    if (isTv) listOf(HomeEntry.Screen, HomeEntry.Host) else listOf(HomeEntry.Host, HomeEntry.Screen)

/** Dove parte il telecomando: l'ultima voce aperta, o lo Schermo. Senza server di gioco lo Schermo è spento. */
internal fun homeFocus(last: HomeEntry?, online: Boolean): HomeEntry {
    val wanted = last ?: HomeEntry.Screen
    return if (wanted == HomeEntry.Screen && !online) HomeEntry.Host else wanted
}
