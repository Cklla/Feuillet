package fr.cklla.feuillet.ui.compte

import android.content.Context
import fr.cklla.feuillet.data.repository.FakeAuthRepository
import fr.cklla.feuillet.domain.model.AuthUser
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.repository.AuthRepository
import fr.cklla.feuillet.domain.repository.PendingWrites
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `sans ecriture en attente la deconnexion est immediate`() = runTest(dispatcher) {
        val vm = CompteViewModel(auth, FakePendingWrites(0))

        vm.onSignOutClicked()

        assertEquals(1, auth.signOutCalls)
        assertNull(vm.unsentWrites.value)
    }

    @Test
    fun `avec des ecritures en attente la deconnexion demande confirmation et donne leur nombre`() = runTest(dispatcher) {
        val vm = CompteViewModel(auth, FakePendingWrites(3))

        vm.onSignOutClicked()

        assertEquals(0, auth.signOutCalls)
        assertEquals(3, vm.unsentWrites.value)
    }

    @Test
    fun `confirmer deconnecte et ferme la confirmation`() = runTest(dispatcher) {
        val vm = CompteViewModel(auth, FakePendingWrites(2))
        vm.onSignOutClicked()

        vm.onSignOutConfirmed()

        assertEquals(1, auth.signOutCalls)
        assertNull(vm.unsentWrites.value)
    }

    @Test
    fun `annuler ferme la confirmation sans deconnecter`() = runTest(dispatcher) {
        val vm = CompteViewModel(auth, FakePendingWrites(2))
        vm.onSignOutClicked()

        vm.onSignOutDismissed()

        assertEquals(0, auth.signOutCalls)
        assertNull(vm.unsentWrites.value)
    }
}
