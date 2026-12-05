package fr.cklla.feuillet.domain.recap

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecapHighlightsTest {

    private val zone: ZoneId = ZoneId.systemDefault()

    private fun at(month: Int, day: Int, hour: Int = 20, zone: ZoneId = this.zone, year: Int = 2026): Long =
        ZonedDateTime.of(year, month, day, hour, 30, 0, 0, zone).toInstant().toEpochMilli()

    /** Le 1er juillet à midi pile, l'horodatage d'une année choisie à la main. */
    private fun approximate(zone: ZoneId = this.zone, year: Int = 2026): Long =
        ZonedDateTime.of(year, 7, 1, 12, 0, 0, 0, zone).toInstant().toEpochMilli()

    private fun book(
        id: String,
        kind: BookKind = BookKind.ROMAN,
        rating: Int? = null,
        finishedAt: Long? = at(6, 15),
        status: ReadStatus = ReadStatus.LU,
    ) = Book(
        id = id,
        title = id,
        kind = kind,
        status = status,
        rating = rating,
        finishedAt = finishedAt,
    )

    private fun ids(list: List<Book>) = list.map { it.id }

    // --- Coups de cœur ---

    @Test
    fun `huit livres a cinq etoiles donnent huit coups de coeur`() {
        val books = (1..8).map { book("m$it", rating = 5, finishedAt = at(1, it)) }
        assertEquals(8, selectFavorites(books, 2026, BookKind.ROMAN, zone).size)
    }

    @Test
    fun `douze livres a cinq etoiles gardent les dix lus le plus recemment`() {
        val books = (1..12).map { book("m$it", rating = 5, finishedAt = at(1, it)) }
        val favorites = selectFavorites(books, 2026, BookKind.ROMAN, zone)
        assertEquals((12 downTo 3).map { "m$it" }, ids(favorites))
    }

    @Test
    fun `un cinq etoiles et trois quatre etoiles donnent le cinq etoiles puis les deux quatre les plus recents`() {
        val books = listOf(
            book("cinq", rating = 5, finishedAt = at(1, 1)),
            book("quatre-vieux", rating = 4, finishedAt = at(2, 1)),
            book("quatre-recent", rating = 4, finishedAt = at(4, 1)),
            book("quatre-milieu", rating = 4, finishedAt = at(3, 1)),
        )
        assertEquals(listOf("cinq", "quatre-recent", "quatre-milieu"), ids(selectFavorites(books, 2026, BookKind.ROMAN, zone)))
    }

    @Test
    fun `deux cinq etoiles sont completes par un seul quatre etoiles`() {
        val books = listOf(
            book("cinq-a", rating = 5, finishedAt = at(1, 1)),
            book("cinq-b", rating = 5, finishedAt = at(1, 2)),
            book("quatre-a", rating = 4, finishedAt = at(2, 1)),
            book("quatre-b", rating = 4, finishedAt = at(3, 1)),
        )
        assertEquals(listOf("cinq-b", "cinq-a", "quatre-b"), ids(selectFavorites(books, 2026, BookKind.ROMAN, zone)))
    }

    @Test
    fun `trois cinq etoiles ne sont pas completes par des quatre etoiles`() {
        val books = (1..3).map { book("cinq$it", rating = 5, finishedAt = at(1, it)) } +
            book("quatre", rating = 4)
        assertEquals(3, selectFavorites(books, 2026, BookKind.ROMAN, zone).size)
    }

    @Test
    fun `sans cinq etoiles cinq livres a quatre etoiles donnent trois livres`() {
        val books = (1..5).map { book("q$it", rating = 4, finishedAt = at(1, it)) }
        val favorites = selectFavorites(books, 2026, BookKind.ROMAN, zone)
        assertEquals(listOf("q5", "q4", "q3"), ids(favorites))
        assertTrue(favorites.all { it.rating == 4 })
    }

    @Test
    fun `aucun livre note quatre ou cinq donne une liste vide`() {
        val books = listOf(
            book("trois", rating = 3),
            book("deux", rating = 2),
            book("non-note", rating = null),
        )
        assertTrue(selectFavorites(books, 2026, BookKind.ROMAN, zone).isEmpty())
    }

    @Test
    fun `les livres non notes, d'une autre annee, d'un autre type ou non lus sont ignores`() {
        val books = listOf(
            book("ok", rating = 5),
            book("autre-annee", rating = 5, finishedAt = at(6, 15, year = 2025)),
            book("autre-type", kind = BookKind.MANGA, rating = 5),
            book("en-cours", rating = 5, status = ReadStatus.EN_COURS, finishedAt = null),
            book("a-voir", rating = 5, status = ReadStatus.A_LIRE, finishedAt = null),
            book("sans-date", rating = 5, finishedAt = null),
            book("non-note", rating = null),
        )
        assertEquals(listOf("ok"), ids(selectFavorites(books, 2026, BookKind.ROMAN, zone)))
    }

    @Test
    fun `une note modifiee change la selection`() {
        val before = listOf(book("a", rating = 5, finishedAt = at(1, 1)), book("b", rating = 4, finishedAt = at(1, 2)))
        assertEquals(listOf("a", "b"), ids(selectFavorites(before, 2026, BookKind.ROMAN, zone)))

        val after = before.map { if (it.id == "a") it.copy(rating = 2) else it }
        assertEquals(listOf("b"), ids(selectFavorites(after, 2026, BookKind.ROMAN, zone)))
    }

    @Test
    fun `la grille passe a deux colonnes jusqu'a quatre livres`() {
        assertEquals(2, favoritesGridColumns(1))
        assertEquals(2, favoritesGridColumns(4))
        assertEquals(3, favoritesGridColumns(5))
        assertEquals(3, favoritesGridColumns(10))
    }

    // --- Dates approximatives ---

    @Test
    fun `le premier juillet a midi pile est approximatif`() {
        assertTrue(isApproximateFinishedAt(ZonedDateTime.of(2024, 7, 1, 12, 0, 0, 0, zone).toInstant().toEpochMilli(), zone))
    }

    @Test
    fun `midi une seconde ou un autre jour ne sont pas approximatifs`() {
        assertFalse(isApproximateFinishedAt(ZonedDateTime.of(2024, 7, 1, 12, 0, 1, 0, zone).toInstant().toEpochMilli(), zone))
        assertFalse(isApproximateFinishedAt(ZonedDateTime.of(2024, 7, 1, 12, 0, 0, 1_000_000, zone).toInstant().toEpochMilli(), zone))
        assertFalse(isApproximateFinishedAt(ZonedDateTime.of(2024, 7, 2, 12, 0, 0, 0, zone).toInstant().toEpochMilli(), zone))
        assertFalse(isApproximateFinishedAt(ZonedDateTime.of(2024, 6, 1, 12, 0, 0, 0, zone).toInstant().toEpochMilli(), zone))
    }

    @Test
    fun `l'approximation depend du fuseau`() {
        val paris = ZoneId.of("Europe/Paris")
        val tokyo = ZoneId.of("Asia/Tokyo")
        val parisNoon = ZonedDateTime.of(2024, 7, 1, 12, 0, 0, 0, paris).toInstant().toEpochMilli()
        assertTrue(isApproximateFinishedAt(parisNoon, paris))
        assertFalse(isApproximateFinishedAt(parisNoon, tokyo))
    }

    // --- Faits de l'année ---

    private val paris = ZoneId.of("Europe/Paris")

    @Test
    fun `premier et dernier livres ignorent les dates approximatives`() {
        val books = listOf(
            book("approx", finishedAt = approximate(paris)),
            book("debut", finishedAt = at(1, 12, zone = paris)),
            book("fin", finishedAt = at(11, 30, zone = paris)),
            book("milieu", finishedAt = at(5, 5, zone = paris)),
        )
        val facts = computeRecapFacts(books, 2026, paris)
        assertEquals("debut", facts.first?.book?.id)
        assertEquals(LocalDate.of(2026, 1, 12), facts.first?.date)
        assertEquals("fin", facts.last?.book?.id)
        assertEquals(LocalDate.of(2026, 11, 30), facts.last?.date)
    }

    @Test
    fun `un seul livre a date exacte n'est que le premier`() {
        val books = listOf(book("seul", finishedAt = at(3, 3, zone = paris)))
        val facts = computeRecapFacts(books, 2026, paris)
        assertEquals("seul", facts.first?.book?.id)
        assertNull(facts.last)
    }

    @Test
    fun `le mois le plus charge ignore les dates approximatives`() {
        val books = listOf(
            book("j1", finishedAt = approximate(paris)),
            book("j2", finishedAt = approximate(paris)),
            book("j3", finishedAt = approximate(paris)),
            book("mars-a", finishedAt = at(3, 2, zone = paris)),
            book("mars-b", finishedAt = at(3, 20, zone = paris)),
            book("avril", finishedAt = at(4, 9, zone = paris)),
        )
        assertEquals(BusiestMonth(Month.MARCH, 2), computeRecapFacts(books, 2026, paris).busiestMonth)
    }

    @Test
    fun `a egalite de mois le plus recent l'emporte`() {
        val books = listOf(
            book("jan", finishedAt = at(1, 9, zone = paris)),
            book("mars", finishedAt = at(3, 9, zone = paris)),
            book("oct", finishedAt = at(10, 9, zone = paris)),
        )
        assertEquals(BusiestMonth(Month.OCTOBER, 1), computeRecapFacts(books, 2026, paris).busiestMonth)
    }

    @Test
    fun `le mois se lit dans le fuseau fourni`() {
        val instant = ZonedDateTime.of(2026, 3, 31, 23, 30, 0, 0, ZoneId.of("UTC")).toInstant().toEpochMilli()
        val books = listOf(book("limite", finishedAt = instant))
        val inParis = computeRecapFacts(books, 2026, ZoneId.of("Europe/Paris"))
        val inLosAngeles = computeRecapFacts(books, 2026, ZoneId.of("America/Los_Angeles"))
        assertEquals(Month.APRIL, inParis.busiestMonth?.month)
        assertEquals(Month.MARCH, inLosAngeles.busiestMonth?.month)
    }

    @Test
    fun `quand tout est approximatif premier dernier et mois sont omis`() {
        val books = listOf(
            book("a", finishedAt = approximate(paris)),
            book("b", finishedAt = approximate(paris)),
        )
        val facts = computeRecapFacts(books, 2026, paris)
        assertNull(facts.first)
        assertNull(facts.last)
        assertNull(facts.busiestMonth)
    }

    @Test
    fun `les faits ignorent les autres annees et les livres non lus`() {
        val books = listOf(
            book("autre-annee", finishedAt = at(1, 2, year = 2025, zone = paris)),
            book("en-cours", status = ReadStatus.EN_COURS, finishedAt = null),
            book("ok", finishedAt = at(5, 5, zone = paris)),
        )
        val facts = computeRecapFacts(books, 2026, paris)
        assertEquals("ok", facts.first?.book?.id)
    }

    @Test
    fun `les dates sont formatees en francais`() {
        assertEquals("12 janvier", formatRecapDate(LocalDate.of(2026, 1, 12)))
        assertEquals("1er mars", formatRecapDate(LocalDate.of(2026, 3, 1)))
        assertEquals("31 décembre", formatRecapDate(LocalDate.of(2026, 12, 31)))
        assertEquals("février", Month.FEBRUARY.frenchName())
    }

    // --- Liste des slides ---

    @Test
    fun `sans livre lu dans l'annee il n'y a aucune slide`() {
        val books = listOf(book("ancien", finishedAt = at(6, 15, year = 2025)), book("a-voir", status = ReadStatus.A_LIRE, finishedAt = null))
        assertTrue(buildRecapSlides(books, 2026, paris).isEmpty())
        assertTrue(buildRecapSlides(emptyList(), 2026, paris).isEmpty())
    }

    @Test
    fun `les slides de type sont omises sans coup de coeur`() {
        val books = listOf(
            book("roman", kind = BookKind.ROMAN, rating = 3),
            book("manga", kind = BookKind.MANGA, rating = null),
        )
        val slides = buildRecapSlides(books, 2026, paris)
        assertTrue(slides.none { it is RecapSlide.KindFavorites })
        assertEquals(listOf("total", "facts", "mosaic"), slides.map { it.key })
    }

    @Test
    fun `les faits sont omis quand aucun fait n'existe`() {
        val books = listOf(book("seul", finishedAt = approximate(paris)))
        val slides = buildRecapSlides(books, 2026, paris)
        assertEquals(listOf("total", "mosaic"), slides.map { it.key })
    }

    @Test
    fun `la mosaique est presente des qu'il y a un livre`() {
        val slides = buildRecapSlides(listOf(book("seul", finishedAt = approximate(paris))), 2026, paris)
        assertTrue(slides.last() is RecapSlide.Mosaic)
        assertEquals(1, (slides.last() as RecapSlide.Mosaic).books.size)
    }

    @Test
    fun `l'ordre est total puis types puis faits puis mosaique`() {
        val books = listOf(
            book("manga", kind = BookKind.MANGA, rating = 5),
            book("roman", kind = BookKind.ROMAN, rating = 4),
        )
        val slides = buildRecapSlides(books, 2026, paris)
        assertEquals(
            listOf("total", "type-ROMAN", "type-MANGA", "facts", "mosaic"),
            slides.map { it.key },
        )
    }

    @Test
    fun `le total et les compteurs viennent des livres lus de l'annee`() {
        val books = listOf(
            book("f1", kind = BookKind.ROMAN, rating = 5),
            book("f2", kind = BookKind.ROMAN),
            book("s1", kind = BookKind.MANGA),
            book("vieux", kind = BookKind.ROMAN, finishedAt = at(6, 15, year = 2025)),
        )
        val total = buildRecapSlides(books, 2026, paris).first() as RecapSlide.Total
        assertEquals(3, total.total)
        assertEquals(mapOf(BookKind.ROMAN to 2, BookKind.MANGA to 1), total.countsByKind)
        val roman = buildRecapSlides(books, 2026, paris).filterIsInstance<RecapSlide.KindFavorites>().single()
        assertEquals(2, roman.readCount)
        assertEquals(listOf("f1"), ids(roman.favorites))
        assertEquals(2, roman.columns)
    }

    // --- Mosaïque ---

    @Test
    fun `la mosaique est triee par date de lecture croissante`() {
        val books = listOf(
            book("c", finishedAt = at(9, 1)),
            book("a", finishedAt = at(1, 1)),
            book("b", finishedAt = at(5, 1)),
            book("autre-annee", finishedAt = at(1, 1, year = 2025)),
            book("a-voir", status = ReadStatus.A_LIRE, finishedAt = null),
        )
        assertEquals(listOf("a", "b", "c"), ids(mosaicBooks(books, 2026, zone)))
    }

    @Test
    fun `la mosaique melange tous les types`() {
        val books = listOf(
            book("roman", kind = BookKind.ROMAN, finishedAt = at(1, 1)),
            book("manga", kind = BookKind.MANGA, finishedAt = at(2, 1)),
        )
        assertEquals(listOf("roman", "manga"), ids(mosaicBooks(books, 2026, zone)))
        assertNotNull(buildRecapSlides(books, 2026, paris).last())
    }
}
