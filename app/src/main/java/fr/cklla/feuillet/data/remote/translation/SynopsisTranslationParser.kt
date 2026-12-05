package fr.cklla.feuillet.data.remote.translation

import fr.cklla.feuillet.domain.model.MAX_SYNOPSIS_LENGTH
import fr.cklla.feuillet.domain.repository.TranslationResult
import fr.cklla.feuillet.domain.search.cleanSourceText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** La réponse de la fonction n'est pas celle qu'on attend. */
class SynopsisTranslationParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Lecture de la réponse de `feuillet-traduction` : `{ original, translated, model }`, avec
 * `original: null` quand la source n'a pas de synopsis. Le texte est revérifié comme tout ce qui vient
 * d'ailleurs (HTML retiré, borne de la colonne) : une réponse sans traduction exploitable n'est jamais
 * prise pour « pas de synopsis ».
 */
object SynopsisTranslationParser {

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private class Body(val original: String? = null, val translated: String? = null)

    fun parse(raw: String): TranslationResult {
        val body = try {
            json.decodeFromString<Body>(raw)
        } catch (e: Exception) {
            throw SynopsisTranslationParseException("Réponse illisible", e)
        }
        if (body.original == null) return TranslationResult.NoSynopsis
        val text = cleanSourceText(body.translated)
            ?: throw SynopsisTranslationParseException("Traduction absente")
        if (text.length > MAX_SYNOPSIS_LENGTH) throw SynopsisTranslationParseException("Traduction trop longue")
        return TranslationResult.Translated(text)
    }
}
