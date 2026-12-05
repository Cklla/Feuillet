package fr.cklla.feuillet.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import fr.cklla.feuillet.data.local.entity.ReadVolumeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VolumeDao {

    @Query("SELECT * FROM read_volume WHERE bookId = :bookId")
    fun observeRead(bookId: String): Flow<List<ReadVolumeEntity>>

    @Query("SELECT * FROM read_volume")
    fun observeAllRead(): Flow<List<ReadVolumeEntity>>

    @Query("SELECT * FROM read_volume WHERE bookId = :bookId")
    suspend fun getReadOnce(bookId: String): List<ReadVolumeEntity>

    @Query("SELECT * FROM read_volume")
    suspend fun getAllReadOnce(): List<ReadVolumeEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markRead(volume: ReadVolumeEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(volumes: List<ReadVolumeEntity>)

    @Query("DELETE FROM read_volume WHERE bookId = :bookId AND volume = :volume")
    suspend fun markUnread(bookId: String, volume: Int)

    @Query("DELETE FROM read_volume WHERE bookId = :bookId")
    suspend fun deleteAllForBook(bookId: String)

    @Query("DELETE FROM read_volume")
    suspend fun clearAll()
}
