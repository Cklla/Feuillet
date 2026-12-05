package fr.cklla.feuillet.ui.compte

import android.content.Context
import fr.cklla.feuillet.data.repository.FakeAuthRepository
import fr.cklla.feuillet.domain.model.AuthUser
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.repository.AuthRepository
import fr.cklla.feuillet.domain.repository.PendingWrites
import fr.cklla.feuillet.domain.util.TimeSource
import fr.cklla.feuillet.testing.FakeBookRepository
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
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
class CompteViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    private class CountingAuth(private val delegate: FakeAuthRepository = FakeAuthRepository()) :
        AuthRepository by delegate {
        var signOutCalls = 0
            private set

        override suspend fun signOut() {
            signOutCalls++
            delegate.signOut()
        }

        override suspend fun signIn(context: Context): Resource<AuthUser> = delegate.signIn(context)
    }

    private class FakePendingWrites(initial: Int) : PendingWrites {
        val value = MutableStateFlow(initial)
        override val count: Flow<Int> = value
    }

    private val auth = CountingAuth()
    private val library = MutableStateFlow<List<Book>>(emptyList())

    /** Horloge figée à midi UTC du jour donné, lue dans le fuseau UTC : la date ne dépend pas de la machine. */
    private fun clockOn(date: LocalDate) = object : TimeSource {
        override fun nowMillis() = date.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        override val zone = ZoneOffset.UTC
    }

    private fun viewModel(pending: Int = 0, today: LocalDate = LocalDate.of(2026, 6, 15)) =
        CompteViewModel(auth, FakePendingWrites(pending), FakeBookRepository(library), clockOn(today))

    private fun read(id: String, year: Int, status: ReadStatus = ReadStatus.LU) = Book(
        id = id,
        title = id,
        kind = BookKind.ROMAN,
        status = status,
        finishedAt = LocalDate.of(year, 3, 10).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
    )

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `sans ecriture en attente la deconnexion est immediate`() = runTest(dispatcher) {
        val vm = viewModel(pending = 0)

        vm.onSignOutClicked()

        assertEquals(1, auth.signOutCalls)
        assertNull(vm.unsentWrites.value)
    }

    @Test
    fun `avec des ecritures en attente la deconnexion demande confirmation et donne leur nombre`() = runTest(dispatcher) {
        val vm = viewModel(pending = 3)

        vm.onSignOutClicked()

        assertEquals(0, auth.signOutCalls)
        assertEquals(3, vm.unsentWrites.value)
    }

    @Test
    fun `confirmer deconnecte et ferme la confirmation`() = runTest(dispatcher) {
        val vm = viewModel(pending = 2)
        vm.onSignOutClicked()

        vm.onSignOutConfirmed()

        assertEquals(1, auth.signOutCalls)
        assertNull(vm.unsentWrites.value)
    }

    @Test
    fun `annuler ferme la confirmation sans deconnecter`() = runTest(dispatcher) {
        val vm = viewModel(pending = 2)
        vm.onSignOutClicked()

        vm.onSignOutDismissed()

        assertEquals(0, auth.signOutCalls)
        assertNull(vm.unsentWrites.value)
    }

    @Test
    fun `hors fenetre du recap aucune carte n'est proposee`() = runTest(dispatcher) {
        library.value = listOf(read("dune", 2026))
        val vm = viewModel(today = LocalDate.of(2026, 6, 15))
        backgroundScope.launch { vm.recap.collect {} }

        assertNull(vm.recap.value)
    }

    @Test
    fun `fin decembre la carte porte sur l'annee en cours et compte ses livres lus en direct`() = runTest(dispatcher) {
        library.value = listOf(read("dune", 2026), read("ancien", 2025), read("en-cours", 2026, ReadStatus.EN_COURS))
        val vm = viewModel(today = LocalDate.of(2026, 12, 26))
        backgroundScope.launch { vm.recap.collect {} }

        assertEquals(RecapCardState(year = 2026, readCount = 1), vm.recap.value)

        library.value += read("emma", 2026)
        assertEquals(RecapCardState(year = 2026, readCount = 2), vm.recap.value)
    }

    @Test
    fun `en janvier la carte porte sur l'annee precedente`() = runTest(dispatcher) {
        library.value = listOf(read("dune", 2026), read("neuf", 2027))
        val vm = viewModel(today = LocalDate.of(2027, 1, 8))
        backgroundScope.launch { vm.recap.collect {} }

        assertEquals(RecapCardState(year = 2026, readCount = 1), vm.recap.value)
    }
}
