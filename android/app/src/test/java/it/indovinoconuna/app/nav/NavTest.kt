package it.indovinoconuna.app.nav

import org.junit.Assert.assertEquals
import org.junit.Test

class NavTest {
    @Test
    fun `traduce i percorsi del sito`() {
        mapOf(
            "" to Route.Home,
            "/" to Route.Home,
            "/party" to Route.Home,
            "/party/host" to Route.PartyHost,
            "/party/play" to Route.PartyPlay(),
            "/party/play/abcd" to Route.PartyPlay("ABCD"),
            "/party/play/ABCD/" to Route.PartyPlay("ABCD"),
            "/party/play/ab" to Route.PartyPlay(),
            "/party/screen/AB2D?x=1" to Route.PartyScreen("AB2D"),
            "/admin" to null,
        ).forEach { (path, route) -> assertEquals(path, route, routeForPath(path)) }
    }

    @Test
    fun `sulla TV il gioco classico e il giocatore tornano alla Home`() {
        assertEquals(Route.Home, Route.PartyPlay("ABCD").forDevice(isTv = true))
        assertEquals(Route.PartyPlay("ABCD"), Route.PartyPlay("ABCD").forDevice(isTv = false))
        assertEquals(Route.Home, Route.Classic.forDevice(isTv = true))
        assertEquals(Route.Classic, Route.Classic.forDevice(isTv = false))
        assertEquals(Route.PartyScreen("ABCD"), Route.PartyScreen("ABCD").forDevice(isTv = true))
    }
}
