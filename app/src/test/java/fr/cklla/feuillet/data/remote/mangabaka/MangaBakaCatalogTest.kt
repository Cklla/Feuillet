package fr.cklla.feuillet.data.remote.mangabaka

import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class MangaBakaCatalogTest {

    private class FakeApi(var answer: () -> ResponseBody) : MangaBakaApi {
        var calls = 0
        var lastTypes: List<String>? = null
        override suspend fun search(query: String, types: List<String>, limit: Int): ResponseBody {
            calls++
            lastTypes = types
            return answer()
        }
    }

    private var now = 0L
    private fun fixture(name: String) =
        checkNotNull(javaClass.getResource("/mangabaka/$name")).readText().toResponseBody("application/json".toMediaType())

    @Test
    fun `seuls les manga, manhwa et manhua sont demandes et la reponse est lue`() = runTest {
        val api = FakeApi { fixture("punpun.json") }
        val series = MangaBakaCatalog(api, RequestBudget(now = { now })).search("Bonne nuit Punpun")
        assertEquals(listOf("manga", "manhwa", "manhua"), api.lastTypes)
        assertEquals(1357L, series.single().id)
    }

    @Test
    fun `une saisie trop courte n'envoie rien`() = runTest {
        val api = FakeApi { fixture("vide.json") }
        assertTrue(MangaBakaCatalog(api, RequestBudget(now = { now })).search(" a ").isEmpty())
        assertEquals(0, api.calls)
    }

    @Test
    fun `apres un 429 les requetes suivantes sont retenues jusqu'a la fin du delai`() = runTest {
        val api = FakeApi {
            throw HttpException(
                Response.error<Any>(429, "".toResponseBody(null)).let { r ->
                    Response.error<Any>("".toResponseBody(null), r.raw().newBuilder().header("Retry-After", "10").build())
                },
            )
        }
        val catalog = MangaBakaCatalog(api, RequestBudget(now = { now }))
        try { catalog.search("Punpun"); fail("attendu : MangaBakaRateLimitedException") } catch (_: MangaBakaRateLimitedException) {}
        assertEquals(1, api.calls)

        try { catalog.search("Punpun"); fail("attendu : MangaBakaRateLimitedException") } catch (_: MangaBakaRateLimitedException) {}
        assertEquals("aucune requête pendant le délai", 1, api.calls)

        now = 10_000
        api.answer = { fixture("punpun.json") }
        assertEquals(1, catalog.search("Punpun").size)
    }

    @Test
    fun `le plafond local evite d'atteindre la limite du serveur`() = runTest {
        val api = FakeApi { fixture("vide.json") }
        val catalog = MangaBakaCatalog(api, RequestBudget(maxPerWindow = 2, now = { now }))
        catalog.search("un"); catalog.search("deux")
        try { catalog.search("trois"); fail("attendu : MangaBakaRateLimitedException") } catch (_: MangaBakaRateLimitedException) {}
        assertEquals(2, api.calls)
    }

    @Test
    fun `une autre erreur HTTP est remontee telle quelle`() = runTest {
        val api = FakeApi { throw HttpException(Response.error<Any>(503, "".toResponseBody(null))) }
        try {
            MangaBakaCatalog(api, RequestBudget(now = { now })).search("Punpun")
            fail("attendu : HttpException")
        } catch (e: HttpException) {
            assertEquals(503, e.code())
        }
    }
}
