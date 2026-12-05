package fr.cklla.feuillet.data.repository

import fr.cklla.feuillet.data.local.BookDao
import fr.cklla.feuillet.data.local.OutboxDao
import fr.cklla.feuillet.data.local.SagaDao
import fr.cklla.feuillet.data.local.TransactionRunner
import fr.cklla.feuillet.data.local.entity.BookEntity
import fr.cklla.feuillet.data.remote.RemoteBookDataSource
import fr.cklla.feuillet.data.remote.supabase.changedBookColumns
import fr.cklla.feuillet.data.remote.supabase.changedSagaColumns
import fr.cklla.feuillet.data.sync.BookSyncer
import fr.cklla.feuillet.data.sync.OutboxScheduler
import fr.cklla.feuillet.data.sync.enqueueBookDelete
import fr.cklla.feuillet.data.sync.enqueueBookInsert
import fr.cklla.feuillet.data.sync.enqueueBookUpdate
import fr.cklla.feuillet.data.sync.enqueueSagaDelete
import fr.cklla.feuillet.data.sync.enqueueSagaInsert
import fr.cklla.feuillet.data.sync.enqueueSagaUpdate
import fr.cklla.feuillet.di.ApplicationScope
import fr.cklla.feuillet.domain.model.AuthUser
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.MAX_TITLE_LENGTH
import fr.cklla.feuillet.domain.model.MAX_VOLUME_COUNT
import fr.cklla.feuillet.domain.model.MIN_VOLUME_COUNT
import fr.cklla.feuillet.domain.model.MAX_RATING
import fr.cklla.feuillet.domain.model.MIN_RATING
import fr.cklla.feuillet.domain.model.MAX_NOTES_LENGTH
import fr.cklla.feuillet.domain.model.coverUrlOrNull
import fr.cklla.feuillet.domain.model.takeWithinLimit
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.domain.saga.findSagaByTitle
import fr.cklla.feuillet.domain.model.SynopsisSource
import fr.cklla.feuillet.domain.repository.AuthRepository
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.domain.util.TimeSource
import fr.cklla.feuillet.domain.util.finishedAtForYear
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private sealed interface AuthEvent {
    data class UserChanged(val user: AuthUser?) : AuthEvent
    data object SignedOut : AuthEvent
}

/**
 * Implémentation Room du [BookRepository].
 *
 * Room est l'unique source lue par l'UI (affichage hors ligne, sans clignotement si le serveur est
 * indisponible). Toute écriture est enregistrée dans Room et dans la file d'envoi dans une même
 * transaction, puis envoyée par [BookSyncer] dès que le réseau le permet. Le serveur est la source de
 * vérité : l'écoute temps réel sert de signal pour recopier son état dans Room, sans jamais toucher à
 * ce qui attend d'être envoyé.
 */
