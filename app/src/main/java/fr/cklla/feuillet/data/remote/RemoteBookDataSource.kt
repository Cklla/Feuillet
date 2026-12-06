package fr.cklla.feuillet.data.remote

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.Saga
import kotlinx.coroutines.flow.Flow

/**
 * Accès à la bibliothèque stockée sur le serveur, sur le modèle métier plutôt que sur des types du
 * SDK. Interface séparée de son implémentation pour pouvoir la remplacer par un fake en test
 * unitaire. Toutes les opérations portent sur le compte connecté : c'est la session qui désigne
 * l'utilisateur, et le serveur n'expose que ses lignes.
 *
 * Les écritures sont rejouables par la file d'envoi après un succès non confirmé (voir chaque méthode).
 */
interface RemoteBookDataSource {

    /**
     * Signal « quelque chose a peut-être changé sur le serveur » : émis à chaque (re)connexion de
     * l'écoute temps réel, puis à chaque changement. Il ne transporte aucune donnée, l'appelant refait
     * un [fetchAll] complet. Se termine par une exception si l'écoute échoue.
     */
    fun changes(): Flow<Unit>

    /**
     * État complet de la bibliothèque. Lève une exception si la lecture échoue ou n'est pas complète :
     * un résultat partiel serait pris pour un serveur qui a supprimé le reste.
     */
    suspend fun fetchAll(): RemoteSnapshot

    /** Crée la saga ; si elle existe déjà (envoi rejoué), l'existante est laissée telle quelle. */
    suspend fun insertSaga(saga: Saga)

    /** Modifie les seules [columns] de la saga ; sans effet si elle n'existe plus. */
    suspend fun updateSaga(saga: Saga, columns: Set<String>)

    /** Supprime la saga (ses romans sont détachés par le serveur) ; sans effet si elle n'existe plus. */
    suspend fun deleteSaga(sagaId: String)

    /** Crée le livre ; s'il existe déjà (envoi rejoué), l'existant est laissé tel quel. */
    suspend fun insertBook(book: Book)

    /** Modifie les seules [columns] du livre ; sans effet s'il n'existe plus (jamais recréé). */
    suspend fun updateBook(book: Book, columns: Set<String>)

    /** Supprime le livre et ses tomes lus ; sans effet s'il n'existe plus. */
    suspend fun deleteBook(bookId: String)

    /** Marque [volumes] comme lus ; un tome déjà lu est ignoré. */
    suspend fun addReadVolumes(bookId: String, volumes: Set<Int>)

    /** Retire [volumes] des tomes lus ; un tome déjà absent est ignoré. */
    suspend fun removeReadVolumes(bookId: String, volumes: Set<Int>)

    /** Marque [volumes] comme possédés ; un tome déjà possédé est ignoré. */
    suspend fun addOwnedVolumes(bookId: String, volumes: Set<Int>)

    /** Retire [volumes] des tomes possédés ; un tome déjà absent est ignoré. */
    suspend fun removeOwnedVolumes(bookId: String, volumes: Set<Int>)
}

/** Contenu du serveur : sagas, livres, et tomes lus et possédés par identifiant de livre. */
data class RemoteSnapshot(
    val sagas: List<Saga>,
    val books: List<Book>,
    val readVolumes: Map<String, Set<Int>>,
    val ownedVolumes: Map<String, Set<Int>> = emptyMap(),
)

/**
 * Écriture refusée définitivement par le serveur (contrainte violée, accès refusé) : la rejouer
 * donnerait la même réponse. À distinguer d'une panne réseau ou serveur, qui se réessaie.
 */
open class PermanentRemoteException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Écriture refusée parce qu'elle désigne une ligne que le serveur n'a (plus) pas : le tome d'une saga
 * supprimée depuis un autre appareil. Ce n'est pas une écriture perdue pour autant : le livre peut
 * partir sans saga.
 */
class MissingReferenceException(message: String, cause: Throwable? = null) : PermanentRemoteException(message, cause)
