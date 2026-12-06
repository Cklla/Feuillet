package fr.cklla.feuillet.data.repository

import android.content.Context
import fr.cklla.feuillet.data.remote.MissingReferenceException
import fr.cklla.feuillet.data.remote.PermanentRemoteException
import fr.cklla.feuillet.data.remote.RemoteBookDataSource
import fr.cklla.feuillet.data.remote.RemoteSnapshot
import fr.cklla.feuillet.data.sync.InitialUploadStore
import fr.cklla.feuillet.domain.model.AuthState
import fr.cklla.feuillet.domain.model.AuthUser
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.domain.repository.AuthRepository
import java.io.IOException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

/**
 * Faux serveur en mémoire pour tester la synchro sans SDK réseau (un seul compte simulé). Il reproduit
 * les clés étrangères : un tome ne s'ajoute que sur un livre existant, et un livre ne se rattache
 * qu'à une saga existante.
 */
class FakeRemoteBookDataSource : RemoteBookDataSource {

    val sagas = MutableStateFlow<List<Saga>>(emptyList())
    val books = MutableStateFlow<List<Book>>(emptyList())

    /** Tomes lus par livre. */
    val volumes = MutableStateFlow<Map<String, Set<Int>>>(emptyMap())

    /** Tomes possédés par livre. */
    val ownedVolumes = MutableStateFlow<Map<String, Set<Int>>>(emptyMap())

    /** Coupure réseau : toute opération lève une [IOException]. */
    var offline = false

    /** Exception levée par chaque écriture (ex. un [PermanentRemoteException]), tant qu'elle est posée. */
    var writeFailure: Throwable? = null

    /** Nombre d'écritures acceptées avant que le réseau ne tombe ; `null` : pas de limite. */
    var writesBeforeFailure: Int? = null

    /** Nombre d'écoutes qui échouent avant de se comporter normalement. */
    var failedChangesAttempts = 0

    /** Nombre de lectures qui échouent avant de se comporter normalement. */
    var failedFetches = 0

    /** Exécuté après la lecture de l'état mais avant de le renvoyer : simule un envoi pendant la lecture. */
    var onFetch: (suspend () -> Unit)? = null

    var changesCallCount = 0
        private set
    var fetchCount = 0
        private set

    val insertedBooks = mutableListOf<Book>()
    val updatedBooks = mutableListOf<Pair<Book, Set<String>>>()
    val deletedBookIds = mutableListOf<String>()
    val addedVolumes = mutableListOf<Pair<String, Set<Int>>>()
    val removedVolumes = mutableListOf<Pair<String, Set<Int>>>()
    val addedOwnedVolumes = mutableListOf<Pair<String, Set<Int>>>()
    val removedOwnedVolumes = mutableListOf<Pair<String, Set<Int>>>()

    /** Ordre global des écritures reçues, pour vérifier qu'une saga précède ses livres, et un livre ses tomes. */
    val writeLog = mutableListOf<String>()

    override fun changes(): Flow<Unit> = flow {
        changesCallCount++
        if (changesCallCount <= failedChangesAttempts) error("Échec d'écoute simulé")
        checkOnline()
        emit(Unit)
        emitAll(combine(sagas, books, volumes, ownedVolumes) { _, _, _, _ -> }.drop(1))
    }

    /** Écoute qui ne s'établit jamais : ni signal ni erreur. */
    fun changesNeverSubscribe(): Flow<Unit> = flow { awaitCancellation() }

    override suspend fun fetchAll(): RemoteSnapshot {
        checkOnline()
        fetchCount++
        if (fetchCount <= failedFetches) throw IOException("Lecture impossible (simulé)")
        val snapshot = RemoteSnapshot(sagas.value, books.value, volumes.value, ownedVolumes.value)
        onFetch?.invoke()
        return snapshot
    }

    override suspend fun insertSaga(saga: Saga) {
        checkWritable()
        writeLog += "insert-saga:${saga.id}"
        sagas.update { list -> if (list.any { it.id == saga.id }) list else list + saga }
    }

    override suspend fun updateSaga(saga: Saga, columns: Set<String>) {
        checkWritable()
        writeLog += "update-saga:${saga.id}"
        sagas.update { list -> list.map { if (it.id == saga.id) saga else it } }
    }

    override suspend fun deleteSaga(sagaId: String) {
        checkWritable()
        writeLog += "delete-saga:$sagaId"
        sagas.update { list -> list.filterNot { it.id == sagaId } }
        books.update { list -> list.map { if (it.sagaId == sagaId) it.copy(sagaId = null) else it } }
    }

