package fr.cklla.feuillet.domain.search

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind

/**
 * Les autres tomes de la saga de [result] présents dans [results] et pas encore dans la bibliothèque :
 * ceux qu'on peut proposer d'ajouter d'un coup. Même titre de saga (accents, casse et article ignorés),
 * romans seulement ; le résultat lui-même n'en fait jamais partie.
 */
fun otherSagaTomes(result: SearchResult, results: List<SearchResult>, library: List<Book>): List<SearchResult> {
    if (result.kind != BookKind.ROMAN) return emptyList()
    val saga = result.sagaTitle?.let(::normalizeTitle)?.takeIf { it.isNotEmpty() } ?: return emptyList()
    return results.filter { other ->
        other.key != result.key &&
            other.kind == BookKind.ROMAN &&
            other.sagaTitle?.let(::normalizeTitle) == saga &&
            !isAlreadyAdded(other, library)
    }
}
