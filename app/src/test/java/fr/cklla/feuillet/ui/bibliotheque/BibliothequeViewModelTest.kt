package fr.cklla.feuillet.ui.bibliotheque

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.domain.util.TimeSource
import fr.cklla.feuillet.domain.usecase.SetVolumeReadUseCase
import fr.cklla.feuillet.testing.FakeBookRepository
import fr.cklla.feuillet.testing.FakeVolumeRepository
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    private val bookRepo = FakeBookRepository(library)
    private val volumeRepo = FakeVolumeRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun kotlinx.coroutines.test.TestScope.viewModel(): BibliothequeViewModel {
        val timeSource = object : TimeSource {
            override fun nowMillis() = in2024
            override val zone: ZoneId = ZoneOffset.UTC
        }
        val vm = BibliothequeViewModel(bookRepo, volumeRepo, SetVolumeReadUseCase(bookRepo, volumeRepo), timeSource)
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

    @Test
    fun `un manga en cours expose son prochain tome`() = runTest(dispatcher) {
        val vm = viewModel()
        volumeRepo.read.value = mapOf("2" to setOf(1, 2))

        assertEquals(mapOf("2" to 3), vm.uiState.value.nextVolumes)
    }

    @Test
    fun `le plus un lit le tome affiche et avance au suivant`() = runTest(dispatcher) {
        val vm = viewModel()
        volumeRepo.read.value = mapOf("2" to setOf(1))

        vm.onReadNextVolume("2")

        assertEquals(listOf("setVolumeRead(2, 2, true)"), volumeRepo.calls)
        assertEquals(mapOf("2" to 3), vm.uiState.value.nextVolumes)
    }

    @Test
    fun `le plus un sur un livre sans prochain tome n'ecrit rien`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.onReadNextVolume("1")

        assertEquals(emptyList<String>(), volumeRepo.calls)
    }

    @Test
    fun `le plus un sur le dernier tome paru passe le manga a Lu et retire la proposition`() = runTest(dispatcher) {
        library.value = listOf(dune, punpun.copy(volumeCount = 2), ligne)
        val vm = viewModel()
        volumeRepo.read.value = mapOf("2" to setOf(1))

        vm.onReadNextVolume("2")

        assertEquals(ReadStatus.LU, vm.uiState.value.visibleBooks.first { it.id == "2" }.status)
        assertEquals(emptyMap<String, Int>(), vm.uiState.value.nextVolumes)
    }

    // --- filtre Sagas ---

    private val potter = Saga(id = "potter", title = "Harry Potter")
    private val potter1 = Book(id = "p1", kind = BookKind.ROMAN, title = "À l'école des sorciers", status = ReadStatus.LU, sagaId = "potter", sagaPosition = 1, finishedAt = in2023)
    private val potter2 = Book(id = "p2", kind = BookKind.ROMAN, title = "La Chambre des secrets", status = ReadStatus.A_LIRE, sagaId = "potter", sagaPosition = 2)

    private fun withSaga() {
        bookRepo.sagas.value = listOf(potter)
        library.value = listOf(dune, punpun, potter1, potter2)
    }

    @Test
    fun `le filtre Sagas montre une carte par saga et plus les livres`() = runTest(dispatcher) {
        withSaga()
        val vm = viewModel()

        vm.onSagasSelected()

        val state = vm.uiState.value
        assertTrue(state.showSagas)
        assertEquals(listOf("potter"), state.visibleSagas.map { it.saga.id })
        assertEquals(1, state.visibleSagas.single().readCount)
        assertEquals(2, state.visibleSagas.single().totalCount)
        assertTrue(state.visibleBooks.isEmpty())
    }

    @Test
    fun `sous Sagas le statut s'applique aux tomes et les compteurs comptent des sagas`() = runTest(dispatcher) {
        withSaga()
        val vm = viewModel()
        vm.onSagasSelected()

        assertEquals(1, vm.uiState.value.filterCounts[BibliothequeFilter.TOUS])
        assertEquals(1, vm.uiState.value.filterCounts[BibliothequeFilter.A_LIRE])
        assertEquals(0, vm.uiState.value.filterCounts[BibliothequeFilter.EN_COURS])

        vm.onFilterSelected(BibliothequeFilter.EN_COURS)
        assertTrue(vm.uiState.value.visibleSagas.isEmpty())
        vm.onFilterSelected(BibliothequeFilter.LU)
        assertEquals(1, vm.uiState.value.visibleSagas.size)
        assertTrue(vm.uiState.value.availableYears.isEmpty())
    }

    @Test
    fun `Sagas remplace le type, et choisir un type quitte Sagas`() = runTest(dispatcher) {
        withSaga()
        val vm = viewModel()
        vm.onKindSelected(BookKind.MANGA)

        vm.onSagasSelected()
        assertTrue(vm.uiState.value.showSagas)
        assertNull(vm.uiState.value.selectedKind)

        vm.onKindSelected(BookKind.ROMAN)
        assertFalse(vm.uiState.value.showSagas)
        assertEquals(BookKind.ROMAN, vm.uiState.value.selectedKind)
        assertTrue(vm.uiState.value.visibleSagas.isEmpty())
    }

    @Test
    fun `re-choisir Sagas revient a la liste des livres`() = runTest(dispatcher) {
        withSaga()
        val vm = viewModel()

        vm.onSagasSelected()
        vm.onSagasSelected()

        assertFalse(vm.uiState.value.showSagas)
        assertEquals(4, vm.uiState.value.visibleBooks.size)
    }

    @Test
    fun `les tomes d'une saga restent des livres sous Tous et sous Romans`() = runTest(dispatcher) {
        withSaga()
        val vm = viewModel()

        assertEquals(listOf("1", "2", "p1", "p2"), vm.uiState.value.visibleBooks.map { it.id })
        vm.onKindSelected(BookKind.ROMAN)
        assertEquals(listOf("1", "p1", "p2"), vm.uiState.value.visibleBooks.map { it.id })
    }
}
