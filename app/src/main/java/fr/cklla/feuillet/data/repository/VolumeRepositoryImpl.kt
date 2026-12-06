package fr.cklla.feuillet.data.repository

import fr.cklla.feuillet.data.local.BookDao
import fr.cklla.feuillet.data.local.OutboxDao
import fr.cklla.feuillet.data.local.TransactionRunner
import fr.cklla.feuillet.data.local.VolumeDao
import fr.cklla.feuillet.data.local.entity.OwnedVolumeEntity
import fr.cklla.feuillet.data.local.entity.ReadVolumeEntity
import fr.cklla.feuillet.data.sync.OutboxScheduler
import fr.cklla.feuillet.data.sync.PendingOperationKind
import fr.cklla.feuillet.data.sync.enqueueVolumes
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.model.isValidVolume
import fr.cklla.feuillet.domain.repository.VolumeRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Implémentation Room du [VolumeRepository] : Room d'abord (seule source lue par l'UI), puis le même
 * changement envoyé au serveur par la file d'envoi.
 *
 * Chaque changement est écrit dans Room et dans la file d'envoi dans une même transaction : rien ne
 * se perd si l'app est tuée hors ligne.
 */
class VolumeRepositoryImpl @Inject constructor(
    private val volumeDao: VolumeDao,
    private val bookDao: BookDao,
    private val outboxDao: OutboxDao,
    private val transactions: TransactionRunner,
    private val outboxScheduler: OutboxScheduler,
) : VolumeRepository {

    override fun observeReadVolumes(bookId: String): Flow<Set<Int>> =
        volumeDao.observeRead(bookId).map { entities -> entities.map { it.volume }.toSet() }

    override fun observeAllReadVolumes(): Flow<Map<String, Set<Int>>> =
        volumeDao.observeAllRead().map { entities ->
            entities.groupBy({ it.bookId }, { it.volume }).mapValues { it.value.toSet() }
        }

    override suspend fun setVolumeRead(bookId: String, volume: Int, read: Boolean): Resource<Unit> =
        runCatching {
            val changed = transactions.run {
                if (!isMangaWithValidVolume(bookId, volume)) return@run false
                if (read) volumeDao.markRead(ReadVolumeEntity(bookId, volume)) else volumeDao.markUnread(bookId, volume)
                val kind = if (read) PendingOperationKind.ADD_VOLUMES else PendingOperationKind.REMOVE_VOLUMES
                outboxDao.enqueueVolumes(kind, bookId, setOf(volume))
                true
            }
            if (changed) outboxScheduler.requestFlush()
        }.fold(
            onSuccess = { Resource.Success(Unit) },
            onFailure = { Resource.Error("Impossible de mettre à jour ce tome.", it) },
        )

    override suspend fun markVolumesRead(bookId: String, volumes: Set<Int>): Resource<Unit> =
        runCatching {
            val changed = transactions.run {
                if (!isManga(bookId)) return@run false
                val alreadyRead = volumeDao.getReadOnce(bookId).map { it.volume }.toSet()
                // Un numéro hors borne serait refusé définitivement par le serveur et bloquerait la file.
                val added = volumes.filter { isValidVolume(it) }.toSet() - alreadyRead
                if (added.isEmpty()) return@run false
                volumeDao.insertAll(added.map { ReadVolumeEntity(bookId, it) })
                outboxDao.enqueueVolumes(PendingOperationKind.ADD_VOLUMES, bookId, added)
                true
            }
            if (changed) outboxScheduler.requestFlush()
        }.fold(
            onSuccess = { Resource.Success(Unit) },
            onFailure = { Resource.Error("Impossible de marquer ces tomes comme lus.", it) },
        )

    override fun observeOwnedVolumes(bookId: String): Flow<Set<Int>> =
        volumeDao.observeOwned(bookId).map { entities -> entities.map { it.volume }.toSet() }

    override suspend fun setVolumeOwned(bookId: String, volume: Int, owned: Boolean): Resource<Unit> =
        runCatching {
            val changed = transactions.run {
                if (!isMangaWithValidVolume(bookId, volume)) return@run false
                if (owned) volumeDao.markOwned(OwnedVolumeEntity(bookId, volume)) else volumeDao.markNotOwned(bookId, volume)
                val kind = if (owned) PendingOperationKind.ADD_OWNED_VOLUMES else PendingOperationKind.REMOVE_OWNED_VOLUMES
                outboxDao.enqueueVolumes(kind, bookId, setOf(volume))
                true
            }
            if (changed) outboxScheduler.requestFlush()
        }.fold(
            onSuccess = { Resource.Success(Unit) },
            onFailure = { Resource.Error("Impossible de mettre à jour ce tome.", it) },
        )

    override suspend fun markVolumesOwned(bookId: String, volumes: Set<Int>): Resource<Unit> =
        runCatching {
            val changed = transactions.run {
                if (!isManga(bookId)) return@run false
                val alreadyOwned = volumeDao.getOwnedOnce(bookId).map { it.volume }.toSet()
                val added = volumes.filter { isValidVolume(it) }.toSet() - alreadyOwned
                if (added.isEmpty()) return@run false
                volumeDao.insertAllOwned(added.map { OwnedVolumeEntity(bookId, it) })
                outboxDao.enqueueVolumes(PendingOperationKind.ADD_OWNED_VOLUMES, bookId, added)
                true
            }
            if (changed) outboxScheduler.requestFlush()
        }.fold(
            onSuccess = { Resource.Success(Unit) },
            onFailure = { Resource.Error("Impossible de marquer ces tomes comme possédés.", it) },
        )

    // Le serveur refuse un tome lu ou possédé pour un roman (la clé étrangère impose le type MANGA) :
    // l'écrire dans Room afficherait un tome coché que l'envoi ne pourrait jamais confirmer.
    private suspend fun isManga(bookId: String): Boolean =
        bookDao.getByIdOnce(bookId)?.kind == BookKind.MANGA.name

    private suspend fun isMangaWithValidVolume(bookId: String, volume: Int): Boolean =
        isValidVolume(volume) && isManga(bookId)
}
