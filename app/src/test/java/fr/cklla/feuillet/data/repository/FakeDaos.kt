package fr.cklla.feuillet.data.repository

import fr.cklla.feuillet.data.local.BookDao
import fr.cklla.feuillet.data.local.OutboxDao
import fr.cklla.feuillet.data.local.SagaDao
import fr.cklla.feuillet.data.local.TransactionRunner
import fr.cklla.feuillet.data.local.VolumeDao
import fr.cklla.feuillet.data.local.entity.BookEntity
import fr.cklla.feuillet.data.local.entity.OwnedVolumeEntity
import fr.cklla.feuillet.data.local.entity.PendingOperationEntity
import fr.cklla.feuillet.data.local.entity.ReadVolumeEntity
import fr.cklla.feuillet.data.local.entity.SagaEntity
import fr.cklla.feuillet.data.sync.OutboxScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Transaction sans effet : les DAO en mémoire n'ont ni transaction ni retour arrière. */
object ImmediateTransactionRunner : TransactionRunner {
    override suspend fun <T> run(block: suspend () -> T): T = block()
}

/** Compte les demandes d'envoi, sans WorkManager. */
class CountingOutboxScheduler : OutboxScheduler {
    var requestCount = 0
        private set

    override fun requestFlush() {
        requestCount++
    }
}

/** Faux DAO en mémoire : teste le repository sans base Room réelle. */
class FakeBookDao : BookDao {

    private val books = MutableStateFlow<List<BookEntity>>(emptyList())

    /** Simule un échec Room (contrainte violée, disque plein…). */
    var shouldThrowOnInsert = false

    override fun observeAll(): Flow<List<BookEntity>> = books.map { list -> list.sortedBy { it.title } }

    override fun observeById(id: String): Flow<BookEntity?> = books.map { list -> list.find { it.id == id } }

    override suspend fun insert(book: BookEntity) {
        if (shouldThrowOnInsert) error("Échec Room simulé")
        check(books.value.none { it.id == book.id }) { "Identifiant déjà présent" }
        books.update { it + book }
    }

    override suspend fun update(book: BookEntity) {
        books.update { list -> list.map { if (it.id == book.id) book else it } }
    }

    override suspend fun upsert(book: BookEntity) {
        books.update { list -> if (list.any { it.id == book.id }) list.map { if (it.id == book.id) book else it } else list + book }
    }

    override suspend fun deleteById(id: String) {
        books.update { list -> list.filterNot { it.id == id } }
    }

    override suspend fun getAllOnce(): List<BookEntity> = books.value

    override suspend fun getAllIds(): List<String> = books.value.map { it.id }

    override suspend fun getByIdOnce(id: String): BookEntity? = books.value.find { it.id == id }

    override suspend fun detachFromSaga(sagaId: String) {
        books.update { list -> list.map { if (it.sagaId == sagaId) it.copy(sagaId = null) else it } }
    }

    override suspend fun detachBook(id: String) {
        books.update { list -> list.map { if (it.id == id) it.copy(sagaId = null, sagaPosition = null) else it } }
    }

    override suspend fun countInSaga(sagaId: String): Int = books.value.count { it.sagaId == sagaId }

    override suspend fun clearAll() {
        books.update { emptyList() }
    }
}

class FakeSagaDao : SagaDao {

    private val sagas = MutableStateFlow<List<SagaEntity>>(emptyList())

    override fun observeAll(): Flow<List<SagaEntity>> = sagas.map { list -> list.sortedBy { it.title } }

    override fun observeById(id: String): Flow<SagaEntity?> = sagas.map { list -> list.find { it.id == id } }

    override suspend fun insert(saga: SagaEntity) {
        check(sagas.value.none { it.id == saga.id }) { "Identifiant déjà présent" }
        sagas.update { it + saga }
    }

    override suspend fun update(saga: SagaEntity) {
        sagas.update { list -> list.map { if (it.id == saga.id) saga else it } }
    }

    override suspend fun upsert(saga: SagaEntity) {
        sagas.update { list -> if (list.any { it.id == saga.id }) list.map { if (it.id == saga.id) saga else it } else list + saga }
    }

