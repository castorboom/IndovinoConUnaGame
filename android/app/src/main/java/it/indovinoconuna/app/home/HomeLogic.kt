package it.indovinoconuna.app.home

/** Le voci della Home. Sulla TV il gioco classico e la pagina del giocatore non ci sono e non ci saranno. */
internal enum class HomeEntry { Solo, Play, Screen, Host, About, Licenses }

/** Le card del gioco: sulla TV prima lo Schermo, sul touch prima ciò che si fa da soli col telefono in mano. */
internal fun homeCards(isTv: Boolean): List<HomeEntry> =
    if (isTv) {
        listOf(HomeEntry.Screen, HomeEntry.Host)
    } else {
        listOf(HomeEntry.Solo, HomeEntry.Play, HomeEntry.Host, HomeEntry.Screen)
    }

/** Senza server di gioco restano il gioco da soli e la partita in presenza. */
internal fun homeEnabled(entry: HomeEntry, online: Boolean): Boolean =
    online || (entry != HomeEntry.Play && entry != HomeEntry.Screen)

/** Dove parte il telecomando: l'ultima voce aperta, o lo Schermo. Senza server di gioco lo Schermo è spento. */
internal fun homeFocus(last: HomeEntry?, online: Boolean): HomeEntry {
    val wanted = last ?: HomeEntry.Screen
    return if (wanted == HomeEntry.Screen && !online) HomeEntry.Host else wanted
}
