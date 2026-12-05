package fr.cklla.feuillet.data.repository

import fr.cklla.feuillet.data.sync.PendingOperationKind
import fr.cklla.feuillet.data.sync.operationKind
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.domain.util.TimeSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookRepositoryImplTest {

    private var now = 1_000L
    private val bookDao = FakeBookDao()
    private val sagaDao = FakeSagaDao()
    private val outbox = FakeOutboxDao()
    private val scheduler = CountingOutboxScheduler()
    private val repository = BookRepositoryImpl(
        bookDao = bookDao,
        sagaDao = sagaDao,
        outboxDao = outbox,
        transactions = ImmediateTransactionRunner,
        outboxScheduler = scheduler,
        timeSource = TimeSource { now },
    )

    private fun roman(status: ReadStatus = ReadStatus.A_LIRE, title: String = "Dune") =
        Book(kind = BookKind.ROMAN, title = title, status = status)

    private suspend fun add(book: Book): String = (repository.addBook(book) as Resource.Success).data

    private fun operations() = outbox.pending.map { it.operationKind to it.targetId }

    @Test
    fun `addBook rend le livre visible et lui donne un identifiant`() = runTest {
        val id = add(roman())

        val books = repository.observeBooks().first()
        assertEquals(listOf(id), books.map { it.id })
        assertTrue(id.isNotBlank())
    }

    @Test
    fun `addBook garde l'identifiant fourni`() = runTest {
        val id = add(roman().copy(id = "fixe"))

        assertEquals("fixe", id)
    }

    @Test
    fun `addBook met l'envoi en file et le demande`() = runTest {
        val id = add(roman())

        assertEquals(listOf(PendingOperationKind.UPSERT_BOOK to id), operations())
        assertEquals(1, scheduler.requestCount)
    }

    @Test
    fun `addBook renvoie une erreur structuree si le dao echoue et ne met rien en file`() = runTest {
        bookDao.shouldThrowOnInsert = true

        val result = repository.addBook(roman())

        assertTrue(result is Resource.Error)
        assertEquals(0, scheduler.requestCount)
    }

    @Test
    fun `un livre ajoute directement Lu est date de maintenant`() = runTest {
        now = 5_000L

        val id = add(roman(ReadStatus.LU))

        assertEquals(5_000L, repository.observeBookById(id).first()?.finishedAt)
    }

    @Test
    fun `un livre ajoute directement Abandonne est date de maintenant`() = runTest {
        now = 5_000L

        val id = add(roman(ReadStatus.ABANDONNE))

        assertEquals(5_000L, repository.observeBookById(id).first()?.finishedAt)
    }

    @Test
    fun `un livre A lire ou En cours n'a pas de date de fin`() = runTest {
        val id = add(roman(ReadStatus.EN_COURS).copy(finishedAt = 123L))

        assertNull(repository.observeBookById(id).first()?.finishedAt)
    }

    @Test
    fun `updateBook date le passage a Lu`() = runTest {
        val id = add(roman(ReadStatus.EN_COURS))
        now = 9_000L

        repository.updateBook(repository.observeBookById(id).first()!!.copy(status = ReadStatus.LU))

        assertEquals(9_000L, repository.observeBookById(id).first()?.finishedAt)
    }

    @Test
    fun `updateBook ne deplace pas la date si le livre est deja Lu`() = runTest {
        now = 5_000L
        val id = add(roman(ReadStatus.LU))
        now = 9_000L

        repository.updateBook(repository.observeBookById(id).first()!!.copy(rating = 5))

        assertEquals(5_000L, repository.observeBookById(id).first()?.finishedAt)
        assertEquals(5, repository.observeBookById(id).first()?.rating)
    }

    @Test
    fun `passer de Lu a Abandonne garde la date`() = runTest {
        now = 5_000L
        val id = add(roman(ReadStatus.LU))
        now = 9_000L

        repository.updateBook(repository.observeBookById(id).first()!!.copy(status = ReadStatus.ABANDONNE))

        assertEquals(5_000L, repository.observeBookById(id).first()?.finishedAt)
    }

    @Test
    fun `updateBook efface la date quand le livre quitte Lu et la repose au retour`() = runTest {
        now = 5_000L
        val id = add(roman(ReadStatus.LU))

        repository.updateBook(repository.observeBookById(id).first()!!.copy(status = ReadStatus.EN_COURS))
        assertNull(repository.observeBookById(id).first()?.finishedAt)

        now = 9_000L
        repository.updateBook(repository.observeBookById(id).first()!!.copy(status = ReadStatus.LU))
        assertEquals(9_000L, repository.observeBookById(id).first()?.finishedAt)
    }

    @Test
    fun `une copie obsolete n'ecrase pas la date enregistree`() = runTest {
        now = 5_000L
        val id = add(roman(ReadStatus.LU))
        val stale = repository.observeBookById(id).first()!!
        now = 9_000L
        repository.updateBook(stale.copy(finishedAt = 7_000L, notes = "Bien"))

        assertEquals(5_000L, repository.observeBookById(id).first()?.finishedAt)
    }

    @Test
    fun `updateBook sur un livre inconnu renvoie une erreur sans rien mettre en file`() = runTest {
        val result = repository.updateBook(roman().copy(id = "inconnu"))

        assertTrue(result is Resource.Error)
        assertTrue(outbox.pending.isEmpty())
        assertTrue(repository.observeBooks().first().isEmpty())
    }

    @Test
    fun `updateBook met l'envoi en file`() = runTest {
        val id = add(roman())

        repository.updateBook(repository.observeBookById(id).first()!!.copy(notes = "Super"))

        assertEquals(
            listOf(PendingOperationKind.UPSERT_BOOK to id, PendingOperationKind.UPSERT_BOOK to id),
            operations(),
        )
    }

    @Test
    fun `deleteBook retire le livre et ne laisse que la suppression en file`() = runTest {
        val id = add(roman())

        repository.deleteBook(id)

        assertTrue(repository.observeBooks().first().isEmpty())
        assertEquals(listOf(PendingOperationKind.DELETE_BOOK to id), operations())
    }

    @Test
    fun `les livres sont observes par ordre alphabetique`() = runTest {
        add(roman(title = "Zadig"))
        add(roman(title = "Candide"))

        assertEquals(listOf("Candide", "Zadig"), repository.observeBooks().first().map { it.title })
    }

    @Test
    fun `une ligne au statut inconnu est ignoree par l'observation`() = runTest {
        add(roman())
        bookDao.insert(
            Book(id = "x", kind = BookKind.ROMAN, title = "Autre", status = ReadStatus.A_LIRE).toEntity()
                .copy(status = "EN_PAUSE"),
        )

        assertEquals(listOf("Dune"), repository.observeBooks().first().map { it.title })
    }

    @Test
    fun `addSaga puis updateSaga se retrouvent dans les sagas`() = runTest {
        val id = (repository.addSaga(Saga(title = "Harry Potter")) as Resource.Success).data

        repository.updateSaga(repository.observeSagaById(id).first()!!.copy(synopsis = "Sept tomes"))

        assertEquals("Sept tomes", repository.observeSagas().first().single().synopsis)
        assertEquals(
            listOf(PendingOperationKind.UPSERT_SAGA to id, PendingOperationKind.UPSERT_SAGA to id),
            operations(),
        )
    }

    @Test
    fun `updateSaga sur une saga inconnue renvoie une erreur`() = runTest {
        assertTrue(repository.updateSaga(Saga(id = "inconnue", title = "X")) is Resource.Error)
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `deleteSaga detache les romans mais les garde`() = runTest {
        val sagaId = (repository.addSaga(Saga(title = "Harry Potter")) as Resource.Success).data
        val bookId = add(roman().copy(sagaId = sagaId, sagaPosition = 1))

        repository.deleteSaga(sagaId)

        assertTrue(repository.observeSagas().first().isEmpty())
        assertNull(repository.observeBookById(bookId).first()?.sagaId)
        assertEquals(listOf(PendingOperationKind.UPSERT_BOOK to bookId, PendingOperationKind.DELETE_SAGA to sagaId), operations())
    }

    @Test
    fun `une saga ajoutee part avant le livre qui s'y rattache`() = runTest {
        val sagaId = (repository.addSaga(Saga(title = "Harry Potter")) as Resource.Success).data
        val bookId = add(roman().copy(sagaId = sagaId, sagaPosition = 1))

        assertEquals(
            listOf(PendingOperationKind.UPSERT_SAGA to sagaId, PendingOperationKind.UPSERT_BOOK to bookId),
            operations(),
        )
    }
}
