package fr.cklla.feuillet.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import fr.cklla.feuillet.data.local.entity.SagaEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SagaDao {

    @Query("SELECT * FROM saga ORDER BY title ASC")
    fun observeAll(): Flow<List<SagaEntity>>

    @Query("SELECT * FROM saga WHERE id = :id")
    fun observeById(id: String): Flow<SagaEntity?>

    @Insert
    suspend fun insert(saga: SagaEntity)

    @Update
    suspend fun update(saga: SagaEntity)

    @Upsert
    suspend fun upsert(saga: SagaEntity)

    @Query("DELETE FROM saga WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM saga")
    suspend fun getAllOnce(): List<SagaEntity>

    @Query("SELECT id FROM saga")
    suspend fun getAllIds(): List<String>

    @Query("SELECT * FROM saga WHERE id = :id")
    suspend fun getByIdOnce(id: String): SagaEntity?

    @Query("DELETE FROM saga")
    suspend fun clearAll()
}
