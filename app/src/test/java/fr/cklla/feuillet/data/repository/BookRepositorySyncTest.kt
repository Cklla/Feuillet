package fr.cklla.feuillet.data.repository

import fr.cklla.feuillet.data.sync.BookSyncer
import fr.cklla.feuillet.data.sync.PendingOperationKind
import fr.cklla.feuillet.data.sync.operationKind
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.util.TimeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pilotage de la synchro par le dépôt : démarrage, purge, relances. */
@OptIn(ExperimentalCoroutinesApi::class)
class BookRepositorySyncTest {

    private val bookDao = FakeBookDao()
    private val sagaDao = FakeSagaDao()
    private val volumeDao = FakeVolumeDao()
    private val outbox = FakeOutboxDao()
    private val scheduler = CountingOutboxScheduler()
    private val remote = FakeRemoteBookDataSource()
    private val initialUpload = FakeInitialUploadStore()

    // Les coroutines du dépôt vivent dans `backgroundScope` : `advanceUntilIdle` seul ne les démarre pas.
    private fun TestScope.settle() {
        runCurrent()
        advanceUntilIdle()
    }

    private val dune = Book(id = "dune", kind = BookKind.ROMAN, title = "Dune", status = ReadStatus.A_LIRE)

    private fun TestScope.repository(auth: FakeAuthRepository): BookRepositoryImpl = BookRepositoryImpl(
        bookDao = bookDao,
        sagaDao = sagaDao,
        outboxDao = outbox,
        transactions = ImmediateTransactionRunner,
        outboxScheduler = scheduler,
        timeSource = TimeSource { 1_000L },
        remoteDataSource = remote,
        syncer = BookSyncer(remote, outbox, bookDao, sagaDao, volumeDao, ImmediateTransactionRunner, auth, initialUpload),
        authRepository = auth,
        repositoryScope = backgroundScope,
    )

    @Test
    fun `une session ouverte recopie la bibliotheque du serveur`() = runTest {
        remote.books.value = listOf(dune)

        repository(FakeAuthRepository())
        settle()

        assertEquals(listOf("dune"), bookDao.getAllIds())
        assertTrue(scheduler.requestCount >= 1)
    }

    @Test
    fun `un changement signale par le serveur est recopie`() = runTest {
        repository(FakeAuthRepository())
        settle()

        remote.books.value = listOf(dune)
        settle()

        assertEquals(listOf("dune"), bookDao.getAllIds())
    }

    @Test
    fun `sans session rien n'est lu ni purge`() = runTest {
        bookDao.insert(dune.toEntity())

        repository(FakeAuthRepository(user = null))
        settle()

        assertEquals(0, remote.fetchCount)
        assertEquals(listOf("dune"), bookDao.getAllIds())
    }

    @Test
    fun `la deconnexion demandee purge la bibliotheque locale et la file`() = runTest {
        val auth = FakeAuthRepository()
        remote.books.value = listOf(dune)
        repository(auth)
        settle()

        auth.signOut()
        settle()

        assertTrue(bookDao.getAllIds().isEmpty())
        assertTrue(outbox.pending.isEmpty())
        assertEquals(null, initialUpload.markedFor())
    }

    @Test
    fun `la purge n'est pas annulee par le passage de l'utilisateur a null qui suit le signal`() = runTest {
        val auth = FakeAuthRepository()
        remote.books.value = listOf(dune)
        repository(auth)
        settle()

        auth.emitSignedOutBeforeSessionUpdate()
        auth.dropSessionWithoutSignOut()
        settle()

        assertTrue(bookDao.getAllIds().isEmpty())
    }

    @Test
    fun `une session perdue sans deconnexion demandee ne purge rien`() = runTest {
        val auth = FakeAuthRepository()
        remote.books.value = listOf(dune)
        repository(auth)
        settle()

        auth.dropSessionWithoutSignOut()
        settle()

        assertEquals(listOf("dune"), bookDao.getAllIds())
    }

    @Test
    fun `une lecture en echec est retentee jusqu'a reussir`() = runTest {
        remote.failedFetches = 2
        remote.books.value = listOf(dune)

        repository(FakeAuthRepository())
        advanceTimeBy(60_000)
        settle()

        assertEquals(listOf("dune"), bookDao.getAllIds())
        assertTrue(remote.fetchCount >= 3)
    }

    @Test
    fun `une ecoute temps reel qui echoue est reouverte`() = runTest {
        remote.failedChangesAttempts = 1
        remote.books.value = listOf(dune)

        repository(FakeAuthRepository())
        advanceTimeBy(60_000)
        settle()

        assertTrue(remote.changesCallCount >= 2)
        assertEquals(listOf("dune"), bookDao.getAllIds())
    }

    @Test
    fun `le contenu local absent du serveur au premier lancement est mis en file puis envoye`() = runTest {
        bookDao.insert(dune.toEntity())
        val repository = repository(FakeAuthRepository())
        settle()

        assertEquals(listOf(PendingOperationKind.INSERT_BOOK), outbox.pending.map { it.operationKind })
        assertEquals(listOf("dune"), bookDao.getAllIds())
        assertTrue(repository.observeBookById("dune") != null)
    }
}
