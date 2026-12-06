package fr.cklla.feuillet.data.sync

import fr.cklla.feuillet.data.local.entity.OwnedVolumeEntity
import fr.cklla.feuillet.data.local.entity.ReadVolumeEntity
import fr.cklla.feuillet.data.remote.PermanentRemoteException
import fr.cklla.feuillet.data.repository.FakeAuthRepository
import fr.cklla.feuillet.data.repository.FakeBookDao
import fr.cklla.feuillet.data.repository.FakeInitialUploadStore
import fr.cklla.feuillet.data.repository.FakeOutboxDao
import fr.cklla.feuillet.data.repository.FakeRemoteBookDataSource
import fr.cklla.feuillet.data.repository.FakeSagaDao
import fr.cklla.feuillet.data.repository.FakeVolumeDao
import fr.cklla.feuillet.data.repository.ImmediateTransactionRunner
import fr.cklla.feuillet.data.repository.toEntity
import fr.cklla.feuillet.domain.model.AuthUser
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Saga
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BookSyncerTest {

    private val remote = FakeRemoteBookDataSource()
    private val bookDao = FakeBookDao()
    private val sagaDao = FakeSagaDao()
    private val volumeDao = FakeVolumeDao()
    private val outbox = FakeOutboxDao()
    private val auth = FakeAuthRepository()
    private val initialUpload = FakeInitialUploadStore()

    private fun syncer(authRepository: FakeAuthRepository = auth) = BookSyncer(
        remote = remote,
        outboxDao = outbox,
        bookDao = bookDao,
        sagaDao = sagaDao,
        volumeDao = volumeDao,
        transactions = ImmediateTransactionRunner,
        authRepository = authRepository,
        initialUpload = initialUpload,
    )

    private val syncer = syncer()

    private val berserk = Book(id = "berserk", kind = BookKind.MANGA, title = "Berserk", status = ReadStatus.EN_COURS)
    private val dune = Book(id = "dune", kind = BookKind.ROMAN, title = "Dune", status = ReadStatus.A_LIRE)
    private val potter = Saga(id = "potter", title = "Harry Potter")

    private suspend fun storeLocally(book: Book) = bookDao.insert(book.toEntity())

    private suspend fun volumesOf(bookId: String) = volumeDao.getReadOnce(bookId).map { it.volume }.toSet()

    // --- flush ---

    @Test
    fun `flush rejoue une saga, puis ses livres, puis leurs tomes`() = runTest {
        val tome = berserk.copy(id = "t1", sagaId = "potter")
        sagaDao.insert(potter.toEntity())
        storeLocally(tome)
        outbox.enqueueSagaInsert("potter")
        outbox.enqueueBookInsert("t1")
        outbox.enqueueVolumes(PendingOperationKind.ADD_VOLUMES, "t1", setOf(1))

        assertEquals(FlushResult.DONE, syncer.flush())

        assertEquals(listOf("insert-saga:potter", "insert:t1", "add:t1"), remote.writeLog)
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `flush envoie l'etat le plus recent du livre et non celui de l'ecriture`() = runTest {
        storeLocally(dune)
        outbox.enqueueBookInsert("dune")
        bookDao.update(dune.copy(status = ReadStatus.LU, rating = 5).toEntity())

        syncer.flush()

        assertEquals(ReadStatus.LU, remote.insertedBooks.single().status)
        assertEquals(5, remote.insertedBooks.single().rating)
    }

    @Test
    fun `une modification envoie les colonnes enregistrees avec l'etat courant`() = runTest {
        remote.books.value = listOf(dune)
        storeLocally(dune.copy(rating = 4, notes = "Génial"))
        outbox.enqueueBookUpdate("dune", setOf("rating"))

        syncer.flush()

        val (sent, columns) = remote.updatedBooks.single()
        assertEquals(setOf("rating"), columns)
        assertEquals(4, sent.rating)
    }

    @Test
    fun `une modification d'un livre retire ailleurs ne le recree pas`() = runTest {
        storeLocally(dune.copy(rating = 4))
        outbox.enqueueBookUpdate("dune", setOf("rating"))

        assertEquals(FlushResult.DONE, syncer.flush())

        assertTrue(remote.books.value.isEmpty())
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `une erreur reseau arrete l'envoi et conserve toute la file`() = runTest {
        storeLocally(berserk)
        outbox.enqueueBookInsert("berserk")
        outbox.enqueueVolumes(PendingOperationKind.ADD_VOLUMES, "berserk", setOf(1))
        remote.offline = true

        assertEquals(FlushResult.RETRY_LATER, syncer.flush())

        assertEquals(2, outbox.pending.size)
        assertTrue(remote.writeLog.isEmpty())
    }

    @Test
    fun `une operation ne sort de la file qu'apres confirmation du serveur`() = runTest {
        storeLocally(berserk)
        storeLocally(dune)
        outbox.enqueueBookInsert("berserk")
        outbox.enqueueBookInsert("dune")
        // Le serveur confirme la première écriture puis tombe.
        remote.writesBeforeFailure = 1

        assertEquals(FlushResult.RETRY_LATER, syncer.flush())

        assertEquals(listOf("berserk"), remote.books.value.map { it.id })
        assertEquals(listOf("dune"), outbox.pending.map { it.targetId })
    }

    @Test
    fun `l'envoi reprend a la premiere operation restante apres une erreur`() = runTest {
        storeLocally(berserk)
        storeLocally(dune)
        outbox.enqueueBookInsert("berserk")
        outbox.enqueueBookInsert("dune")
        remote.writesBeforeFailure = 1
        syncer.flush()
        remote.writesBeforeFailure = null

        assertEquals(FlushResult.DONE, syncer.flush())

        assertEquals(listOf("insert:berserk", "insert:dune"), remote.writeLog)
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `une file entierement refusee definitivement se vide sans boucle infinie`() = runTest {
        storeLocally(berserk)
        storeLocally(dune)
        outbox.enqueueBookInsert("berserk")
        outbox.enqueueBookInsert("dune")
        remote.writeFailure = PermanentRemoteException("refusé")

        assertEquals(FlushResult.DONE, syncer.flush())

        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `un refus definitif d'une operation laisse partir la suivante`() = runTest {
        storeLocally(berserk)
        outbox.enqueueVolumes(PendingOperationKind.ADD_VOLUMES, "absent", setOf(1))
        outbox.enqueueBookInsert("berserk")

        assertEquals(FlushResult.DONE, syncer.flush())

        assertEquals(listOf("berserk"), remote.books.value.map { it.id })
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `rejouer deux fois les memes operations ne cree ni doublon ni erreur`() = runTest {
        storeLocally(berserk)
        repeat(2) {
            outbox.enqueueBookInsert("berserk")
            outbox.enqueueVolumes(PendingOperationKind.ADD_VOLUMES, "berserk", setOf(1, 2))
        }

        assertEquals(FlushResult.DONE, syncer.flush())

        assertEquals(1, remote.books.value.size)
        assertEquals(setOf(1, 2), remote.volumes.value["berserk"])
    }

    @Test
    fun `supprimer un livre absent du serveur ne fait pas d'erreur`() = runTest {
        outbox.enqueueBookDelete("fantome")

        assertEquals(FlushResult.DONE, syncer.flush())
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `un livre supprime localement depuis n'envoie rien et sort de la file`() = runTest {
        outbox.enqueueBookInsert("disparu")

        assertEquals(FlushResult.DONE, syncer.flush())

        assertTrue(remote.writeLog.isEmpty())
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `une operation de nature inconnue est abandonnee sans bloquer la file`() = runTest {
        storeLocally(dune)
        outbox.insert(fr.cklla.feuillet.data.local.entity.PendingOperationEntity(kind = "AUTRE", targetId = "x"))
        outbox.enqueueBookInsert("dune")

        assertEquals(FlushResult.DONE, syncer.flush())

        assertEquals(listOf("dune"), remote.books.value.map { it.id })
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `sans compte connecte rien n'est envoye et rien n'est abandonne`() = runTest {
        val signedOut = syncer(FakeAuthRepository(user = null))
        storeLocally(dune)
        outbox.enqueueBookInsert("dune")

        assertEquals(FlushResult.RETRY_LATER, signedOut.flush())

        assertTrue(remote.writeLog.isEmpty())
        assertEquals(1, outbox.pending.size)
    }

    @Test
    fun `l'envoi attend la fin du chargement de la session au lancement`() = runTest {
        val loading = FakeAuthRepository().apply { startInitializing() }
        val syncerLoading = syncer(loading)
        storeLocally(dune)
        outbox.enqueueBookInsert("dune")

        val result = async { syncerLoading.flush() }
        runCurrent()
        assertFalse(result.isCompleted)
        assertTrue(remote.writeLog.isEmpty())
        loading.signInAs(AuthUser(uid = "u", displayName = "Lecteur"))
        advanceUntilIdle()

        assertEquals(FlushResult.DONE, result.await())
        assertEquals(listOf("dune"), remote.books.value.map { it.id })
    }

    @Test
    fun `un envoi simultane ne rejoue pas deux fois la meme operation`() = runTest {
        storeLocally(dune)
        outbox.enqueueBookInsert("dune")

        val first = async { syncer.flush() }
        val second = async { syncer.flush() }

        assertEquals(FlushResult.DONE, first.await())
        assertEquals(FlushResult.DONE, second.await())
        assertEquals(1, remote.insertedBooks.size)
    }

    // --- miroir ---

    @Test
    fun `le miroir recopie sagas, livres et tomes du serveur`() = runTest {
        remote.sagas.value = listOf(potter)
        remote.books.value = listOf(berserk, dune.copy(sagaId = "potter", sagaPosition = 1))
        remote.volumes.value = mapOf("berserk" to setOf(1, 2))

        assertTrue(syncer.mirror())

        assertEquals(listOf("potter"), sagaDao.getAllIds())
        assertEquals(setOf("berserk", "dune"), bookDao.getAllIds().toSet())
        assertEquals(setOf(1, 2), volumesOf("berserk"))
    }

    @Test
    fun `le miroir ne touche pas aux tomes ayant une operation en attente`() = runTest {
        storeLocally(berserk)
        // Local : tome 2 coché hors ligne, tome 1 décoché hors ligne. Serveur : 1 lu, 3 lu ailleurs.
        volumeDao.insertAll(listOf(ReadVolumeEntity("berserk", 2)))
        outbox.enqueueVolumes(PendingOperationKind.ADD_VOLUMES, "berserk", setOf(2))
        outbox.enqueueVolumes(PendingOperationKind.REMOVE_VOLUMES, "berserk", setOf(1))
        remote.books.value = listOf(berserk)
        remote.volumes.value = mapOf("berserk" to setOf(1, 3))

        assertTrue(syncer.mirror())

        assertEquals(setOf(2, 3), volumesOf("berserk"))
    }

    @Test
    fun `le miroir ne reecrit pas un livre ayant une modification en attente`() = runTest {
        storeLocally(dune.copy(rating = 5))
        outbox.enqueueBookUpdate("dune", setOf("rating"))
        remote.books.value = listOf(dune.copy(rating = 1))

        assertTrue(syncer.mirror())

        assertEquals(5, bookDao.getByIdOnce("dune")?.rating)
    }

    @Test
    fun `le miroir ne supprime pas un livre qui attend d'etre cree`() = runTest {
        storeLocally(dune)
        outbox.enqueueBookInsert("dune")

        assertTrue(syncer.mirror())

        assertEquals(listOf("dune"), bookDao.getAllIds())
    }

    @Test
    fun `le miroir ne supprime pas une saga qui attend d'etre creee`() = runTest {
        sagaDao.insert(potter.toEntity())
        outbox.enqueueSagaInsert("potter")

        assertTrue(syncer.mirror())

        assertEquals(listOf("potter"), sagaDao.getAllIds())
    }

    @Test
    fun `un livre supprime ailleurs part d'ici avec ses operations de tomes en attente`() = runTest {
        storeLocally(berserk)
        outbox.enqueueVolumes(PendingOperationKind.ADD_VOLUMES, "berserk", setOf(1))

        assertTrue(syncer.mirror())

        assertTrue(bookDao.getAllIds().isEmpty())
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `une saga supprimee ailleurs disparait et ses romans sont detaches`() = runTest {
        sagaDao.insert(potter.toEntity())
        storeLocally(dune.copy(sagaId = "potter", sagaPosition = 1))
        remote.books.value = listOf(dune.copy(sagaId = null, sagaPosition = 1))

        assertTrue(syncer.mirror())

        assertTrue(sagaDao.getAllIds().isEmpty())
        assertNull(bookDao.getByIdOnce("dune")?.sagaId)
    }

    @Test
    fun `un tome dont la saga a disparu du serveur part sans saga au lieu d'etre abandonne`() = runTest {
        sagaDao.insert(potter.toEntity())
        storeLocally(dune.copy(sagaId = "potter", sagaPosition = 1))
        outbox.enqueueBookInsert("dune")

        assertEquals(FlushResult.DONE, syncer.flush())

        assertEquals(listOf("dune"), remote.books.value.map { it.id })
        assertNull(remote.books.value.single().sagaId)
        assertNull(bookDao.getByIdOnce("dune")?.sagaId)
        assertNull(bookDao.getByIdOnce("dune")?.sagaPosition)
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `un tome dont la saga existe garde son rattachement`() = runTest {
        sagaDao.insert(potter.toEntity())
        storeLocally(dune.copy(sagaId = "potter", sagaPosition = 1))
        outbox.enqueueSagaInsert("potter")
        outbox.enqueueBookInsert("dune")

        assertEquals(FlushResult.DONE, syncer.flush())

        assertEquals("potter", remote.books.value.single().sagaId)
        assertEquals("potter", bookDao.getByIdOnce("dune")?.sagaId)
    }

    @Test
    fun `une lecture qui echoue ne modifie rien`() = runTest {
        storeLocally(dune)
        remote.offline = true

        val result = runCatching { syncer.mirror() }

        assertTrue(result.isFailure)
        assertEquals(listOf("dune"), bookDao.getAllIds())
    }

    @Test
    fun `un etat lu avant un envoi reussi est ignore puis relu`() = runTest {
        storeLocally(dune)
        outbox.enqueueBookInsert("dune")
        var armed = true
        // Le serveur est vide au moment de la lecture ; l'envoi aboutit pendant celle-ci.
        remote.onFetch = {
            if (armed) {
                armed = false
                syncer.flush()
            }
        }

        assertTrue(syncer.mirror())

        assertEquals(2, remote.fetchCount)
        assertEquals(listOf("dune"), bookDao.getAllIds())
    }

    @Test
    fun `le miroir abandonne apres plusieurs lectures toutes rendues perimees`() = runTest {
        storeLocally(dune)
        // Chaque lecture voit une nouvelle opération partir pendant qu'elle est en cours.
        remote.onFetch = {
            outbox.enqueueBookInsert("dune")
            syncer.flush()
        }

        assertFalse(syncer.mirror())

        assertEquals(3, remote.fetchCount)
        assertEquals(listOf("dune"), bookDao.getAllIds())
    }

    // --- premier lancement et déconnexion ---

    @Test
    fun `la mise en file initiale place les sagas, puis les livres, puis leurs tomes`() = runTest {
        sagaDao.insert(potter.toEntity())
        storeLocally(berserk)
        volumeDao.insertAll(listOf(ReadVolumeEntity("berserk", 1)))

        assertTrue(syncer.enqueueLocalOnFirstSync())

        assertEquals(
            listOf(
                PendingOperationKind.INSERT_SAGA,
                PendingOperationKind.INSERT_BOOK,
                PendingOperationKind.ADD_VOLUMES,
            ),
            outbox.getAll().map { it.operationKind },
        )
    }

    @Test
    fun `la mise en file initiale rejouee avant le marquage ne met rien en double`() = runTest {
        storeLocally(berserk)
        volumeDao.insertAll(listOf(ReadVolumeEntity("berserk", 1)))
        syncer.enqueueLocalOnFirstSync()
        initialUpload.clear()

        syncer.enqueueLocalOnFirstSync()

        assertEquals(2, outbox.pending.size)
    }

    @Test
    fun `un serveur partiellement peuple recoit seulement les livres qui lui manquent`() = runTest {
        storeLocally(berserk)
        storeLocally(dune)
        remote.books.value = listOf(dune)

        syncer.enqueueLocalOnFirstSync()

        assertEquals(listOf(PendingOperationKind.INSERT_BOOK to "berserk"), outbox.pending.map { it.operationKind to it.targetId })
    }

    @Test
    fun `un livre deja sur le serveur recoit les tomes lus qu'il n'a pas`() = runTest {
        storeLocally(berserk)
        remote.books.value = listOf(berserk)
        remote.volumes.value = mapOf("berserk" to setOf(1))
        volumeDao.insertAll(listOf(ReadVolumeEntity("berserk", 1), ReadVolumeEntity("berserk", 2)))

        syncer.enqueueLocalOnFirstSync()

        val operation = outbox.pending.single()
        assertEquals(PendingOperationKind.ADD_VOLUMES, operation.operationKind)
        assertEquals(setOf(2), operation.volumeNumbers())
    }

    @Test
    fun `un serveur deja a jour ne recoit rien mais l'envoi initial est marque fait`() = runTest {
        storeLocally(dune)
        remote.books.value = listOf(dune)

        assertFalse(syncer.enqueueLocalOnFirstSync())

        assertTrue(outbox.pending.isEmpty())
        assertEquals("fake-uid", initialUpload.markedFor())
    }

    @Test
    fun `apres l'envoi initial un livre supprime ailleurs n'est pas renvoye`() = runTest {
        storeLocally(dune)
        initialUpload.markDone("fake-uid")

        assertFalse(syncer.enqueueLocalOnFirstSync())

        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `la bibliotheque locale d'un autre compte est purgee sans etre envoyee au compte courant`() = runTest {
        storeLocally(dune)
        outbox.enqueueBookInsert("dune")
        initialUpload.markDone("autre-compte")

        assertFalse(syncer.enqueueLocalOnFirstSync())

        assertTrue(bookDao.getAllIds().isEmpty())
        assertTrue(outbox.pending.isEmpty())
        assertEquals("fake-uid", initialUpload.markedFor())
    }

    @Test
    fun `flush n'envoie pas une file remplie sous un autre compte`() = runTest {
        storeLocally(dune)
        outbox.enqueueBookInsert("dune")
        initialUpload.markDone("autre-compte")

        assertEquals(FlushResult.RETRY_LATER, syncer.flush())

        assertTrue(remote.writeLog.isEmpty())
    }

    @Test
    fun `flush envoie normalement avant tout envoi initial`() = runTest {
        storeLocally(dune)
        outbox.enqueueBookInsert("dune")

        assertEquals(FlushResult.DONE, syncer.flush())

        assertEquals(listOf("dune"), remote.books.value.map { it.id })
    }

    @Test
    fun `sans compte connecte l'envoi initial ne fait rien et n'est pas marque`() = runTest {
        storeLocally(dune)

        assertFalse(syncer(FakeAuthRepository(user = null)).enqueueLocalOnFirstSync())

        assertNull(initialUpload.markedFor())
        assertEquals(0, remote.fetchCount)
    }

    @Test
    fun `la mise en file initiale ne fait rien sans livre local mais est marquee faite`() = runTest {
        assertFalse(syncer.enqueueLocalOnFirstSync())

        assertEquals("fake-uid", initialUpload.markedFor())
    }

    @Test
    fun `la mise en file initiale sur une lecture ratee leve l'erreur et sera retentee`() = runTest {
        storeLocally(dune)
        remote.offline = true

        val result = runCatching { syncer.enqueueLocalOnFirstSync() }

        assertTrue(result.isFailure)
        assertNull(initialUpload.markedFor())
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `clearLocalData vide la bibliotheque, les tomes et la file`() = runTest {
        sagaDao.insert(potter.toEntity())
        storeLocally(berserk)
        volumeDao.insertAll(listOf(ReadVolumeEntity("berserk", 1)))
        outbox.enqueueBookInsert("berserk")

        syncer.clearLocalData()

        assertTrue(sagaDao.getAllIds().isEmpty())
        assertTrue(bookDao.getAllIds().isEmpty())
        assertTrue(volumeDao.getAllReadOnce().isEmpty())
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `clearLocalData oublie l'envoi initial pour que le prochain compte reparte de zero`() = runTest {
        initialUpload.markDone("fake-uid")

        syncer.clearLocalData()

        assertNull(initialUpload.markedFor())
    }

    // --- tomes possédés ---

    private suspend fun ownedOf(bookId: String) = volumeDao.getOwnedOnce(bookId).map { it.volume }.toSet()

    @Test
    fun `flush envoie les tomes possedes apres le livre`() = runTest {
        storeLocally(berserk)
        outbox.enqueueBookInsert("berserk")
        outbox.enqueueVolumes(PendingOperationKind.ADD_OWNED_VOLUMES, "berserk", setOf(1, 2))
        outbox.enqueueVolumes(PendingOperationKind.REMOVE_OWNED_VOLUMES, "berserk", setOf(9))

        assertEquals(FlushResult.DONE, syncer.flush())

        assertEquals(listOf("insert:berserk", "addOwned:berserk", "removeOwned:berserk"), remote.writeLog)
        assertEquals(listOf("berserk" to setOf(1, 2)), remote.addedOwnedVolumes)
        assertEquals(listOf("berserk" to setOf(9)), remote.removedOwnedVolumes)
        assertTrue(remote.addedVolumes.isEmpty())
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `le miroir recopie les tomes possedes du serveur`() = runTest {
        remote.books.value = listOf(berserk)
        remote.ownedVolumes.value = mapOf("berserk" to setOf(1, 2, 5))

        assertTrue(syncer.mirror())

        assertEquals(setOf(1, 2, 5), ownedOf("berserk"))
        assertTrue(volumesOf("berserk").isEmpty())
    }

    @Test
    fun `le miroir retire un tome possede que le serveur n'a plus`() = runTest {
        storeLocally(berserk)
        volumeDao.insertAllOwned(listOf(OwnedVolumeEntity("berserk", 1), OwnedVolumeEntity("berserk", 2)))
        remote.books.value = listOf(berserk)
        remote.ownedVolumes.value = mapOf("berserk" to setOf(1))

        assertTrue(syncer.mirror())

        assertEquals(setOf(1), ownedOf("berserk"))
    }

    @Test
    fun `le miroir ne touche pas aux tomes possedes ayant une operation en attente`() = runTest {
        storeLocally(berserk)
        // Local : tome 2 acquis hors ligne, tome 1 retiré hors ligne. Serveur : 1 possédé, 3 acquis ailleurs.
        volumeDao.insertAllOwned(listOf(OwnedVolumeEntity("berserk", 2)))
        outbox.enqueueVolumes(PendingOperationKind.ADD_OWNED_VOLUMES, "berserk", setOf(2))
        outbox.enqueueVolumes(PendingOperationKind.REMOVE_OWNED_VOLUMES, "berserk", setOf(1))
        remote.books.value = listOf(berserk)
        remote.ownedVolumes.value = mapOf("berserk" to setOf(1, 3))

        assertTrue(syncer.mirror())

        assertEquals(setOf(2, 3), ownedOf("berserk"))
    }

    @Test
    fun `une operation de tome lu en attente ne protege pas le meme numero cote possession`() = runTest {
        storeLocally(berserk)
        outbox.enqueueVolumes(PendingOperationKind.ADD_VOLUMES, "berserk", setOf(2))
        volumeDao.insertAll(listOf(ReadVolumeEntity("berserk", 2)))
        remote.books.value = listOf(berserk)
        remote.ownedVolumes.value = mapOf("berserk" to setOf(2))
        volumeDao.insertAllOwned(listOf(OwnedVolumeEntity("berserk", 7)))

        assertTrue(syncer.mirror())

        // Le serveur fait foi pour la possession (7 n'y est pas), le tome lu 2 reste protégé.
        assertEquals(setOf(2), ownedOf("berserk"))
        assertEquals(setOf(2), volumesOf("berserk"))
    }

    @Test
    fun `un livre deja sur le serveur recoit les tomes possedes qu'il n'a pas`() = runTest {
        storeLocally(berserk)
        remote.books.value = listOf(berserk)
        remote.ownedVolumes.value = mapOf("berserk" to setOf(1))
        volumeDao.insertAllOwned(listOf(OwnedVolumeEntity("berserk", 1), OwnedVolumeEntity("berserk", 2)))

        assertTrue(syncer.enqueueLocalOnFirstSync())

        val operation = outbox.pending.single()
        assertEquals(PendingOperationKind.ADD_OWNED_VOLUMES, operation.operationKind)
        assertEquals(setOf(2), operation.volumeNumbers())
    }

    @Test
    fun `supprimer un livre cote serveur emporte ses tomes possedes`() = runTest {
        storeLocally(berserk)
        volumeDao.insertAllOwned(listOf(OwnedVolumeEntity("berserk", 1)))
        remote.books.value = emptyList()

        assertTrue(syncer.mirror())

        assertTrue(bookDao.getAllIds().isEmpty())
    }

    @Test
    fun `clearLocalData vide aussi les tomes possedes`() = runTest {
        storeLocally(berserk)
        volumeDao.insertAllOwned(listOf(OwnedVolumeEntity("berserk", 1)))

        syncer.clearLocalData()

        assertTrue(volumeDao.getAllOwnedOnce().isEmpty())
    }
}
