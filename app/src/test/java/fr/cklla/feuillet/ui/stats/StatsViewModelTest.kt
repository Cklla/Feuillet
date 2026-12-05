package fr.cklla.feuillet.ui.stats

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.util.TimeSource
import fr.cklla.feuillet.testing.FakeBookRepository
import fr.cklla.feuillet.testing.FakeVolumeRepository
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val in2023 = 1_688_169_600_000L
    private val in2024 = 1_719_792_000_000L

    private val dune = Book(id = "1", kind = BookKind.ROMAN, title = "Dune", status = ReadStatus.LU, finishedAt = in2023)
    private val punpun = Book(id = "2", kind = BookKind.MANGA, title = "Punpun", status = ReadStatus.LU, finishedAt = in2024)
    private val library = MutableStateFlow(listOf(dune, punpun))
    private val volumes = FakeVolumeRepository(MutableStateFlow(mapOf("2" to setOf(1, 2))))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(): StatsViewModel {
        val timeSource = object : TimeSource {
            override fun nowMillis() = in2024
            override val zone: ZoneId = ZoneOffset.UTC
        }
        val vm = StatsViewModel(FakeBookRepository(library), volumes, timeSource)
        backgroundScope.launch(dispatcher) { vm.uiState.collect { } }
        return vm
    }

    @Test
    fun `l'etat initial couvre toute la bibliotheque et propose les annees de lecture`() = runTest(dispatcher) {
        val state = viewModel().uiState.value

        assertEquals(2, state.stats.readCount)
        assertEquals(2, state.stats.readVolumeCount)
        assertEquals(listOf(2024, 2023), state.availableYears)
    }

    @Test
    fun `choisir une annee filtre et re-choisir la meme la desactive`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.onYearSelected(2023)
        assertEquals(1, vm.uiState.value.stats.readCount)
        assertEquals(2023, vm.uiState.value.stats.selectedYear)

        vm.onYearSelected(2023)
        assertNull(vm.uiState.value.stats.selectedYear)
        assertEquals(2, vm.uiState.value.stats.readCount)
    }

    @Test
    fun `choisir un type filtre et re-choisir le meme le desactive`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.onKindSelected(BookKind.MANGA)
        assertEquals(1, vm.uiState.value.stats.readCount)

        vm.onKindSelected(BookKind.MANGA)
        assertNull(vm.uiState.value.stats.selectedKind)
        assertEquals(2, vm.uiState.value.stats.readCount)
    }

    @Test
    fun `une annee sans plus aucune lecture n'est plus un filtre actif`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onYearSelected(2023)

        library.value = listOf(dune.copy(status = ReadStatus.EN_COURS, finishedAt = null), punpun)

        assertNull(vm.uiState.value.stats.selectedYear)
        assertEquals(listOf(2024), vm.uiState.value.availableYears)
        assertEquals(1, vm.uiState.value.stats.readCount)
    }
}
