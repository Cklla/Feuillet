package fr.cklla.feuillet.domain.cover

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.repository.CoverLookup
import fr.cklla.feuillet.domain.search.SearchResult
import fr.cklla.feuillet.domain.util.TimeSource
import fr.cklla.feuillet.testing.FakeBookRepository
import fr.cklla.feuillet.testing.FakeCoverAttempts
import fr.cklla.feuillet.testing.FakeCoverSearch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RefreshCoverUseCaseTest {

    private var now = 1_800_000_000_000L
    private val time = TimeSource { now }
    private val roman = Book(
        id = "b1", kind = BookKind.ROMAN, title = "Shining", authors = listOf("Stephen King"),
        isbn13 = "9782253035596", status = ReadStatus.A_LIRE,
    )
    private val repo = FakeBookRepository(MutableStateFlow(listOf(roman)))
    private val search = FakeCoverSearch()
    private val attempts = FakeCoverAttempts()
    private val useCase = RefreshCoverUseCase(repo, search, attempts, time)

    private fun found(url: String? = "https://books.google.com/c?id=g1", id: String? = "g1") =
        { r: SearchResult -> CoverLookup.Done(r.copy(coverUrl = url, googleBooksId = id)) }

    @Test
    fun `une couverture trouvee est ecrite avec l'identifiant Google`() = runTest {
        search.answer = found()

        useCase("b1")

        val book = repo.library.value.single()
        assertEquals("https://books.google.com/c?id=g1", book.coverUrl)
        assertEquals("g1", book.googleBooksId)
        assertEquals("9782253035596", search.lookups.single().isbn13)
        assertTrue(attempts.marks.isEmpty())
    }

    @Test
    fun `rien n'est cherche pour un manga, pour un livre qui a une couverture ou pour un livre disparu`() = runTest {
        repo.library.value = listOf(
            roman.copy(id = "m", kind = BookKind.MANGA),
            roman.copy(id = "c", coverUrl = "https://exemple.test/c.jpg"),
        )

        useCase("m"); useCase("c"); useCase("absent")

        assertTrue(search.lookups.isEmpty())
        assertTrue(repo.calls.isEmpty())
    }

    @Test
    fun `sans resultat l'essai est memorise et n'est pas relance avant sept jours`() = runTest {
        search.answer = found(url = null, id = null)

        useCase("b1")
        assertEquals(now, attempts.marks["b1"])
        assertNull(repo.library.value.single().coverUrl)

        now += COVER_RETRY_DELAY_MILLIS - 1
        useCase("b1")
        assertEquals(1, search.lookups.size)

        now += 1
        useCase("b1")
        assertEquals(2, search.lookups.size)
    }

    @Test
    fun `une panne ne consomme pas l'essai et la fois suivante reessaie`() = runTest {
        search.answer = { CoverLookup.Failed }
        useCase("b1")
        assertTrue(attempts.marks.isEmpty())
        assertTrue(repo.calls.isEmpty())

        search.answer = found()
        useCase("b1")
        assertEquals(2, search.lookups.size)
        assertEquals("https://books.google.com/c?id=g1", repo.library.value.single().coverUrl)
    }

    @Test
    fun `une adresse qui n'est pas en https n'est pas ecrite et compte comme un essai`() = runTest {
        search.answer = found(url = "http://exemple.test/c.jpg")

        useCase("b1")

        assertNull(repo.library.value.single().coverUrl)
        assertTrue(repo.calls.isEmpty())
        assertEquals(now, attempts.marks["b1"])
    }
}
