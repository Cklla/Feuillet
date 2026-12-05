package fr.cklla.feuillet.domain.search

import fr.cklla.feuillet.domain.model.Book

/**
 * Vrai si [result] est déjà dans la bibliothèque. Un identifiant de catalogue identique suffit ;
 * à défaut, même type, même titre (accents, casse et article ignorés) et même premier auteur quand
 * les deux en ont un. Le type compte toujours : un roman et un manga du même titre sont deux livres.
 */
fun isAlreadyAdded(result: SearchResult, books: List<Book>): Boolean = books.any { book ->
    if (book.kind != result.kind) return@any false
    when {
        result.mangabakaId != null && result.mangabakaId == book.mangabakaId -> true
        result.bnfArk != null && result.bnfArk == book.bnfArk -> true
        result.googleBooksId != null && result.googleBooksId == book.googleBooksId -> true
        result.isbn13 != null && result.isbn13 == book.isbn13 -> true
        else -> sameTitleAndAuthor(result, book)
    }
}

private fun sameTitleAndAuthor(result: SearchResult, book: Book): Boolean {
    if (normalizeTitle(result.title) != normalizeTitle(book.title)) return false
    val a = result.authors.firstOrNull()?.let(::normalizeTitle)
    val b = book.authors.firstOrNull()?.let(::normalizeTitle)
    return a == null || b == null || a == b
}
