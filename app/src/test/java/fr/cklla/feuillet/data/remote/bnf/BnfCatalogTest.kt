package fr.cklla.feuillet.data.remote.bnf

import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BnfCatalogTest {

    private class FakeApi(private val answers: (String) -> String) : BnfApi {
        val queries = mutableListOf<String>()
        override suspend fun search(query: String, maximumRecords: Int): ResponseBody {
            queries += query
            return answers(query).toResponseBody("text/xml".toMediaType())
        }
    }

    private fun fixture(name: String) = checkNotNull(javaClass.getResource("/bnf/$name")).readText()

    @Test
    fun `le titre seul suffit quand il trouve des notices`() = runTest {
        val api = FakeApi { fixture("pancreas.xml") }
        val page = BnfCatalog(api).search("Je veux manger ton pancréas")
        assertEquals(4, page.records.size)
        assertEquals(1, api.queries.size)
        assertTrue(api.queries.single().startsWith("bib.title all"))
    }

    @Test
    fun `sans resultat par le titre la saisie est cherchee dans tout le catalogue`() = runTest {
        val api = FakeApi { query -> if (query.startsWith("bib.title")) fixture("vide.xml") else fixture("ligne_verte.xml") }
        val page = BnfCatalog(api).search("Ligne verte Stephen King")
        assertEquals(2, api.queries.size)
        assertTrue(api.queries[1].startsWith("bib.anywhere all"))
        assertTrue(page.records.isNotEmpty())
    }

    @Test
    fun `un ISBN n'est cherche qu'une fois`() = runTest {
        val api = FakeApi { fixture("vide.xml") }
        BnfCatalog(api).search("978-2-8116-4993-7")
        assertEquals(1, api.queries.size)
    }

    @Test
    fun `une saisie trop courte n'envoie rien`() = runTest {
        val api = FakeApi { fixture("vide.xml") }
        assertTrue(BnfCatalog(api).search("a").records.isEmpty())
        assertEquals(0, api.queries.size)
    }
}
