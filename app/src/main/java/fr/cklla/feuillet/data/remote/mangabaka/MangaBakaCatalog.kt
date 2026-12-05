package fr.cklla.feuillet.data.remote.mangabaka

import fr.cklla.feuillet.data.remote.readLimited
import retrofit2.HttpException
import java.io.IOException

/** Le plafond de requêtes est atteint, ou MangaBaka a demandé de patienter : rien n'a été envoyé (ou plus rien ne doit l'être). */
class MangaBakaRateLimitedException : IOException("Limite de requêtes MangaBaka")

/** Recherche de séries de manga, manhwa et manhua. Seuls ces types sont demandés : les romans viennent des catalogues français. */
class MangaBakaCatalog(
    private val api: MangaBakaApi,
    private val budget: RequestBudget,
) {
    suspend fun search(query: String): List<MangaBakaSeries> {
        val text = query.trim().take(MAX_QUERY_LENGTH)
        if (text.length < 2) return emptyList()
        if (!budget.tryAcquire()) throw MangaBakaRateLimitedException()
        val body = try {
            api.search(query = text, types = MangaBakaParser.MANGA_TYPES, limit = LIMIT)
        } catch (e: HttpException) {
            if (e.code() == 429) {
                val seconds = e.response()?.headers()?.get("Retry-After")?.toLongOrNull() ?: DEFAULT_RETRY_SECONDS
                budget.blockFor(seconds * 1000)
                throw MangaBakaRateLimitedException()
            }
            throw e
        }
        return body.use { MangaBakaParser.parse(it.readLimited(MAX_BODY_BYTES)) }
    }

    private companion object {
        const val LIMIT = 10
        const val MAX_QUERY_LENGTH = 200
        const val MAX_BODY_BYTES = 2L * 1024 * 1024
        const val DEFAULT_RETRY_SECONDS = 10L
    }
}
