package fr.cklla.feuillet.data.remote.mangabaka

import fr.cklla.feuillet.domain.model.coverUrlOrNull
import fr.cklla.feuillet.domain.search.cleanSourceText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** La réponse n'est pas du JSON de MangaBaka exploitable. */
class MangaBakaParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Lecture de `GET /v2/series/search`. Chaque série est décodée à part : une entrée mal formée est
 * ignorée sans faire perdre les autres. Les séries fusionnées dans une autre, inactives ou qui ne
 * sont pas des séries de manga (romans, dont les light novels que l'application ne gère pas) sont écartées.
 */
object MangaBakaParser {

    /**
     * Types de séries suivis comme des manga : des séries à tomes, qu'elles soient japonaises, coréennes
     * ou chinoises. Les romans (`novel`, dont les light novels) restent exclus ; pour les accepter un
     * jour, il suffit d'ajouter leur type ici (le mot est repris tel quel dans la requête).
     */
    val MANGA_TYPES: List<String> = listOf("manga", "manhwa", "manhua")

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }

    @Serializable
    private class Title(val language: String? = null, val title: String? = null, val traits: List<String> = emptyList())

    @Serializable
    private class Cover(val raw: String? = null, val x250: String? = null, val x350: String? = null)

    @Serializable
    private class Publisher(val name: String? = null, val language: String? = null)

    @Serializable
    private class Published(@SerialName("start_date") val startDate: String? = null)

    @Serializable
    private class Series(
        val id: Long,
        val state: String? = null,
        @SerialName("merged_with") val mergedWith: Long? = null,
        val type: String? = null,
        val status: String? = null,
        val titles: List<Title> = emptyList(),
        val authors: List<String> = emptyList(),
        val artists: List<String> = emptyList(),
        val cover: Cover? = null,
        @SerialName("final_volume") val finalVolume: Int? = null,
        val publishers: List<Publisher> = emptyList(),
        val published: Published? = null,
    )

    fun parse(body: String): List<MangaBakaSeries> {
        val entries: JsonArray = try {
            json.parseToJsonElement(body).jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
        } catch (e: Exception) {
            throw MangaBakaParseException("Réponse MangaBaka illisible", e)
        }
        return entries.mapNotNull { element ->
            val series = try {
                json.decodeFromJsonElement(Series.serializer(), element as? JsonObject ?: return@mapNotNull null)
            } catch (_: Exception) {
                return@mapNotNull null
            }
            toSeries(series)
        }
    }

    private fun toSeries(s: Series): MangaBakaSeries? {
        if (s.type !in MANGA_TYPES || s.mergedWith != null || (s.state != null && s.state != "active")) return null
        val titles = s.titles.mapNotNull { t -> cleanSourceText(t.title)?.let { text -> t to text } }
        if (titles.isEmpty()) return null
        val french = titles.firstOrNull { (t, _) -> t.language == "fr" }?.second
        val english = titles.firstOrNull { (t, _) -> t.language == "en" }?.second
        val original = titles.firstOrNull { (t, _) -> "native" in t.traits }?.second
        val authors = (s.authors + s.artists).mapNotNull(::cleanSourceText).distinct()
        val cover = coverUrlOrNull(s.cover?.x350) ?: coverUrlOrNull(s.cover?.x250) ?: coverUrlOrNull(s.cover?.raw)
        return MangaBakaSeries(
            id = s.id,
            titles = titles.map { it.second }.distinct(),
            frenchTitle = french,
            displayTitle = french ?: english ?: titles.first().second,
            originalTitle = original?.takeIf { it != (french ?: english) },
            authors = authors,
            coverUrl = cover,
            status = s.status,
            finalVolume = s.finalVolume?.takeIf { it > 0 },
            frenchPublisher = s.publishers.firstOrNull { it.language == "fr" }?.name?.let(::cleanSourceText),
            startYear = s.published?.startDate?.take(4)?.toIntOrNull(),
        )
    }
}
