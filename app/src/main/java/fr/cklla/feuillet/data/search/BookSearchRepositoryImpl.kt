package fr.cklla.feuillet.data.search

import fr.cklla.feuillet.data.remote.bnf.BnfCatalog
import fr.cklla.feuillet.data.remote.googlebooks.GoogleBookHit
import fr.cklla.feuillet.data.remote.googlebooks.GoogleBooksApi
import fr.cklla.feuillet.data.remote.bnf.BnfPage
import fr.cklla.feuillet.data.remote.bnf.BnfQuery
import fr.cklla.feuillet.data.remote.mangabaka.MangaBakaCatalog
import fr.cklla.feuillet.data.remote.mangabaka.MangaBakaSeries
import fr.cklla.feuillet.domain.repository.BookSearchRepository
import fr.cklla.feuillet.domain.repository.CoverLookup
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

    override suspend fun withCover(result: SearchResult): SearchResult =
        (lookupCover(result) as? CoverLookup.Done)?.result ?: result

    override suspend fun lookupCover(result: SearchResult): CoverLookup {
        if (result.kind != BookKind.ROMAN || result.coverUrl != null) return CoverLookup.Done(result)
        val isbn = result.isbn13
        val query = listOfNotNull(result.title, result.authors.firstOrNull()).joinToString(" ")
        // Une requête en panne est distinguée d'une réponse vide : seule la seconde veut dire « pas de couverture ».
        var failed = false
        suspend fun <T> call(block: suspend () -> T): T? = attempt(block).also { if (it == null) failed = true }

        // Par ISBN : plusieurs fiches peuvent porter le même ISBN, et seules certaines ont une couverture.
        val byIsbn = if (isbn != null) call { googleBooks.byIsbn(isbn) } ?: return CoverLookup.Failed else emptyList()
        // Sans ISBN, seul un livre de même titre est accepté : une couverture d'un autre livre serait pire que le gabarit.
        val titled = if (isbn == null) call { googleBooks.search(query) }.orEmpty().filter { sameTitle(result, it) } else emptyList()
        var chosen = (byIsbn + titled).firstOrNull { it.coverUrl != null }

        // Aucune fiche de cet ISBN n'a de couverture (fréquent pour les éditions récentes) : le même livre
        // d'une autre édition (même titre, même auteur) en a souvent une.
        if (chosen == null && isbn != null) {
            chosen = call { googleBooks.search(query) }.orEmpty()
                .firstOrNull { it.coverUrl != null && sameTitle(result, it) && sharesAuthor(result.authors, it.authors) }
        }
        if (chosen == null && failed) return CoverLookup.Failed

        val id = (chosen ?: byIsbn.firstOrNull() ?: titled.firstOrNull())?.id ?: result.googleBooksId
        return CoverLookup.Done(result.copy(coverUrl = chosen?.coverUrl ?: result.coverUrl, googleBooksId = id))
    }

    /**
     * Vrai si la fiche porte le même titre que le résultat. Google ajoute souvent le rang du tome
     * (« Les Maîtres enlumineurs - tome 1 ») : ce suffixe est toléré s'il désigne le bon tome (le rang
     * connu du résultat, ou le tome 1 quand il est inconnu), jamais un autre texte.
     */
    private fun sameTitle(result: SearchResult, hit: GoogleBookHit): Boolean {
        val wanted = normalizeTitle(result.title)
        val found = normalizeTitle(hit.title)
        if (found == wanted) return true
        if (!found.startsWith("$wanted ")) return false
        val volume = VOLUME_SUFFIX.matchEntire(found.removePrefix("$wanted "))?.groupValues?.get(2)?.toIntOrNull() ?: return false
        return volume == (result.sagaPosition ?: 1)
    }

    /** Vrai si les deux listes d'auteurs ont un mot (de trois lettres ou plus) en commun, ou si l'une d'elles est vide. */
    private fun sharesAuthor(a: List<String>, b: List<String>): Boolean {
        if (a.isEmpty() || b.isEmpty()) return true
        fun words(names: List<String>) = names.flatMap { normalizeTitle(it).split(" ") }.filter { it.length >= 3 }.toSet()
        return words(a).intersect(words(b)).isNotEmpty()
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

        /** Reste d'un titre normalisé après le titre du livre : « tome 1 », « t 2 », « vol 3 »… */
        val VOLUME_SUFFIX = Regex("^(tome|t|vol|volume)\\s*(\\d+)$")
    }
}
