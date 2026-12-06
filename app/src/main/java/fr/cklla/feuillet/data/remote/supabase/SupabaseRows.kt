package fr.cklla.feuillet.data.remote.supabase

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.domain.model.SynopsisSource
import fr.cklla.feuillet.domain.model.coverUrlOrNull
import fr.cklla.feuillet.domain.model.withinServerLimits
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Lignes des tables `saga`, `book` et `read_volume` du schéma `feuillet`, telles que l'API REST les
 * échange. Aucune valeur par défaut sur les champs : le sérialiseur n'écrit pas une propriété égale
 * à sa valeur par défaut, et une note repassée à `null` doit bien partir comme `null` pour effacer
 * la note côté serveur. `user_id`, `created_at` et `updated_at` sont absents : le serveur les remplit.
 *
 * `authors` accepte des éléments nuls en lecture : la base les interdit, mais un client qui
 * échouerait sur l'un d'eux ferait disparaître le livre entier.
 */
@Serializable
internal data class BookRow(
    val id: String,
    val kind: String,
    val title: String,
    @SerialName("original_title") val originalTitle: String?,
    val authors: List<String?>,
    val publisher: String?,
    val isbn13: String?,
    @SerialName("cover_url") val coverUrl: String?,
    val synopsis: String?,
    @SerialName("synopsis_source") val synopsisSource: String?,
    @SerialName("synopsis_fetched_at") val synopsisFetchedAt: Long?,
    @SerialName("owns_paper") val ownsPaper: Boolean,
    @SerialName("owns_digital") val ownsDigital: Boolean,
    val status: String,
    val rating: Int?,
    val notes: String?,
    @SerialName("finished_at") val finishedAt: Long?,
    @SerialName("saga_id") val sagaId: String?,
    @SerialName("saga_position") val sagaPosition: Int?,
    @SerialName("volume_count") val volumeCount: Int?,
    @SerialName("mangabaka_id") val mangabakaId: Long?,
    @SerialName("google_books_id") val googleBooksId: String?,
    @SerialName("bnf_ark") val bnfArk: String?,
)

@Serializable
internal data class SagaRow(
    val id: String,
    val title: String,
    val synopsis: String?,
    @SerialName("synopsis_source") val synopsisSource: String?,
    @SerialName("synopsis_fetched_at") val synopsisFetchedAt: Long?,
    @SerialName("cover_url") val coverUrl: String?,
    @SerialName("bnf_ark") val bnfArk: String?,
)

// Forme commune de `read_volume` et `owned_volume` : (livre, numéro de tome).
@Serializable
internal data class ReadVolumeRow(
    @SerialName("book_id") val bookId: String,
    val volume: Int,
)

internal fun Book.toRow(): BookRow {
    // Dernier filet avant l'envoi : une valeur hors borne est refusée définitivement par le serveur,
    // et l'écriture abandonnée ferait disparaître le livre entier.
    val limited = withinServerLimits()
    return BookRow(
        id = limited.id,
        kind = limited.kind.name,
        title = limited.title,
        originalTitle = limited.originalTitle,
        authors = limited.authors,
        publisher = limited.publisher,
        isbn13 = limited.isbn13,
        coverUrl = limited.coverUrl,
        synopsis = limited.synopsis,
        synopsisSource = limited.synopsisSource?.name,
        synopsisFetchedAt = limited.synopsisFetchedAt,
        ownsPaper = limited.ownsPaper,
        ownsDigital = limited.ownsDigital,
        status = limited.status.name,
        rating = limited.rating,
        // Colonne nullable : l'absence de notes est `null` côté serveur.
        notes = limited.notes.ifEmpty { null },
        finishedAt = limited.finishedAt,
        sagaId = limited.sagaId,
        sagaPosition = limited.sagaPosition,
        volumeCount = limited.volumeCount,
        mangabakaId = limited.mangabakaId,
        googleBooksId = limited.googleBooksId,
        bnfArk = limited.bnfArk,
    )
}

/**
 * `null` pour une ligne au type ou au statut inconnu (écrite par une version plus récente, ou
 * corrompue) : elle est ignorée plutôt que de fabriquer un [Book] à moitié valide. Une origine de
 * synopsis inconnue n'écarte pas le livre : seul le synopsis est laissé de côté.
 */
internal fun BookRow.toBookOrNull(): Book? {
    val bookKind = runCatching { BookKind.valueOf(kind) }.getOrNull() ?: return null
    val readStatus = runCatching { ReadStatus.valueOf(status) }.getOrNull() ?: return null
    val source = synopsisSource?.let { name -> runCatching { SynopsisSource.valueOf(name) }.getOrNull() }
    val knownSource = synopsisSource == null || source != null
    return Book(
        id = id,
        kind = bookKind,
        title = title,
        originalTitle = originalTitle,
        authors = authors.filterNotNull().filter { it.isNotEmpty() },
        publisher = publisher,
        isbn13 = isbn13,
        // Cette adresse finit directement dans un chargeur d'images : seul le HTTPS est accepté.
        coverUrl = coverUrlOrNull(coverUrl),
        synopsis = synopsis.takeIf { knownSource },
        synopsisSource = source,
        synopsisFetchedAt = synopsisFetchedAt,
        ownsPaper = ownsPaper,
        ownsDigital = ownsDigital,
        status = readStatus,
        rating = rating,
        notes = notes.orEmpty(),
        finishedAt = finishedAt,
        // `saga_position` reste en base quand la saga est supprimée : sans saga, il ne signifie rien.
        sagaId = sagaId,
        sagaPosition = sagaPosition.takeIf { sagaId != null },
        volumeCount = volumeCount,
        mangabakaId = mangabakaId,
        googleBooksId = googleBooksId,
        bnfArk = bnfArk,
    )
}