    override suspend fun insertBook(book: Book) {
        checkWritable()
        if (book.sagaId != null && sagas.value.none { it.id == book.sagaId }) {
            throw MissingReferenceException("Clé étrangère : la saga ${book.sagaId} n'existe pas sur le serveur")
        }
        insertedBooks += book
        writeLog += "insert:${book.id}"
        books.update { list -> if (list.any { it.id == book.id }) list else list + book }
    }

    /** Comme le serveur : une modification d'une ligne absente ne fait rien et ne la recrée pas. */
    override suspend fun updateBook(book: Book, columns: Set<String>) {
        checkWritable()
        updatedBooks += book to columns
        writeLog += "update:${book.id}"
        books.update { list -> list.map { if (it.id == book.id) book else it } }
    }

    override suspend fun deleteBook(bookId: String) {
        checkWritable()
        deletedBookIds += bookId
        writeLog += "delete:$bookId"
        books.update { list -> list.filterNot { it.id == bookId } }
        volumes.update { it - bookId }
        ownedVolumes.update { it - bookId }
    }

    override suspend fun addReadVolumes(bookId: String, volumes: Set<Int>) {
        checkWritable()
        requireBook(bookId)
        addedVolumes += bookId to volumes
        writeLog += "add:$bookId"
        this.volumes.update { it + (bookId to (it[bookId].orEmpty() + volumes)) }
    }

    override suspend fun removeReadVolumes(bookId: String, volumes: Set<Int>) {
        checkWritable()
        removedVolumes += bookId to volumes
        writeLog += "remove:$bookId"
        this.volumes.update { it + (bookId to (it[bookId].orEmpty() - volumes)) }
    }

    override suspend fun addOwnedVolumes(bookId: String, volumes: Set<Int>) {
        checkWritable()
        requireBook(bookId)
        addedOwnedVolumes += bookId to volumes
        writeLog += "addOwned:$bookId"
        this.ownedVolumes.update { it + (bookId to (it[bookId].orEmpty() + volumes)) }
    }

    override suspend fun removeOwnedVolumes(bookId: String, volumes: Set<Int>) {
        checkWritable()
        removedOwnedVolumes += bookId to volumes
        writeLog += "removeOwned:$bookId"
        this.ownedVolumes.update { it + (bookId to (it[bookId].orEmpty() - volumes)) }
    }

    private fun requireBook(bookId: String) {
        if (books.value.none { it.id == bookId }) {
            throw PermanentRemoteException("Clé étrangère : le livre $bookId n'existe pas sur le serveur")
        }
    }

    private fun checkOnline() {
        if (offline) throw IOException("Réseau coupé (simulé)")
    }

    private fun checkWritable() {
        checkOnline()
        writeFailure?.let { throw it }
        writesBeforeFailure?.let { remaining ->
            if (remaining <= 0) throw IOException("Réseau coupé en cours d'envoi (simulé)")
            writesBeforeFailure = remaining - 1
        }
    }
}

class FakeInitialUploadStore(var doneFor: String? = null) : InitialUploadStore {
    override fun markedFor() = doneFor

    override fun markDone(userId: String) {
        doneFor = userId
    }

    override fun clear() {
        doneFor = null
    }
}

/** Authentification simulée : la connexion se pilote à la main, sans Credential Manager. */
class FakeAuthRepository(
    user: AuthUser? = AuthUser(uid = "fake-uid", displayName = "Lecteur Test"),
) : AuthRepository {

    private val _currentUser = MutableStateFlow(user)
    override val currentUser: StateFlow<AuthUser?> = _currentUser

    private val _authState = MutableStateFlow<AuthState>(user?.let { AuthState.SignedIn(it) } ?: AuthState.SignedOut)
    override val authState: StateFlow<AuthState> = _authState

    private val _signedOut = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val signedOut: SharedFlow<Unit> = _signedOut

    override suspend fun signIn(context: Context): Resource<AuthUser> =
        Resource.Error("signIn() non utilisé par ces tests")

    override suspend fun signOut() {
        dropSessionWithoutSignOut()
        _signedOut.emit(Unit)
    }

    /** Déconnexion telle qu'elle arrive en production : le signal part avant la mise à jour de la session. */
    suspend fun emitSignedOutBeforeSessionUpdate() {
        _signedOut.emit(Unit)
    }

    /** Session absente (chargement au lancement, jeton expiré) sans déconnexion demandée. */
    fun dropSessionWithoutSignOut() {
        _currentUser.value = null
        _authState.value = AuthState.SignedOut
    }

    /** Chargement de la session au lancement : ni connecté ni déconnecté. */
    fun startInitializing() {
        _currentUser.value = null
        _authState.value = AuthState.Initializing
    }

    fun signInAs(user: AuthUser) {
        _currentUser.value = user
        _authState.value = AuthState.SignedIn(user)
    }
}
