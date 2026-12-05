package fr.cklla.feuillet.ui.recherche

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.domain.model.SynopsisSource
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.domain.repository.BookSearchRepository
import fr.cklla.feuillet.domain.repository.CoverLookup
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
        override suspend fun lookupCover(result: SearchResult) = CoverLookup.Done(withCover(result))
    }

    private class FakeBooks : BookRepository {
        val library = MutableStateFlow<List<Book>>(emptyList())
        val added = mutableListOf<Book>()
        /** Livres ajoutés par [addBookInSaga], avec le titre de saga demandé. */
        val addedInSaga = mutableListOf<Pair<Book, String>>()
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
        override suspend fun addBookInSaga(book: Book, sagaTitle: String): Resource<String> {
            gate?.await()
            addedInSaga += book to sagaTitle
            if (fail) return Resource.Error("échec")
            library.value = library.value + book.copy(id = "saga${addedInSaga.size}")
            return Resource.Success("saga${addedInSaga.size}")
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
        override suspend fun setCover(id: String, coverUrl: String, googleBooksId: String?): Resource<Unit> = error("non utilisé")
    }

    private fun roman(key: String, title: String = "Shining") = SearchResult(key = key, kind = BookKind.ROMAN, title = title, authors = listOf("Stephen King"), isbn13 = null)

    private fun TestScope.viewModel(search: BookSearchRepository, books: FakeBooks = FakeBooks()): RechercheViewModel {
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

    private fun tomeDeSaga(key: String, position: Int, saga: String = "Harry Potter") =
        roman(key, "Tome $position").copy(sagaTitle = saga, sagaPosition = position, authors = listOf("J. K. Rowling"))

    @Test
    fun `un roman de saga est ajoute par sa saga, avec son rang`() = runTest(dispatcher) {
        val search = FakeSearch().apply { answer = { SearchOutcome(listOf(tomeDeSaga("a", 3))) } }
        val books = FakeBooks()
        val vm = viewModel(search, books)
        vm.onQueryChange("Harry Potter"); vm.onSearchSubmit(); runCurrent()

        vm.add("a"); runCurrent()

        assertTrue(books.added.isEmpty())
        val (book, saga) = books.addedInSaga.single()
        assertEquals("Harry Potter", saga)
        assertEquals(3, book.sagaPosition)
        assertTrue(vm.uiState.value.items.single().added)
    }

    @Test
    fun `un manga et un roman sans saga s'ajoutent seuls`() = runTest(dispatcher) {
        val manga = SearchResult(key = "m", kind = BookKind.MANGA, title = "Bonne nuit Punpun", sagaTitle = "Punpun", sagaPosition = 1)
        val search = FakeSearch().apply { answer = { SearchOutcome(listOf(manga, roman("r"))) } }
        val books = FakeBooks()
        val vm = viewModel(search, books)
        vm.onQueryChange("Punpun"); vm.onSearchSubmit(); runCurrent()

        vm.add("m"); vm.add("r"); runCurrent()

        assertEquals(2, books.added.size)
        assertTrue(books.addedInSaga.isEmpty())
    }

    @Test
    fun `l'apercu compte les autres tomes de la saga pas encore ajoutes`() = runTest(dispatcher) {
        val results = listOf(tomeDeSaga("a", 1), tomeDeSaga("b", 2), tomeDeSaga("c", 3, "Autre saga"), roman("d"))
        val search = FakeSearch().apply { answer = { SearchOutcome(results) } }
        val vm = viewModel(search)
        vm.onQueryChange("Harry Potter"); vm.onSearchSubmit(); runCurrent()

        assertEquals(listOf(1, 1, 0, 0), vm.uiState.value.items.map { it.otherSagaTomes })
    }

    @Test
    fun `ajouter les autres tomes ne rajoute pas celui qu'on regarde ni ceux deja presents`() = runTest(dispatcher) {
        val results = listOf(tomeDeSaga("a", 1), tomeDeSaga("b", 2), tomeDeSaga("c", 3), tomeDeSaga("d", 4))
        val search = FakeSearch().apply { answer = { SearchOutcome(results) } }
        val books = FakeBooks().apply {
            library.value = listOf(Book(kind = BookKind.ROMAN, title = "Tome 4", authors = listOf("J. K. Rowling"), status = fr.cklla.feuillet.domain.model.ReadStatus.LU))
        }
        val vm = viewModel(search, books)
        vm.onQueryChange("Harry Potter"); vm.onSearchSubmit(); runCurrent()

        vm.addOtherSagaTomes("a"); runCurrent()

        assertEquals(listOf("Tome 2", "Tome 3"), books.addedInSaga.map { it.first.title })
        assertTrue(books.addedInSaga.all { it.second == "Harry Potter" })
        assertEquals(listOf(false, true, true, true), vm.uiState.value.items.map { it.added })
        assertTrue(vm.uiState.value.items.none { it.adding })
    }

    @Test
    fun `un echec pendant l'ajout des autres tomes est signale et arrete la suite`() = runTest(dispatcher) {
        val results = listOf(tomeDeSaga("a", 1), tomeDeSaga("b", 2), tomeDeSaga("c", 3))
        val search = FakeSearch().apply { answer = { SearchOutcome(results) } }
        val books = FakeBooks().apply { fail = true }
        val vm = viewModel(search, books)
        vm.onQueryChange("Harry Potter"); vm.onSearchSubmit(); runCurrent()

        vm.addOtherSagaTomes("a"); runCurrent()

        assertEquals(1, books.addedInSaga.size)
        assertTrue(vm.uiState.value.addFailed)
        assertTrue(vm.uiState.value.items.none { it.adding })
    }

    @Test
    fun `un second appui pendant l'ajout des autres tomes n'en ajoute pas deux fois`() = runTest(dispatcher) {
        val results = listOf(tomeDeSaga("a", 1), tomeDeSaga("b", 2))
        val search = FakeSearch().apply { answer = { SearchOutcome(results) } }
        val books = FakeBooks().apply { gate = CompletableDeferred() }
        val vm = viewModel(search, books)
        vm.onQueryChange("Harry Potter"); vm.onSearchSubmit(); runCurrent()

        vm.addOtherSagaTomes("a"); runCurrent()
        vm.addOtherSagaTomes("a"); runCurrent()
        books.gate!!.complete(Unit); runCurrent()

        assertEquals(1, books.addedInSaga.size)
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
    fun `un ajout direct depuis la liste cherche la couverture du roman`() = runTest(dispatcher) {
        val search = FakeSearch().apply { answer = { SearchOutcome(listOf(roman("a"))) } }
        val books = FakeBooks()
        val vm = viewModel(search, books)
        vm.onQueryChange("Shining"); vm.onSearchSubmit(); runCurrent()

        vm.add("a"); runCurrent()

        assertEquals(listOf("a"), search.coverCalls)
        assertEquals("https://exemple.test/a.jpg", books.added.single().coverUrl)
    }

    @Test
    fun `l'ajout groupe des tomes d'une saga cherche la couverture de chaque tome`() = runTest(dispatcher) {
        val tomes = listOf(tomeDeSaga("t1", 1), tomeDeSaga("t2", 2), tomeDeSaga("t3", 3))
        val search = FakeSearch().apply { answer = { SearchOutcome(tomes) } }
        val books = FakeBooks()
        val vm = viewModel(search, books)
        vm.onQueryChange("Harry Potter"); vm.onSearchSubmit(); runCurrent()

        vm.addOtherSagaTomes("t1"); runCurrent()

        assertEquals(listOf("t2", "t3"), search.coverCalls)
        assertEquals(listOf("https://exemple.test/t2.jpg", "https://exemple.test/t3.jpg"), books.addedInSaga.map { it.first.coverUrl })
    }

    @Test
    fun `sans reponse de la source de couvertures le livre est quand meme ajoute`() = runTest(dispatcher) {
        val search = object : BookSearchRepository {
            override suspend fun search(query: String) = SearchOutcome(listOf(roman("a")))
            override suspend fun withCover(result: SearchResult) = result
            override suspend fun lookupCover(result: SearchResult) = CoverLookup.Done(result)
        }
        val books = FakeBooks()
        val vm = viewModel(search, books)
        vm.onQueryChange("Shining"); vm.onSearchSubmit(); runCurrent()

        vm.add("a"); runCurrent()

        assertNull(books.added.single().coverUrl)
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
