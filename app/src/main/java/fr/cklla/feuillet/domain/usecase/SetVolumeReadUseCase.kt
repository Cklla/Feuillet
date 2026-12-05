package fr.cklla.feuillet.domain.usecase

import fr.cklla.feuillet.domain.computeNextVolume
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.domain.repository.VolumeRepository
import fr.cklla.feuillet.domain.statusAfterVolumeChange
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Chemin d'écriture unique pour cocher ou décocher un tome : la liste de tomes de la fiche et le « +1 »
 * de la Bibliothèque passent tous deux par ici.
 *
 * Dans l'ordre : écriture du tome (`read_volume`), puis recalcul du statut global du livre (et donc de
 * sa date de fin, que le dépôt dérive de la transition de statut). Tout est local et ne dépend jamais du
 * réseau. L'ensemble s'exécute hors annulation, pour qu'un écran quitté en cours de route ne laisse pas
 * un tome coché avec un statut resté en arrière, et sous un verrou par livre : deux « +1 » rapprochés
 * ne calculent pas le statut à partir du même état. Le cas d'usage est unique pour toute l'application,
 * donc le verrou vaut aussi entre la fiche et la Bibliothèque.
 */
@Singleton
class SetVolumeReadUseCase @Inject constructor(
    private val books: BookRepository,
    private val volumes: VolumeRepository,
) {

    private val locks = ConcurrentHashMap<String, Mutex>()

    /** Coche ou décoche un tome. */
    suspend operator fun invoke(bookId: String, volume: Int, read: Boolean): Resource<Unit> =
        apply(bookId, read) { volumes.setVolumeRead(bookId, volume, read) }

    /**
     * Marque lus tous les tomes parus (1 au nombre de tomes) : une seule écriture, un seul recalcul du
     * statut. Refusé sans nombre de tomes parus : il n'y a alors rien de borné à cocher.
     */
    suspend fun markAllRead(bookId: String): Resource<Unit> = apply(bookId, read = true) { book ->
        val count = book.volumeCount ?: return@apply Resource.Error("Nombre de tomes inconnu.")
        volumes.markVolumesRead(bookId, (1..count).toSet())
    }

    /**
     * Enregistre le nombre de tomes parus, puis recalcule le statut : un livre Lu à qui un tome vient de
     * paraître repasse En cours, et un livre dont tous les tomes parus sont lus passe Lu. Rien ne change
     * tant qu'aucun tome n'est lu.
     */
    suspend fun setVolumeCount(bookId: String, count: Int?): Resource<Unit> =
        apply(bookId, read = true, onlyIfVolumesRead = true) { books.setVolumeCount(bookId, count) }

    // [read] est le sens du changement pour le statut (coché ou non). [onlyIfVolumesRead] : ne rien
    // recalculer tant qu'aucun tome n'est lu (changer le nombre de tomes d'une série sans lecture).
    private suspend fun apply(
        bookId: String,
        read: Boolean,
        onlyIfVolumesRead: Boolean = false,
        write: suspend (Book) -> Resource<Unit>,
    ): Resource<Unit> = withContext(NonCancellable) {
        locks.getOrPut(bookId) { Mutex() }.withLock {
            val book = books.observeBookById(bookId).first()
            if (book == null || book.kind != BookKind.MANGA) return@withLock Resource.Error("Série introuvable.")
            val written = write(book)
            if (written is Resource.Error) return@withLock written

            // Relecture : le nombre de tomes a pu changer à l'écriture.
            val current = books.observeBookById(bookId).first() ?: return@withLock Resource.Success(Unit)
            val readVolumes = volumes.observeReadVolumes(bookId).first()
            if (onlyIfVolumesRead && readVolumes.none { it >= 1 }) return@withLock Resource.Success(Unit)
            val next = computeNextVolume(current.volumeCount, readVolumes)
            val status = statusAfterVolumeChange(current.status, read, next)
            if (status == current.status) Resource.Success(Unit) else books.setStatus(bookId, status)
        }
    }
}
