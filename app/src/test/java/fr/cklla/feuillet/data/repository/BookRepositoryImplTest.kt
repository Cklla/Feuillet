package fr.cklla.feuillet.data.repository

import fr.cklla.feuillet.data.sync.BookSyncer
import fr.cklla.feuillet.data.sync.PendingOperationKind
import fr.cklla.feuillet.data.sync.changedColumns
import fr.cklla.feuillet.data.sync.operationKind
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.domain.model.SynopsisSource
import fr.cklla.feuillet.domain.util.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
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
    private val volumeDao = FakeVolumeDao()
    private val remote = FakeRemoteBookDataSource()
    // Sans compte connecté, la synchro du dépôt ne démarre pas : ces tests ne portent que sur les écritures.
    private val auth = FakeAuthRepository(user = null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val syncer = BookSyncer(
        remote = remote,
        outboxDao = outbox,
        bookDao = bookDao,
        sagaDao = sagaDao,
        volumeDao = volumeDao,
        transactions = ImmediateTransactionRunner,
        authRepository = auth,
        initialUpload = FakeInitialUploadStore(),
    )
    private val repository = BookRepositoryImpl(
        bookDao = bookDao,
        sagaDao = sagaDao,
        outboxDao = outbox,
        transactions = ImmediateTransactionRunner,
        outboxScheduler = scheduler,
        timeSource = TimeSource { now },
        remoteDataSource = remote,
        syncer = syncer,
        authRepository = auth,
        repositoryScope = scope,
    )

    @After
    fun tearDown() {
        scope.cancel()
    }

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
    fun `un titre vide est refuse avant Room et rien n'est mis en file`() = runTest {
        for (title in listOf("", "   ")) {
            assertTrue(repository.addBook(roman(title = title)) is Resource.Error)
        }
        assertTrue(bookDao.observeAll().first().isEmpty())
        assertTrue(outbox.pending.isEmpty())
        assertEquals(0, scheduler.requestCount)
    }

    @Test
    fun `une mise a jour qui viderait le titre est refusee`() = runTest {
        val id = add(roman())
        assertTrue(repository.updateBook(roman(title = " ").copy(id = id)) is Resource.Error)
        assertEquals("Dune", bookDao.getByIdOnce(id)!!.title)
    }

    @Test
    fun `addBook met l'envoi en file et le demande`() = runTest {
        val id = add(roman())

        assertEquals(listOf(PendingOperationKind.INSERT_BOOK to id), operations())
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
            listOf(PendingOperationKind.INSERT_BOOK to id, PendingOperationKind.UPDATE_BOOK to id),
            operations(),
        )
    }

    @Test
    fun `updateBook ne met en file que les colonnes modifiees`() = runTest {
        val id = add(roman())

        repository.updateBook(repository.observeBookById(id).first()!!.copy(notes = "Super", rating = 4))

        assertEquals(setOf("notes", "rating"), outbox.pending.last().changedColumns())
    }

    @Test
    fun `updateBook sans aucun changement ne met rien en file`() = runTest {
        val id = add(roman())

        repository.updateBook(repository.observeBookById(id).first()!!)

        assertEquals(listOf(PendingOperationKind.INSERT_BOOK to id), operations())
    }

    @Test
    fun `passer un livre a Lu envoie le statut et la date de fin, rien d'autre`() = runTest {
        val id = add(roman())

        repository.updateBook(repository.observeBookById(id).first()!!.copy(status = ReadStatus.LU))

        assertEquals(setOf("status", "finished_at"), outbox.pending.last().changedColumns())
    }

    @Test
    fun `effacer une note envoie la colonne pour que le serveur la vide`() = runTest {
        val id = add(roman().copy(rating = 3))

        repository.updateBook(repository.observeBookById(id).first()!!.copy(rating = null))

        assertEquals(setOf("rating"), outbox.pending.last().changedColumns())
    }

    @Test
    fun `setVolumeCount enregistre le nombre de tomes et n'envoie que cette colonne`() = runTest {
        val id = add(Book(kind = BookKind.MANGA, title = "Série", status = ReadStatus.EN_COURS))

        repository.setVolumeCount(id, 12)

        assertEquals(12, repository.observeBookById(id).first()!!.volumeCount)
        assertEquals(setOf("volume_count"), outbox.pending.last().changedColumns())
    }

    @Test
    fun `setVolumeCount null efface le nombre de tomes cote serveur aussi`() = runTest {
        val id = add(Book(kind = BookKind.MANGA, title = "Série", status = ReadStatus.EN_COURS, volumeCount = 5))

        repository.setVolumeCount(id, null)

        assertNull(repository.observeBookById(id).first()!!.volumeCount)
        assertEquals(setOf("volume_count"), outbox.pending.last().changedColumns())
    }

    @Test
    fun `setVolumeCount refuse un nombre hors borne ou un roman sans rien mettre en file`() = runTest {
        val manga = add(Book(kind = BookKind.MANGA, title = "Série", status = ReadStatus.EN_COURS))
        val roman = add(roman())
        val queued = outbox.pending.size

        assertTrue(repository.setVolumeCount(manga, 0) is Resource.Error)
        assertTrue(repository.setVolumeCount(manga, 10_000) is Resource.Error)
        assertTrue(repository.setVolumeCount(roman, 3) is Resource.Error)

        assertEquals(queued, outbox.pending.size)
        assertNull(repository.observeBookById(manga).first()!!.volumeCount)
    }

    @Test
    fun `setCover pose la couverture et l'identifiant Google et n'envoie que ces colonnes`() = runTest {
        val id = add(roman())

        repository.setCover(id, "https://books.google.com/c?id=g1", "g1")

        val book = repository.observeBookById(id).first()!!
        assertEquals("https://books.google.com/c?id=g1", book.coverUrl)
        assertEquals("g1", book.googleBooksId)
        assertEquals(setOf("cover_url", "google_books_id"), outbox.pending.last().changedColumns())
    }

    @Test
    fun `setCover n'ecrase jamais une couverture existante et ne met rien en file`() = runTest {
        val id = add(roman().copy(coverUrl = "https://exemple.test/a.jpg", googleBooksId = "ancien"))
        val queued = outbox.pending.size

        assertTrue(repository.setCover(id, "https://exemple.test/b.jpg", "nouveau") is Resource.Success)

        val book = repository.observeBookById(id).first()!!
        assertEquals("https://exemple.test/a.jpg", book.coverUrl)
        assertEquals("ancien", book.googleBooksId)
        assertEquals(queued, outbox.pending.size)
    }

    @Test
    fun `setCover garde l'identifiant Google deja connu et refuse une adresse qui n'est pas en https`() = runTest {
        val id = add(roman().copy(googleBooksId = "connu"))

        repository.setCover(id, "https://exemple.test/a.jpg", "autre")
        assertEquals("connu", repository.observeBookById(id).first()!!.googleBooksId)

        val sans = add(roman())
        val queued = outbox.pending.size
        assertTrue(repository.setCover(sans, "http://exemple.test/a.jpg", "g") is Resource.Error)
        assertNull(repository.observeBookById(sans).first()!!.coverUrl)
        assertEquals(queued, outbox.pending.size)
    }

    @Test
    fun `deleteBook retire le livre et ne laisse que la suppression en file`() = runTest {
        val id = add(roman())

        repository.deleteBook(id)

        assertTrue(repository.observeBooks().first().isEmpty())
        assertEquals(listOf(PendingOperationKind.DELETE_BOOK to id), operations())
    }

    // --- sagas ---

    private fun tome(title: String, position: Int?) = roman(title = title).copy(sagaPosition = position)

    private suspend fun addInSaga(book: Book, sagaTitle: String): String =
        (repository.addBookInSaga(book, sagaTitle) as Resource.Success).data

    @Test
    fun `addBookInSaga cree la saga puis son tome, dans cet ordre dans la file`() = runTest {
        val id = addInSaga(tome("Harry Potter à l'école des sorciers", 1), "Harry Potter")

        val saga = repository.observeSagas().first().single()
        assertEquals("Harry Potter", saga.title)
        assertEquals(saga.id, repository.observeBookById(id).first()!!.sagaId)
        assertEquals(1, repository.observeBookById(id).first()!!.sagaPosition)
        assertEquals(
            listOf(PendingOperationKind.INSERT_SAGA to saga.id, PendingOperationKind.INSERT_BOOK to id),
            operations(),
        )
    }

    @Test
    fun `un second tome rejoint la saga existante meme ecrite autrement`() = runTest {
        addInSaga(tome("Tome un", 1), "Harry Potter")
        val second = addInSaga(tome("Tome deux", 2), "  harry potter ")

        val sagas = repository.observeSagas().first()
        assertEquals(1, sagas.size)
        assertEquals(sagas.single().id, repository.observeBookById(second).first()!!.sagaId)
        assertEquals(1, outbox.pending.count { it.operationKind == PendingOperationKind.INSERT_SAGA })
    }

    @Test
    fun `un manga ne peut pas entrer dans une saga`() = runTest {
        val manga = Book(kind = BookKind.MANGA, title = "Berserk", status = ReadStatus.A_LIRE)

        assertTrue(repository.addBookInSaga(manga, "Berserk") is Resource.Error)

        assertTrue(repository.observeBooks().first().isEmpty())
        assertTrue(repository.observeSagas().first().isEmpty())
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `un titre de saga vide est refuse sans rien enregistrer`() = runTest {
        assertTrue(repository.addBookInSaga(tome("Dune", 1), "   ") is Resource.Error)

        assertTrue(repository.observeBooks().first().isEmpty())
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `retirer un tome garde la saga tant qu'il en reste un`() = runTest {
        val first = addInSaga(tome("Tome un", 1), "Harry Potter")
        addInSaga(tome("Tome deux", 2), "Harry Potter")

        repository.deleteBook(first)

        assertEquals(1, repository.observeSagas().first().size)
        assertEquals(0, outbox.pending.count { it.operationKind == PendingOperationKind.DELETE_SAGA })
    }

    @Test
    fun `retirer le dernier tome supprime aussi la saga, apres le livre`() = runTest {
        val only = addInSaga(tome("Tome un", 1), "Harry Potter")
        outbox.clearAll()

        repository.deleteBook(only)

        assertTrue(repository.observeSagas().first().isEmpty())
        assertEquals(
            listOf(PendingOperationKind.DELETE_BOOK, PendingOperationKind.DELETE_SAGA),
            outbox.pending.map { it.operationKind },
        )
    }

    @Test
    fun `retirer un roman sans saga ne supprime aucune saga`() = runTest {
        addInSaga(tome("Tome un", 1), "Harry Potter")
        val alone = add(roman())

        repository.deleteBook(alone)

        assertEquals(1, repository.observeSagas().first().size)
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

        repository.updateSaga(repository.observeSagaById(id).first()!!.copy(synopsis = "Sept tomes", synopsisSource = SynopsisSource.EDITEUR, synopsisFetchedAt = 5L))

        assertEquals("Sept tomes", repository.observeSagas().first().single().synopsis)
        assertEquals(
            listOf(PendingOperationKind.INSERT_SAGA to id, PendingOperationKind.UPDATE_SAGA to id),
            operations(),
        )
        assertEquals(setOf("synopsis", "synopsis_source", "synopsis_fetched_at"), outbox.pending.last().changedColumns())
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
        assertEquals(listOf(PendingOperationKind.INSERT_BOOK to bookId, PendingOperationKind.DELETE_SAGA to sagaId), operations())
    }

    @Test
    fun `une saga ajoutee part avant le livre qui s'y rattache`() = runTest {
        val sagaId = (repository.addSaga(Saga(title = "Harry Potter")) as Resource.Success).data
        val bookId = add(roman().copy(sagaId = sagaId, sagaPosition = 1))

        assertEquals(
            listOf(PendingOperationKind.INSERT_SAGA to sagaId, PendingOperationKind.INSERT_BOOK to bookId),
            operations(),
        )
    }

    @Test
    fun `updateSynopsis ne touche ni a la note ni au statut modifies pendant la traduction`() = runTest {
        val id = add(roman(ReadStatus.A_LIRE))
        // L'utilisateur note le livre pendant que la traduction tourne.
        repository.updateBook(repository.observeBookById(id).first()!!.copy(rating = 4, status = ReadStatus.EN_COURS, notes = "Super"))
        val before = outbox.pending.size

        val result = repository.updateSynopsis(id, "Un résumé traduit.", SynopsisSource.TRADUIT, 7_000L)

        assertTrue(result is Resource.Success)
        val book = repository.observeBookById(id).first()!!
        assertEquals("Un résumé traduit.", book.synopsis)
        assertEquals(SynopsisSource.TRADUIT, book.synopsisSource)
        assertEquals(7_000L, book.synopsisFetchedAt)
        assertEquals(4, book.rating)
        assertEquals(ReadStatus.EN_COURS, book.status)
        assertEquals("Super", book.notes)
        assertEquals(setOf("synopsis", "synopsis_source", "synopsis_fetched_at"), outbox.pending.drop(before).single().changedColumns())
    }

    @Test
    fun `updateSynopsis enregistre l'absence de synopsis sans texte`() = runTest {
        val id = add(roman())

        repository.updateSynopsis(id, null, SynopsisSource.AUCUN, 7_000L)

        val book = repository.observeBookById(id).first()!!
        assertNull(book.synopsis)
        assertEquals(SynopsisSource.AUCUN, book.synopsisSource)
    }

    @Test
    fun `updateSynopsis n'ecrase ni un resume deja la ni une reponse definitive`() = runTest {
        val withSummary = add(roman().copy(synopsis = "Résumé de la BnF.", synopsisSource = SynopsisSource.EDITEUR, synopsisFetchedAt = 1L))
        val noSummary = add(roman(title = "Autre").copy(synopsisSource = SynopsisSource.AUCUN, synopsisFetchedAt = 1L))
        val before = outbox.pending.size

        repository.updateSynopsis(withSummary, "Traduction.", SynopsisSource.TRADUIT, 7_000L)
        repository.updateSynopsis(noSummary, "Traduction.", SynopsisSource.TRADUIT, 7_000L)

        assertEquals("Résumé de la BnF.", repository.observeBookById(withSummary).first()?.synopsis)
        assertNull(repository.observeBookById(noSummary).first()?.synopsis)
        assertEquals(before, outbox.pending.size)
    }

    @Test
    fun `updateSynopsis d'un livre disparu est une erreur sans ecriture`() = runTest {
        assertTrue(repository.updateSynopsis("absent", "Texte.", SynopsisSource.TRADUIT, 7_000L) is Resource.Error)
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `updateSynopsis ne relance la file que si une ecriture a eu lieu`() = runTest {
        val withSummary = add(roman().copy(synopsis = "Résumé de la BnF.", synopsisSource = SynopsisSource.EDITEUR, synopsisFetchedAt = 1L))
        val empty = add(roman(title = "Autre"))
        val before = scheduler.requestCount

        repository.updateSynopsis(withSummary, "Traduction.", SynopsisSource.TRADUIT, 7_000L)
        assertEquals(before, scheduler.requestCount)

        repository.updateSynopsis(empty, "Traduction.", SynopsisSource.TRADUIT, 7_000L)
        assertEquals(before + 1, scheduler.requestCount)
    }

    @Test
    fun `updateSynopsis refuse un texte sans origine de texte et une origine de texte sans texte`() = runTest {
        val id = add(roman())
        val before = outbox.pending.size

        assertTrue(repository.updateSynopsis(id, "Texte.", SynopsisSource.AUCUN, 7_000L) is Resource.Error)
        assertTrue(repository.updateSynopsis(id, null, SynopsisSource.TRADUIT, 7_000L) is Resource.Error)
        assertTrue(repository.updateSynopsis(id, "  ", SynopsisSource.TRADUIT, 7_000L) is Resource.Error)

        assertNull(repository.observeBookById(id).first()?.synopsisSource)
        assertEquals(before, outbox.pending.size)
    }

    @Test
    fun `setStatus pose la date de fin a l'entree dans Lu et l'efface a la sortie`() = runTest {
        val id = add(roman())
        now = 5_000L

        repository.setStatus(id, ReadStatus.LU)
        assertEquals(5_000L, repository.observeBookById(id).first()?.finishedAt)

        now = 9_000L
        repository.setStatus(id, ReadStatus.ABANDONNE)
        assertEquals("passer de Lu à Abandonné conserve la date", 5_000L, repository.observeBookById(id).first()?.finishedAt)

        repository.setStatus(id, ReadStatus.EN_COURS)
        assertNull(repository.observeBookById(id).first()?.finishedAt)
    }

    @Test
    fun `setStatus n'envoie que le statut et la date de fin`() = runTest {
        val id = add(roman())
        val before = outbox.pending.size

        repository.setStatus(id, ReadStatus.LU)

        assertEquals(setOf("status", "finished_at"), outbox.pending.drop(before).single().changedColumns())
    }

    @Test
    fun `une modification ciblee ne remet pas a leur ancienne valeur les autres colonnes`() = runTest {
        val id = add(roman())
        // L'écran a chargé le livre sans note ; une note arrive ensuite (autre action, autre appareil).
        repository.setRating(id, 4)
        val before = outbox.pending.size

        repository.setNotes(id, "Super")

        val book = repository.observeBookById(id).first()!!
        assertEquals(4, book.rating)
        assertEquals("Super", book.notes)
        assertEquals(setOf("notes"), outbox.pending.drop(before).single().changedColumns())
    }

    @Test
    fun `setFinishedYear change l'annee d'un livre lu et garde le statut`() = runTest {
        now = 1_800_000_000_000L // 2027
        val id = add(roman(ReadStatus.LU))
        val result = repository.setFinishedYear(id, 2019)

        assertTrue(result is Resource.Success)
        val book = repository.observeBookById(id).first()!!
        assertEquals(ReadStatus.LU, book.status)
        assertEquals(2019, java.time.Instant.ofEpochMilli(book.finishedAt!!).atZone(java.time.ZoneId.systemDefault()).year)
    }

    @Test
    fun `setFinishedYear refuse un livre pas lu, une annee future et ne rien ecrit`() = runTest {
        now = 1_800_000_000_000L
        val enCours = add(roman(ReadStatus.EN_COURS))
        val lu = add(roman(ReadStatus.LU, title = "Lu"))
        val before = outbox.pending.size

        assertTrue(repository.setFinishedYear(enCours, 2019) is Resource.Error)
        assertTrue(repository.setFinishedYear(lu, 2999) is Resource.Error)

        assertNull(repository.observeBookById(enCours).first()?.finishedAt)
        assertEquals(before, outbox.pending.size)
    }

    @Test
    fun `setFinishedYear sur l'annee deja enregistree n'ecrit rien`() = runTest {
        now = 1_700_000_000_000L
        val id = add(roman(ReadStatus.LU))
        val before = outbox.pending.size
        val requests = scheduler.requestCount
        val currentYear = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).year

        repository.setFinishedYear(id, currentYear)

        assertEquals(1_700_000_000_000L, repository.observeBookById(id).first()?.finishedAt)
        assertEquals(before, outbox.pending.size)
        assertEquals(requests, scheduler.requestCount)
    }

    @Test
    fun `setRating accepte 1 a 5 et null, refuse le reste`() = runTest {
        val id = add(roman())

        assertTrue(repository.setRating(id, 5) is Resource.Success)
        assertEquals(5, repository.observeBookById(id).first()?.rating)
        assertTrue(repository.setRating(id, null) is Resource.Success)
        assertNull(repository.observeBookById(id).first()?.rating)
        assertTrue(repository.setRating(id, 0) is Resource.Error)
        assertTrue(repository.setRating(id, 6) is Resource.Error)
        assertNull(repository.observeBookById(id).first()?.rating)
    }

    @Test
    fun `setNotes coupe a la borne du serveur sans casser une paire de substitution`() = runTest {
        val id = add(roman())

        repository.setNotes(id, "a".repeat(4_999) + "\uD83D\uDE00")

        val notes = repository.observeBookById(id).first()!!.notes
        assertEquals(4_999, notes.length)
    }

    @Test
    fun `les deux formats possedes sont independants`() = runTest {
        val id = add(roman())

        repository.setOwnsPaper(id, true)
        repository.setOwnsDigital(id, true)
        repository.setOwnsPaper(id, false)

        val book = repository.observeBookById(id).first()!!
        assertEquals(false, book.ownsPaper)
        assertEquals(true, book.ownsDigital)
    }

    @Test
    fun `une modification ciblee d'un livre disparu est une erreur sans ecriture`() = runTest {
        assertTrue(repository.setRating("absent", 3) is Resource.Error)
        assertTrue(repository.setStatus("absent", ReadStatus.LU) is Resource.Error)
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `une modification identique n'ecrit rien et ne relance pas la file`() = runTest {
        val id = add(roman())
        val before = outbox.pending.size
        val requests = scheduler.requestCount

        repository.setRating(id, null)
        repository.setNotes(id, "")
        repository.setOwnsPaper(id, false)

        assertEquals(before, outbox.pending.size)
        assertEquals(requests, scheduler.requestCount)
    }
}
