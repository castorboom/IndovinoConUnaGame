package it.indovinoconuna.app.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeLogicTest {
    @Test
    fun `sulla TV lo Schermo viene prima`() {
        assertEquals(listOf(HomeEntry.Screen, HomeEntry.Host), homeCards(isTv = true))
        assertEquals(listOf(HomeEntry.Host, HomeEntry.Screen), homeCards(isTv = false))
    }

    @Test
    fun `il fuoco parte dallo Schermo o dall'ultima voce aperta`() {
        assertEquals(HomeEntry.Screen, homeFocus(null, online = true))
        assertEquals(HomeEntry.Licenses, homeFocus(HomeEntry.Licenses, online = true))
        // Una card spenta non prende il fuoco.
        assertEquals(HomeEntry.Host, homeFocus(null, online = false))
        assertEquals(HomeEntry.Host, homeFocus(HomeEntry.Screen, online = false))
    }
}
