package fr.cklla.feuillet.data.search

import fr.cklla.feuillet.data.remote.bnf.BnfCatalog
import fr.cklla.feuillet.data.remote.googlebooks.GoogleBookHit
import fr.cklla.feuillet.data.remote.googlebooks.GoogleBooksApi
import fr.cklla.feuillet.data.remote.bnf.BnfPage
import fr.cklla.feuillet.data.remote.bnf.BnfQuery
import fr.cklla.feuillet.data.remote.mangabaka.MangaBakaCatalog
import fr.cklla.feuillet.data.remote.mangabaka.MangaBakaSeries
import fr.cklla.feuillet.domain.repository.BookSearchRepository
import fr.cklla.feuillet.domain.repository.SearchOutcome
import fr.cklla.feuillet.domain.repository.SearchSource
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.search.SearchResult
import fr.cklla.feuillet.domain.search.normalizeTitle
import fr.cklla.feuillet.domain.util.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Interroge la BnF (titres français, éditeurs, ISBN, résumés, sagas) et MangaBaka (séries de manga)
 * en parallèle, puis rapproche les deux. Une source qui échoue est signalée dans le résultat, elle ne
 * fait pas échouer la recherche. Google Books ne sert qu'en secours quand la BnF ne répond pas ou ne
 * trouve rien, et pour la couverture d'un roman choisi.
 */
class BookSearchRepositoryImpl(
    private val bnf: BnfCatalog,
    private val mangaBaka: MangaBakaCatalog,
    private val googleBooks: GoogleBooksApi,
    private val time: TimeSource,
) : BookSearchRepository {

    override suspend fun search(query: String): SearchOutcome = coroutineScope {
        val bnfCall = async { attempt { bnf.search(query) } }
        val mangaCall = async { attempt { mangaBaka.search(query) } }
        val page: BnfPage? = bnfCall.await()
        var series: List<MangaBakaSeries>? = mangaCall.await()
        val unavailable = mutableSetOf<SearchSource>()
        if (page == null) unavailable += SearchSource.BNF
        if (series == null) unavailable += SearchSource.MANGABAKA

        // Un ISBN de tome de manga ne retrouve rien chez MangaBaka : on cherche la série par le titre que la BnF vient de donner.
        if (page != null && series != null && series.isEmpty() && BnfQuery.isbnDigits(query) != null) {
            val title = page.records.firstOrNull { it.hasImages }?.let { it.seriesTitle ?: it.title }
            if (title != null) series = attempt { mangaBaka.search(title) } ?: series
        }

        val resolved = SearchResolver.resolve(query, page?.records.orEmpty(), series.orEmpty(), time.nowMillis())

        // Secours : la BnF est muette ou ne connaît pas ce titre.
        val rescue = if (page == null || page.records.isEmpty()) {
            val hits = attempt {
                val isbn = BnfQuery.isbnDigits(query)
                if (isbn != null && isbn.length == 13) googleBooks.byIsbn(isbn) else googleBooks.search(query)
            }
            if (hits == null) unavailable += SearchSource.GOOGLE_BOOKS
            // Les tomes français d'un manga que MangaBaka vient de reconnaître n'ont pas à revenir ici comme des romans.
            val mangaTitles = series.orEmpty().flatMap { it.titles }.map(::normalizeTitle).filter { it.length >= MIN_MANGA_TITLE_LENGTH }
            hits.orEmpty()
                .filterNot { hit -> normalizeTitle(hit.title).let { t -> mangaTitles.any { t == it || t.startsWith("$it ") } } }
                .map(::toRoman)
        } else {
            emptyList()
        }

        SearchOutcome(results = (resolved + rescue).take(SearchResolver.MAX_RESULTS), unavailable = unavailable)
    }

    override suspend fun withCover(result: SearchResult): SearchResult {
        if (result.kind != BookKind.ROMAN || result.coverUrl != null) return result
        val hit = attempt {
            val isbn = result.isbn13
            if (isbn != null) {
                googleBooks.byIsbn(isbn).firstOrNull()
            } else {
                // Sans ISBN, seul un livre de même titre est accepté : une couverture d'un autre livre serait pire que le gabarit.
                val text = listOfNotNull(result.title, result.authors.firstOrNull()).joinToString(" ")
                googleBooks.search(text).firstOrNull { normalizeTitle(it.title) == normalizeTitle(result.title) }
            }
        } ?: return result
        return result.copy(coverUrl = hit.coverUrl ?: result.coverUrl, googleBooksId = hit.id)
    }

    private fun toRoman(hit: GoogleBookHit) = SearchResult(
        key = "gb:${hit.id}",
        kind = BookKind.ROMAN,
        title = hit.title,
        authors = hit.authors,
        publisher = hit.publisher,
        year = hit.year,
        isbn13 = hit.isbn13,
        coverUrl = hit.coverUrl,
        googleBooksId = hit.id,
    )

    /** `null` si l'appel échoue (réseau, limite de débit, réponse illisible) ; l'annulation, elle, remonte. */
    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val MIN_MANGA_TITLE_LENGTH = 4
    }
}
