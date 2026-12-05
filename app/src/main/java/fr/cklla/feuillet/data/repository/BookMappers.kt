package fr.cklla.feuillet.data.repository

import fr.cklla.feuillet.data.local.entity.BookEntity
import fr.cklla.feuillet.data.local.entity.SagaEntity
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.domain.model.SynopsisSource
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Conversions entre les modèles métier ([Book], [Saga]) et les entités Room.
 *
 * Isolées du Repository pour rester testables sans base Room.
 */

private val authorsSerializer = ListSerializer(String.serializer())

private fun List<String>.encodeAuthors(): String = Json.encodeToString(authorsSerializer, this)

// Une colonne illisible ne doit pas faire disparaître le livre : elle donne une liste vide.
private fun String.decodeAuthors(): List<String> =
    runCatching { Json.decodeFromString(authorsSerializer, this) }.getOrDefault(emptyList())

private fun String?.toSynopsisSource(): SynopsisSource? =
    this?.let { name -> runCatching { SynopsisSource.valueOf(name) }.getOrNull() }

/** `null` pour une ligne au type ou au statut inconnu : elle est ignorée plutôt que de planter l'affichage. */
fun BookEntity.toDomainOrNull(): Book? {
    val bookKind = runCatching { BookKind.valueOf(kind) }.getOrNull() ?: return null
    val readStatus = runCatching { ReadStatus.valueOf(status) }.getOrNull() ?: return null
    return Book(
        id = id,
        kind = bookKind,
        title = title,
        originalTitle = originalTitle,
        authors = authors.decodeAuthors(),
        publisher = publisher,
        isbn13 = isbn13,
        coverUrl = coverUrl,
        synopsis = synopsis,
        synopsisSource = synopsisSource.toSynopsisSource(),
        synopsisFetchedAt = synopsisFetchedAt,
        ownsPaper = ownsPaper,
        ownsDigital = ownsDigital,
        status = readStatus,
        rating = rating,
        notes = notes,
        finishedAt = finishedAt,
        sagaId = sagaId,
        sagaPosition = sagaPosition,
        volumeCount = volumeCount,
        mangabakaId = mangabakaId,
        googleBooksId = googleBooksId,
        bnfArk = bnfArk,
    )
}

fun Book.toEntity(): BookEntity = BookEntity(
    id = id,
    kind = kind.name,
    title = title,
    originalTitle = originalTitle,
    authors = authors.encodeAuthors(),
    publisher = publisher,
    isbn13 = isbn13,
    coverUrl = coverUrl,
    synopsis = synopsis,
    synopsisSource = synopsisSource?.name,
    synopsisFetchedAt = synopsisFetchedAt,
    ownsPaper = ownsPaper,
    ownsDigital = ownsDigital,
    status = status.name,
    rating = rating,
    notes = notes,
    finishedAt = finishedAt,
    sagaId = sagaId,
    sagaPosition = sagaPosition,
    volumeCount = volumeCount,
    mangabakaId = mangabakaId,
    googleBooksId = googleBooksId,
    bnfArk = bnfArk,
)

fun SagaEntity.toDomain(): Saga = Saga(
    id = id,
    title = title,
    synopsis = synopsis,
    synopsisSource = synopsisSource.toSynopsisSource(),
    synopsisFetchedAt = synopsisFetchedAt,
    coverUrl = coverUrl,
    bnfArk = bnfArk,
)

fun Saga.toEntity(): SagaEntity = SagaEntity(
    id = id,
    title = title,
    synopsis = synopsis,
    synopsisSource = synopsisSource?.name,
    synopsisFetchedAt = synopsisFetchedAt,
    coverUrl = coverUrl,
    bnfArk = bnfArk,
)
