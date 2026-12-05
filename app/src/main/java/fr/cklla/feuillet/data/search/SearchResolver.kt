package fr.cklla.feuillet.data.search

import fr.cklla.feuillet.data.remote.bnf.BnfRecord
import fr.cklla.feuillet.data.remote.mangabaka.MangaBakaSeries
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.search.SearchResult
import fr.cklla.feuillet.domain.search.normalizeTitle

/**
 * Rapprochement des sources en une seule liste de résultats, sans appel réseau.
 *
 * - **Manga** : une série MangaBaka donne un résultat. Si la BnF a des notices de tomes de la même
 *   série (titre reconnu, contenu en image), elles fournissent le **titre français**, l'éditeur,
 *   l'ISBN et le résumé du tome 1 ; sinon MangaBaka fournit ce qu'il sait.
 * - **Roman** : toute autre notice de la BnF, une par ouvrage (les notices d'un même tome sont
 *   dédoublonnées, la plus complète est gardée).
 * - Un même titre existant en roman et en manga donne deux résultats, jamais un seul.
 */
object SearchResolver {

    const val MAX_RESULTS = 40

    fun resolve(
        query: String,
        records: List<BnfRecord>,
        series: List<MangaBakaSeries>,
        fetchedAt: Long,
    ): List<SearchResult> {
        val seriesByTitle = HashMap<String, MangaBakaSeries>()
        for (s in series) for (t in s.titles) seriesByTitle.putIfAbsent(normalizeTitle(t), s)

        val tomesBySeries = LinkedHashMap<Long, MutableList<BnfRecord>>()
        val novels = mutableListOf<BnfRecord>()
        for (record in records) {
            val matched = if (record.hasImages) seriesByTitle[normalizeTitle(record.seriesTitle ?: record.title)] else null
            if (matched != null) tomesBySeries.getOrPut(matched.id) { mutableListOf() } += record else novels += record
        }

        val mangas = series.map { toManga(it, tomesBySeries[it.id].orEmpty(), fetchedAt) }
        val romans = dedupe(novels).map { toRoman(it, fetchedAt) }
        return rank(query, mangas + romans).take(MAX_RESULTS)
    }

    private fun tomeNumber(record: BnfRecord): Int? = record.seriesNumber ?: record.partNumber

    private fun toManga(series: MangaBakaSeries, tomes: List<BnfRecord>, fetchedAt: Long): SearchResult {
        val first = tomes.minByOrNull { tomeNumber(it) ?: Int.MAX_VALUE }
        // L'ISBN et le résumé ne valent que pour le tome 1 : ceux d'un autre tome raconteraient la suite.
        val tome1 = first?.takeIf { tomeNumber(it) == 1 }
        val frenchTitle = first?.let { it.seriesTitle ?: it.title } ?: series.frenchTitle ?: series.displayTitle
        return SearchResult(
            key = "mb:${series.id}",
            kind = BookKind.MANGA,
            title = frenchTitle,
            originalTitle = series.originalTitle?.takeIf { normalizeTitle(it) != normalizeTitle(frenchTitle) },
            authors = first?.authors?.takeIf { it.isNotEmpty() } ?: series.authors,
            publisher = first?.publisher ?: series.frenchPublisher,
            year = first?.year ?: series.startYear,
            isbn13 = tome1?.isbn13,
            coverUrl = series.coverUrl,
            synopsis = tome1?.synopsis,
            synopsisFetchedAt = if (tome1?.synopsis != null) fetchedAt else null,
            volumeCount = series.finalVolume,
            mangabakaId = series.id,
            bnfArk = tome1?.ark,
        )
    }

    private fun toRoman(record: BnfRecord, fetchedAt: Long): SearchResult = SearchResult(
        key = "bnf:${record.ark}",
        kind = BookKind.ROMAN,
        title = record.title,
        authors = record.authors,
        publisher = record.publisher,
        year = record.year,
        isbn13 = record.isbn13,
        synopsis = record.synopsis,
        synopsisFetchedAt = if (record.synopsis != null) fetchedAt else null,
        sagaTitle = record.seriesTitle,
        sagaPosition = record.seriesNumber,
        bnfArk = record.ark,
    )

    /**
     * Une notice par ouvrage : les rééditions d'un même tome d'une saga, ou d'un même titre et d'un même
     * auteur, ne font qu'un résultat. On garde celle qui a un résumé, puis un ISBN, à égalité la première
     * (la BnF classe par pertinence).
     */
    private fun dedupe(records: List<BnfRecord>): List<BnfRecord> {
        val groups = LinkedHashMap<String, BnfRecord>()
        for (record in records) {
            val key = if (record.seriesTitle != null && record.seriesNumber != null) {
                "s:${normalizeTitle(record.seriesTitle)}:${record.seriesNumber}"
            } else {
                "t:${normalizeTitle(record.title)}:${record.authors.firstOrNull()?.let(::normalizeTitle).orEmpty()}"
            }
            val kept = groups[key]
            if (kept == null || completeness(record) > completeness(kept)) groups[key] = record
        }
        return groups.values.toList()
    }

    private fun completeness(record: BnfRecord): Int =
        (if (record.synopsis != null) 2 else 0) + (if (record.isbn13 != null) 1 else 0)

    /** Titre égal à la saisie d'abord, puis qui commence par elle, puis qui la contient, puis le reste ; l'ordre des sources est gardé à rang égal. */
    private fun rank(query: String, results: List<SearchResult>): List<SearchResult> {
        val q = normalizeTitle(query)
        fun rankOf(result: SearchResult): Int {
            val t = normalizeTitle(result.title)
            return when {
                q.isEmpty() -> 3
                t == q -> 0
                t.startsWith(q) -> 1
                t.contains(q) -> 2
                else -> 3
            }
        }
        return results.sortedBy(::rankOf)
    }
}
