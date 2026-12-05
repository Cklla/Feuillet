package fr.cklla.feuillet.data.sync

import fr.cklla.feuillet.data.local.entity.PendingOperationEntity
import fr.cklla.feuillet.data.repository.FakeOutboxDao
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingOperationTest {

    private val outbox = FakeOutboxDao()

    @Test
    fun `les tomes d'une operation font l'aller-retour, numeros superieurs a 100 compris`() = runTest {
        val volumes = setOf(1, 12, 0, 1243)

        outbox.enqueueVolumes(PendingOperationKind.ADD_VOLUMES, "b", volumes)

        assertEquals(volumes, outbox.pending.single().volumeNumbers())
    }

    @Test
    fun `une entree illisible est ignoree sans invalider les autres`() {
        val operation = PendingOperationEntity(kind = "ADD_VOLUMES", targetId = "b", volumes = "1,abc,,3.5,2")

        assertEquals(setOf(1, 2), operation.volumeNumbers())
    }

    @Test
    fun `une operation sans tomes n'en a aucun`() {
        assertTrue(PendingOperationEntity(kind = "INSERT_BOOK", targetId = "b").volumeNumbers().isEmpty())
    }

    @Test
    fun `enqueueVolumes n'enfile rien pour un ensemble vide`() = runTest {
        outbox.enqueueVolumes(PendingOperationKind.REMOVE_VOLUMES, "b", emptySet())

        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `la nature d'une operation inconnue vaut null`() {
        assertNull(PendingOperationEntity(kind = "AUTRE", targetId = "b").operationKind)
        assertEquals(PendingOperationKind.DELETE_BOOK, PendingOperationEntity(kind = "DELETE_BOOK", targetId = "b").operationKind)
    }

    @Test
    fun `les operations gardent leur ordre d'ajout`() = runTest {
        outbox.enqueueSagaInsert("s")
        outbox.enqueueBookInsert("a")
        outbox.enqueueVolumes(PendingOperationKind.ADD_VOLUMES, "a", setOf(1))
        outbox.enqueueBookDelete("b")

        assertEquals(
            listOf(
                PendingOperationKind.INSERT_SAGA,
                PendingOperationKind.INSERT_BOOK,
                PendingOperationKind.ADD_VOLUMES,
                PendingOperationKind.DELETE_BOOK,
            ),
            outbox.getAll().map { it.operationKind },
        )
    }

    @Test
    fun `supprimer un livre retire ses operations en attente et ne garde que la suppression`() = runTest {
        outbox.enqueueBookInsert("a")
        outbox.enqueueBookUpdate("a", setOf("notes"))
        outbox.enqueueVolumes(PendingOperationKind.ADD_VOLUMES, "a", setOf(1, 2))
        outbox.enqueueBookInsert("autre")

        outbox.enqueueBookDelete("a")

        assertEquals(
            listOf("autre" to PendingOperationKind.INSERT_BOOK, "a" to PendingOperationKind.DELETE_BOOK),
            outbox.getAll().map { it.targetId to it.operationKind },
        )
    }

    @Test
    fun `supprimer une saga retire ses operations en attente`() = runTest {
        outbox.enqueueSagaInsert("s")
        outbox.enqueueSagaUpdate("s", setOf("title"))

        outbox.enqueueSagaDelete("s")

        assertEquals(listOf(PendingOperationKind.DELETE_SAGA), outbox.getAll().map { it.operationKind })
    }

    @Test
    fun `enqueueVolumes refuse une nature qui n'est pas une operation de tomes`() = runTest {
        val result = runCatching { outbox.enqueueVolumes(PendingOperationKind.INSERT_BOOK, "b", setOf(1)) }

        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun `les colonnes d'une modification font l'aller-retour et sont triees`() = runTest {
        outbox.enqueueBookUpdate("a", setOf("status", "notes", "rating"))

        val operation = outbox.pending.single()
        assertEquals("notes,rating,status", operation.columns)
        assertEquals(setOf("notes", "rating", "status"), operation.changedColumns())
    }

    @Test
    fun `une modification sans colonne n'enfile rien`() = runTest {
        outbox.enqueueBookUpdate("a", emptySet())
        outbox.enqueueSagaUpdate("s", emptySet())

        assertTrue(outbox.pending.isEmpty())
    }

    @Test
    fun `une operation sans colonne n'en a aucune`() {
        assertTrue(PendingOperationEntity(kind = "DELETE_BOOK", targetId = "b").changedColumns().isEmpty())
    }
}
