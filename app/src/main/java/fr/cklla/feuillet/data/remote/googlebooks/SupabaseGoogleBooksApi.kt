package fr.cklla.feuillet.data.remote.googlebooks

import fr.cklla.feuillet.data.remote.mangabaka.RequestBudget
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.functions.functions
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException

/** Le plafond local de requêtes est atteint : rien n'a été envoyé. */
class GoogleBooksBudgetException : IOException("Limite de requêtes Google Books")

/**
 * Appelle la fonction avec la session de l'utilisateur (le client Supabase y joint son jeton) : un appel
 * sans session est refusé par la plateforme. Le plafond local évite qu'une boucle de l'application ne
 * consomme le quota de la clé.
 */
class SupabaseGoogleBooksApi(
    private val client: SupabaseClient,
    private val budget: RequestBudget,
) : GoogleBooksApi {

    override suspend fun search(query: String): List<GoogleBookHit> = call("query", query.trim().take(MAX_QUERY_LENGTH))

    override suspend fun byIsbn(isbn13: String): List<GoogleBookHit> = call("isbn13", isbn13)

    private suspend fun call(field: String, value: String): List<GoogleBookHit> {
        if (!budget.tryAcquire()) throw GoogleBooksBudgetException()
        val response = client.functions.invoke(function = FUNCTION, body = buildJsonObject { put(field, value) })
        return GoogleBooksParser.parse(response.bodyAsText())
    }

    private companion object {
        const val FUNCTION = "feuillet-google-books"
        const val MAX_QUERY_LENGTH = 200
    }
}
