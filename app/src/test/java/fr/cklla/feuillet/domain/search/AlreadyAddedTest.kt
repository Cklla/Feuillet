package fr.cklla.feuillet.domain.search

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlreadyAddedTest {

    private fun book(kind: BookKind = BookKind.ROMAN, title: String = "Shining", authors: List<String> = listOf("Stephen King"), block: (Book) -> Book = { it }) =
        block(Book(kind = kind, title = title, authors = authors, status = ReadStatus.A_LIRE))

    private fun result(kind: BookKind = BookKind.ROMAN, title: String = "Shining", authors: List<String> = listOf("Stephen King"), block: (SearchResult) -> SearchResult = { it }) =
        block(SearchResult(key = "k", kind = kind, title = title, authors = authors))

    @Test
    fun `un identifiant de catalogue identique suffit, meme sous un autre titre`() {
        assertTrue(isAlreadyAdded(result(title = "Titre de la source") { it.copy(mangabakaId = 5, kind = BookKind.MANGA) }, listOf(book(BookKind.MANGA, "Autre titre") { it.copy(mangabakaId = 5) })))
        assertTrue(isAlreadyAdded(result { it.copy(bnfArk = "ark:/1") }, listOf(book(title = "Autre") { it.copy(bnfArk = "ark:/1") })))
        assertTrue(isAlreadyAdded(result { it.copy(googleBooksId = "g1") }, listOf(book(title = "Autre") { it.copy(googleBooksId = "g1") })))
        assertTrue(isAlreadyAdded(result { it.copy(isbn13 = "9782253035596") }, listOf(book(title = "Autre") { it.copy(isbn13 = "9782253035596") })))
    }

    @Test
    fun `meme titre et meme auteur, sans tenir compte de la casse, des accents ni de l'article`() {
        assertTrue(isAlreadyAdded(result(title = "La Ligne verte"), listOf(book(title = "ligne VERTE"))))
        assertTrue(isAlreadyAdded(result(authors = emptyList()), listOf(book())))
    }

    @Test
    fun `un auteur different ou un titre different ne sont pas le meme livre`() {
        assertFalse(isAlreadyAdded(result(authors = listOf("Henri Pourrat")), listOf(book())))
        assertFalse(isAlreadyAdded(result(title = "Shining Girl"), listOf(book())))
    }

    @Test
    fun `un roman et un manga du meme titre sont deux livres`() {
        val pancreas = "Je veux manger ton pancréas"
        assertFalse(isAlreadyAdded(result(BookKind.MANGA, pancreas), listOf(book(BookKind.ROMAN, pancreas))))
        assertFalse(isAlreadyAdded(result(BookKind.MANGA) { it.copy(mangabakaId = 1) }, listOf(book(BookKind.ROMAN) { it.copy(mangabakaId = 1) })))
    }

    @Test
    fun `une bibliotheque vide ne contient rien`() {
        assertFalse(isAlreadyAdded(result(), emptyList()))
    }
}
