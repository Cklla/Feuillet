package fr.cklla.feuillet.data.remote.supabase

import fr.cklla.feuillet.data.remote.MissingReferenceException
import fr.cklla.feuillet.data.remote.PermanentRemoteException
import fr.cklla.feuillet.data.remote.RemoteBookDataSource
import fr.cklla.feuillet.data.remote.RemoteSnapshot
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.Saga
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Implémentation [RemoteBookDataSource] sur Supabase (PostgREST pour les lectures et écritures,
 * Realtime pour le signal de changement). Les tables vivent dans le schéma `feuillet`, passé
 * explicitement à chaque appel : le client ne connaît pas de schéma par défaut propre à cette app,
 * et ne doit jamais toucher à ceux des autres. L'accès est limité au compte connecté par le RLS côté
 * base : aucune requête ne filtre sur `user_id`.
 */
class SupabaseBookDataSource @Inject constructor(
    private val client: SupabaseClient,
) : RemoteBookDataSource {

    // Aucun filtre sur `user_id` : Realtime n'applique pas un filtre aux suppressions (elles ne
    // portent que la clé primaire), et une suppression faite sur un autre appareil ne serait jamais
    // signalée. Les insertions et modifications restent limitées par le RLS aux lignes du compte ; une
    // suppression étrangère déclenche au pire une lecture inutile.
    override fun changes(): Flow<Unit> = channelFlow {
        val channel = client.channel(CHANNEL_NAME)
        val sagaChanges = channel.postgresChangeFlow<PostgresAction>(schema = SCHEMA) { table = TABLE_SAGA }
        val bookChanges = channel.postgresChangeFlow<PostgresAction>(schema = SCHEMA) { table = TABLE_BOOK }
        val volumeChanges = channel.postgresChangeFlow<PostgresAction>(schema = SCHEMA) { table = TABLE_VOLUME }
        launch { sagaChanges.collect { send(Unit) } }
        launch { bookChanges.collect { send(Unit) } }
        val ownedChanges = channel.postgresChangeFlow<PostgresAction>(schema = SCHEMA) { table = TABLE_OWNED_VOLUME }
        launch { volumeChanges.collect { send(Unit) } }
        launch { ownedChanges.collect { send(Unit) } }
        // Les événements survenus pendant une coupure ne sont pas rejoués : chaque (re)abonnement
        // déclenche donc une lecture complète.
        launch { channel.status.filter { it == RealtimeChannel.Status.SUBSCRIBED }.collect { send(Unit) } }
        try {
            // Sans délai, un abonnement qui n'aboutit jamais (réseau absent, accès refusé) bloquerait
            // ici sans erreur, et la boucle de synchro ne réessaierait jamais.
            withTimeout(SUBSCRIBE_TIMEOUT_MILLIS) { channel.subscribe(blockUntilSubscribed = true) }
            // Le SDK abandonne un canal après plusieurs erreurs (jeton refusé…), ou le ferme à la
            // demande du serveur, en le repassant simplement à UNSUBSCRIBED. Le flux se termine alors
            // en erreur pour que l'appelant se réabonne, plutôt que de ne plus rien recevoir.
            channel.status.first { it == RealtimeChannel.Status.UNSUBSCRIBED }
            error("Écoute temps réel interrompue")
        } finally {
            withContext(NonCancellable) {
                runCatching {
                    channel.unsubscribe()
                    client.realtime.removeChannel(channel)
                }
            }
        }
    }

    override suspend fun fetchAll(): RemoteSnapshot {
        val sagas = fetchAllPages(PAGE_SIZE) { from, to ->
            requireSession()
            client.postgrest.from(SCHEMA, TABLE_SAGA).select {
                order("id", Order.ASCENDING)
                range(from, to)
            }.decodeList<SagaRow>()
        }
        val books = fetchAllPages(PAGE_SIZE) { from, to ->
            requireSession()
            client.postgrest.from(SCHEMA, TABLE_BOOK).select {
                order("id", Order.ASCENDING)
                range(from, to)
            }.decodeList<BookRow>()
        }
        val volumes = fetchAllPages(PAGE_SIZE) { from, to ->
            requireSession()
            client.postgrest.from(SCHEMA, TABLE_VOLUME).select {
                order("book_id", Order.ASCENDING)
                order("volume", Order.ASCENDING)
                range(from, to)
            }.decodeList<ReadVolumeRow>()
        }
        val ownedVolumes = fetchAllPages(PAGE_SIZE) { from, to ->
            requireSession()
            client.postgrest.from(SCHEMA, TABLE_OWNED_VOLUME).select {
                order("book_id", Order.ASCENDING)
                order("volume", Order.ASCENDING)
                range(from, to)
            }.decodeList<ReadVolumeRow>()
        }
        return RemoteSnapshot(
            sagas = sagas.map { it.toSaga() },
            books = books.mapNotNull { it.toBookOrNull() },
            readVolumes = volumes.groupBy({ it.bookId }, { it.volume }).mapValues { it.value.toSet() },
            ownedVolumes = ownedVolumes.groupBy({ it.bookId }, { it.volume }).mapValues { it.value.toSet() },
        )
    }

    override suspend fun insertSaga(saga: Saga) = write {
        insertIgnoringExisting { client.postgrest.from(SCHEMA, TABLE_SAGA).insert(saga.toRow()) }
    }

    override suspend fun updateSaga(saga: Saga, columns: Set<String>) = write {
        val patch = saga.patchFor(columns)
        if (patch.isNotEmpty()) {
            client.postgrest.from(SCHEMA, TABLE_SAGA).update(patch) { filter { eq("id", saga.id) } }
        }
    }

    override suspend fun deleteSaga(sagaId: String) = write {
        client.postgrest.from(SCHEMA, TABLE_SAGA).delete { filter { eq("id", sagaId) } }
    }

    // Un `insert`, jamais un upsert : rejouer la création d'un livre que le serveur a déjà ne doit pas
    // l'écraser, et un livre supprimé depuis un autre appareil ne doit pas être recréé par une simple
    // modification.
    override suspend fun insertBook(book: Book) = write {
        insertIgnoringExisting { client.postgrest.from(SCHEMA, TABLE_BOOK).insert(book.toRow()) }
    }

    // Un `update` sans ligne correspondante ne fait rien : un livre retiré ailleurs reste retiré.
    override suspend fun updateBook(book: Book, columns: Set<String>) = write {
        val patch = book.patchFor(columns)
        if (patch.isNotEmpty()) {
            client.postgrest.from(SCHEMA, TABLE_BOOK).update(patch) { filter { eq("id", book.id) } }
        }
    }

    override suspend fun deleteBook(bookId: String) = write {
        client.postgrest.from(SCHEMA, TABLE_BOOK).delete { filter { eq("id", bookId) } }
    }

    // `ignoreDuplicates` : « on conflict do nothing », un tome déjà lu n'est pas une erreur. C'est le
    // seul upsert de l'application.
    override suspend fun addReadVolumes(bookId: String, volumes: Set<Int>) = write { addVolumes(TABLE_VOLUME, bookId, volumes) }

    // Même écriture pour les tomes possédés : seconde (et dernière) exception à « pas d'upsert ».
    override suspend fun addOwnedVolumes(bookId: String, volumes: Set<Int>) = write { addVolumes(TABLE_OWNED_VOLUME, bookId, volumes) }

    private suspend fun addVolumes(table: String, bookId: String, volumes: Set<Int>) {
        volumes.sorted().chunked(WRITE_CHUNK_SIZE).forEach { chunk ->
            client.postgrest.from(SCHEMA, table).upsert(chunk.map { it.toReadVolumeRow(bookId) }) {
                onConflict = "book_id,volume"
                ignoreDuplicates = true
            }
        }
    }

    // Un seul filtre `volume in (...)` plutôt qu'une condition par tome : l'URL reste courte même
    // pour une série de plusieurs centaines de tomes.
    override suspend fun removeReadVolumes(bookId: String, volumes: Set<Int>) = write { removeVolumes(TABLE_VOLUME, bookId, volumes) }

    override suspend fun removeOwnedVolumes(bookId: String, volumes: Set<Int>) = write { removeVolumes(TABLE_OWNED_VOLUME, bookId, volumes) }

    private suspend fun removeVolumes(table: String, bookId: String, volumes: Set<Int>) {
        volumes.sorted().chunked(DELETE_CHUNK_SIZE).forEach { chunk ->
            client.postgrest.from(SCHEMA, table).delete {
                filter {
                    eq("book_id", bookId)
                    isIn("volume", chunk)
                }
            }
        }
    }

    // Les erreurs de réseau ou de serveur remontent telles quelles (à réessayer) ; seul un refus
    // définitif du serveur est converti.
    private suspend fun write(block: suspend () -> Unit) {
        requireSession()
        try {
            block()
        } catch (e: PostgrestRestException) {
            if (isMissingReference(e.code)) {
                throw MissingReferenceException("Référence absente (${e.statusCode}, ${e.code})", e)
            }
            if (isPermanentFailure(e.code)) {
                throw PermanentRemoteException("Écriture refusée (${e.statusCode}, ${e.code})", e)
            }
            throw e
        }
    }

    // Une clé primaire déjà présente prouve qu'un envoi précédent a abouti sans que la file l'ait su.
    private suspend fun insertIgnoringExisting(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: PostgrestRestException) {
            if (!isAlreadyExists(e.code)) throw e
        }
    }

    // Sans session, le SDK envoie la requête avec la seule clé publique : le RLS ne laisse alors voir
    // aucune ligne, sans erreur. Une lecture renverrait une bibliothèque vide, que le miroir
    // appliquerait en supprimant tout en local ; une suppression « réussirait » sans rien supprimer et
    // sortirait de la file. L'exception levée ici est une erreur ordinaire, réessayée plus tard.
    private fun requireSession() {
        checkNotNull(client.auth.currentSessionOrNull()) { "Aucune session : requête non envoyée" }
    }

    private companion object {
        const val CHANNEL_NAME = "feuillet-bibliotheque"
        const val SCHEMA = "feuillet"
        const val TABLE_SAGA = "saga"
        const val TABLE_BOOK = "book"
        const val TABLE_VOLUME = "read_volume"
        const val TABLE_OWNED_VOLUME = "owned_volume"
        const val PAGE_SIZE = 1000
        const val WRITE_CHUNK_SIZE = 500
        const val DELETE_CHUNK_SIZE = 200
        const val SUBSCRIBE_TIMEOUT_MILLIS = 30_000L
    }
}
