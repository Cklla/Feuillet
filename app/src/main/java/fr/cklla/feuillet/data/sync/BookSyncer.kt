package fr.cklla.feuillet.data.sync

import fr.cklla.feuillet.data.local.BookDao
import fr.cklla.feuillet.data.local.OutboxDao
import fr.cklla.feuillet.data.local.SagaDao
import fr.cklla.feuillet.data.local.TransactionRunner
import fr.cklla.feuillet.data.local.VolumeDao
import fr.cklla.feuillet.data.local.entity.PendingOperationEntity
import fr.cklla.feuillet.data.local.entity.OwnedVolumeEntity
import fr.cklla.feuillet.data.local.entity.ReadVolumeEntity
import fr.cklla.feuillet.data.remote.MissingReferenceException
import fr.cklla.feuillet.data.remote.PermanentRemoteException
import fr.cklla.feuillet.data.remote.RemoteBookDataSource
import fr.cklla.feuillet.data.remote.RemoteSnapshot
import fr.cklla.feuillet.data.repository.SyncLog
import fr.cklla.feuillet.data.repository.toDomain
import fr.cklla.feuillet.data.repository.toDomainOrNull
import fr.cklla.feuillet.data.repository.toEntity
import fr.cklla.feuillet.domain.model.AuthState
import fr.cklla.feuillet.domain.repository.AuthRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException

enum class FlushResult {
    /** La file est vide. */
    DONE,

    /** Il reste des opérations, à réessayer plus tard (réseau, serveur, session pas prête). */
    RETRY_LATER,
}

/**
 * Cœur de la synchro avec le serveur : envoi des écritures en attente ([flush]) et recopie de l'état du
 * serveur dans Room ([mirror]). Les deux partagent un état, d'où une seule classe.
 *
 * Deux règles évitent qu'un état serveur périmé n'écrase ou ne supprime une écriture locale :
 *  - le miroir ne touche jamais une saga, un livre ni les tomes d'un livre ayant une opération en
 *    attente ;
 *  - un état lu avant le dernier envoi réussi est jeté (compteur de génération). Sans cela, un état
 *    lu juste avant qu'une création ne parte, appliqué juste après la sortie de l'opération de la
 *    file, supprimerait la ligne qui vient d'être créée.
 */
