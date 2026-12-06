package fr.cklla.feuillet.data.sync

import fr.cklla.feuillet.data.local.OutboxDao
import fr.cklla.feuillet.data.local.entity.PendingOperationEntity

/**
 * Nature d'une écriture en attente d'envoi. Stockée par son nom dans `pending_operation.kind`.
 *
 * Création et modification sont deux natures distinctes : une modification n'envoie que des colonnes
 * (`update`) et ne recrée jamais une ligne supprimée entre-temps depuis un autre appareil.
 */
enum class PendingOperationKind {
    INSERT_SAGA,
    UPDATE_SAGA,
    DELETE_SAGA,
    INSERT_BOOK,
    UPDATE_BOOK,
    DELETE_BOOK,
    ADD_VOLUMES,
    REMOVE_VOLUMES,
    ADD_OWNED_VOLUMES,
    REMOVE_OWNED_VOLUMES,
}

val PendingOperationEntity.operationKind: PendingOperationKind?
    get() = runCatching { PendingOperationKind.valueOf(kind) }.getOrNull()

/**
 * Numéros de tome d'une opération de tomes, séparés par des virgules. Une chaîne plutôt qu'une ligne
 * par tome : « tout cocher » en change plusieurs dizaines d'un coup, qui partent alors en une seule
 * requête. Une entrée illisible est ignorée sans invalider les autres.
 */
fun PendingOperationEntity.volumeNumbers(): Set<Int> =
    volumes.orEmpty().split(',').mapNotNull { it.toIntOrNull() }.toSet()

/** Colonnes d'une modification, séparées par des virgules ; une entrée vide est ignorée. */
fun PendingOperationEntity.changedColumns(): Set<String> =
    columns.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

/**
 * Les fonctions suivantes ajoutent une opération à la file ; elles s'appellent dans la même
 * transaction que l'écriture Room qu'elles accompagnent, pour qu'aucune des deux n'existe sans l'autre.
 */
suspend fun OutboxDao.enqueueBookInsert(bookId: String) {
    insert(PendingOperationEntity(kind = PendingOperationKind.INSERT_BOOK.name, targetId = bookId))
}

/** Sans colonne changée, il n'y a rien à envoyer : rien n'est mis en file. */
suspend fun OutboxDao.enqueueBookUpdate(bookId: String, columns: Set<String>) {
    if (columns.isEmpty()) return
    insert(
        PendingOperationEntity(
            kind = PendingOperationKind.UPDATE_BOOK.name,
            targetId = bookId,
            columns = columns.sorted().joinToString(","),
        ),
    )
}

/**
 * Les opérations en attente du même livre sont retirées : le serveur supprime lui-même ses tomes
 * lus avec lui, et les rejouer pointerait vers un livre qui n'existera plus.
 */
suspend fun OutboxDao.enqueueBookDelete(bookId: String) {
    deleteForTarget(bookId)
    insert(PendingOperationEntity(kind = PendingOperationKind.DELETE_BOOK.name, targetId = bookId))
}

suspend fun OutboxDao.enqueueSagaInsert(sagaId: String) {
    insert(PendingOperationEntity(kind = PendingOperationKind.INSERT_SAGA.name, targetId = sagaId))
}

suspend fun OutboxDao.enqueueSagaUpdate(sagaId: String, columns: Set<String>) {
    if (columns.isEmpty()) return
    insert(
        PendingOperationEntity(
            kind = PendingOperationKind.UPDATE_SAGA.name,
            targetId = sagaId,
            columns = columns.sorted().joinToString(","),
        ),
    )
}

suspend fun OutboxDao.enqueueSagaDelete(sagaId: String) {
    deleteForTarget(sagaId)
    insert(PendingOperationEntity(kind = PendingOperationKind.DELETE_SAGA.name, targetId = sagaId))
}

private val VOLUME_KINDS = setOf(
    PendingOperationKind.ADD_VOLUMES,
    PendingOperationKind.REMOVE_VOLUMES,
    PendingOperationKind.ADD_OWNED_VOLUMES,
    PendingOperationKind.REMOVE_OWNED_VOLUMES,
)

suspend fun OutboxDao.enqueueVolumes(kind: PendingOperationKind, bookId: String, volumes: Set<Int>) {
    require(kind in VOLUME_KINDS)
    if (volumes.isEmpty()) return
    insert(PendingOperationEntity(kind = kind.name, targetId = bookId, volumes = volumes.sorted().joinToString(",")))
}
