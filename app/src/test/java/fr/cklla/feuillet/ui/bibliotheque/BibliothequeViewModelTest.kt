package fr.cklla.feuillet.ui.bibliotheque

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.util.TimeSource
import fr.cklla.feuillet.testing.FakeBookRepository
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BibliothequeViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val in2023 = 1_688_169_600_000L
    private val in2024 = 1_719_792_000_000L

    private val dune = Book(id = "1", kind = BookKind.ROMAN, title = "Dune", status = ReadStatus.LU, finishedAt = in2023)
    private val punpun = Book(id = "2", kind = BookKind.MANGA, title = "Punpun", status = ReadStatus.EN_COURS)
    private val ligne = Book(id = "3", kind = BookKind.ROMAN, title = "La Ligne verte", status = ReadStatus.LU, finishedAt = in2024)
    private val library = MutableStateFlow(listOf(dune, punpun, ligne))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun kotlinx.coroutines.test.TestScope.viewModel(): BibliothequeViewModel {
        val timeSource = object : TimeSource {
            override fun nowMillis() = in2024
            override val zone: ZoneId = ZoneOffset.UTC
        }
        val vm = BibliothequeViewModel(FakeBookRepository(library), timeSource)
        backgroundScope.launch(dispatcher) { vm.uiState.collect { } }
        return vm
    }

    @Test
    fun `l'etat initial montre toute la collection avec ses compteurs`() = runTest(dispatcher) {
        val state = viewModel().uiState.value

        assertFalse(state.isLoading)
        assertEquals(listOf(dune, punpun, ligne), state.visibleBooks)
        assertEquals(3, state.filterCounts[BibliothequeFilter.TOUS])
        assertEquals(emptyList<Int>(), state.availableYears)
    }

    @Test
    fun `sous Lu les annees apparaissent et re-choisir une annee la desactive`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onFilterSelected(BibliothequeFilter.LU)
        assertEquals(listOf(2024, 2023), vm.uiState.value.availableYears)

        vm.onYearSelected(2023)
        assertEquals(listOf(dune), vm.uiState.value.visibleBooks)

        vm.onYearSelected(2023)
        assertEquals(null, vm.uiState.value.selectedYear)
        assertEquals(listOf(dune, ligne), vm.uiState.value.visibleBooks)
    }

    @Test
    fun `changer de statut remet l'annee a zero mais garde le type`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onFilterSelected(BibliothequeFilter.LU)
        vm.onYearSelected(2024)
        vm.onKindSelected(BookKind.ROMAN)

        vm.onFilterSelected(BibliothequeFilter.TOUS)

        assertEquals(null, vm.uiState.value.selectedYear)
        assertEquals(BookKind.ROMAN, vm.uiState.value.selectedKind)
        assertEquals(listOf(dune, ligne), vm.uiState.value.visibleBooks)
    }

    @Test
    fun `re-choisir le type actif le desactive`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onKindSelected(BookKind.MANGA)
        assertEquals(listOf(punpun), vm.uiState.value.visibleBooks)

        vm.onKindSelected(BookKind.MANGA)
        assertEquals(null, vm.uiState.value.selectedKind)
        assertEquals(3, vm.uiState.value.visibleBooks.size)
    }

    @Test
    fun `un livre qui change de statut se retrouve sous le bon filtre sans action`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onFilterSelected(BibliothequeFilter.EN_COURS)
        assertEquals(listOf(punpun), vm.uiState.value.visibleBooks)

        library.value = listOf(dune, punpun.copy(status = ReadStatus.LU, finishedAt = in2024), ligne)

        assertEquals(emptyList<Book>(), vm.uiState.value.visibleBooks)
        assertEquals(3, vm.uiState.value.filterCounts[BibliothequeFilter.LU])
    }
}
