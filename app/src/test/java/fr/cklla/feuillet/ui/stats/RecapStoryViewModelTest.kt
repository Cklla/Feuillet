package fr.cklla.feuillet.ui.stats

import androidx.lifecycle.SavedStateHandle
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.recap.RecapSlide
import fr.cklla.feuillet.testing.FakeBookRepository
import fr.cklla.feuillet.ui.navigation.FeuilletDestinations
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RecapStoryViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val library = MutableStateFlow<List<Book>>(emptyList())

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(year: Int = 2026) = RecapStoryViewModel(
        SavedStateHandle(mapOf(FeuilletDestinations.RECAP_ARG_YEAR to year)),
        FakeBookRepository(library),
        utcTimeSource,
    )

    private fun roman(id: String, rating: Int? = null, status: ReadStatus = ReadStatus.LU, year: Int = 2026) = Book(
        id = id,
        title = id,
        kind = BookKind.ROMAN,
        status = status,
        rating = rating,
        finishedAt = if (status == ReadStatus.LU) finishedOn(year) else null,
    )

    /** Remplace le livre de même identifiant, ou l'ajoute : ce que ferait une écriture sur le dépôt. */
    private fun put(book: Book) {
        library.value = library.value.filterNot { it.id == book.id } + book
    }

    private fun RecapStoryViewModel.keys() = uiState.value.slides.map { it.key }

    @Test
    fun `l'annee de la route est lue depuis le SavedStateHandle`() = runTest(dispatcher) {
        put(roman("de-2026", year = 2026))
        put(roman("de-2025", year = 2025))
        val viewModel = viewModel(year = 2025)
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        assertEquals(2025, viewModel.year)
        val mosaic = viewModel.uiState.value.slides.filterIsInstance<RecapSlide.Mosaic>().single()
        assertEquals(listOf("de-2025"), mosaic.books.map { it.id })
    }

    @Test
    fun `l'etat est en chargement puis sans slide quand rien n'a ete lu`() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertTrue(viewModel.uiState.value.isLoading)

        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        assertTrue(viewModel.uiState.value.slides.isEmpty())
    }

    @Test
    fun `une note modifiee met les slides a jour en direct`() = runTest(dispatcher) {
        put(roman("dune", rating = 3))
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        assertFalse("type-ROMAN" in viewModel.keys())

        put(roman("dune", rating = 5))
        advanceUntilIdle()

        val slide = viewModel.uiState.value.slides.filterIsInstance<RecapSlide.KindFavorites>().single()
        assertEquals(BookKind.ROMAN, slide.kind)
        assertEquals(listOf("dune"), slide.favorites.map { it.id })
    }

    @Test
    fun `un changement de statut met le total et la mosaique a jour en direct`() = runTest(dispatcher) {
        put(roman("dune"))
        put(roman("emma", status = ReadStatus.EN_COURS))
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        assertEquals(1, (viewModel.uiState.value.slides.first() as RecapSlide.Total).total)

        put(roman("emma"))
        advanceUntilIdle()
        assertEquals(2, (viewModel.uiState.value.slides.first() as RecapSlide.Total).total)
        assertEquals(2, viewModel.uiState.value.slides.filterIsInstance<RecapSlide.Mosaic>().single().books.size)

        put(roman("dune", status = ReadStatus.A_LIRE))
        put(roman("emma", status = ReadStatus.A_LIRE))
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.slides.isEmpty())
        assertFalse(viewModel.uiState.value.isLoading)
    }
}
