package fr.cklla.feuillet.domain.cover

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.coverUrlOrNull
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.domain.repository.BookSearchRepository
import fr.cklla.feuillet.domain.repository.CoverLookup
import fr.cklla.feuillet.domain.search.SearchResult
import fr.cklla.feuillet.domain.util.TimeSource
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Mémoire locale des recherches de couverture restées sans résultat (jamais envoyée au serveur). */
interface CoverAttemptStore {
    /** Date (ms) de la dernière recherche sans résultat pour ce livre, ou `null`. */
    fun lastAttempt(bookId: String): Long?

    fun markAttempt(bookId: String, atMillis: Long)
}

/** Délai avant de relancer la recherche de couverture d'un livre pour lequel les catalogues n'ont rien trouvé. */
const val COVER_RETRY_DELAY_MILLIS = 7L * 24 * 60 * 60 * 1000

/**
 * Cherche la couverture d'un roman enregistré sans couverture (la BnF n'en fournit pas, et Google Books
 * a pu manquer de quota à l'ajout). Appelé à l'ouverture de la fiche :
 * - jamais pour un manga, ni pour un livre qui a déjà une couverture (celle-ci n'est jamais écrasée) ;
 * - une recherche sans résultat n'est pas relancée avant [COVER_RETRY_DELAY_MILLIS], pour ménager le quota
 *   de Google Books ;
 * - une panne (réseau, quota) ne compte pas comme un essai : l'ouverture suivante réessaiera ;
 * - seule la couverture (et l'identifiant Google Books manquant) est écrite.
 */
class RefreshCoverUseCase @Inject constructor(
    private val books: BookRepository,
    private val search: BookSearchRepository,
    private val attempts: CoverAttemptStore,
    private val time: TimeSource,
) {
    suspend operator fun invoke(bookId: String) {
        val book = books.observeBookById(bookId).first() ?: return
        if (book.kind != BookKind.ROMAN || book.coverUrl != null) return
        val last = attempts.lastAttempt(bookId)
        if (last != null && time.nowMillis() - last < COVER_RETRY_DELAY_MILLIS) return

        val found = when (val lookup = search.lookupCover(book.toSearchResult())) {
            CoverLookup.Failed -> return
            is CoverLookup.Done -> lookup.result
        }
        val cover = coverUrlOrNull(found.coverUrl)
        if (cover == null) {
            attempts.markAttempt(bookId, time.nowMillis())
            return
        }
        books.setCover(bookId, cover, found.googleBooksId)
    }

    private fun Book.toSearchResult() = SearchResult(
        key = "book:$id",
        kind = kind,
        title = title,
        authors = authors,
        isbn13 = isbn13,
        sagaPosition = sagaPosition,
        googleBooksId = googleBooksId,
    )
}
