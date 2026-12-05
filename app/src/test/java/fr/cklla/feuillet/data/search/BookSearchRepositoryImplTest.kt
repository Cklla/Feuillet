package fr.cklla.feuillet.data.search

import fr.cklla.feuillet.data.remote.bnf.BnfApi
import fr.cklla.feuillet.data.remote.bnf.BnfCatalog
import fr.cklla.feuillet.data.remote.mangabaka.MangaBakaApi
import fr.cklla.feuillet.data.remote.mangabaka.MangaBakaCatalog
import fr.cklla.feuillet.data.remote.mangabaka.RequestBudget
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.repository.SearchSource
import fr.cklla.feuillet.domain.util.TimeSource
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class BookSearchRepositoryImplTest {

    private fun bnfFixture(name: String) = checkNotNull(javaClass.getResource("/bnf/$name")).readText()
    private fun mbFixture(name: String) = checkNotNull(javaClass.getResource("/mangabaka/$name")).readText()

    private class FakeBnf(val answer: (String) -> String) : BnfApi {
        override suspend fun search(query: String, maximumRecords: Int): ResponseBody = answer(query).toResponseBody("text/xml".toMediaType())
    }

    private class FakeMangaBaka(val answer: (String) -> String) : MangaBakaApi {
        val queries = mutableListOf<String>()
        override suspend fun search(query: String, type: String, limit: Int): ResponseBody {
            queries += query
            return answer(query).toResponseBody("application/json".toMediaType())
        }
    }

    private fun repository(bnf: BnfApi, mb: MangaBakaApi) = BookSearchRepositoryImpl(
        BnfCatalog(bnf), MangaBakaCatalog(mb, RequestBudget(now = { 0L })), TimeSource { 1_800_000_000_000L },
    )

    @Test
    fun `les deux sources repondent et leurs resultats sont rapproches`() = runTest {
        val outcome = repository(
            FakeBnf { bnfFixture("pancreas.xml") },
            FakeMangaBaka { mbFixture("pancreas.json") },
        ).search("Je veux manger ton pancréas")
        assertTrue(outcome.unavailable.isEmpty())
        assertEquals(listOf(BookKind.MANGA, BookKind.ROMAN), outcome.results.map { it.kind })
    }

    @Test
    fun `une BnF muette n'empeche pas les manga de MangaBaka`() = runTest {
        val outcome = repository(
            FakeBnf { throw IOException("réseau") },
            FakeMangaBaka { mbFixture("punpun.json") },
        ).search("Punpun")
        assertEquals(setOf(SearchSource.BNF), outcome.unavailable)
        assertEquals("Bonne Nuit Punpun", outcome.results.single().title)
    }

    @Test
    fun `un MangaBaka muet n'empeche pas les romans de la BnF`() = runTest {
        val outcome = repository(
            FakeBnf { bnfFixture("ligne_verte.xml") },
            FakeMangaBaka { "<html>Bad gateway</html>" },
        ).search("La ligne verte")
        assertEquals(setOf(SearchSource.MANGABAKA), outcome.unavailable)
        assertTrue(outcome.results.isNotEmpty())
        assertTrue(outcome.results.all { it.kind == BookKind.ROMAN })
    }

    @Test
    fun `les deux sources muettes donnent une liste vide et les deux sources signalees`() = runTest {
        val outcome = repository(FakeBnf { throw IOException() }, FakeMangaBaka { throw IOException() }).search("Punpun")
        assertTrue(outcome.results.isEmpty())
        assertEquals(setOf(SearchSource.BNF, SearchSource.MANGABAKA), outcome.unavailable)
    }

    @Test
    fun `un ISBN de tome de manga retrouve la serie par le titre donne par la BnF`() = runTest {
        val mb = FakeMangaBaka { query -> if (query == "Je veux manger ton pancréas") mbFixture("pancreas.json") else mbFixture("vide.json") }
        val outcome = repository(FakeBnf { bnfFixture("isbn.xml") }, mb).search("978-2-8116-4993-7")
        assertEquals(listOf("978-2-8116-4993-7", "Je veux manger ton pancréas"), mb.queries)
        val manga = outcome.results.single()
        assertEquals(BookKind.MANGA, manga.kind)
        assertEquals(25933L, manga.mangabakaId)
    }

    @Test
    fun `un titre sans resultat ne declenche pas de seconde recherche MangaBaka`() = runTest {
        val mb = FakeMangaBaka { mbFixture("vide.json") }
        repository(FakeBnf { bnfFixture("vide.xml") }, mb).search("zzqxjwv introuvable")
        assertEquals(1, mb.queries.size)
    }
}