@Singleton
class BookSyncer @Inject constructor(
    private val remote: RemoteBookDataSource,
    private val outboxDao: OutboxDao,
    private val bookDao: BookDao,
    private val sagaDao: SagaDao,
    private val volumeDao: VolumeDao,
    private val transactions: TransactionRunner,
    private val authRepository: AuthRepository,
    private val initialUpload: InitialUploadStore,
) {

    // Protège le compteur de génération et rend atomiques, vis-à-vis du miroir, la sortie d'une
    // opération de la file et l'incrément du compteur. L'envoi réseau lui-même se fait hors verrou.
    private val stateLock = Mutex()
    private var generation = 0L

    // Un seul envoi à la fois : deux envois simultanés rejoueraient les mêmes opérations.
    private val flushLock = Mutex()

    /**
     * Envoie les opérations en attente dans l'ordre. Une opération ne quitte la file qu'une fois
     * confirmée par le serveur ; sur une erreur réseau ou serveur, l'envoi s'arrête et la file est
     * conservée telle quelle. Une opération que le serveur refuse définitivement est abandonnée (et
     * journalisée), sans quoi elle bloquerait toutes les suivantes.
     */
    suspend fun flush(): FlushResult = flushLock.withLock { flushQueue() }

    private suspend fun flushQueue(): FlushResult {
        while (true) {
            if (outboxDao.first() == null) return FlushResult.DONE
            // Sans compte connecté, le serveur refuserait l'écriture : elle serait prise à tort pour
            // un refus définitif.
            if (!awaitSignedIn()) return FlushResult.RETRY_LATER
            // File remplie sous un autre compte : elle partirait sur celui-ci. La synchro la purge
            // (voir enqueueLocalOnFirstSync), l'envoi reprendra ensuite.
            if (queueBelongsToAnotherAccount()) return FlushResult.RETRY_LATER
            // Relue après les contrôles : une purge a pu la vider entre-temps.
            val operation = outboxDao.first() ?: return FlushResult.DONE
            when (send(operation)) {
                SendOutcome.FAILED -> return FlushResult.RETRY_LATER
                SendOutcome.SENT, SendOutcome.REJECTED -> complete(operation)
            }
        }
    }

    /**
     * Recopie l'état du serveur dans Room. Renvoie `false` si, malgré plusieurs tentatives, chaque
     * lecture a été rendue périmée par un envoi qui se terminait : l'appelant réessaie un peu plus
     * tard. Une lecture qui échoue lève son exception.
     */
    suspend fun mirror(): Boolean {
        repeat(MAX_MIRROR_ATTEMPTS) {
            val startGeneration = stateLock.withLock { generation }
            val snapshot = remote.fetchAll()
            val applied = stateLock.withLock {
                if (generation != startGeneration) {
                    false
                } else {
                    transactions.run { applySnapshot(snapshot) }
                    true
                }
            }
            if (applied) return true
        }
        return false
    }

    /**
     * Au premier lancement d'un compte sur cet appareil, met dans la file d'envoi ce que Room a de plus
     * que le serveur : les sagas et les livres qu'il n'a pas, puis les tomes lus qu'il n'a pas (y
     * compris pour un livre qu'il a déjà). Le serveur n'est jamais écrasé, seulement complété. Passer
     * par la file protège ces lignes du miroir tant qu'elles ne sont pas parties, et un échec réseau se
     * rejoue.
     *
     * N'a lieu qu'une fois par compte et par appareil ([InitialUploadStore]) : ensuite le serveur fait
     * foi, et un livre supprimé ailleurs n'est plus renvoyé depuis un Room resté en retard. Une
     * lecture du serveur qui échoue lève son exception, sans marquer l'envoi comme fait : elle n'est
     * jamais prise pour un serveur vide. Renvoie `true` si la file a été remplie.
     *
     * Un marquage au nom d'un autre compte prouve que Room et la file viennent de ce compte, resté
     * connecté sans passer par la déconnexion (session invalidée côté serveur, purge en échec) : ils
     * sont purgés, jamais envoyés au compte courant.
     *
     * Appelée à chaque démarrage de la synchro, donc aussi à chaque nouvelle tentative tant que le
     * marquage n'est pas posé : ce qui attend déjà dans la file n'est pas remis en double.
     */
    suspend fun enqueueLocalOnFirstSync(): Boolean {
        val userId = authRepository.currentUser.value?.uid ?: return false
        val markedFor = initialUpload.markedFor()
        if (markedFor == userId) return false
        if (markedFor != null) {
            SyncLog.info("Bibliothèque locale d'un autre compte : purgée sans envoi")
            clearLocalData()
        }
        val snapshot = remote.fetchAll()
        val queued = stateLock.withLock {
            transactions.run {
                val pending = outboxDao.getAll()
                val pendingSagaInserts = pending.targetsOf(PendingOperationKind.INSERT_SAGA)
                val pendingBookInserts = pending.targetsOf(PendingOperationKind.INSERT_BOOK)
                val pendingAdds = pending.volumesByBook(PendingOperationKind.ADD_VOLUMES)
                val pendingOwnedAdds = pending.volumesByBook(PendingOperationKind.ADD_OWNED_VOLUMES)

                val remoteSagaIds = snapshot.sagas.mapTo(mutableSetOf()) { it.id }
                val sagasToSend = sagaDao.getAllIds().filter { it !in remoteSagaIds && it !in pendingSagaInserts }
                sagasToSend.forEach { outboxDao.enqueueSagaInsert(it) }

                val remoteBookIds = snapshot.books.mapTo(mutableSetOf()) { it.id }
                val booksToSend = bookDao.getAllIds().filter { it !in remoteBookIds && it !in pendingBookInserts }
                booksToSend.forEach { outboxDao.enqueueBookInsert(it) }

                val volumesToSend = volumeDao.getAllReadOnce()
                    .groupBy({ it.bookId }, { it.volume })
                    .mapValues { (bookId, numbers) ->
                        numbers.toSet() - snapshot.readVolumes[bookId].orEmpty() - pendingAdds[bookId].orEmpty()
                    }
                    .filterValues { it.isNotEmpty() }
                volumesToSend.forEach { (bookId, numbers) ->
                    outboxDao.enqueueVolumes(PendingOperationKind.ADD_VOLUMES, bookId, numbers)
                }
                val ownedToSend = volumeDao.getAllOwnedOnce()
                    .groupBy({ it.bookId }, { it.volume })
                    .mapValues { (bookId, numbers) ->
                        numbers.toSet() - snapshot.ownedVolumes[bookId].orEmpty() - pendingOwnedAdds[bookId].orEmpty()
                    }
                    .filterValues { it.isNotEmpty() }
                ownedToSend.forEach { (bookId, numbers) ->
                    outboxDao.enqueueVolumes(PendingOperationKind.ADD_OWNED_VOLUMES, bookId, numbers)
                }
                sagasToSend.isNotEmpty() || booksToSend.isNotEmpty() || volumesToSend.isNotEmpty() || ownedToSend.isNotEmpty()
            }
        }
        // Après la validation de la transaction : un arrêt entre les deux rejoue la mise en file, qui
        // ne double rien.
        initialUpload.markDone(userId)
        return queued
    }

    /** Efface la bibliothèque locale et la file d'envoi : rien du compte qui se déconnecte ne doit rester. */
    suspend fun clearLocalData() {
        stateLock.withLock {
            generation++
            transactions.run {
                volumeDao.clearAll()
                volumeDao.clearAllOwned()
                bookDao.clearAll()
                sagaDao.clearAll()
                outboxDao.clearAll()
            }
            initialUpload.clear()
        }
    }

    private enum class SendOutcome { SENT, REJECTED, FAILED }

    private suspend fun send(operation: PendingOperationEntity): SendOutcome = try {
        try {
            execute(operation)
        } catch (e: MissingReferenceException) {
            // La saga du livre n'existe plus côté serveur (supprimée depuis un autre appareil) : abandonner
            // l'écriture ferait ensuite disparaître le livre d'ici. Il part sans saga, une seule fois.
            if (!isBookWrite(operation)) throw e
            SyncLog.warn("Saga absente du serveur, livre envoyé sans saga (${operation.targetId})", e)
            transactions.run { bookDao.detachBook(operation.targetId) }
            execute(operation)
        }
        SendOutcome.SENT
    } catch (e: CancellationException) {
        throw e
    } catch (e: PermanentRemoteException) {
        SyncLog.warn("Écriture abandonnée, refusée par le serveur (${operation.kind}, ${operation.targetId})", e)
        SendOutcome.REJECTED
    } catch (e: Exception) {
        SyncLog.warn("Envoi impossible pour l'instant (${operation.kind}, ${operation.targetId})", e)
        SendOutcome.FAILED
    }

    private fun isBookWrite(operation: PendingOperationEntity): Boolean =
        operation.operationKind == PendingOperationKind.INSERT_BOOK ||
            operation.operationKind == PendingOperationKind.UPDATE_BOOK

    // L'état envoyé est relu maintenant, pas celui du moment de l'écriture : toujours le plus récent.
    // Une ligne disparue depuis n'a rien à envoyer (sa suppression est en file).
    private suspend fun execute(operation: PendingOperationEntity) {
        val id = operation.targetId
        when (operation.operationKind) {
            PendingOperationKind.INSERT_SAGA -> sagaDao.getByIdOnce(id)?.let { remote.insertSaga(it.toDomain()) }
            PendingOperationKind.UPDATE_SAGA ->
                sagaDao.getByIdOnce(id)?.let { remote.updateSaga(it.toDomain(), operation.changedColumns()) }
            PendingOperationKind.DELETE_SAGA -> remote.deleteSaga(id)
            PendingOperationKind.INSERT_BOOK ->
                bookDao.getByIdOnce(id)?.toDomainOrNull()?.let { remote.insertBook(it) }
            PendingOperationKind.UPDATE_BOOK ->
                bookDao.getByIdOnce(id)?.toDomainOrNull()?.let { remote.updateBook(it, operation.changedColumns()) }
            PendingOperationKind.DELETE_BOOK -> remote.deleteBook(id)
            PendingOperationKind.ADD_VOLUMES -> remote.addReadVolumes(id, operation.volumeNumbers())
            PendingOperationKind.REMOVE_VOLUMES -> remote.removeReadVolumes(id, operation.volumeNumbers())
            PendingOperationKind.ADD_OWNED_VOLUMES -> remote.addOwnedVolumes(id, operation.volumeNumbers())
            PendingOperationKind.REMOVE_OWNED_VOLUMES -> remote.removeOwnedVolumes(id, operation.volumeNumbers())
            null -> SyncLog.warn("Opération inconnue ignorée (${operation.kind})", IllegalStateException(operation.kind))
        }
    }

    // L'incrément précède le retrait de la file : un miroir qui voit l'ancienne génération voit donc
    // aussi l'opération encore en file (les deux se font sous le même verrou que l'application du
    // miroir). Non annulable : annulé entre les deux, l'envoi serait rejoué, mais jamais perdu.
    private suspend fun complete(operation: PendingOperationEntity) {
        withContext(NonCancellable) {
            stateLock.withLock {
                generation++
                outboxDao.delete(operation.seq)
            }
        }
    }

    private fun queueBelongsToAnotherAccount(): Boolean {
        val markedFor = initialUpload.markedFor() ?: return false
        return markedFor != authRepository.currentUser.value?.uid
    }

    private suspend fun awaitSignedIn(): Boolean {
        val state = withTimeoutOrNull(AUTH_WAIT_MILLIS) {
            authRepository.authState.first { it !is AuthState.Initializing }
        }
        return state is AuthState.SignedIn
    }

    // Appelé sous `stateLock`, dans une transaction Room.
    private suspend fun applySnapshot(snapshot: RemoteSnapshot) {
        val pending = outboxDao.getAll()
        val pendingSagas = pending.targetsOf(
            PendingOperationKind.INSERT_SAGA,
            PendingOperationKind.UPDATE_SAGA,
            PendingOperationKind.DELETE_SAGA,
        )
        val pendingBooks = pending.targetsOf(
            PendingOperationKind.INSERT_BOOK,
            PendingOperationKind.UPDATE_BOOK,
            PendingOperationKind.DELETE_BOOK,
        )
        val pendingVolumes = pending.volumesByBook(PendingOperationKind.ADD_VOLUMES, PendingOperationKind.REMOVE_VOLUMES)
        val pendingOwned = pending.volumesByBook(PendingOperationKind.ADD_OWNED_VOLUMES, PendingOperationKind.REMOVE_OWNED_VOLUMES)

        // Sagas d'abord : un livre qui s'y rattache ne doit pas pointer vers une saga absente.
        val remoteSagaIds = snapshot.sagas.mapTo(mutableSetOf()) { it.id }
        val localSagas = sagaDao.getAllOnce().associateBy { it.id }
        localSagas.keys.filter { it !in remoteSagaIds && it !in pendingSagas }.forEach { id ->
            sagaDao.deleteById(id)
            outboxDao.deleteForTarget(id)
        }
        snapshot.sagas.filter { it.id !in pendingSagas }.forEach { saga ->
            val entity = saga.toEntity()
            if (localSagas[saga.id] != entity) sagaDao.upsert(entity)
        }

        // Un livre absent du serveur est supprimé en local, sauf s'il attend d'y être créé (ou déjà
        // supprimé, auquel cas il n'est plus là). Ses tomes lus partent avec lui (clé étrangère) ; les
        // opérations de tomes en attente qui le visaient n'ont plus d'objet.
        val remoteBookIds = snapshot.books.mapTo(mutableSetOf()) { it.id }
        val localBooks = bookDao.getAllOnce().associateBy { it.id }
        localBooks.keys.filter { it !in remoteBookIds && it !in pendingBooks }.forEach { id ->
            bookDao.deleteById(id)
            outboxDao.deleteForTarget(id)
        }

        // `upsert` (UPDATE si la ligne existe), jamais `insert` (INSERT OR REPLACE) : un remplacement
        // supprimerait en cascade les tomes lus du livre. N'écrit que ce qui diffère, pour ne pas
        // relancer les observateurs à chaque écho.
        snapshot.books.filter { it.id !in pendingBooks }.forEach { book ->
            val entity = book.toEntity()
            if (localBooks[book.id] != entity) bookDao.upsert(entity)
        }

        val existingIds = bookDao.getAllIds().toSet()
        val localVolumes = volumeDao.getAllReadOnce().groupBy({ it.bookId }, { it.volume })
        val localOwned = volumeDao.getAllOwnedOnce().groupBy({ it.bookId }, { it.volume })
        snapshot.books.filter { it.id in existingIds }.forEach { book ->
            val local = localVolumes[book.id].orEmpty().toSet()
            val inFlight = pendingVolumes[book.id].orEmpty()
            // Le serveur fait foi, sauf pour un tome dont le changement attend d'être envoyé : celui-là
            // garde son état local.
            val desired = (snapshot.readVolumes[book.id].orEmpty() - inFlight) + (local intersect inFlight)
            if (desired != local) {
                volumeDao.deleteAllForBook(book.id)
                volumeDao.insertAll(desired.map { ReadVolumeEntity(book.id, it) })
            }
            // Mêmes règles pour les tomes possédés, avec leurs propres opérations en attente : un tome
            // lu en cours d'envoi ne protège pas le même numéro côté possession.
            val ownedHere = localOwned[book.id].orEmpty().toSet()
            val ownedInFlight = pendingOwned[book.id].orEmpty()
            val ownedDesired = (snapshot.ownedVolumes[book.id].orEmpty() - ownedInFlight) + (ownedHere intersect ownedInFlight)
            if (ownedDesired != ownedHere) {
                volumeDao.deleteAllOwnedForBook(book.id)
                volumeDao.insertAllOwned(ownedDesired.map { OwnedVolumeEntity(book.id, it) })
            }
        }
    }

    private fun List<PendingOperationEntity>.targetsOf(vararg kinds: PendingOperationKind): Set<String> =
        filter { it.operationKind in kinds }.mapTo(mutableSetOf()) { it.targetId }

    private fun List<PendingOperationEntity>.volumesByBook(vararg kinds: PendingOperationKind): Map<String, Set<Int>> =
        filter { it.operationKind in kinds }
            .groupBy({ it.targetId }, { it.volumeNumbers() })
            .mapValues { (_, numbers) -> numbers.flatten().toSet() }

    private companion object {
        const val MAX_MIRROR_ATTEMPTS = 3
        const val AUTH_WAIT_MILLIS = 10_000L
    }
}
