package fr.cklla.feuillet.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import fr.cklla.feuillet.data.local.entity.OwnedVolumeEntity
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

    @Query("SELECT * FROM owned_volume WHERE bookId = :bookId")
    fun observeOwned(bookId: String): Flow<List<OwnedVolumeEntity>>

    @Query("SELECT * FROM owned_volume WHERE bookId = :bookId")
    suspend fun getOwnedOnce(bookId: String): List<OwnedVolumeEntity>

    @Query("SELECT * FROM owned_volume")
    suspend fun getAllOwnedOnce(): List<OwnedVolumeEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markOwned(volume: OwnedVolumeEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllOwned(volumes: List<OwnedVolumeEntity>)

    @Query("DELETE FROM owned_volume WHERE bookId = :bookId AND volume = :volume")
    suspend fun markNotOwned(bookId: String, volume: Int)

    @Query("DELETE FROM owned_volume WHERE bookId = :bookId")
    suspend fun deleteAllOwnedForBook(bookId: String)

    @Query("DELETE FROM owned_volume")
    suspend fun clearAllOwned()
}
