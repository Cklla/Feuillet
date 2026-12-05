package fr.cklla.feuillet.ui.stats

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatsCalculationsTest {

    private val zone = ZoneOffset.UTC
    private val in2023 = 1_688_169_600_000L
    private val in2024 = 1_719_792_000_000L

    private fun book(id: String, kind: BookKind, status: ReadStatus, finishedAt: Long? = null) =
        Book(id = id, kind = kind, title = id, status = status, finishedAt = finishedAt)

    private val books = listOf(
        book("dune", BookKind.ROMAN, ReadStatus.LU, in2023),
        book("ligne", BookKind.ROMAN, ReadStatus.LU, in2024),
        book("sans-date", BookKind.ROMAN, ReadStatus.LU),
        book("punpun", BookKind.MANGA, ReadStatus.LU, in2024),
        book("berserk", BookKind.MANGA, ReadStatus.EN_COURS),
        book("vagabond", BookKind.MANGA, ReadStatus.A_LIRE),
        book("shining", BookKind.ROMAN, ReadStatus.ABANDONNE, in2024),
    )

    @Test
    fun `sans selection tous les livres lus comptent, avec ou sans date`() {
        val stats = computeStats(books, emptyMap(), zone)

        assertEquals(4, stats.readCount)
        assertEquals(mapOf(BookKind.ROMAN to 3, BookKind.MANGA to 1), stats.countsByKind)
        assertEquals(1, stats.inProgressCount)
        assertEquals(1, stats.toReadCount)
    }

    @Test
    fun `une annee ne garde que les livres lus cette annee-la`() {
        val stats = computeStats(books, emptyMap(), zone, selectedYear = 2024)

        assertEquals(2, stats.readCount)
        assertEquals(mapOf(BookKind.ROMAN to 1, BookKind.MANGA to 1), stats.countsByKind)
    }

    @Test
    fun `un livre abandonne ne compte pas comme lu`() {
        val stats = computeStats(books, emptyMap(), zone, selectedYear = 2024)

        assertEquals(2, stats.readCount)
    }

    @Test
    fun `le type restreint le total mais pas la repartition de l'anneau`() {
        val stats = computeStats(books, emptyMap(), zone, selectedKind = BookKind.MANGA)

        assertEquals(1, stats.readCount)
        assertEquals(mapOf(BookKind.ROMAN to 3, BookKind.MANGA to 1), stats.countsByKind)
        assertEquals(1, stats.inProgressCount)
        assertEquals(1, stats.toReadCount)
    }

    @Test
    fun `les tomes lus ne comptent que ceux des series de manga, sans le tome 0`() {
        val readVolumes = mapOf(
            "punpun" to setOf(1, 2, 3),
            "berserk" to setOf(0, 1),
            "dune" to setOf(1),
            "supprime" to setOf(1, 2),
        )

        assertEquals(4, computeStats(books, readVolumes, zone).readVolumeCount)
        assertEquals(0, computeStats(books, readVolumes, zone, selectedKind = BookKind.ROMAN).readVolumeCount)
    }

    @Test
    fun `la part lue est arrondie et porte sur toute la bibliotheque du type choisi`() {
        assertEquals(57, computeStats(books, emptyMap(), zone).readPercent)
        assertEquals(33, computeStats(books, emptyMap(), zone, selectedKind = BookKind.MANGA).readPercent)
    }

    @Test
    fun `une bibliotheque vide n'a pas de pourcentage`() {
        val stats = computeStats(emptyList(), emptyMap(), zone)

        assertNull(stats.readPercent)
        assertEquals(0, stats.readCount)
    }

    @Test
    fun `l'anneau est vide sans lecture et sinon ses angles font un tour complet`() {
        assertEquals(emptyList<DonutSegment>(), donutSegments(mapOf(BookKind.ROMAN to 0, BookKind.MANGA to 0)))

        val segments = donutSegments(mapOf(BookKind.ROMAN to 3, BookKind.MANGA to 1))

        assertEquals(listOf(BookKind.ROMAN, BookKind.MANGA), segments.map { it.kind })
        assertEquals(-90f, segments[0].startAngle, 0.001f)
        assertEquals(270f, segments[0].sweepAngle, 0.001f)
        assertEquals(180f, segments[1].startAngle, 0.001f)
        assertEquals(360f, segments.sumOf { it.sweepAngle.toDouble() }.toFloat(), 0.001f)
    }

    @Test
    fun `un type absent de l'anneau n'a pas de segment`() {
        val segments = donutSegments(mapOf(BookKind.ROMAN to 0, BookKind.MANGA to 5))

        assertEquals(listOf(BookKind.MANGA), segments.map { it.kind })
        assertEquals(360f, segments.single().sweepAngle, 0.001f)
    }
}
