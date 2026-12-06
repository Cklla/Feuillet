package fr.cklla.feuillet.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import fr.cklla.feuillet.data.local.AppDatabase
import fr.cklla.feuillet.data.local.AppMigrations
import fr.cklla.feuillet.data.local.BookDao
import fr.cklla.feuillet.data.local.OutboxDao
import fr.cklla.feuillet.data.local.RoomTransactionRunner
import fr.cklla.feuillet.data.local.SagaDao
import fr.cklla.feuillet.data.local.TransactionRunner
import fr.cklla.feuillet.data.local.VolumeDao
import javax.inject.Singleton

/** Fournit la base Room, unique pour toute la durée de vie de l'application. */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideAppDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "feuillet.db")
            .addMigrations(*AppMigrations.ALL)
            .build()

    @Provides
    fun provideTransactionRunner(runner: RoomTransactionRunner): TransactionRunner = runner

    @Provides
    fun provideOutboxDao(database: AppDatabase): OutboxDao = database.outboxDao()

    @Provides
    fun provideBookDao(database: AppDatabase): BookDao = database.bookDao()

    @Provides
    fun provideSagaDao(database: AppDatabase): SagaDao = database.sagaDao()

    @Provides
    fun provideVolumeDao(database: AppDatabase): VolumeDao = database.volumeDao()
}
