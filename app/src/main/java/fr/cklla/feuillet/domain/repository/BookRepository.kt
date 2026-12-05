package fr.cklla.feuillet.domain.repository

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.MAX_VOLUME_COUNT
import fr.cklla.feuillet.domain.model.ReadStatus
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

    /**
     * Ajoute un roman à la saga intitulée [sagaTitle] (rang : `book.sagaPosition`). La saga est cherchée
     * parmi celles de la bibliothèque par son titre (accents, casse et article ignorés) et créée si elle
     * n'existe pas, le tout dans une seule écriture : la saga part toujours au serveur avant son tome.
     * Refusé pour un manga. Retourne l'id du livre.
     */
    suspend fun addBookInSaga(book: Book, sagaTitle: String): Resource<String>

    /** Met à jour un livre existant ; la date de fin suit les changements de statut. */
    suspend fun updateBook(book: Book): Resource<Unit>

    /**
     * Modifications ciblées : chacune relit le livre au moment de l'écriture, sous le verrou d'écriture,
     * et n'envoie que sa propre colonne. Un écran n'a donc jamais à renvoyer une copie entière du livre,
     * qui remettrait à leur ancienne valeur les champs modifiés entre-temps.
     *
     * [setStatus] fixe aussi la date de fin : posée à l'entrée dans Lu ou Abandonné, conservée de l'un à
     * l'autre, effacée à la sortie.
     */
    suspend fun setStatus(id: String, status: ReadStatus): Resource<Unit>

    /** Classe un livre lu ou abandonné dans l'année [year] (refusée si future ou trop ancienne). */
    suspend fun setFinishedYear(id: String, year: Int): Resource<Unit>

    /** Note de 1 à 5, ou `null` pour l'effacer. */
    suspend fun setRating(id: String, rating: Int?): Resource<Unit>

    suspend fun setNotes(id: String, notes: String): Resource<Unit>

    suspend fun setOwnsPaper(id: String, owns: Boolean): Resource<Unit>

    suspend fun setOwnsDigital(id: String, owns: Boolean): Resource<Unit>

    /**
     * Nombre de tomes parus d'une série de manga (1 à [MAX_VOLUME_COUNT]), ou `null` pour l'effacer.
     * Refusé pour un roman : le serveur n'accepte un nombre de tomes que pour un manga. Le statut n'est
     * jamais recalculé : un tome qui paraît ne relance pas une série lue, c'est au lecteur de la repasser
     * En cours quand il l'achète (il peut aussi avoir décidé d'arrêter la série).
     */
    suspend fun setVolumeCount(id: String, count: Int?): Resource<Unit>

    /**
     * Enregistre le synopsis d'un livre, et rien d'autre. La ligne est relue au moment de l'écriture, sous
     * le verrou d'écriture : un statut, une note ou des notes modifiés pendant la demande de traduction
     * ne sont jamais remis à leur ancienne valeur. Sans effet si le livre a déjà un synopsis (reçu entre-temps)
     * ou si sa source a déjà répondu qu'elle n'en a pas.
     */
    suspend fun updateSynopsis(id: String, synopsis: String?, source: SynopsisSource, fetchedAt: Long): Resource<Unit>

    /**
     * Pose la couverture d'un livre qui n'en a pas (adresse en `https://` seulement), et l'identifiant
     * Google Books s'il manque. Sans effet si une couverture existe déjà : celle d'un autre appareil ou
     * choisie à l'ajout n'est jamais écrasée.
     */
    suspend fun setCover(id: String, coverUrl: String, googleBooksId: String?): Resource<Unit>

    /**
     * Retire un livre de la bibliothèque (ses tomes lus partent avec lui). Si c'était le dernier tome de
     * sa saga, la saga, qui n'a rien de propre à conserver, est supprimée avec lui.
     */
    suspend fun deleteBook(id: String): Resource<Unit>

    /** Ajoute une saga. Retourne son id (UUID) en cas de succès. */
    suspend fun addSaga(saga: Saga): Resource<String>

    suspend fun updateSaga(saga: Saga): Resource<Unit>

    /** Supprime une saga ; ses romans restent dans la bibliothèque, détachés. */
    suspend fun deleteSaga(id: String): Resource<Unit>
}
