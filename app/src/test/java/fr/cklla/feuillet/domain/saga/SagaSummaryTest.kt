package fr.cklla.feuillet.domain.saga

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Saga
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SagaSummaryTest {

    private val potter = Saga(id = "potter", title = "Harry Potter")
    private val dune = Saga(id = "dune", title = "Le Cycle de Dune")

    private fun tome(
        id: String,
        sagaId: String?,
        position: Int?,
        status: ReadStatus = ReadStatus.A_LIRE,
        title: String = "Tome $id",
        cover: String? = null,
        authors: List<String> = emptyList(),
    ) = Book(
        id = id, kind = BookKind.ROMAN, title = title, status = status,
        sagaId = sagaId, sagaPosition = position, coverUrl = cover, authors = authors,
    )

    @Test
    fun `les tomes sont classes par rang, ceux sans rang a la fin par titre`() {
        val books = listOf(
            tome("c", "potter", null, title = "Les Contes de Beedle"),
            tome("b", "potter", 2),
            tome("a", "potter", 1),
            tome("z", "potter", null, title = "Animaux fantastiques"),
        )

        assertEquals(listOf("a", "b", "z", "c"), orderedTomes(books, "potter").map { it.id })
    }

    @Test
    fun `seuls les tomes de la saga demandee sont gardes`() {
        val books = listOf(tome("a", "potter", 1), tome("b", "dune", 1), tome("c", null, null))

        assertEquals(listOf("a"), orderedTomes(books, "potter").map { it.id })
    }

    @Test
    fun `un manga n'est jamais un tome de saga`() {
        val manga = Book(id = "m", kind = BookKind.MANGA, title = "Berserk", status = ReadStatus.LU, sagaId = "potter")

        assertTrue(orderedTomes(listOf(manga), "potter").isEmpty())
    }

    @Test
    fun `une saga sans tome n'est pas listee et les autres sont classees par titre sans article`() {
        val summaries = sagaSummaries(
            sagas = listOf(potter, dune, Saga(id = "vide", title = "Aucun tome")),
            books = listOf(tome("a", "potter", 1), tome("b", "dune", 1)),
        )

        assertEquals(listOf("dune", "potter"), summaries.map { it.saga.id })
    }

    @Test
    fun `la progression compte les tomes lus parmi ceux de la bibliotheque`() {
        val summary = sagaSummaries(
            listOf(potter),
            listOf(
                tome("a", "potter", 1, ReadStatus.LU),
                tome("b", "potter", 2, ReadStatus.LU),
                tome("c", "potter", 3, ReadStatus.EN_COURS),
                tome("d", "potter", 4, ReadStatus.ABANDONNE),
            ),
        ).single()

        assertEquals(2, summary.readCount)
        assertEquals(4, summary.totalCount)
    }

    @Test
    fun `la couverture de la saga, sinon celle du premier tome qui en a une`() {
        val books = listOf(tome("a", "potter", 1), tome("b", "potter", 2, cover = "https://x/b.jpg"), tome("c", "potter", 3, cover = "https://x/c.jpg"))

        assertEquals("https://x/b.jpg", sagaSummaries(listOf(potter), books).single().coverUrl)
        assertEquals("https://x/own.jpg", sagaSummaries(listOf(potter.copy(coverUrl = "https://x/own.jpg")), books).single().coverUrl)
        assertNull(sagaSummaries(listOf(potter), listOf(tome("a", "potter", 1))).single().coverUrl)
    }

    @Test
    fun `l'auteur est celui du premier tome qui en a un`() {
        val books = listOf(tome("a", "potter", 1), tome("b", "potter", 2, authors = listOf("J. K. Rowling")))

        assertEquals("J. K. Rowling", sagaSummaries(listOf(potter), books).single().author)
    }

    @Test
    fun `une saga repond a un statut des qu'un de ses tomes l'a`() {
        val summary = sagaSummaries(
            listOf(potter),
            listOf(tome("a", "potter", 1, ReadStatus.LU), tome("b", "potter", 2, ReadStatus.A_LIRE)),
        ).single()

        assertTrue(summary.hasTomeWith(ReadStatus.LU))
        assertTrue(summary.hasTomeWith(ReadStatus.A_LIRE))
        assertFalse(summary.hasTomeWith(ReadStatus.ABANDONNE))
    }

    @Test
    fun `une saga est retrouvee par son titre sans tenir compte des accents, de la casse ni de l'article`() {
        val sagas = listOf(potter, Saga(id = "ligne", title = "La Ligne verte"), Saga(id = "naus", title = "Nausicaä"))

        assertEquals("potter", findSagaByTitle(sagas, " harry   POTTER ")?.id)
        assertEquals("ligne", findSagaByTitle(sagas, "ligne verte")?.id)
        assertEquals("naus", findSagaByTitle(sagas, "Nausicaa")?.id)
        assertNull(findSagaByTitle(sagas, "Harry"))
        assertNull(findSagaByTitle(sagas, "   "))
    }
}
