package fr.cklla.feuillet.data.search

import fr.cklla.feuillet.data.remote.bnf.BnfApi
import fr.cklla.feuillet.data.remote.bnf.BnfCatalog
import fr.cklla.feuillet.data.remote.googlebooks.GoogleBookHit
import fr.cklla.feuillet.data.remote.googlebooks.GoogleBooksApi
import fr.cklla.feuillet.data.remote.mangabaka.MangaBakaApi
import fr.cklla.feuillet.data.remote.mangabaka.MangaBakaCatalog
import fr.cklla.feuillet.data.remote.mangabaka.RequestBudget
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.repository.CoverLookup
import fr.cklla.feuillet.domain.repository.SearchSource
import fr.cklla.feuillet.domain.search.SearchResult
import fr.cklla.feuillet.domain.util.TimeSource
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        override suspend fun search(query: String, types: List<String>, limit: Int): ResponseBody {
            queries += query
            return answer(query).toResponseBody("application/json".toMediaType())
        }
    }

    private class FakeGoogle(
        var hits: (String) -> List<GoogleBookHit> = { emptyList() },
    ) : GoogleBooksApi {
        val calls = mutableListOf<String>()
        override suspend fun search(query: String): List<GoogleBookHit> { calls += "q:$query"; return hits(query) }
        override suspend fun byIsbn(isbn13: String): List<GoogleBookHit> { calls += "isbn:$isbn13"; return hits(isbn13) }
    }

    private fun hit(id: String, title: String, isbn13: String? = null, cover: String? = "https://books.google.com/c?id=$id") =
        GoogleBookHit(id, title, listOf("Auteur"), "Éditeur", 2020, isbn13, cover)

    private fun repository(bnf: BnfApi, mb: MangaBakaApi, google: GoogleBooksApi = FakeGoogle()) = BookSearchRepositoryImpl(
        BnfCatalog(bnf), MangaBakaCatalog(mb, RequestBudget(now = { 0L })), google, TimeSource { 1_800_000_000_000L },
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

    @Test
    fun `Google Books n'est pas interroge quand la BnF a des notices`() = runTest {
        val google = FakeGoogle()
        repository(FakeBnf { bnfFixture("ligne_verte.xml") }, FakeMangaBaka { mbFixture("vide.json") }, google).search("La ligne verte")
        assertTrue(google.calls.isEmpty())
    }

    @Test
    fun `une BnF sans resultat laisse Google Books proposer des romans`() = runTest {
        val google = FakeGoogle { listOf(hit("g1", "Un livre récent", "9782070360024")) }
        val outcome = repository(FakeBnf { bnfFixture("vide.xml") }, FakeMangaBaka { mbFixture("vide.json") }, google).search("Un livre récent")
        val roman = outcome.results.single()
        assertEquals(BookKind.ROMAN, roman.kind)
        assertEquals("gb:g1", roman.key)
        assertEquals("g1", roman.googleBooksId)
        assertEquals("https://books.google.com/c?id=g1", roman.coverUrl)
        assertEquals(listOf("q:Un livre récent"), google.calls)
        assertTrue(outcome.unavailable.isEmpty())
    }

    @Test
    fun `une BnF muette aussi, et un ISBN est cherche par ISBN`() = runTest {
        val google = FakeGoogle { listOf(hit("g2", "Autre livre")) }
        val outcome = repository(FakeBnf { throw IOException() }, FakeMangaBaka { mbFixture("vide.json") }, google).search("978-2-07-036002-4")
        assertEquals(listOf("isbn:9782070360024"), google.calls)
        assertEquals(setOf(SearchSource.BNF), outcome.unavailable)
        assertEquals(1, outcome.results.size)
    }

    @Test
    fun `un secours muet est signale sans faire echouer la recherche`() = runTest {
        val google = FakeGoogle { throw IOException("quota") }
        val outcome = repository(FakeBnf { bnfFixture("vide.xml") }, FakeMangaBaka { mbFixture("punpun.json") }, google).search("Punpun")
        assertTrue(SearchSource.GOOGLE_BOOKS in outcome.unavailable)
        assertEquals("Bonne Nuit Punpun", outcome.results.single().title)
    }

    @Test
    fun `les tomes de manga reconnus par MangaBaka ne reviennent pas du secours comme des romans`() = runTest {
        val google = FakeGoogle { listOf(hit("m1", "Bonne nuit Punpun tome 1"), hit("m2", "Bonne nuit Punpun"), hit("r1", "Punpun et moi")) }
        val outcome = repository(FakeBnf { bnfFixture("vide.xml") }, FakeMangaBaka { mbFixture("punpun.json") }, google).search("Punpun")
        assertEquals(listOf("mb:1357", "gb:r1"), outcome.results.map { it.key })
    }

    @Test
    fun `la couverture d'un roman est cherchee par ISBN`() = runTest {
        val google = FakeGoogle { listOf(hit("g3", "Shining", "9782253035596")) }
        val roman = SearchResult(key = "bnf:x", kind = BookKind.ROMAN, title = "Shining", isbn13 = "9782253035596")
        val enriched = repository(FakeBnf { bnfFixture("vide.xml") }, FakeMangaBaka { mbFixture("vide.json") }, google).withCover(roman)
        assertEquals("https://books.google.com/c?id=g3", enriched.coverUrl)
        assertEquals("g3", enriched.googleBooksId)
        assertEquals(listOf("isbn:9782253035596"), google.calls)
    }

    @Test
    fun `par ISBN, la premiere fiche qui a une couverture est retenue`() = runTest {
        val google = FakeGoogle { listOf(hit("sans", "Shining", "9782253035596", cover = null), hit("avec", "Shining", "9782253035596")) }
        val roman = SearchResult(key = "bnf:x", kind = BookKind.ROMAN, title = "Shining", isbn13 = "9782253035596")
        val enriched = repository(FakeBnf { bnfFixture("vide.xml") }, FakeMangaBaka { mbFixture("vide.json") }, google).withCover(roman)
        assertEquals("https://books.google.com/c?id=avec", enriched.coverUrl)
        assertEquals("avec", enriched.googleBooksId)
        assertEquals(listOf("isbn:9782253035596"), google.calls)
    }

    @Test
    fun `sans couverture pour cet ISBN, le meme livre d'une autre edition en fournit une`() = runTest {
        val google = FakeGoogle { q ->
            if (q.startsWith("978")) listOf(hit("isbn", "Les terres closes", q, cover = null))
            else listOf(hit("autre-livre", "Les cités divines"), hit("autre-edition", "Les terres closes"))
        }
        val roman = SearchResult(
            key = "bnf:x", kind = BookKind.ROMAN, title = "Les terres closes",
            authors = listOf("Auteur"), isbn13 = "9782226470614",
        )
        val enriched = repository(FakeBnf { bnfFixture("vide.xml") }, FakeMangaBaka { mbFixture("vide.json") }, google).withCover(roman)
        assertEquals("https://books.google.com/c?id=autre-edition", enriched.coverUrl)
        assertEquals("autre-edition", enriched.googleBooksId)
        assertEquals(listOf("isbn:9782226470614", "q:Les terres closes Auteur"), google.calls)
    }

    @Test
    fun `un titre de fiche suivi du rang du tome est accepte quand le rang correspond`() = runTest {
        val google = FakeGoogle { q ->
            if (q.startsWith("978")) listOf(hit("isbn", "Les Maîtres enlumineurs Tome 1", q, cover = null))
            else listOf(
                hit("sans", "Les Maîtres enlumineurs L'intégrale", cover = null),
                hit("tome2", "Les Maîtres enlumineurs - tome 2"),
                hit("tome1", "Les Maîtres enlumineurs - tome 1"),
            )
        }
        val roman = SearchResult(
            key = "bnf:x", kind = BookKind.ROMAN, title = "Les maîtres enlumineurs",
            authors = listOf("Auteur"), isbn13 = "9782226441515",
        )
        val repo = repository(FakeBnf { bnfFixture("vide.xml") }, FakeMangaBaka { mbFixture("vide.json") }, google)
        assertEquals("tome1", repo.withCover(roman).googleBooksId)
        // Un rang connu différent écarte la fiche « tome 1 » ; seule la fiche du bon tome convient.
        assertEquals("tome2", repo.withCover(roman.copy(sagaPosition = 2)).googleBooksId)
        assertNull(repo.withCover(roman.copy(sagaPosition = 3)).coverUrl)
    }

    @Test
    fun `une autre edition d'un auteur different n'est pas acceptee`() = runTest {
        val google = FakeGoogle { q ->
            if (q.startsWith("978")) emptyList()
            else listOf(GoogleBookHit("homonyme", "Les terres closes", listOf("Quelqu'un Dautre"), null, 2001, null, "https://books.google.com/c?id=homonyme"))
        }
        val roman = SearchResult(key = "bnf:x", kind = BookKind.ROMAN, title = "Les terres closes", authors = listOf("Robert Jackson Bennett"), isbn13 = "9782226470614")
        val enriched = repository(FakeBnf { bnfFixture("vide.xml") }, FakeMangaBaka { mbFixture("vide.json") }, google).withCover(roman)
        assertNull(enriched.coverUrl)
    }

    @Test
    fun `sans ISBN seule une couverture d'un livre de meme titre est acceptee`() = runTest {
        val roman = SearchResult(key = "bnf:x", kind = BookKind.ROMAN, title = "Shining", authors = listOf("Stephen King"))
        val autre = FakeGoogle { listOf(hit("g4", "L'enfant lumière")) }
        assertEquals(roman, repository(FakeBnf { bnfFixture("vide.xml") }, FakeMangaBaka { mbFixture("vide.json") }, autre).withCover(roman))
        val bon = FakeGoogle { listOf(hit("g5", "SHINING")) }
        assertEquals("g5", repository(FakeBnf { bnfFixture("vide.xml") }, FakeMangaBaka { mbFixture("vide.json") }, bon).withCover(roman).googleBooksId)
        assertEquals(listOf("q:Shining Stephen King"), bon.calls)
    }

    @Test
    fun `lookupCover distingue une panne d'une absence de couverture`() = runTest {
        val roman = SearchResult(key = "bnf:x", kind = BookKind.ROMAN, title = "Shining", isbn13 = "9782253035596")
        fun repo(google: FakeGoogle) = repository(FakeBnf { bnfFixture("vide.xml") }, FakeMangaBaka { mbFixture("vide.json") }, google)

        assertEquals(CoverLookup.Failed, repo(FakeGoogle { throw IOException("quota") }).lookupCover(roman))

        val sansCouverture = repo(FakeGoogle { emptyList() }).lookupCover(roman) as CoverLookup.Done
        assertNull(sansCouverture.result.coverUrl)

        // L'ISBN répond sans couverture, puis la recherche par titre tombe en panne : rien ne prouve qu'il n'y en a pas.
        val enPanneTardive = FakeGoogle { q -> if (q.startsWith("978")) listOf(hit("g", "Shining", q, cover = null)) else throw IOException("quota") }
        assertEquals(CoverLookup.Failed, repo(enPanneTardive).lookupCover(roman))
    }

    @Test
    fun `la couverture n'est pas redemandee ni pour un manga ni quand elle existe, et une panne laisse le roman intact`() = runTest {
        val google = FakeGoogle { throw IOException("quota") }
        val repo = repository(FakeBnf { bnfFixture("vide.xml") }, FakeMangaBaka { mbFixture("vide.json") }, google)
        val manga = SearchResult(key = "mb:1", kind = BookKind.MANGA, title = "Punpun")
        val avecCouverture = SearchResult(key = "bnf:x", kind = BookKind.ROMAN, title = "Shining", coverUrl = "https://exemple.test/c.jpg")
        val enPanne = SearchResult(key = "bnf:y", kind = BookKind.ROMAN, title = "Shining", isbn13 = "9782253035596")
        assertEquals(manga, repo.withCover(manga))
        assertEquals(avecCouverture, repo.withCover(avecCouverture))
        assertEquals(enPanne, repo.withCover(enPanne))
        assertEquals(listOf("isbn:9782253035596"), google.calls)
    }
}
