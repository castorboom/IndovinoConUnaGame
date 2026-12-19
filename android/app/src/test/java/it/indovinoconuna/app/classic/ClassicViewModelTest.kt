package it.indovinoconuna.app.classic

import it.indovinoconuna.app.core.catalog.CatalogErrorKind
import it.indovinoconuna.app.core.catalog.CatalogException
import it.indovinoconuna.app.core.model.Track
import it.indovinoconuna.app.core.stats.StatField
import it.indovinoconuna.app.testing.FakeGraph
import it.indovinoconuna.app.testing.testTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ClassicViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val graph = FakeGraph(scope)
    private val luce = testTrack(1, "Elisa", "Luce")
    private val laura = testTrack(2, "Nek", "Laura non c'è")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        graph.catalog.picks = listOf(luce, laura)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.start() = ClassicViewModel(graph).also { runCurrent() }
    private val ClassicViewModel.game get() = (state as ClassicState.Ready).game
    private fun ClassicViewModel.answer(track: Track) {
        search.choose(track)
        confirm()
    }

    @Test
    fun `sceglie una canzone, la salva e la ricorda`() = scope.runTest {
        val vm = ClassicViewModel(graph)
        assertEquals(ClassicState.Loading, vm.state)
        runCurrent()
        assertEquals(Game(luce), vm.game)
        assertEquals(Game(luce), graph.store.classicGame())
        assertEquals(listOf(1L), graph.store.recentTracks())
        assertEquals(listOf(luce.previewUrl), graph.clipPlayer.loaded)
    }

    @Test
    fun `dopo un riavvio la canzone non cambia, nemmeno senza tentativi`() = scope.runTest {
        start()
        val again = start()
        assertEquals(luce, again.game.track)
        again.skip()
        assertEquals(Game(luce, listOf(Guess.Skip)), start().game)
    }

    @Test
    fun `una partita finita resta sul risultato e conta una volta sola`() = scope.runTest {
        val vm = start()
        vm.skip()
        vm.answer(luce)
        assertTrue(vm.game.won)
        vm.skip()
        vm.answer(luce)
        val again = start()
        assertTrue(again.game.won)
        assertEquals(listOf(1L to listOf(StatField.cp, StatField.cw, StatField.c1)), graph.stats.recorded)
        assertEquals(ClassicStats(listOf(0, 1, 0, 0, 0, 0)), again.stats)
    }

    @Test
    fun `sei tentativi sbagliati perdono`() = scope.runTest {
        val vm = start()
        repeat(5) { vm.answer(laura) }
        assertTrue(graph.stats.recorded.isEmpty())
        vm.skip()
        assertFalse(vm.game.won)
        assertEquals(listOf(1L to listOf(StatField.cp)), graph.stats.recorded)
        assertEquals(1, graph.store.classicStats().fails)
    }

    @Test
    fun `vale anche un'altra versione della stessa canzone`() = scope.runTest {
        val vm = start()
        vm.answer(testTrack(99, "Elisa", "Luce (Live)"))
        assertEquals(Guess.Correct("Elisa – Luce (Live)"), vm.game.guesses.single())
    }

    @Test
    fun `senza una canzone scelta Conferma non fa nulla`() = scope.runTest {
        val vm = start()
        vm.search.type("luce")
        vm.confirm()
        assertTrue(vm.game.guesses.isEmpty())
    }

    @Test
    fun `un tentativo ferma l'audio e svuota la ricerca`() = scope.runTest {
        val vm = start()
        vm.togglePlay()
        vm.answer(laura)
        assertFalse(graph.clipPlayer.playing.value)
        assertEquals("", vm.search.text)
        assertNull(vm.search.picked)
        vm.togglePlay()
        assertEquals(listOf(1, 2), graph.clipPlayer.plays)
        vm.togglePlay()
        assertFalse(graph.clipPlayer.playing.value)
        vm.answer(luce)
        vm.togglePlay()
        assertEquals(30, graph.clipPlayer.plays.last())
    }

    @Test
    fun `un'altra canzone solo a partita finita`() = scope.runTest {
        val vm = start()
        vm.another()
        runCurrent()
        assertEquals(luce, vm.game.track)
        vm.answer(luce)
        vm.another()
        runCurrent()
        assertEquals(Game(laura), vm.game)
        assertEquals(listOf(2L, 1L), graph.store.recentTracks())
    }

    @Test
    fun `se la scelta fallisce si riprova`() = scope.runTest {
        graph.catalog.failure = CatalogException(CatalogErrorKind.Rate)
        val vm = start()
        assertEquals(ClassicState.Failed(CatalogErrorKind.Rate), vm.state)
        assertNull(graph.store.classicGame())
        assertTrue(graph.store.recentTracks().isEmpty())
        graph.catalog.failure = null
        vm.retry()
        runCurrent()
        assertEquals(luce, vm.game.track)
    }

    @Test
    fun `le istruzioni si aprono da sole solo la prima volta`() = scope.runTest {
        val vm = start()
        assertTrue(vm.firstTime)
        vm.helpSeen()
        assertFalse(start().firstTime)
    }

    // ---- Ricerca -----------------------------------------------------------

    @Test
    fun `cerca da tre caratteri e solo quando si smette di scrivere`() = scope.runTest {
        graph.catalog.results = listOf(luce)
        val search = start().search
        search.type("lu")
        assertTrue(search.tooShort)
        advanceTimeBy(1_000)
        search.type("luc")
        advanceTimeBy(SEARCH_DEBOUNCE - 1)
        search.type("luce")
        advanceTimeBy(SEARCH_DEBOUNCE - 1)
        runCurrent()
        assertTrue(graph.catalog.searched.isEmpty())
        assertEquals(SearchStatus.Loading, search.status)
        search.type("luce ") // lo spazio in fondo non fa ripartire l'attesa
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("luce"), graph.catalog.searched)
        assertEquals(listOf(luce), search.options)
        search.type("lu")
        assertTrue(search.options.isEmpty())
        assertFalse(search.active)
    }

    @Test
    fun `una ricerca nuova annulla quella in corso`() = scope.runTest {
        var cancelled = false
        val search = SongSearchState(this) { term ->
            if (term == "lenta") {
                try {
                    awaitCancellation()
                } finally {
                    cancelled = true
                }
            }
            listOf(laura)
        }
        search.type("lenta")
        advanceTimeBy(SEARCH_DEBOUNCE + 1)
        assertFalse(cancelled)
        search.type("laura")
        runCurrent()
        assertTrue(cancelled)
        advanceTimeBy(SEARCH_DEBOUNCE + 1)
        assertEquals(listOf(laura), search.options)
    }

    @Test
    fun `scelta la canzone non cerca più, e modificare il testo la toglie`() = scope.runTest {
        val search = start().search
        search.type("laura")
        search.choose(laura)
        advanceTimeBy(1_000)
        assertTrue(graph.catalog.searched.isEmpty())
        assertEquals("Nek – Laura non c'è", search.text)
        assertFalse(search.active)
        search.type("Nek – Laura non c'")
        assertNull(search.picked)
        advanceTimeBy(1_000)
        assertEquals(1, graph.catalog.searched.size)
    }

    @Test
    fun `spiega perché non ci sono suggerimenti`() = scope.runTest {
        val search = start().search
        fun message(term: String): String? {
            search.type(term)
            advanceTimeBy(1_000)
            return searchMessage(search.status, search.options.size)
        }
        assertEquals("Nessuna corrispondenza", message("boh"))
        graph.catalog.failure = CatalogException(CatalogErrorKind.Rate)
        assertEquals("Troppe ricerche: riprova tra qualche secondo.", message("boh1"))
        graph.catalog.failure = CatalogException(CatalogErrorKind.Network)
        assertEquals("Ricerca non disponibile: controlla la connessione.", message("boh2"))
        graph.catalog.failure = null
        graph.catalog.results = listOf(luce)
        assertNull(message("luce"))
    }
}