class BookRepositoryImpl @Inject constructor(
    private val bookDao: BookDao,
    private val sagaDao: SagaDao,
    private val outboxDao: OutboxDao,
    private val transactions: TransactionRunner,
    private val outboxScheduler: OutboxScheduler,
    private val timeSource: TimeSource,
    private val remoteDataSource: RemoteBookDataSource,
    private val syncer: BookSyncer,
    private val authRepository: AuthRepository,
    @ApplicationScope private val repositoryScope: CoroutineScope,
) : BookRepository {

    // Sérialise les lectures-puis-écritures de la ligne Room : sans ça, deux éditions lancées coup
    // sur coup liraient le même état, et la seconde restaurerait l'ancienne date de fin.
    private val writeMutex = Mutex()

    init {
        // `collectLatest` : un changement d'utilisateur (déconnexion, ou reconnexion avec un autre
        // compte) annule proprement la synchro précédente avant d'en démarrer une nouvelle. La purge
        // passe par le même collecteur pour ne jamais tourner en même temps qu'un miroir en cours.
        // Elle n'est déclenchée que par la déconnexion demandée : un `currentUser` à `null` est aussi
        // l'état avant le chargement de la session, et effacerait Room à chaque lancement.
        repositoryScope.launch {
            merge(
                authRepository.currentUser.map { AuthEvent.UserChanged(it) },
                authRepository.signedOut.map { AuthEvent.SignedOut },
            ).collectLatest { event ->
                when (event) {
                    AuthEvent.SignedOut -> clearLocalData()
                    is AuthEvent.UserChanged -> if (event.user != null) syncWithServer()
                }
            }
        }
    }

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
        // Le serveur refuse un titre vide : mieux vaut le refuser ici que d'accepter le livre, de voir
        // son envoi rejeté définitivement, puis de le voir disparaître de la bibliothèque.
        require(book.title.isNotBlank()) { "Titre vide" }
        val id = book.id.ifBlank { UUID.randomUUID().toString() }
        val withId = book.copy(id = id, finishedAt = resolveFinishedAt(previous = null, book))
        transactions.run {
            bookDao.insert(withId.toEntity())
            outboxDao.enqueueBookInsert(id)
        }
        outboxScheduler.requestFlush()
        id
    }.fold(
        onSuccess = { Resource.Success(it) },
        onFailure = { Resource.Error("Impossible d'ajouter ce livre à la bibliothèque.", it) },
    )

    // La saga est créée ou retrouvée sous le verrou d'écriture, dans la même transaction que le livre :
    // deux tomes ajoutés coup sur coup ne créent pas deux sagas du même nom, et la file reçoit toujours
    // l'insertion de la saga avant celle de son tome (le serveur refuse un tome d'une saga inconnue).
    override suspend fun addBookInSaga(book: Book, sagaTitle: String): Resource<String> = runCatching {
        require(book.title.isNotBlank()) { "Titre vide" }
        require(book.kind == BookKind.ROMAN) { "Seul un roman appartient à une saga" }
        val title = sagaTitle.trim().takeWithinLimit(MAX_TITLE_LENGTH)
        require(title.isNotEmpty()) { "Titre de saga vide" }
        val id = book.id.ifBlank { UUID.randomUUID().toString() }
        writeMutex.withLock {
            transactions.run {
                val known = findSagaByTitle(sagaDao.getAllOnce().map { it.toDomain() }, title)
                val sagaId = known?.id ?: UUID.randomUUID().toString().also { newId ->
                    sagaDao.insert(Saga(id = newId, title = title).toEntity())
                    outboxDao.enqueueSagaInsert(newId)
                }
                val withId = book.copy(id = id, sagaId = sagaId, finishedAt = resolveFinishedAt(previous = null, book))
                bookDao.insert(withId.toEntity())
                outboxDao.enqueueBookInsert(id)
            }
        }
        outboxScheduler.requestFlush()
        id
    }.fold(
        onSuccess = { Resource.Success(it) },
        onFailure = { Resource.Error("Impossible d'ajouter ce livre à la bibliothèque.", it) },
    )

    override suspend fun updateBook(book: Book): Resource<Unit> = runCatching {
        require(book.title.isNotBlank()) { "Titre vide" }
        writeMutex.withLock {
            transactions.run {
                val previous = bookDao.getByIdOnce(book.id) ?: error("Livre introuvable")
                val updated = book.copy(finishedAt = resolveFinishedAt(previous, book))
                bookDao.update(updated.toEntity())
                // Seules les colonnes réellement modifiées partent : une copie d'écran périmée ne doit
                // rien effacer de ce qu'un autre appareil a changé entre-temps. Une ligne locale
                // illisible (type ou statut inconnu) repart en entier.
                outboxDao.enqueueBookUpdate(book.id, changedBookColumns(previous.toDomainOrNull(), updated))
            }
        }
        outboxScheduler.requestFlush()
    }.fold(
        onSuccess = { Resource.Success(Unit) },
        onFailure = { Resource.Error("Impossible de mettre à jour ce livre.", it) },
    )

    override suspend fun updateSynopsis(
        id: String,
        synopsis: String?,
        source: SynopsisSource,
        fetchedAt: Long,
    ): Resource<Unit> = runCatching {
        // Le serveur refuse un texte sans origine de texte, ou une absence de texte avec une autre origine
        // que AUCUN : mieux vaut refuser ici que laisser en local une ligne que le serveur rejetterait.
        require(!synopsis.isNullOrBlank() == (source != SynopsisSource.AUCUN)) { "Résumé et origine incohérents" }
        var written = false
        writeMutex.withLock {
            transactions.run {
                val before = bookDao.getByIdOnce(id)?.toDomainOrNull() ?: error("Livre introuvable ou illisible")
                if (before.synopsis == null && before.synopsisSource != SynopsisSource.AUCUN) {
                    val updated = before.copy(synopsis = synopsis, synopsisSource = source, synopsisFetchedAt = fetchedAt)
                    bookDao.update(updated.toEntity())
                    outboxDao.enqueueBookUpdate(id, changedBookColumns(before, updated))
                    written = true
                }
            }
        }
        if (written) outboxScheduler.requestFlush()
    }.fold(
        onSuccess = { Resource.Success(Unit) },
        onFailure = { Resource.Error("Impossible d'enregistrer le résumé.", it) },
    )

    // Modifie une seule partie d'un livre à partir de son état courant dans Room, sous le verrou
    // d'écriture : l'écran n'envoie que ce qu'il change (un statut, une note…), jamais une copie
    // entière qui remettrait à leur ancienne valeur les colonnes modifiées entre-temps, ici ou par un
    // autre appareil. [change] renvoie `null` quand il n'y a rien à écrire ; une exception annule tout.
    private suspend fun mutateBook(id: String, failure: String, change: (Book) -> Book?): Resource<Unit> = runCatching {
        var written = false
        writeMutex.withLock {
            transactions.run {
                val before = bookDao.getByIdOnce(id)?.toDomainOrNull() ?: error("Livre introuvable ou illisible")
                val updated = change(before)?.takeIf { it != before } ?: return@run
                bookDao.update(updated.toEntity())
                outboxDao.enqueueBookUpdate(id, changedBookColumns(before, updated))
                written = true
            }
        }
        if (written) outboxScheduler.requestFlush()
    }.fold(
        onSuccess = { Resource.Success(Unit) },
        onFailure = { Resource.Error(failure, it) },
    )

    override suspend fun setStatus(id: String, status: ReadStatus): Resource<Unit> =
        mutateBook(id, "Impossible de changer le statut de ce livre.") { before ->
            before.copy(status = status, finishedAt = resolveFinishedAt(before.status, before.finishedAt, status))
        }

    override suspend fun setFinishedYear(id: String, year: Int): Resource<Unit> =
        mutateBook(id, "Impossible de changer l'année de ce livre.") { before ->
            check(before.status in FINISHED_STATUSES) { "Pas d'année pour un livre ni lu ni abandonné" }
            val finishedAt = finishedAtForYear(year, before.finishedAt, timeSource) ?: error("Année refusée")
            before.copy(finishedAt = finishedAt)
        }

    override suspend fun setRating(id: String, rating: Int?): Resource<Unit> =
        mutateBook(id, "Impossible d'enregistrer la note de ce livre.") { before ->
            require(rating == null || rating in MIN_RATING..MAX_RATING) { "Note hors borne" }
            before.copy(rating = rating)
        }

    override suspend fun setNotes(id: String, notes: String): Resource<Unit> =
        mutateBook(id, "Impossible d'enregistrer les notes de ce livre.") { before ->
            before.copy(notes = notes.takeWithinLimit(MAX_NOTES_LENGTH))
        }

    override suspend fun setOwnsPaper(id: String, owns: Boolean): Resource<Unit> =
        mutateBook(id, "Impossible d'enregistrer le format de ce livre.") { it.copy(ownsPaper = owns) }

    override suspend fun setOwnsDigital(id: String, owns: Boolean): Resource<Unit> =
        mutateBook(id, "Impossible d'enregistrer le format de ce livre.") { it.copy(ownsDigital = owns) }

    override suspend fun setVolumeCount(id: String, count: Int?): Resource<Unit> =
        mutateBook(id, "Impossible d'enregistrer le nombre de tomes de cette série.") { before ->
            require(count == null || count in MIN_VOLUME_COUNT..MAX_VOLUME_COUNT) { "Nombre de tomes hors borne" }
            check(before.kind == BookKind.MANGA) { "Pas de nombre de tomes pour un roman" }
            before.copy(volumeCount = count)
        }

    override suspend fun setCover(id: String, coverUrl: String, googleBooksId: String?): Resource<Unit> =
        mutateBook(id, "Impossible d'enregistrer la couverture de ce livre.") { before ->
            val cover = coverUrlOrNull(coverUrl) ?: error("Adresse de couverture refusée")
            if (before.coverUrl != null) return@mutateBook null
            before.copy(coverUrl = cover, googleBooksId = before.googleBooksId ?: googleBooksId)
        }

    // La date de fin est dérivée à chaque transition de statut plutôt que laissée à l'écran : un seul
    // point de vérité pour « quand ce livre est-il devenu Lu ou Abandonné ».
    //
    // Elle se base sur l'état déjà persisté, jamais sur `finishedAt` tel que fourni par l'appelant :
    // une copie de travail d'un écran, chargée une fois, porterait sinon une date périmée qui
    // écraserait une année choisie à la main.
    //
    // Posée une seule fois à l'entrée dans Lu ou Abandonné (passer de l'un à l'autre la conserve, et
    // modifier une note ne la déplace pas), effacée dès que le livre quitte ces deux statuts.
    private fun resolveFinishedAt(previousStatus: ReadStatus?, previousFinishedAt: Long?, status: ReadStatus): Long? {
        if (status !in FINISHED_STATUSES) return null
        return if (previousStatus in FINISHED_STATUSES) previousFinishedAt ?: timeSource.nowMillis() else timeSource.nowMillis()
    }

    private fun resolveFinishedAt(previous: BookEntity?, book: Book): Long? =
        resolveFinishedAt(previous?.status?.let { name -> ReadStatus.entries.find { it.name == name } }, previous?.finishedAt, book.status)

    override suspend fun deleteBook(id: String): Resource<Unit> = runCatching {
        writeMutex.withLock {
            transactions.run {
                val sagaId = bookDao.getByIdOnce(id)?.sagaId
                bookDao.deleteById(id)
                outboxDao.enqueueBookDelete(id)
                // La saga n'a ni note ni statut à elle : sans tome, elle ne sert plus à rien. Sa suppression
                // part après celle du livre (le serveur détache de toute façon ses romans restants).
                if (sagaId != null && bookDao.countInSaga(sagaId) == 0) {
                    sagaDao.deleteById(sagaId)
                    outboxDao.enqueueSagaDelete(sagaId)
                }
            }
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
            outboxDao.enqueueSagaInsert(id)
        }
        outboxScheduler.requestFlush()
        id
    }.fold(
        onSuccess = { Resource.Success(it) },
        onFailure = { Resource.Error("Impossible d'ajouter cette saga.", it) },
    )

    override suspend fun updateSaga(saga: Saga): Resource<Unit> = runCatching {
        transactions.run {
            val previous = sagaDao.getByIdOnce(saga.id) ?: error("Saga introuvable")
            sagaDao.update(saga.toEntity())
            outboxDao.enqueueSagaUpdate(saga.id, changedSagaColumns(previous.toDomain(), saga))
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

    // Ne laisse rien du compte précédent sur l'appareil : ni la base Room, ni les écritures en
    // attente (elles partiraient sinon sur le compte suivant). Enveloppé pour qu'une exception ici
    // (base verrouillée) n'annule pas le collecteur de `currentUser` et ne coupe pas la synchro pour
    // tout le reste de la vie du processus.
    //
    // Non annulable : le passage de `currentUser` à `null` qui accompagne la déconnexion arrive en
    // général après le signal de déconnexion, et `collectLatest` annulerait alors la purge en cours.
    // Une annulation reçue pendant la purge est relancée une fois celle-ci terminée, pas avalée.
    private suspend fun clearLocalData() {
        try {
            withContext(NonCancellable) { syncer.clearLocalData() }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (e: Exception) {
            SyncLog.warn("Purge locale impossible", e)
        }
    }

    // Une erreur de lecture (réseau, serveur) ou de l'écoute temps réel termine le flux. Sans le
    // retry ci-dessous, la synchro s'arrêtait définitivement au premier incident, sans que rien ne le
    // signale. Le délai croît jusqu'à un plafond mais les tentatives ne s'arrêtent jamais : une app
    // lancée hors ligne doit se synchroniser dès que le réseau revient, sans relance.
    private suspend fun syncWithServer() {
        // Rejoue les écritures restées en attente d'un lancement précédent.
        outboxScheduler.requestFlush()
        flow {
            // Premier lancement du compte sur cet appareil : ce que Room a de plus que le serveur part
            // dans la file d'envoi. Une lecture du serveur qui échoue lève ici, elle n'est jamais prise
            // pour un serveur vide.
            if (syncer.enqueueLocalOnFirstSync()) outboxScheduler.requestFlush()
            // Une première lecture sans attendre l'écoute temps réel : si celle-ci ne s'établit pas,
            // la bibliothèque est tout de même recopiée, puis relue à chaque nouvelle tentative.
            emit(Unit)
            emitAll(remoteDataSource.changes())
        }
            // Plusieurs signaux d'affilée (une rafale de tomes cochés) ne donnent qu'une lecture.
            .conflate()
            .onEach { mirrorUntilApplied() }
            .retryWhen { cause, attempt ->
                SyncLog.warn("Synchro interrompue, nouvelle tentative", cause)
                delay(minOf(RETRY_DELAY_MILLIS * (attempt + 1), MAX_RETRY_DELAY_MILLIS))
                true
            }
            .collect()
    }

    // Une lecture rendue périmée par un envoi qui se terminait n'est pas appliquée : on la refait
    // peu après plutôt que d'attendre le signal suivant, qui pourrait ne jamais venir.
    private suspend fun mirrorUntilApplied() {
        while (!syncer.mirror()) delay(STALE_RETRY_MILLIS)
    }

    private companion object {
        val FINISHED_STATUSES = setOf(ReadStatus.LU, ReadStatus.ABANDONNE)
        const val RETRY_DELAY_MILLIS = 2_000L
        const val MAX_RETRY_DELAY_MILLIS = 60_000L
        const val STALE_RETRY_MILLIS = 500L
    }
}
