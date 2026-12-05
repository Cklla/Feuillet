package fr.cklla.feuillet.data.repository

import fr.cklla.feuillet.data.local.BookDao
import fr.cklla.feuillet.data.local.OutboxDao
import fr.cklla.feuillet.data.local.SagaDao
import fr.cklla.feuillet.data.local.TransactionRunner
import fr.cklla.feuillet.data.local.entity.BookEntity
import fr.cklla.feuillet.data.sync.OutboxScheduler
import fr.cklla.feuillet.data.sync.enqueueBookDelete
import fr.cklla.feuillet.data.sync.enqueueBookUpsert
import fr.cklla.feuillet.data.sync.enqueueSagaDelete
import fr.cklla.feuillet.data.sync.enqueueSagaUpsert
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.domain.util.TimeSource
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Implémentation Room du [BookRepository].
 *
 * Room est l'unique source lue par l'UI (affichage hors ligne, sans clignotement si le serveur est
 * indisponible). Toute écriture est enregistrée dans Room et dans la file d'envoi dans une même
 * transaction, puis envoyée dès que le réseau le permet.
 */
class BookRepositoryImpl @Inject constructor(
    private val bookDao: BookDao,
    private val sagaDao: SagaDao,
    private val outboxDao: OutboxDao,
    private val transactions: TransactionRunner,
    private val outboxScheduler: OutboxScheduler,
    private val timeSource: TimeSource,
) : BookRepository {

    // Sérialise les lectures-puis-écritures de la ligne Room : sans ça, deux éditions lancées coup
    // sur coup liraient le même état, et la seconde restaurerait l'ancienne date de fin.
    private val writeMutex = Mutex()

    override fun observeBooks(): Flow<List<Book>> =
        bookDao.observeAll()
            .map { entities -> entities.mapNotNull { it.toDomainOrNull() } }
            // Le miroir serveur -> Room réémet souvent une liste identique (écho de l'écriture
            // locale elle-même) : évite des recompositions inutiles.
            .distinctUntilChanged()

    override fun observeBookById(id: String): Flow<Book?> =
        bookDao.observeById(id).map { it?.toDomainOrNull() }

    override fun observeSagas(): Flow<List<Saga>> =
        sagaDao.observeAll().map { entities -> entities.map { it.toDomain() } }.distinctUntilChanged()

    override fun observeSagaById(id: String): Flow<Saga?> =
        sagaDao.observeById(id).map { it?.toDomain() }

    // L'UUID est généré ici plutôt que par Room (qui ne sait pas auto-générer un id texte) : Room et
    // le serveur partagent exactement le même id, ce qui rend le rejeu d'un envoi idempotent.
    override suspend fun addBook(book: Book): Resource<String> = runCatching {
        val id = book.id.ifBlank { UUID.randomUUID().toString() }
        val withId = book.copy(id = id, finishedAt = resolveFinishedAt(previous = null, book))
        transactions.run {
            bookDao.insert(withId.toEntity())
            outboxDao.enqueueBookUpsert(id)
        }
        outboxScheduler.requestFlush()
        id
    }.fold(
        onSuccess = { Resource.Success(it) },
        onFailure = { Resource.Error("Impossible d'ajouter ce livre à la bibliothèque.", it) },
    )

    override suspend fun updateBook(book: Book): Resource<Unit> = runCatching {
        writeMutex.withLock {
            transactions.run {
                val previous = bookDao.getByIdOnce(book.id) ?: error("Livre introuvable")
                bookDao.update(book.copy(finishedAt = resolveFinishedAt(previous, book)).toEntity())
                outboxDao.enqueueBookUpsert(book.id)
            }
        }
        outboxScheduler.requestFlush()
    }.fold(
        onSuccess = { Resource.Success(Unit) },
        onFailure = { Resource.Error("Impossible de mettre à jour ce livre.", it) },
    )

    // La date de fin est dérivée à chaque transition de statut plutôt que laissée à l'écran : un seul
    // point de vérité pour « quand ce livre est-il devenu Lu ou Abandonné ».
    //
    // Elle se base sur l'état déjà persisté ([previous]), jamais sur `finishedAt` tel que fourni par
    // l'appelant : une copie de travail d'un écran, chargée une fois, porterait sinon une date
    // périmée qui écraserait une année choisie à la main.
    //
    // Posée une seule fois à l'entrée dans Lu ou Abandonné (passer de l'un à l'autre la conserve, et
    // modifier une note ne la déplace pas), effacée dès que le livre quitte ces deux statuts.
    private fun resolveFinishedAt(previous: BookEntity?, book: Book): Long? {
        if (book.status !in FINISHED_STATUSES) return null
        val previousWasFinished = previous?.status in FINISHED_STATUSES.map { it.name }
        return if (previousWasFinished) previous?.finishedAt ?: timeSource.nowMillis() else timeSource.nowMillis()
    }

    override suspend fun deleteBook(id: String): Resource<Unit> = runCatching {
        transactions.run {
            bookDao.deleteById(id)
            outboxDao.enqueueBookDelete(id)
        }
        outboxScheduler.requestFlush()
    }.fold(
        onSuccess = { Resource.Success(Unit) },
        onFailure = { Resource.Error("Impossible de retirer ce livre de la bibliothèque.", it) },
    )

    override suspend fun addSaga(saga: Saga): Resource<String> = runCatching {
        val id = saga.id.ifBlank { UUID.randomUUID().toString() }
        transactions.run {
            sagaDao.insert(saga.copy(id = id).toEntity())
            outboxDao.enqueueSagaUpsert(id)
        }
        outboxScheduler.requestFlush()
        id
    }.fold(
        onSuccess = { Resource.Success(it) },
        onFailure = { Resource.Error("Impossible d'ajouter cette saga.", it) },
    )

    override suspend fun updateSaga(saga: Saga): Resource<Unit> = runCatching {
        transactions.run {
            sagaDao.getByIdOnce(saga.id) ?: error("Saga introuvable")
            sagaDao.update(saga.toEntity())
            outboxDao.enqueueSagaUpsert(saga.id)
        }
        outboxScheduler.requestFlush()
    }.fold(
        onSuccess = { Resource.Success(Unit) },
        onFailure = { Resource.Error("Impossible de mettre à jour cette saga.", it) },
    )

    // Le serveur détache lui-même les romans d'une saga supprimée : en faire autant dans Room évite
    // d'afficher des tomes d'une saga qui n'existe plus en attendant le miroir.
    override suspend fun deleteSaga(id: String): Resource<Unit> = runCatching {
        transactions.run {
            bookDao.detachFromSaga(id)
            sagaDao.deleteById(id)
            outboxDao.enqueueSagaDelete(id)
        }
        outboxScheduler.requestFlush()
    }.fold(
        onSuccess = { Resource.Success(Unit) },
        onFailure = { Resource.Error("Impossible de supprimer cette saga.", it) },
    )

    private companion object {
        val FINISHED_STATUSES = setOf(ReadStatus.LU, ReadStatus.ABANDONNE)
    }
}
