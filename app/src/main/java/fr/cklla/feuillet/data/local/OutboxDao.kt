package fr.cklla.feuillet.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import fr.cklla.feuillet.data.local.entity.PendingOperationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface OutboxDao {

    @Insert
    suspend fun insert(operation: PendingOperationEntity): Long

    /** Plus ancienne opération en attente : celle à envoyer en premier. */
    @Query("SELECT * FROM pending_operation ORDER BY seq ASC LIMIT 1")
    suspend fun first(): PendingOperationEntity?

    @Query("SELECT * FROM pending_operation ORDER BY seq ASC")
    suspend fun getAll(): List<PendingOperationEntity>

    /** Nombre d'écritures en attente d'envoi, mis à jour à chaque changement de la file. */
    @Query("SELECT COUNT(*) FROM pending_operation")
    fun observeCount(): Flow<Int>

    @Query("DELETE FROM pending_operation WHERE seq = :seq")
    suspend fun delete(seq: Long)

    @Query("DELETE FROM pending_operation WHERE targetId = :targetId")
    suspend fun deleteForTarget(targetId: String)

    @Query("DELETE FROM pending_operation")
    suspend fun clearAll()
}
