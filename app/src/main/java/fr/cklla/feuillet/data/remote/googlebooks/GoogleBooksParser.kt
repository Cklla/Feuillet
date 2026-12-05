package fr.cklla.feuillet.data.remote.googlebooks

import fr.cklla.feuillet.domain.model.coverUrlOrNull
import fr.cklla.feuillet.domain.model.isbn13OrNull
import fr.cklla.feuillet.domain.search.cleanSourceText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** La réponse de la fonction n'est pas celle qu'on attend. */
class GoogleBooksParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Lecture de la réponse de la fonction `feuillet-google-books`. La fonction a déjà réduit et nettoyé
 * les données, mais l'application ne s'y fie pas : chaque livre est revérifié (identifiant, titre non
 * vide, couverture en `https://`) et un livre mal formé est ignoré sans perdre les autres.
 */
object GoogleBooksParser {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val ID_REGEX = Regex("^[A-Za-z0-9_-]{1,100}$")

    @Serializable
    private class Hit(
        val id: String,
        val title: String,
        val authors: List<String> = emptyList(),
        val publisher: String? = null,
        val year: Int? = null,
        val isbn13: String? = null,
        val coverUrl: String? = null,
    )

    fun parse(body: String): List<GoogleBookHit> {
        val items = try {
            json.parseToJsonElement(body).jsonObject["items"]?.jsonArray
        } catch (e: Exception) {
            throw GoogleBooksParseException("Réponse Google Books illisible", e)
        } ?: throw GoogleBooksParseException("Réponse Google Books sans liste")
        return items.mapNotNull { element ->
            val hit = try {
                json.decodeFromJsonElement(Hit.serializer(), element as? JsonObject ?: return@mapNotNull null)
            } catch (_: Exception) {
                return@mapNotNull null
            }
            if (!ID_REGEX.matches(hit.id)) return@mapNotNull null
            val title = cleanSourceText(hit.title) ?: return@mapNotNull null
            GoogleBookHit(
                id = hit.id,
                title = title,
                authors = hit.authors.mapNotNull(::cleanSourceText),
                publisher = cleanSourceText(hit.publisher),
                year = hit.year?.takeIf { it in 1000..2999 },
                isbn13 = isbn13OrNull(hit.isbn13),
                coverUrl = coverUrlOrNull(hit.coverUrl),
            )
        }
    }
}
