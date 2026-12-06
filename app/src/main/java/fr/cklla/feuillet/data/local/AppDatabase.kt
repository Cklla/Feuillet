package fr.cklla.feuillet.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import fr.cklla.feuillet.data.local.entity.BookEntity
import fr.cklla.feuillet.data.local.entity.OwnedVolumeEntity
import fr.cklla.feuillet.data.local.entity.PendingOperationEntity
import fr.cklla.feuillet.data.local.entity.ReadVolumeEntity
import fr.cklla.feuillet.data.local.entity.SagaEntity

@Database(
    entities = [
        BookEntity::class,
        SagaEntity::class,
        ReadVolumeEntity::class,
        OwnedVolumeEntity::class,
        PendingOperationEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun sagaDao(): SagaDao
    abstract fun volumeDao(): VolumeDao
    abstract fun outboxDao(): OutboxDao
}
