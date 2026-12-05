package fr.cklla.feuillet.data.search

import fr.cklla.feuillet.data.remote.bnf.BnfCatalog
import fr.cklla.feuillet.data.remote.bnf.BnfPage
import fr.cklla.feuillet.data.remote.bnf.BnfQuery
import fr.cklla.feuillet.data.remote.mangabaka.MangaBakaCatalog
import fr.cklla.feuillet.data.remote.mangabaka.MangaBakaSeries
import fr.cklla.feuillet.domain.repository.BookSearchRepository
import fr.cklla.feuillet.domain.repository.SearchOutcome
import fr.cklla.feuillet.domain.repository.SearchSource
import fr.cklla.feuillet.domain.util.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Interroge la BnF (titres français, éditeurs, ISBN, résumés, sagas) et MangaBaka (séries de manga)
 * en parallèle, puis rapproche les deux. Une source qui échoue est signalée dans le résultat, elle ne
 * fait pas échouer la recherche.
 */
class BookSearchRepositoryImpl(
    private val bnf: BnfCatalog,
    private val mangaBaka: MangaBakaCatalog,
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

        SearchOutcome(
            results = SearchResolver.resolve(query, page?.records.orEmpty(), series.orEmpty(), time.nowMillis()),
            unavailable = unavailable,
        )
    }

    /** `null` si l'appel échoue (réseau, limite de débit, réponse illisible) ; l'annulation, elle, remonte. */
    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
