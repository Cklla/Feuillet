package fr.cklla.feuillet.data.sync

import fr.cklla.feuillet.data.local.OutboxDao
import fr.cklla.feuillet.data.local.entity.PendingOperationEntity

/** Nature d'une écriture en attente d'envoi. Stockée par son nom dans `pending_operation.kind`. */
enum class PendingOperationKind {
    UPSERT_SAGA,
    DELETE_SAGA,
    UPSERT_BOOK,
    DELETE_BOOK,
    ADD_VOLUMES,
    REMOVE_VOLUMES,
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

/**
 * Les fonctions suivantes ajoutent une opération à la file ; elles s'appellent dans la même
 * transaction que l'écriture Room qu'elles accompagnent, pour qu'aucune des deux n'existe sans l'autre.
 */
suspend fun OutboxDao.enqueueBookUpsert(bookId: String) {
    insert(PendingOperationEntity(kind = PendingOperationKind.UPSERT_BOOK.name, targetId = bookId))
}

/**
 * Les opérations en attente du même livre sont retirées : le serveur supprime lui-même ses tomes
 * lus avec lui, et les rejouer pointerait vers un livre qui n'existera plus.
 */
suspend fun OutboxDao.enqueueBookDelete(bookId: String) {
    deleteForTarget(bookId)
    insert(PendingOperationEntity(kind = PendingOperationKind.DELETE_BOOK.name, targetId = bookId))
}

suspend fun OutboxDao.enqueueSagaUpsert(sagaId: String) {
    insert(PendingOperationEntity(kind = PendingOperationKind.UPSERT_SAGA.name, targetId = sagaId))
}

suspend fun OutboxDao.enqueueSagaDelete(sagaId: String) {
    deleteForTarget(sagaId)
    insert(PendingOperationEntity(kind = PendingOperationKind.DELETE_SAGA.name, targetId = sagaId))
}

suspend fun OutboxDao.enqueueVolumes(kind: PendingOperationKind, bookId: String, volumes: Set<Int>) {
    require(kind == PendingOperationKind.ADD_VOLUMES || kind == PendingOperationKind.REMOVE_VOLUMES)
    if (volumes.isEmpty()) return
    insert(PendingOperationEntity(kind = kind.name, targetId = bookId, volumes = volumes.sorted().joinToString(",")))
}