internal fun Saga.toRow(): SagaRow {
    val limited = withinServerLimits()
    return SagaRow(
        id = limited.id,
        title = limited.title,
        synopsis = limited.synopsis,
        synopsisSource = limited.synopsisSource?.name,
        synopsisFetchedAt = limited.synopsisFetchedAt,
        coverUrl = limited.coverUrl,
        bnfArk = limited.bnfArk,
    )
}

internal fun SagaRow.toSaga(): Saga {
    val source = synopsisSource?.let { name -> runCatching { SynopsisSource.valueOf(name) }.getOrNull() }
    val knownSource = synopsisSource == null || source != null
    return Saga(
        id = id,
        title = title,
        synopsis = synopsis.takeIf { knownSource },
        synopsisSource = source,
        synopsisFetchedAt = synopsisFetchedAt,
        coverUrl = coverUrlOrNull(coverUrl),
        bnfArk = bnfArk,
    )
}

internal fun Int.toReadVolumeRow(bookId: String) = ReadVolumeRow(bookId, this)

private const val ID_COLUMN = "id"

private fun BookRow.toJsonObject(): JsonObject = Json.encodeToJsonElement(BookRow.serializer(), this).jsonObject

private fun SagaRow.toJsonObject(): JsonObject = Json.encodeToJsonElement(SagaRow.serializer(), this).jsonObject

private fun changedColumns(previous: JsonObject?, current: JsonObject): Set<String> =
    current.keys.filter { it != ID_COLUMN && (previous == null || previous[it] != current[it]) }.toSet()

/**
 * Colonnes dont la valeur envoyée au serveur diffère entre [previous] et [current] (`id` exclu). La
 * comparaison porte sur les lignes telles qu'elles partiraient, bornes appliquées : un changement que
 * les bornes effacent n'est pas une modification. Sans [previous], toutes les colonnes.
 */
internal fun changedBookColumns(previous: Book?, current: Book): Set<String> =
    changedColumns(previous?.toRow()?.toJsonObject(), current.toRow().toJsonObject())

internal fun changedSagaColumns(previous: Saga?, current: Saga): Set<String> =
    changedColumns(previous?.toRow()?.toJsonObject(), current.toRow().toJsonObject())

/**
 * Corps d'un `update` limité à [columns]. Une valeur `null` y figure explicitement : c'est ce qui
 * efface une note ou une saga côté serveur. Les colonnes inconnues sont ignorées.
 */
internal fun Book.patchFor(columns: Set<String>): JsonObject =
    JsonObject(toRow().toJsonObject().filterKeys { it in columns && it != ID_COLUMN })

internal fun Saga.patchFor(columns: Set<String>): JsonObject =
    JsonObject(toRow().toJsonObject().filterKeys { it in columns && it != ID_COLUMN })

/**
 * Lit toutes les pages d'une requête. L'API plafonne le nombre de lignes renvoyées par requête
 * (1000 par défaut) : une lecture unique tronquerait silencieusement une bibliothèque un peu
 * fournie, et la synchro prendrait les lignes manquantes pour des suppressions. Une page incomplète
 * marque la fin ; une exception à n'importe quelle page fait échouer toute la lecture.
 */
internal suspend fun <T> fetchAllPages(
    pageSize: Int,
    fetchPage: suspend (from: Long, to: Long) -> List<T>,
): List<T> {
    val all = mutableListOf<T>()
    var from = 0L
    while (true) {
        val page = fetchPage(from, from + pageSize - 1)
        all += page
        if (page.size < pageSize) return all
        from += pageSize
    }
}

/**
 * Code d'erreur (SQLSTATE renvoyé par PostgREST) d'une écriture rejetée sur le fond : données
 * invalides (classe 22) ou contrainte d'intégrité violée (classe 23 : CHECK, NOT NULL, clé
 * étrangère). Rejouée, elle échouerait à l'identique.
 *
 * Le statut HTTP ne suffit pas : un 400 couvre aussi une colonne inconnue du serveur (`PGRST204`,
 * application plus récente que le schéma déployé), un 403 un droit mal configuré, autant d'erreurs
 * qui disparaissent une fois le serveur corrigé. Tout ce qui n'est pas classé ici se réessaie :
 * abandonner à tort une écriture est une perte de données (le miroir efface ensuite la ligne
 * locale que le serveur n'a jamais reçue), la réessayer à tort est seulement lent.
 */
internal fun isPermanentFailure(code: String?): Boolean =
    code != null && code.length == SQLSTATE_LENGTH && (code.startsWith("22") || code.startsWith("23"))

/** Violation d'unicité (`23505`) : la ligne existe déjà. */
internal fun isAlreadyExists(code: String?): Boolean = code == UNIQUE_VIOLATION

/** Violation de clé étrangère (`23503`) : la ligne désignée n'existe pas. */
internal fun isMissingReference(code: String?): Boolean = code == FOREIGN_KEY_VIOLATION

private const val UNIQUE_VIOLATION = "23505"
private const val FOREIGN_KEY_VIOLATION = "23503"
private const val SQLSTATE_LENGTH = 5
