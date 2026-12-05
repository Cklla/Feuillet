package fr.cklla.feuillet.ui.saga

import androidx.lifecycle.SavedStateHandle
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.testing.FakeBookRepository
import fr.cklla.feuillet.ui.navigation.FeuilletDestinations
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SagaViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val potter = Saga(id = "potter", title = "Harry Potter")
    private val deux = Book(id = "p2", kind = BookKind.ROMAN, title = "La Chambre des secrets", status = ReadStatus.A_LIRE, sagaId = "potter", sagaPosition = 2)
    private val un = Book(id = "p1", kind = BookKind.ROMAN, title = "À l'école des sorciers", status = ReadStatus.LU, sagaId = "potter", sagaPosition = 1)
    private val library = MutableStateFlow(listOf(deux, un))
    private val repository = FakeBookRepository(library, MutableStateFlow(listOf(potter)))

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(id: String = "potter"): SagaViewModel {
        val vm = SagaViewModel(SavedStateHandle(mapOf(FeuilletDestinations.SAGA_ARG_ID to id)), repository)
        backgroundScope.launch(dispatcher) { vm.uiState.collect { } }
        return vm
    }

    @Test
    fun `la saga montre ses tomes dans l'ordre et sa progression`() = runTest(dispatcher) {
        val summary = viewModel().uiState.value.summary!!

        assertEquals(listOf("p1", "p2"), summary.tomes.map { it.id })
        assertEquals(1, summary.readCount)
        assertEquals(2, summary.totalCount)
    }

    @Test
    fun `cocher un tome comme lu fait avancer la progression`() = runTest(dispatcher) {
        val vm = viewModel()

        library.value = library.value.map { if (it.id == "p2") it.copy(status = ReadStatus.LU) else it }

        assertEquals(2, vm.uiState.value.summary!!.readCount)
    }

    @Test
    fun `une saga inconnue donne un etat charge sans saga, pour fermer l'ecran`() = runTest(dispatcher) {
        val state = viewModel("absente").uiState.value

        assertFalse(state.isLoading)
        assertNull(state.summary)
    }

    @Test
    fun `une saga dont le dernier tome a ete retire n'a plus rien a montrer`() = runTest(dispatcher) {
        val vm = viewModel()

        library.value = emptyList()

        assertTrue(!vm.uiState.value.isLoading && vm.uiState.value.summary == null)
    }
}