    override suspend fun deleteById(id: String) {
        sagas.update { list -> list.filterNot { it.id == id } }
    }

    override suspend fun getAllOnce(): List<SagaEntity> = sagas.value

    override suspend fun getAllIds(): List<String> = sagas.value.map { it.id }

    override suspend fun getByIdOnce(id: String): SagaEntity? = sagas.value.find { it.id == id }

    override suspend fun clearAll() {
        sagas.update { emptyList() }
    }
}

class FakeVolumeDao : VolumeDao {

    private val read = MutableStateFlow<List<ReadVolumeEntity>>(emptyList())

    override fun observeRead(bookId: String): Flow<List<ReadVolumeEntity>> =
        read.map { list -> list.filter { it.bookId == bookId } }

    override fun observeAllRead(): Flow<List<ReadVolumeEntity>> = read

    override suspend fun getReadOnce(bookId: String): List<ReadVolumeEntity> = read.value.filter { it.bookId == bookId }

    override suspend fun getAllReadOnce(): List<ReadVolumeEntity> = read.value

    override suspend fun markRead(volume: ReadVolumeEntity) {
        read.update { list -> if (list.contains(volume)) list else list + volume }
    }

    override suspend fun insertAll(volumes: List<ReadVolumeEntity>) {
        read.update { list -> list + volumes.filterNot { list.contains(it) } }
    }

    override suspend fun markUnread(bookId: String, volume: Int) {
        read.update { list -> list.filterNot { it.bookId == bookId && it.volume == volume } }
    }

    override suspend fun deleteAllForBook(bookId: String) {
        read.update { list -> list.filterNot { it.bookId == bookId } }
    }

    override suspend fun clearAll() {
        read.update { emptyList() }
    }

    private val owned = MutableStateFlow<List<OwnedVolumeEntity>>(emptyList())

    override fun observeOwned(bookId: String): Flow<List<OwnedVolumeEntity>> =
        owned.map { list -> list.filter { it.bookId == bookId } }

    override suspend fun getOwnedOnce(bookId: String): List<OwnedVolumeEntity> = owned.value.filter { it.bookId == bookId }

    override suspend fun getAllOwnedOnce(): List<OwnedVolumeEntity> = owned.value

    override suspend fun markOwned(volume: OwnedVolumeEntity) {
        owned.update { list -> if (list.contains(volume)) list else list + volume }
    }

    override suspend fun insertAllOwned(volumes: List<OwnedVolumeEntity>) {
        owned.update { list -> list + volumes.filterNot { list.contains(it) } }
    }

    override suspend fun markNotOwned(bookId: String, volume: Int) {
        owned.update { list -> list.filterNot { it.bookId == bookId && it.volume == volume } }
    }

    override suspend fun deleteAllOwnedForBook(bookId: String) {
        owned.update { list -> list.filterNot { it.bookId == bookId } }
    }

    override suspend fun clearAllOwned() {
        owned.update { emptyList() }
    }
}

class FakeOutboxDao : OutboxDao {

    private val operations = mutableListOf<PendingOperationEntity>()
    private var nextSeq = 1L
    private val size = MutableStateFlow(0)

    val pending: List<PendingOperationEntity> get() = operations.toList()

    override suspend fun insert(operation: PendingOperationEntity): Long {
        val seq = nextSeq++
        operations += operation.copy(seq = seq)
        size.value = operations.size
        return seq
    }

    override suspend fun first(): PendingOperationEntity? = operations.minByOrNull { it.seq }

    override suspend fun getAll(): List<PendingOperationEntity> = operations.sortedBy { it.seq }

    override fun observeCount(): Flow<Int> = size

    override suspend fun delete(seq: Long) {
        operations.removeAll { it.seq == seq }
        size.value = operations.size
    }

    override suspend fun deleteForTarget(targetId: String) {
        operations.removeAll { it.targetId == targetId }
        size.value = operations.size
    }

    override suspend fun clearAll() {
        operations.clear()
        size.value = 0
    }
}
