package fr.cklla.feuillet.data.repository

import fr.cklla.feuillet.data.sync.PendingOperationKind
import fr.cklla.feuillet.data.sync.operationKind
import fr.cklla.feuillet.data.sync.volumeNumbers
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeRepositoryImplTest {

    private val bookDao = FakeBookDao()
    private val volumeDao = FakeVolumeDao()
    private val outbox = FakeOutboxDao()
    private val scheduler = CountingOutboxScheduler()
    private val repository = VolumeRepositoryImpl(volumeDao, bookDao, outbox, ImmediateTransactionRunner, scheduler)

    private suspend fun addBook(id: String, kind: BookKind) {
        bookDao.insert(Book(id = id, kind = kind, title = id, status = ReadStatus.EN_COURS).toEntity())
    }

    private fun operations() = outbox.pending.map { Triple(it.operationKind, it.targetId, it.volumeNumbers()) }

    @Test
    fun `cocher un tome le fait apparaitre dans les tomes lus`() = runTest {
        addBook("m", BookKind.MANGA)

        repository.setVolumeRead("m", 1, read = true)

        assertEquals(setOf(1), repository.observeReadVolumes("m").first())
    }

    @Test
    fun `decocher un tome le retire`() = runTest {
        addBook("m", BookKind.MANGA)
        repository.setVolumeRead("m", 1, read = true)

        repository.setVolumeRead("m", 1, read = false)

        assertTrue(repository.observeReadVolumes("m").first().isEmpty())
    }

    @Test
    fun `les tomes lus sont isoles par serie`() = runTest {
        addBook("m", BookKind.MANGA)
        addBook("n", BookKind.MANGA)

        repository.setVolumeRead("m", 1, read = true)

        assertTrue(repository.observeReadVolumes("n").first().isEmpty())
        assertEquals(mapOf("m" to setOf(1)), repository.observeAllReadVolumes().first())
    }

    @Test
    fun `cocher un tome l'envoie et decocher le retire du serveur`() = runTest {
        addBook("m", BookKind.MANGA)

        repository.setVolumeRead("m", 3, read = true)
        repository.setVolumeRead("m", 3, read = false)

        assertEquals(
            listOf(
                Triple(PendingOperationKind.ADD_VOLUMES, "m", setOf(3)),
                Triple(PendingOperationKind.REMOVE_VOLUMES, "m", setOf(3)),
            ),
            operations(),
        )
        assertEquals(2, scheduler.requestCount)
    }

    @Test
    fun `un roman n'a jamais de tome lu`() = runTest {
        addBook("r", BookKind.ROMAN)

        repository.setVolumeRead("r", 1, read = true)
        repository.markVolumesRead("r", setOf(1, 2))

        assertTrue(repository.observeReadVolumes("r").first().isEmpty())
        assertTrue(outbox.pending.isEmpty())
        assertEquals(0, scheduler.requestCount)
    }

    @Test
    fun `un livre inconnu n'a pas de tome lu`() = runTest {
        repository.setVolumeRead("inconnu", 1, read = true)

        assertTrue(volumeDao.getAllReadOnce().isEmpty())
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `un numero de tome hors borne est refuse`() = runTest {
        addBook("m", BookKind.MANGA)

        repository.setVolumeRead("m", -1, read = true)
        repository.setVolumeRead("m", 10_000, read = true)
        repository.markVolumesRead("m", setOf(-1, 10_000))

        assertTrue(volumeDao.getAllReadOnce().isEmpty())
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `markVolumesRead coche tous les tomes et les envoie en un seul lot`() = runTest {
        addBook("m", BookKind.MANGA)

        repository.markVolumesRead("m", setOf(1, 2, 3))

        assertEquals(setOf(1, 2, 3), repository.observeReadVolumes("m").first())
        assertEquals(listOf(Triple(PendingOperationKind.ADD_VOLUMES, "m", setOf(1, 2, 3))), operations())
    }

    @Test
    fun `markVolumesRead n'envoie pas les tomes deja lus`() = runTest {
        addBook("m", BookKind.MANGA)
        repository.setVolumeRead("m", 1, read = true)

        repository.markVolumesRead("m", setOf(1, 2))

        assertEquals(
            listOf(
                Triple(PendingOperationKind.ADD_VOLUMES, "m", setOf(1)),
                Triple(PendingOperationKind.ADD_VOLUMES, "m", setOf(2)),
            ),
            operations(),
        )
    }

    @Test
    fun `markVolumesRead sur une serie deja lue n'envoie rien`() = runTest {
        addBook("m", BookKind.MANGA)
        repository.markVolumesRead("m", setOf(1, 2))
        val before = scheduler.requestCount

        repository.markVolumesRead("m", setOf(1, 2))

        assertEquals(1, outbox.pending.size)
        assertEquals(before, scheduler.requestCount)
    }

    @Test
    fun `plusieurs tomes coches hors ligne restent en file dans l'ordre`() = runTest {
        addBook("m", BookKind.MANGA)

        repository.setVolumeRead("m", 1, read = true)
        repository.setVolumeRead("m", 2, read = true)

        assertEquals(listOf(setOf(1), setOf(2)), outbox.pending.map { it.volumeNumbers() })
    }

    @Test
    fun `cocher un tome possede le fait apparaitre sans toucher aux tomes lus`() = runTest {
        addBook("m", BookKind.MANGA)

        repository.setVolumeOwned("m", 4, owned = true)

        assertEquals(setOf(4), repository.observeOwnedVolumes("m").first())
        assertTrue(repository.observeReadVolumes("m").first().isEmpty())
        assertEquals(listOf(Triple(PendingOperationKind.ADD_OWNED_VOLUMES, "m", setOf(4))), operations())
        assertEquals(1, scheduler.requestCount)
    }

    @Test
    fun `decocher un tome possede le retire et le signale au serveur`() = runTest {
        addBook("m", BookKind.MANGA)
        repository.setVolumeOwned("m", 4, owned = true)
        repository.setVolumeRead("m", 4, read = true)

        repository.setVolumeOwned("m", 4, owned = false)

        assertTrue(repository.observeOwnedVolumes("m").first().isEmpty())
        assertEquals(setOf(4), repository.observeReadVolumes("m").first())
        assertEquals(PendingOperationKind.REMOVE_OWNED_VOLUMES, outbox.pending.last().operationKind)
    }

    @Test
    fun `un roman ou un livre inconnu n'a pas de tomes possedes`() = runTest {
        addBook("r", BookKind.ROMAN)

        repository.setVolumeOwned("r", 1, owned = true)
        repository.markVolumesOwned("r", setOf(1, 2))
        repository.setVolumeOwned("inconnu", 1, owned = true)

        assertTrue(volumeDao.getAllOwnedOnce().isEmpty())
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `un numero de tome possede hors des bornes du serveur n'est ni garde ni envoye`() = runTest {
        addBook("m", BookKind.MANGA)

        repository.setVolumeOwned("m", -1, owned = true)
        repository.setVolumeOwned("m", 10_000, owned = true)
        repository.markVolumesOwned("m", setOf(-1, 10_000))

        assertTrue(volumeDao.getAllOwnedOnce().isEmpty())
        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `marquer des tomes possedes envoie un seul lot sans les tomes deja possedes`() = runTest {
        addBook("m", BookKind.MANGA)
        repository.setVolumeOwned("m", 2, owned = true)

        repository.markVolumesOwned("m", setOf(1, 2, 3))

        assertEquals(setOf(1, 2, 3), repository.observeOwnedVolumes("m").first())
        assertEquals(
            listOf(
                Triple(PendingOperationKind.ADD_OWNED_VOLUMES, "m", setOf(2)),
                Triple(PendingOperationKind.ADD_OWNED_VOLUMES, "m", setOf(1, 3)),
            ),
            operations(),
        )
    }

    @Test
    fun `tout marquer possede quand tout l'est deja n'ajoute rien a la file`() = runTest {
        addBook("m", BookKind.MANGA)
        repository.markVolumesOwned("m", setOf(1, 2))
        val before = outbox.pending.size

        repository.markVolumesOwned("m", setOf(1, 2))

        assertEquals(before, outbox.pending.size)
    }

    @Test
    fun `les tomes possedes sont isoles par serie`() = runTest {
        addBook("m", BookKind.MANGA)
        addBook("n", BookKind.MANGA)

        repository.setVolumeOwned("m", 1, owned = true)

        assertTrue(repository.observeOwnedVolumes("n").first().isEmpty())
    }
}
