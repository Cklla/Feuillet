package fr.cklla.feuillet.domain.repository

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.domain.model.SynopsisSource
import kotlinx.coroutines.flow.Flow

/**
 * Point d'accès unique aux livres et aux sagas pour les ViewModels.
 *
 * Le ViewModel ne connaît que cette interface : il ignore si les données viennent de Room ou du
 * serveur. L'implémentation lit Room, y recopie l'état du serveur, et envoie les écritures par une
 * file d'attente.
 */
interface BookRepository {

    /** Flux de toute la collection, mis à jour à chaque changement. */
    fun observeBooks(): Flow<List<Book>>

    /** Flux d'un livre, ou `null` s'il n'existe pas (ou plus). */
    fun observeBookById(id: String): Flow<Book?>

    fun observeSagas(): Flow<List<Saga>>

    fun observeSagaById(id: String): Flow<Saga?>

    /** Ajoute un livre. Retourne l'id (UUID) généré en cas de succès. */
    suspend fun addBook(book: Book): Resource<String>

    /** Met à jour un livre existant ; la date de fin suit les changements de statut. */
    suspend fun updateBook(book: Book): Resource<Unit>

    /**
     * Enregistre le synopsis d'un livre, et rien d'autre. La ligne est relue au moment de l'écriture, sous
     * le verrou d'écriture : un statut, une note ou des notes modifiés pendant la demande de traduction
     * ne sont jamais remis à leur ancienne valeur. Sans effet si le livre a déjà un synopsis (reçu entre-temps)
     * ou si sa source a déjà répondu qu'elle n'en a pas.
     */
    suspend fun updateSynopsis(id: String, synopsis: String?, source: SynopsisSource, fetchedAt: Long): Resource<Unit>

    /** Retire un livre de la bibliothèque (ses tomes lus partent avec lui). */
    suspend fun deleteBook(id: String): Resource<Unit>

    /** Ajoute une saga. Retourne son id (UUID) en cas de succès. */
    suspend fun addSaga(saga: Saga): Resource<String>

    suspend fun updateSaga(saga: Saga): Resource<Unit>

    /** Supprime une saga ; ses romans restent dans la bibliothèque, détachés. */
    suspend fun deleteSaga(id: String): Resource<Unit>
}
