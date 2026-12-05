package fr.cklla.feuillet.data.remote.translation

import fr.cklla.feuillet.data.remote.mangabaka.RequestBudget
import fr.cklla.feuillet.domain.repository.SynopsisTranslator
import fr.cklla.feuillet.domain.repository.TranslationResult
import fr.cklla.feuillet.domain.repository.TranslationSource
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.functions.functions
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException

/** Le plafond local de traductions est atteint : rien n'a été envoyé. */
class TranslationBudgetException : IOException("Limite de traductions")

/**
 * Appelle la fonction avec la session de l'utilisateur (le client Supabase y joint son jeton). Chaque
 * traduction coûte : le plafond local borne ce qu'une boucle de l'application pourrait demander, en
 * plus de la règle « une demande par déroulé » de l'écran. Aucun nouvel essai automatique.
 */
class SupabaseSynopsisTranslator(
    private val client: SupabaseClient,
    private val budget: RequestBudget,
) : SynopsisTranslator {

    override suspend fun translate(source: TranslationSource, id: String): TranslationResult {
        if (!budget.tryAcquire()) throw TranslationBudgetException()
        val body = buildJsonObject {
            put("source", source.name)
            // MangaBaka : identifiant entier ; Google Books : identifiant de volume (texte).
            when (source) {
                TranslationSource.MANGABAKA -> put("id", JsonPrimitive(id.toLong()))
                TranslationSource.GOOGLE_BOOKS -> put("id", id)
            }
        }
        val response = client.functions.invoke(function = FUNCTION, body = body)
        return SynopsisTranslationParser.parse(response.bodyAsText())
    }

    private companion object {
        const val FUNCTION = "feuillet-traduction"
    }
}
