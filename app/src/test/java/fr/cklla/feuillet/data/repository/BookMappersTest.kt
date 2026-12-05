package fr.cklla.feuillet.data.repository

import fr.cklla.feuillet.data.local.entity.BookEntity
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.domain.model.SynopsisSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookMappersTest {

    private val fullBook = Book(
        id = "b1",
        kind = BookKind.ROMAN,
        title = "Harry Potter à l'école des sorciers",
        originalTitle = "Harry Potter and the Philosopher's Stone",
        authors = listOf("J. K. Rowling", "Jean-François Ménard"),
        publisher = "Gallimard Jeunesse",
        isbn13 = "9782070643028",
        coverUrl = "https://exemple.fr/c.jpg",
        synopsis = "Un orphelin découvre qu'il est sorcier.",
        synopsisSource = SynopsisSource.EDITEUR,
        synopsisFetchedAt = 1_700_000_000_000,
        ownsPaper = true,
        ownsDigital = true,
        status = ReadStatus.LU,
        rating = 4,
        notes = "Relu en 2026",
        finishedAt = 1_750_000_000_000,
        sagaId = "s1",
        sagaPosition = 1,
        volumeCount = null,
        mangabakaId = 42,
        googleBooksId = "gb1",
        bnfArk = "ark:/12148/cb1",
    )

    @Test
    fun `livre vers entite vers livre conserve tous les champs`() {
        assertEquals(fullBook, fullBook.toEntity().toDomainOrNull())
    }

    @Test
    fun `les auteurs gardent leur ordre et leurs caracteres speciaux`() {
        val book = fullBook.copy(authors = listOf("Zola, Émile", "O\"Brien", "A,B"))

        assertEquals(book.authors, book.toEntity().toDomainOrNull()?.authors)
    }

    @Test
    fun `une colonne d'auteurs illisible donne une liste vide sans perdre le livre`() {
        val entity = fullBook.toEntity().copy(authors = "pas du json")

        assertEquals(emptyList<String>(), entity.toDomainOrNull()?.authors)
    }

    @Test
    fun `les enumerations sont stockees par leur nom`() {
        val entity = fullBook.copy(kind = BookKind.MANGA, status = ReadStatus.ABANDONNE).toEntity()

        assertEquals("MANGA", entity.kind)
        assertEquals("ABANDONNE", entity.status)
    }

    @Test
    fun `un type ou un statut inconnu donne null`() {
        val entity: BookEntity = fullBook.toEntity()

        assertNull(entity.copy(kind = "LIGHT_NOVEL").toDomainOrNull())
        assertNull(entity.copy(status = "EN_PAUSE").toDomainOrNull())
    }

    @Test
    fun `une origine de synopsis inconnue est ignoree sans ecarter le livre`() {
        val book = fullBook.toEntity().copy(synopsisSource = "AUTRE").toDomainOrNull()

        assertNull(book?.synopsisSource)
        assertEquals(fullBook.title, book?.title)
    }

    @Test
    fun `une saga fait l'aller-retour`() {
        val saga = Saga(
            id = "s1",
            title = "Harry Potter",
            synopsis = "Sept tomes.",
            synopsisSource = SynopsisSource.TRADUIT,
            synopsisFetchedAt = 1_700_000_000_000,
            coverUrl = "https://exemple.fr/s.jpg",
            bnfArk = "ark:/12148/cb2",
        )

        assertEquals(saga, saga.toEntity().toDomain())
    }
}
