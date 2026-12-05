package fr.cklla.feuillet.domain

import fr.cklla.feuillet.domain.model.NextVolume
import fr.cklla.feuillet.domain.model.ReadStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class NextVolumeCalculatorTest {

    @Test
    fun `rien de lu propose le premier tome`() {
        assertEquals(NextVolume.Available(1), computeNextVolume(volumeCount = 5, read = emptySet()))
    }

    @Test
    fun `propose le tome qui suit le dernier lu`() {
        assertEquals(NextVolume.Available(2), computeNextVolume(5, setOf(1)))
    }

    @Test
    fun `un trou dans l'historique n'est pas propose, on repart apres le plus avance`() {
        assertEquals(NextVolume.Available(4), computeNextVolume(5, setOf(1, 3)))
    }

    @Test
    fun `serie commencee au tome 3 propose la suite du tome 3`() {
        assertEquals(NextVolume.Available(4), computeNextVolume(5, setOf(3)))
    }

    @Test
    fun `tout lu vaut termine`() {
        assertEquals(NextVolume.Completed, computeNextVolume(3, setOf(1, 2, 3)))
    }

    @Test
    fun `le dernier tome lu seul suffit a terminer`() {
        assertEquals(NextVolume.Completed, computeNextVolume(3, setOf(3)))
    }

    @Test
    fun `un tome lu au-dela du nombre de tomes parus vaut termine`() {
        assertEquals(NextVolume.Completed, computeNextVolume(3, setOf(1, 5)))
    }

    @Test
    fun `le tome 0 n'est jamais propose`() {
        assertEquals(NextVolume.Available(1), computeNextVolume(3, emptySet()))
    }

    @Test
    fun `un tome 0 coche n'avance pas la position`() {
        assertEquals(NextVolume.Available(1), computeNextVolume(3, setOf(0)))
    }

    @Test
    fun `sans nombre de tomes parus le suivant n'est que probable`() {
        assertEquals(NextVolume.Unconfirmed(1), computeNextVolume(null, emptySet()))
        assertEquals(NextVolume.Unconfirmed(8), computeNextVolume(null, setOf(1, 7)))
    }

    @Test
    fun `statut - premier tome coche passe A lire a En cours`() {
        assertEquals(ReadStatus.EN_COURS, statusAfterVolumeChange(ReadStatus.A_LIRE, read = true, next = NextVolume.Available(2)))
    }

    @Test
    fun `statut - dernier tome paru passe a Lu`() {
        assertEquals(ReadStatus.LU, statusAfterVolumeChange(ReadStatus.EN_COURS, read = true, next = NextVolume.Completed))
    }

    @Test
    fun `statut - nombre de tomes inconnu n'autorise pas le passage a Lu`() {
        assertEquals(
            ReadStatus.EN_COURS,
            statusAfterVolumeChange(ReadStatus.A_LIRE, read = true, next = NextVolume.Unconfirmed(2)),
        )
        assertEquals(
            ReadStatus.EN_COURS,
            statusAfterVolumeChange(ReadStatus.EN_COURS, read = true, next = NextVolume.Unconfirmed(9)),
        )
    }

    @Test
    fun `statut - cocher un tome paru apres la derniere lecture repasse un livre Lu a En cours`() {
        assertEquals(ReadStatus.EN_COURS, statusAfterVolumeChange(ReadStatus.LU, read = true, next = NextVolume.Available(5)))
    }

    @Test
    fun `statut - cocher ne retrograde pas un livre Lu quand il ne reste rien de paru apres`() {
        listOf(NextVolume.Completed, NextVolume.Unconfirmed(5)).forEach { next ->
            assertEquals(ReadStatus.LU, statusAfterVolumeChange(ReadStatus.LU, read = true, next = next))
        }
    }

    @Test
    fun `statut - decocher repasse un livre Lu a En cours`() {
        assertEquals(ReadStatus.EN_COURS, statusAfterVolumeChange(ReadStatus.LU, read = false, next = NextVolume.Available(3)))
    }

    @Test
    fun `statut - decocher laisse A lire, En cours et Abandonne inchanges`() {
        listOf(ReadStatus.A_LIRE, ReadStatus.EN_COURS, ReadStatus.ABANDONNE).forEach { status ->
            assertEquals(status, statusAfterVolumeChange(status, read = false, next = NextVolume.Available(1)))
        }
    }

    @Test
    fun `statut - cocher ne sort pas un livre Abandonne de son statut`() {
        assertEquals(ReadStatus.ABANDONNE, statusAfterVolumeChange(ReadStatus.ABANDONNE, true, NextVolume.Available(4)))
        assertEquals(ReadStatus.ABANDONNE, statusAfterVolumeChange(ReadStatus.ABANDONNE, true, NextVolume.Unconfirmed(4)))
    }

    @Test
    fun `statut - le dernier tome paru lu fait quand meme passer un livre Abandonne a Lu`() {
        assertEquals(ReadStatus.LU, statusAfterVolumeChange(ReadStatus.ABANDONNE, true, NextVolume.Completed))
    }
}
