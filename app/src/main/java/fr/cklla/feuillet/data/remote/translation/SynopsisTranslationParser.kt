package fr.cklla.feuillet.data.remote.translation

import fr.cklla.feuillet.domain.model.MAX_SYNOPSIS_LENGTH
import fr.cklla.feuillet.domain.repository.TranslationResult
import fr.cklla.feuillet.domain.search.cleanSourceText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** La réponse de la fonction n'est pas celle qu'on attend. */
class SynopsisTranslationParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Lecture de la réponse de `feuillet-traduction` : `{ original, translated, model }`, avec
 * `original: null` quand la source n'a pas de synopsis. « Pas de synopsis » est une réponse définitive,
 * enregistrée pour toujours : elle n'est donc reconnue que si `original` est présent et explicitement
 * nul. Un corps vide, une erreur en 200 ou toute autre forme est une panne, jamais cette réponse.
 * Le texte est revérifié comme tout ce qui vient d'ailleurs (HTML retiré, borne de la colonne).
 */
object SynopsisTranslationParser {

    private val json = Json

    fun parse(raw: String): TranslationResult {
        val body: JsonObject = try {
            json.parseToJsonElement(raw).jsonObject
        } catch (e: Exception) {
            throw SynopsisTranslationParseException("Réponse illisible", e)
        }
        val original = body["original"] ?: throw SynopsisTranslationParseException("Champ original absent")
        if (original is JsonNull) return TranslationResult.NoSynopsis
        if (original !is JsonPrimitive || !original.isString) throw SynopsisTranslationParseException("Champ original inattendu")
        val translated = (body["translated"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val text = cleanSourceText(translated) ?: throw SynopsisTranslationParseException("Traduction absente")
        if (text.length > MAX_SYNOPSIS_LENGTH) throw SynopsisTranslationParseException("Traduction trop longue")
        // `model` est nul quand la fonction n'a rien traduit (résumé déjà français).
        val automatic = body["model"].let { it is JsonPrimitive && it.isString }
        return TranslationResult.Translated(text, automatic)
    }
}
