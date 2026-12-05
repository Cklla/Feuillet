package fr.cklla.feuillet.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import fr.cklla.feuillet.data.local.entity.BookEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {

    @Query("SELECT * FROM book ORDER BY title ASC")
    fun observeAll(): Flow<List<BookEntity>>

    @Query("SELECT * FROM book WHERE id = :id")
    fun observeById(id: String): Flow<BookEntity?>

    /** Sans remplacement : un identifiant déjà présent est une erreur, pas une réécriture silencieuse. */
    @Insert
    suspend fun insert(book: BookEntity)

    @Update
    suspend fun update(book: BookEntity)

    /**
     * Un upsert Room fait un UPDATE quand la ligne existe : les tomes lus rattachés survivent, ce
     * que ferait perdre un `INSERT OR REPLACE` (DELETE puis INSERT, donc cascade).
     */
    @Upsert
    suspend fun upsert(book: BookEntity)

    @Query("DELETE FROM book WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM book")
    suspend fun getAllOnce(): List<BookEntity>

    @Query("SELECT id FROM book")
    suspend fun getAllIds(): List<String>

    @Query("SELECT * FROM book WHERE id = :id")
    suspend fun getByIdOnce(id: String): BookEntity?

    /** Détache les romans d'une saga disparue, comme le fait le serveur (`on delete set null`). */
    @Query("UPDATE book SET sagaId = NULL WHERE sagaId = :sagaId")
    suspend fun detachFromSaga(sagaId: String)

    /** Détache un livre de sa saga (rang compris) quand le serveur ne la connaît plus. */
    @Query("UPDATE book SET sagaId = NULL, sagaPosition = NULL WHERE id = :id")
    suspend fun detachBook(id: String)

    /** Nombre de livres encore rattachés à une saga. */
    @Query("SELECT COUNT(*) FROM book WHERE sagaId = :sagaId")
    suspend fun countInSaga(sagaId: String): Int

    @Query("DELETE FROM book")
    suspend fun clearAll()
}
