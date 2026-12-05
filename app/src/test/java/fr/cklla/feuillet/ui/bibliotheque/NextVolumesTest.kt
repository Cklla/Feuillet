package fr.cklla.feuillet.ui.bibliotheque

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class NextVolumesTest {

    private fun manga(id: String, status: ReadStatus = ReadStatus.EN_COURS, volumeCount: Int? = 5) =
        Book(id = id, kind = BookKind.MANGA, title = id, status = status, volumeCount = volumeCount)

    @Test
    fun `un manga en cours propose le tome qui suit le dernier lu`() {
        assertEquals(mapOf("a" to 3), nextVolumes(listOf(manga("a")), mapOf("a" to setOf(1, 2))))
    }

    @Test
    fun `un manga en cours sans tome lu propose le tome 1`() {
        assertEquals(mapOf("a" to 1), nextVolumes(listOf(manga("a")), emptyMap()))
    }

    @Test
    fun `sans nombre de tomes parus le suivant probable est propose`() {
        assertEquals(mapOf("a" to 8), nextVolumes(listOf(manga("a", volumeCount = null)), mapOf("a" to setOf(7))))
    }

    @Test
    fun `plus rien a lire apres le dernier tome paru`() {
        assertEquals(emptyMap<String, Int>(), nextVolumes(listOf(manga("a", volumeCount = 2)), mapOf("a" to setOf(1, 2))))
    }

    @Test
    fun `seuls les manga en cours ont un prochain tome`() {
        val books = listOf(
            manga("lire", ReadStatus.A_LIRE),
            manga("lu", ReadStatus.LU),
            manga("abandonne", ReadStatus.ABANDONNE),
            Book(id = "roman", kind = BookKind.ROMAN, title = "Roman", status = ReadStatus.EN_COURS),
        )

        assertEquals(emptyMap<String, Int>(), nextVolumes(books, emptyMap()))
    }

    @Test
    fun `les tomes lus d'une serie ne se melangent pas avec ceux d'une autre`() {
        val books = listOf(manga("a"), manga("b"))

        assertEquals(mapOf("a" to 4, "b" to 1), nextVolumes(books, mapOf("a" to setOf(3))))
    }
}
