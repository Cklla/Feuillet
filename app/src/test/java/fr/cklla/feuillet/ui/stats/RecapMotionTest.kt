package fr.cklla.feuillet.ui.stats

import androidx.compose.ui.graphics.Color
import fr.cklla.feuillet.domain.model.BookKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecapMotionTest {

    @Test
    fun `une animation n'a pas commence avant son delai`() {
        assertEquals(0f, entryProgress(timeMillis = 100f, delayMillis = 120, durationMillis = 400), 0f)
    }

    @Test
    fun `une animation est terminee apres delai et duree`() {
        assertEquals(1f, entryProgress(timeMillis = 520f, delayMillis = 120, durationMillis = 400), 0f)
        assertEquals(1f, entryProgress(timeMillis = 5_000f, delayMillis = 120, durationMillis = 400), 0f)
    }

    @Test
    fun `l'avancement est croissant et ralentit en fin de course`() {
        val samples = (0..10).map { entryProgress(it * 40f, delayMillis = 0, durationMillis = 400) }

        assertEquals(samples.sorted(), samples)
        val firstStep = samples[1] - samples[0]
        val lastStep = samples[10] - samples[9]
        assertTrue("démarre vite : $firstStep", firstStep > lastStep)
    }

    @Test
    fun `la ligne de temps couvre chaque animation d'entree`() {
        val ends = buildList {
            add(RecapMotion.TITLE_DELAY + RecapMotion.TITLE_DURATION)
            add(RecapMotion.KEY_FIGURE_DELAY + RecapMotion.KEY_FIGURE_DURATION)
            add(RecapMotion.COUNT_DELAY + RecapMotion.COUNT_DURATION)
            add(RecapMotion.RING_DELAY + RecapMotion.RING_DURATION)
            add(RecapMotion.DETAIL_DELAY + RecapMotion.DETAIL_DURATION + 3 * RecapMotion.DETAIL_STAGGER)
            repeat(RecapMotion.COVER_DELAYS.size) { add(RecapMotion.coverDelay(it) + RecapMotion.COVER_DURATION) }
        }

        assertTrue(ends.max() <= RecapMotion.ENTRY_TIMELINE)
    }

    @Test
    fun `les couvertures au-dela de la troisieme reprennent le dernier delai`() {
        assertEquals(240, RecapMotion.coverDelay(0))
        assertEquals(320, RecapMotion.coverDelay(1))
        assertEquals(400, RecapMotion.coverDelay(2))
        assertEquals(400, RecapMotion.coverDelay(9))
    }

    @Test
    fun `le comptage va de 0 au total par entiers`() {
        assertEquals(0, countUpValue(19, 0f))
        assertEquals(10, countUpValue(19, 0.5f))
        assertEquals(19, countUpValue(19, 1f))
    }

    @Test
    fun `seule une echelle d'animation a zero reduit les animations`() {
        assertTrue(isReducedMotion(0f))
        assertFalse(isReducedMotion(0.5f))
        assertFalse(isReducedMotion(1f))
    }

    private val roman = DonutSegment(BookKind.ROMAN, startAngle = -90f, sweepAngle = 270f)
    private val manga = DonutSegment(BookKind.MANGA, startAngle = 180f, sweepAngle = 90f)

    @Test
    fun `l'anneau est vide au depart et complet a la fin`() {
        assertEquals(0f, revealedSweep(roman, 0f), 0f)
        assertEquals(270f, revealedSweep(roman, 1f), 0f)
        assertEquals(90f, revealedSweep(manga, 1f), 0f)
    }

    @Test
    fun `le balayage revele les segments dans l'ordre`() {
        // 180° balayés sur 360° : le premier segment est à demi dessiné, le suivant pas encore.
        assertEquals(180f, revealedSweep(roman, 0.5f), 0.001f)
        assertEquals(0f, revealedSweep(manga, 0.5f), 0f)
        // 0,875 × 360° = 315° : le second segment (270° à 360°) est entamé de 45°.
        assertEquals(45f, revealedSweep(manga, 0.875f), 0.001f)
    }

    @Test
    fun `une page est opaque en place et transparente une page plus loin`() {
        assertEquals(1f, pageFadeAlpha(0f), 0f)
        assertEquals(0.5f, pageFadeAlpha(0.5f), 0f)
        assertEquals(0.5f, pageFadeAlpha(-0.5f), 0f)
        assertEquals(0f, pageFadeAlpha(1f), 0f)
        assertEquals(0f, pageFadeAlpha(-2f), 0f)
    }

    @Test
    fun `le fond parcourt la part reduite du deplacement de la page`() {
        val width = 1_000f
        // Le pager déplace la page de -offset × largeur ; avec la compensation, le fond bouge de FACTOR × ce déplacement.
        val pageShift = -0.5f * width
        val backgroundShift = pageShift + parallaxCompensation(0.5f, width)

        assertEquals(RecapMotion.PARALLAX_FACTOR * pageShift, backgroundShift, 0.001f)
        assertEquals(0f, parallaxCompensation(0f, width), 0f)
    }

    @Test
    fun `le grain est identique d'un lancement a l'autre`() {
        val teinte = Color(0xFFEDE8FF)

        assertEquals(grainPixels(16, RecapMotion.GRAIN_SEED, teinte).toList(), grainPixels(16, RecapMotion.GRAIN_SEED, teinte).toList())
    }

    @Test
    fun `le grain garde la teinte et varie en opacite`() {
        val pixels = grainPixels(32, RecapMotion.GRAIN_SEED, Color(0xFFEDE8FF))

        assertEquals(32 * 32, pixels.size)
        assertTrue(pixels.all { (it and 0x00FFFFFF) == 0xEDE8FF })
        assertTrue(pixels.map { it ushr 24 }.distinct().size > 100)
    }
}
