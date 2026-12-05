package fr.cklla.feuillet.testing

import fr.cklla.feuillet.domain.cover.CoverAttemptStore
import fr.cklla.feuillet.domain.repository.BookSearchRepository
import fr.cklla.feuillet.domain.repository.CoverLookup
import fr.cklla.feuillet.domain.repository.SearchOutcome
import fr.cklla.feuillet.domain.search.SearchResult

/** Catalogue de couvertures piloté par le test : [answer] décide de la réponse à chaque recherche. */
class FakeCoverSearch(var answer: (SearchResult) -> CoverLookup = { CoverLookup.Done(it) }) : BookSearchRepository {
    val lookups = mutableListOf<SearchResult>()
    override suspend fun search(query: String) = SearchOutcome(emptyList())
    override suspend fun withCover(result: SearchResult): SearchResult = (lookupCover(result) as? CoverLookup.Done)?.result ?: result
    override suspend fun lookupCover(result: SearchResult): CoverLookup {
        lookups += result
        return answer(result)
    }
}

class FakeCoverAttempts : CoverAttemptStore {
    val marks = mutableMapOf<String, Long>()
    override fun lastAttempt(bookId: String): Long? = marks[bookId]
    override fun markAttempt(bookId: String, atMillis: Long) { marks[bookId] = atMillis }
}
