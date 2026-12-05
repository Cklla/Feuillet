package fr.cklla.feuillet.domain.search

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SagaSiblingsTest {

    private fun tome(key: String, position: Int, saga: String? = "Harry Potter", kind: BookKind = BookKind.ROMAN) =
        SearchResult(key = key, kind = kind, title = "Tome $position", authors = listOf("J. K. Rowling"), sagaTitle = saga, sagaPosition = position)

    @Test
    fun `les autres tomes de la saga sont ceux du meme titre, sans le resultat lui-meme`() {
        val results = listOf(tome("a", 1), tome("b", 2), tome("c", 3, saga = "harry  POTTER"), tome("d", 1, saga = "Autre"))

        assertEquals(listOf("b", "c"), otherSagaTomes(results[0], results, emptyList()).map { it.key })
    }

    @Test
    fun `les tomes deja dans la bibliotheque ne sont pas proposes`() {
        val results = listOf(tome("a", 1), tome("b", 2), tome("c", 3))
        val library = listOf(Book(kind = BookKind.ROMAN, title = "Tome 2", authors = listOf("J. K. Rowling"), status = ReadStatus.LU))

        assertEquals(listOf("c"), otherSagaTomes(results[0], results, library).map { it.key })
    }

    @Test
    fun `un resultat sans saga, ou un manga, n'a pas d'autres tomes a proposer`() {
        val sansSaga = tome("a", 1, saga = null)
        val manga = tome("m", 1, kind = BookKind.MANGA)
        val results = listOf(sansSaga, manga, tome("b", 2, saga = null), tome("n", 2, kind = BookKind.MANGA))

        assertTrue(otherSagaTomes(sansSaga, results, emptyList()).isEmpty())
        assertTrue(otherSagaTomes(manga, results, emptyList()).isEmpty())
    }

    @Test
    fun `un roman de saga ne propose pas un manga du meme nom`() {
        val results = listOf(tome("a", 1), tome("m", 1, kind = BookKind.MANGA))

        assertTrue(otherSagaTomes(results[0], results, emptyList()).isEmpty())
    }
}
