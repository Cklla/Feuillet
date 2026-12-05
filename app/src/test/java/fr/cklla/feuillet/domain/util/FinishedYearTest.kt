package fr.cklla.feuillet.domain.util

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FinishedYearTest {

    private fun millis(year: Int, month: Int, day: Int, hour: Int = 12, zone: ZoneId = ZoneOffset.UTC): Long =
        ZonedDateTime.of(year, month, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()

    // 2026-10-04 à midi, fuseau explicite.
    private fun clock(zone: ZoneId = ZoneOffset.UTC, now: Long = millis(2026, 10, 4, zone = zone)) =
        object : TimeSource {
            override fun nowMillis() = now
            override val zone: ZoneId = zone
        }

    @Test
    fun `une annee passee donne le 1er juillet a midi`() {
        assertEquals(millis(2024, 7, 1), finishedAtForYear(2024, currentFinishedAt = null, timeSource = clock()))
    }

    @Test
    fun `une annee passee suit le fuseau de l horloge`() {
        val paris = ZoneId.of("Europe/Paris")

        assertEquals(millis(2025, 7, 1, zone = paris), finishedAtForYear(2025, currentFinishedAt = null, timeSource = clock(paris)))
    }

    @Test
    fun `l annee en cours ne change rien si la date est deja dans l annee`() {
        val existing = millis(2026, 2, 14)

        assertEquals(existing, finishedAtForYear(2026, currentFinishedAt = existing, timeSource = clock()))
    }

    @Test
    fun `l annee en cours depuis une annee passee donne l instant present`() {
        val timeSource = clock()

        assertEquals(timeSource.nowMillis(), finishedAtForYear(2026, currentFinishedAt = millis(2024, 7, 1), timeSource = timeSource))
    }

    @Test
    fun `l annee en cours sans date connue donne l instant present`() {
        val timeSource = clock()

        assertEquals(timeSource.nowMillis(), finishedAtForYear(2026, currentFinishedAt = null, timeSource = timeSource))
    }

    @Test
    fun `reprendre l annee deja enregistree conserve la date exacte`() {
        val existing = millis(2024, 3, 9, hour = 21)

        assertEquals(existing, finishedAtForYear(2024, currentFinishedAt = existing, timeSource = clock()))
    }

    @Test
    fun `une annee future est refusee`() {
        assertNull(finishedAtForYear(2027, currentFinishedAt = null, timeSource = clock()))
    }

    @Test
    fun `la borne basse est 1950`() {
        assertNull(finishedAtForYear(1949, currentFinishedAt = null, timeSource = clock()))
        assertEquals(millis(1950, 7, 1), finishedAtForYear(1950, currentFinishedAt = null, timeSource = clock()))
    }

    @Test
    fun `les annees proposees vont de l annee en cours a 1950`() {
        val years = selectableFinishedYears(clock())

        assertEquals(2026, years.first())
        assertEquals(1950, years.last())
        assertEquals(2026 - 1950 + 1, years.size)
    }

    @Test
    fun `l annee de l instant present suit le fuseau de l horloge`() {
        // 2026-12-31 23:30 UTC : déjà 2027 à Paris.
        val now = millis(2026, 12, 31, hour = 23) + 30 * 60_000

        assertEquals(2027, selectableFinishedYears(clock(ZoneId.of("Europe/Paris"), now)).first())
        assertEquals(2026, selectableFinishedYears(clock(ZoneOffset.UTC, now)).first())
    }

    @Test
    fun `l annee relue est toujours l annee choisie sous les fuseaux extremes`() {
        val original = TimeZone.getDefault()
        try {
            listOf(ZoneOffset.ofHours(-12), ZoneOffset.ofHours(14), ZoneOffset.UTC).forEach { offset ->
                TimeZone.setDefault(TimeZone.getTimeZone(offset))
                val timeSource = clock(ZoneId.systemDefault())

                listOf(1999, 2024, 2025).forEach { year ->
                    val finishedAt = finishedAtForYear(year, currentFinishedAt = null, timeSource = timeSource)!!

                    assertEquals("année $year sous $offset", year, yearOf(finishedAt, ZoneId.systemDefault()))
                }
            }
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun `l horodatage du 1er juillet reste dans la bonne annee dans tous les fuseaux`() {
        val finishedAt = finishedAtForYear(2024, currentFinishedAt = null, timeSource = clock(ZoneOffset.UTC))!!

        (-12..14).forEach { hours ->
            assertEquals("UTC$hours", 2024, Instant.ofEpochMilli(finishedAt).atZone(ZoneOffset.ofHours(hours)).year)
        }
    }
}
