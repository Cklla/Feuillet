package fr.cklla.feuillet.ui.recherche

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.domain.model.SynopsisSource
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.domain.repository.BookSearchRepository
import fr.cklla.feuillet.domain.repository.SearchOutcome
import fr.cklla.feuillet.domain.repository.SearchSource
import fr.cklla.feuillet.domain.search.SearchResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
class RechercheViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private class FakeSearch : BookSearchRepository {
        val queries = mutableListOf<String>()
        val coverCalls = mutableListOf<String>()
        var answer: suspend (String) -> SearchOutcome = { SearchOutcome(emptyList()) }
        override suspend fun search(query: String): SearchOutcome { queries += query; return answer(query) }
        override suspend fun withCover(result: SearchResult): SearchResult {
            coverCalls += result.key
            return result.copy(coverUrl = "https://exemple.test/${result.key}.jpg")
        }
    }

    private class FakeBooks : BookRepository {
        val library = MutableStateFlow<List<Book>>(emptyList())
        val added = mutableListOf<Book>()
        var fail = false
        var gate: CompletableDeferred<Unit>? = null
        override fun observeBooks(): Flow<List<Book>> = library
        override suspend fun addBook(book: Book): Resource<String> {
            gate?.await()
            added += book
            if (fail) return Resource.Error("échec")
            library.value = library.value + book.copy(id = "id${added.size}")
            return Resource.Success("id${added.size}")
        }
        override fun observeBookById(id: String): Flow<Book?> = library.map { l -> l.find { it.id == id } }
        override fun observeSagas(): Flow<List<Saga>> = MutableStateFlow(emptyList())
        override fun observeSagaById(id: String): Flow<Saga?> = MutableStateFlow(null)
        override suspend fun updateBook(book: Book): Resource<Unit> = error("non utilisé")
        override suspend fun updateSynopsis(id: String, synopsis: String?, source: SynopsisSource, fetchedAt: Long): Resource<Unit> = error("non utilisé")
        override suspend fun deleteBook(id: String): Resource<Unit> = error("non utilisé")
        override suspend fun addSaga(saga: Saga): Resource<String> = error("non utilisé")
        override suspend fun updateSaga(saga: Saga): Resource<Unit> = error("non utilisé")
        override suspend fun deleteSaga(id: String): Resource<Unit> = error("non utilisé")
        override suspend fun setStatus(id: String, status: ReadStatus): Resource<Unit> = error("non utilisé")
        override suspend fun setFinishedYear(id: String, year: Int): Resource<Unit> = error("non utilisé")
        override suspend fun setRating(id: String, rating: Int?): Resource<Unit> = error("non utilisé")
        override suspend fun setNotes(id: String, notes: String): Resource<Unit> = error("non utilisé")
        override suspend fun setOwnsPaper(id: String, owns: Boolean): Resource<Unit> = error("non utilisé")
        override suspend fun setOwnsDigital(id: String, owns: Boolean): Resource<Unit> = error("non utilisé")
        override suspend fun setVolumeCount(id: String, count: Int?): Resource<Unit> = error("non utilisé")
    }

    private fun roman(key: String, title: String = "Shining") = SearchResult(key = key, kind = BookKind.ROMAN, title = title, authors = listOf("Stephen King"), isbn13 = null)

    private fun TestScope.viewModel(search: FakeSearch, books: FakeBooks = FakeBooks()): RechercheViewModel {
        val vm = RechercheViewModel(search, books)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect { } }
        return vm
    }

    @Test
    fun `une saisie trop courte ne lance rien et vider le champ remet l'ecran a zero`() = runTest(dispatcher) {
        val search = FakeSearch().apply { answer = { SearchOutcome(listOf(roman("a"))) } }
        val vm = viewModel(search)
        vm.onQueryChange("Sh")
        advanceTimeBy(5_000)
        assertTrue(search.queries.isEmpty())

        vm.onQueryChange("Shining")
        advanceTimeBy(800); runCurrent()
        assertEquals(1, vm.uiState.value.items.size)

        vm.onQueryChange("")
        runCurrent()
        assertEquals(SearchPhase.Idle, vm.uiState.value.phase)
        assertTrue(vm.uiState.value.items.isEmpty())
    }

    @Test
    fun `la frappe rapide ne lance qu'une recherche, sur le dernier texte`() = runTest(dispatcher) {
        val search = FakeSearch()
        val vm = viewModel(search)
        for (text in listOf("Shi", "Shin", "Shini", "Shining")) { vm.onQueryChange(text); advanceTimeBy(300) }
        advanceTimeBy(1_000); runCurrent()
        assertEquals(listOf("Shining"), search.queries)
    }

    @Test
    fun `la touche de validation cherche tout de suite, a partir de deux caracteres`() = runTest(dispatcher) {
        val search = FakeSearch()
        val vm = viewModel(search)
        vm.onQueryChange("X"); vm.onSearchSubmit(); runCurrent()
        assertTrue(search.queries.isEmpty())
        vm.onQueryChange("Xi"); vm.onSearchSubmit(); runCurrent()
        assertEquals(listOf("Xi"), search.queries)
        advanceTimeBy(2_000); runCurrent()
        assertEquals("pas de seconde recherche différée après la validation", listOf("Xi"), search.queries)
    }

    @Test
    fun `une nouvelle saisie annule la recherche en cours et son resultat tardif est ignore`() = runTest(dispatcher) {
        val slow = CompletableDeferred<SearchOutcome>()
        val search = FakeSearch().apply { answer = { q -> if (q == "Lent") slow.await() else SearchOutcome(listOf(roman("rapide", "Rapide"))) } }
        val vm = viewModel(search)
        vm.onQueryChange("Lent"); vm.onSearchSubmit(); runCurrent()
        assertEquals(SearchPhase.Loading, vm.uiState.value.phase)
        vm.onQueryChange("Rapide"); vm.onSearchSubmit(); runCurrent()
        slow.complete(SearchOutcome(listOf(roman("lent", "Lent"))))
        runCurrent()
        assertEquals(listOf("rapide"), vm.uiState.value.items.map { it.result.key })
    }

    @Test
    fun `les sources muettes sont gardees dans l'etat, et une recherche qui plante les declare toutes muettes`() = runTest(dispatcher) {
        val search = FakeSearch().apply { answer = { SearchOutcome(emptyList(), setOf(SearchSource.MANGABAKA)) } }
        val vm = viewModel(search)
        vm.onQueryChange("Punpun"); vm.onSearchSubmit(); runCurrent()
        assertEquals(SearchPhase.Done("Punpun", setOf(SearchSource.MANGABAKA)), vm.uiState.value.phase)

        search.answer = { throw IllegalStateException("panne") }
        vm.onQueryChange("Autre"); vm.onSearchSubmit(); runCurrent()
        assertEquals(SearchPhase.Done("Autre", SearchSource.entries.toSet()), vm.uiState.value.phase)
        assertTrue(vm.uiState.value.items.isEmpty())
    }

    @Test
    fun `ajouter un resultat l'enregistre en A lire et le marque Ajoute`() = runTest(dispatcher) {
        val search = FakeSearch().apply { answer = { SearchOutcome(listOf(roman("a"))) } }
        val books = FakeBooks()
        val vm = viewModel(search, books)
        vm.onQueryChange("Shining"); vm.onSearchSubmit(); runCurrent()
        assertFalse(vm.uiState.value.items.single().added)

        vm.add("a"); runCurrent()
        assertEquals("A_LIRE", books.added.single().status.name)
        assertEquals("Shining", books.added.single().title)
        assertTrue(vm.uiState.value.items.single().added)
        assertFalse(vm.uiState.value.items.single().adding)
    }

    @Test
    fun `un double appui n'ajoute qu'une fois, meme pendant l'ecriture`() = runTest(dispatcher) {
        val search = FakeSearch().apply { answer = { SearchOutcome(listOf(roman("a"))) } }
        val books = FakeBooks().apply { gate = CompletableDeferred() }
        val vm = viewModel(search, books)
        vm.onQueryChange("Shining"); vm.onSearchSubmit(); runCurrent()
        vm.add("a"); runCurrent()
        assertTrue(vm.uiState.value.items.single().adding)
        vm.add("a"); runCurrent()
        books.gate!!.complete(Unit); runCurrent()
        vm.add("a"); runCurrent()
        assertEquals(1, books.added.size)
    }

    @Test
    fun `un ajout refuse est signale une fois et ne marque pas le livre`() = runTest(dispatcher) {
        val search = FakeSearch().apply { answer = { SearchOutcome(listOf(roman("a"))) } }
        val books = FakeBooks().apply { fail = true }
        val vm = viewModel(search, books)
        vm.onQueryChange("Shining"); vm.onSearchSubmit(); runCurrent()
        vm.add("a"); runCurrent()
        assertTrue(vm.uiState.value.addFailed)
        assertFalse(vm.uiState.value.items.single().added)
        vm.onAddErrorShown(); runCurrent()
        assertFalse(vm.uiState.value.addFailed)
    }

    @Test
    fun `un livre deja present dans la bibliotheque est marque Ajoute des l'affichage`() = runTest(dispatcher) {
        val search = FakeSearch().apply { answer = { SearchOutcome(listOf(roman("a"), roman("b", "Autre"))) } }
        val books = FakeBooks().apply { library.value = listOf(Book(kind = BookKind.ROMAN, title = "Shining", authors = listOf("Stephen King"), status = fr.cklla.feuillet.domain.model.ReadStatus.LU)) }
        val vm = viewModel(search, books)
        vm.onQueryChange("Shining"); vm.onSearchSubmit(); runCurrent()
        assertEquals(listOf(true, false), vm.uiState.value.items.map { it.added })
        vm.add("a"); runCurrent()
        assertTrue(books.added.isEmpty())
    }

    @Test
    fun `l'apercu cherche la couverture une seule fois par resultat et l'ajout l'emporte`() = runTest(dispatcher) {
        val search = FakeSearch().apply { answer = { SearchOutcome(listOf(roman("a"))) } }
        val books = FakeBooks()
        val vm = viewModel(search, books)
        vm.onQueryChange("Shining"); vm.onSearchSubmit(); runCurrent()

        vm.openPreview("a"); runCurrent()
        assertEquals("https://exemple.test/a.jpg", vm.uiState.value.preview!!.result.coverUrl)
        vm.closePreview(); runCurrent()
        assertNull(vm.uiState.value.preview)
        vm.openPreview("a"); runCurrent()
        assertEquals(listOf("a"), search.coverCalls)

        vm.add("a"); runCurrent()
        assertEquals("https://exemple.test/a.jpg", books.added.single().coverUrl)
    }

    @Test
    fun `ouvrir un resultat inconnu ne fait rien`() = runTest(dispatcher) {
        val search = FakeSearch()
        val vm = viewModel(search)
        vm.openPreview("absent"); runCurrent()
        assertNull(vm.uiState.value.preview)
        assertTrue(search.coverCalls.isEmpty())
    }
}
