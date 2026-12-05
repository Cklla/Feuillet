package fr.cklla.feuillet.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookLimitsTest {

    private val full = Book(
        id = "b1",
        kind = BookKind.ROMAN,
        title = "Harry Potter à l'école des sorciers",
        originalTitle = "Harry Potter and the Philosopher's Stone",
        authors = listOf("J. K. Rowling"),
        publisher = "Gallimard Jeunesse",
        isbn13 = "9782070643028",
        coverUrl = "https://exemple.fr/c.jpg",
        synopsis = "Un orphelin découvre qu'il est sorcier.",
        synopsisSource = SynopsisSource.EDITEUR,
        synopsisFetchedAt = 1_700_000_000_000,
        ownsPaper = true,
        status = ReadStatus.LU,
        rating = 5,
        notes = "À relire.",
        finishedAt = 1_700_000_000_000,
        sagaId = "s1",
        sagaPosition = 1,
        mangabakaId = null,
        googleBooksId = "gb1",
        bnfArk = "ark:/12148/cb1",
    )

    @Test
    fun `un livre deja dans les bornes ne change pas`() {
        assertEquals(full, full.withinServerLimits())
    }

    @Test
    fun `les textes trop longs sont coupes a la borne du serveur`() {
        val result = full.copy(
            title = "t".repeat(MAX_TITLE_LENGTH + 5),
            notes = "n".repeat(MAX_NOTES_LENGTH + 5),
            synopsis = "s".repeat(MAX_SYNOPSIS_LENGTH + 5),
            publisher = "p".repeat(MAX_PUBLISHER_LENGTH + 5),
        ).withinServerLimits()

        assertEquals(MAX_TITLE_LENGTH, result.title.length)
        assertEquals(MAX_NOTES_LENGTH, result.notes.length)
        assertEquals(MAX_SYNOPSIS_LENGTH, result.synopsis?.length)
        assertEquals(MAX_PUBLISHER_LENGTH, result.publisher?.length)
    }

    @Test
    fun `une coupe ne separe pas une paire de substitution`() {
        // Chaque emoji occupe deux unités UTF-16 : une coupe à 5 tomberait au milieu du troisième.
        val text = "😀".repeat(10)

        val cut = text.takeWithinLimit(5)

        assertEquals("😀😀", cut)
        assertFalse(cut.last().isHighSurrogate())
        assertEquals(text, text.takeWithinLimit(20))
    }

    @Test
    fun `une valeur hors borne passe a null`() {
        val result = full.copy(
            rating = 6,
            finishedAt = -1,
            synopsisFetchedAt = MAX_EPOCH_MILLIS + 1,
            sagaPosition = MAX_SAGA_POSITION + 1,
            mangabakaId = MAX_MANGABAKA_ID + 1,
        ).withinServerLimits()

        assertNull(result.rating)
        assertNull(result.finishedAt)
        assertNull(result.synopsisFetchedAt)
        assertNull(result.sagaPosition)
        assertNull(result.mangabakaId)
    }

    @Test
    fun `les bornes elles-memes sont acceptees`() {
        val result = full.copy(rating = 1, finishedAt = 0, sagaPosition = 0).withinServerLimits()

        assertEquals(1, result.rating)
        assertEquals(0L, result.finishedAt)
        assertEquals(0, result.sagaPosition)
    }

    @Test
    fun `une adresse de couverture qui n'est pas en https ou trop longue est ecartee`() {
        assertNull(full.copy(coverUrl = "http://exemple.fr/c.jpg").withinServerLimits().coverUrl)
        assertNull(full.copy(coverUrl = "file:///etc/passwd").withinServerLimits().coverUrl)
        assertNull(full.copy(coverUrl = "https://" + "a".repeat(MAX_COVER_URL_LENGTH)).withinServerLimits().coverUrl)
    }

    @Test
    fun `un isbn qui n'a pas treize chiffres est ecarte`() {
        assertEquals("9782070643028", isbn13OrNull("9782070643028"))
        assertNull(isbn13OrNull("978-2-07-064302-8"))
        assertNull(isbn13OrNull("2070643026"))
        assertNull(isbn13OrNull("978207064302X"))
    }

    @Test
    fun `les auteurs vides sont ecartes et leur nombre borne`() {
        assertEquals(listOf("A", "B"), authorsWithinLimit(listOf("A", "", "B")))
        assertEquals(MAX_AUTHORS, authorsWithinLimit(List(MAX_AUTHORS + 10) { "a$it" }).size)
    }

    @Test
    fun `la taille cumulee des auteurs est bornee et aucun nom n'est coupe`() {
        val names = List(30) { "x".repeat(100) }

        val kept = authorsWithinLimit(names)

        assertTrue(kept.joinToString(" ").length <= MAX_AUTHORS_TOTAL_LENGTH)
        assertTrue(kept.all { it.length == 100 })
        assertEquals(19, kept.size)
    }

    @Test
    fun `la saga et son rang ne valent que pour un roman`() {
        val manga = full.copy(kind = BookKind.MANGA, sagaId = "s1", sagaPosition = 2, volumeCount = 12).withinServerLimits()

        assertNull(manga.sagaId)
        assertNull(manga.sagaPosition)
        assertEquals(12, manga.volumeCount)
    }

    @Test
    fun `le nombre de tomes ne vaut que pour un manga et reste dans sa borne`() {
        assertNull(full.copy(volumeCount = 3).withinServerLimits().volumeCount)
        val manga = full.copy(kind = BookKind.MANGA, sagaId = null, sagaPosition = null)
        assertNull(manga.copy(volumeCount = 0).withinServerLimits().volumeCount)
        assertNull(manga.copy(volumeCount = MAX_VOLUME_COUNT + 1).withinServerLimits().volumeCount)
        assertEquals(MAX_VOLUME_COUNT, manga.copy(volumeCount = MAX_VOLUME_COUNT).withinServerLimits().volumeCount)
    }

    @Test
    fun `un rang de saga sans saga est efface`() {
        assertNull(full.copy(sagaId = null, sagaPosition = 4).withinServerLimits().sagaPosition)
    }

    // --- cohérence du synopsis (contrainte `synopsis_coherent_check`) ---

    @Test
    fun `un synopsis sans origine valable est ecarte`() {
        listOf(null, SynopsisSource.AUCUN).forEach { source ->
            val result = full.copy(synopsis = "Texte", synopsisSource = source).withinServerLimits()
            assertNull(result.synopsis)
            assertNull(result.synopsisSource)
        }
    }

    @Test
    fun `une origine de texte sans texte est effacee`() {
        listOf("", null).forEach { text ->
            val result = full.copy(synopsis = text, synopsisSource = SynopsisSource.TRADUIT).withinServerLimits()
            assertNull(result.synopsis)
            assertNull(result.synopsisSource)
        }
    }

    @Test
    fun `l'absence de synopsis connue de la source est conservee`() {
        val result = full.copy(synopsis = null, synopsisSource = SynopsisSource.AUCUN).withinServerLimits()

        assertEquals(SynopsisSource.AUCUN, result.synopsisSource)
        assertNull(result.synopsis)
    }

    @Test
    fun `une saga est ramenee dans les bornes comme un livre`() {
        val saga = Saga(
            id = "s1",
            title = "t".repeat(MAX_TITLE_LENGTH + 1),
            synopsis = "Texte",
            synopsisSource = null,
            coverUrl = "http://exemple.fr/c.jpg",
            bnfArk = "a".repeat(MAX_BNF_ARK_LENGTH + 1),
        )

        val result = saga.withinServerLimits()

        assertEquals(MAX_TITLE_LENGTH, result.title.length)
        assertNull(result.synopsis)
        assertNull(result.coverUrl)
        assertEquals(MAX_BNF_ARK_LENGTH, result.bnfArk?.length)
    }

    @Test
    fun `un numero de tome doit etre entre 0 et la borne`() {
        assertTrue(isValidVolume(0))
        assertTrue(isValidVolume(MAX_VOLUME))
        assertFalse(isValidVolume(-1))
        assertFalse(isValidVolume(MAX_VOLUME + 1))
    }
}
