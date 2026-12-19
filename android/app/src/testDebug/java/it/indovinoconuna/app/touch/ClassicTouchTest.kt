package it.indovinoconuna.app.touch

import it.indovinoconuna.app.classic.ClassicScreen
import it.indovinoconuna.app.classic.ClassicStats
import it.indovinoconuna.app.classic.PLAYED_KEY
import it.indovinoconuna.app.classic.STATS_KEY
import it.indovinoconuna.app.core.catalog.CatalogErrorKind
import it.indovinoconuna.app.core.catalog.CatalogException
import it.indovinoconuna.app.core.storage.write
import it.indovinoconuna.app.testing.testPool
import it.indovinoconuna.app.testing.testTrack
import it.indovinoconuna.app.ui.MotionLevel
import org.junit.Assert.assertEquals
import org.junit.Test

/** Il gioco classico a ogni misura, con le barre di sistema. Le immagini si salvano con `-Pshots=cartella`. */
class ClassicTouchTest : TouchTest() {
    private val found = mutableListOf<String>()

    private fun look(scene: String) {
        page("08-classico-$scene")
        troubles().mapTo(found) { "$device $scene: $it" }
    }

    private fun open() = show(MotionLevel.Reduced) { ClassicScreen(nav) }

    @Test
    fun `nessuna pagina ha testi spezzati o comandi piccoli`() {
        onEveryDevice {
            graph.store.entries.clear()
            graph.catalog.picks = listOf(testTrack(1, "Raffaella Carrà", "A far l'amore comincia tu (Remastered 2011)"))
            graph.catalog.results = testPool("Elisa", 10) + testPool("Nek", 20)
            open()
            look("istruzioni")
            tap("Inizia")
            look("inizio")
            tap("Cerca la canzone")
            type("elisa")
            pass(600)
            look("ricerca")
            keyboard(if (device == Device.PhoneLand) 180 else 300)
            look("tastiera")
            keyboard(0)
            tap("Elisa – Elisa canzone 0")
            tap("Conferma")
            repeat(4) { tap("Salta") }
            look("ultimo")
            tap("Non la so")
            look("risultato")
            graph.store.write(PLAYED_KEY, true)
            graph.store.write(STATS_KEY, ClassicStats(listOf(1, 4, 12, 7, 3, 2), 5))
            open()
            tap("Statistiche")
            look("statistiche")
            tap("Chiudi")
            tap("Contatti")
            look("contatti")
            graph.store.entries.clear()
            graph.store.write(PLAYED_KEY, true)
            graph.catalog.failure = CatalogException(CatalogErrorKind.Network)
            open()
            look("errore")
            graph.catalog.failure = null
        }
        assertEquals("", found.distinct().joinToString("\n"))
    }
}
