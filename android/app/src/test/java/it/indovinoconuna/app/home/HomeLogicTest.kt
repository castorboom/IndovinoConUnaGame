package it.indovinoconuna.app.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeLogicTest {
    @Test
    fun `sulla TV lo Schermo viene prima`() {
        assertEquals(listOf(HomeEntry.Screen, HomeEntry.Host), homeCards(isTv = true))
    }

    @Test
    fun `sul touch quattro card, e senza server restano accese quelle che non ne hanno bisogno`() {
        val cards = homeCards(isTv = false)
        assertEquals(listOf(HomeEntry.Solo, HomeEntry.Play, HomeEntry.Host, HomeEntry.Screen), cards)
        assertEquals(cards, cards.filter { homeEnabled(it, online = true) })
        assertEquals(listOf(HomeEntry.Solo, HomeEntry.Host), cards.filter { homeEnabled(it, online = false) })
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
