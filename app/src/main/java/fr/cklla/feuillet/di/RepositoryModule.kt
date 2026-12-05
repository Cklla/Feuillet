package fr.cklla.feuillet.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import fr.cklla.feuillet.data.remote.RemoteBookDataSource
import fr.cklla.feuillet.data.remote.supabase.SupabaseBookDataSource
import fr.cklla.feuillet.data.repository.AuthRepositoryImpl
import fr.cklla.feuillet.data.repository.BookRepositoryImpl
import fr.cklla.feuillet.data.search.CoverAttemptPrefs
import fr.cklla.feuillet.domain.cover.CoverAttemptStore
import fr.cklla.feuillet.data.repository.PendingWritesImpl
import fr.cklla.feuillet.data.repository.VolumeRepositoryImpl
import fr.cklla.feuillet.data.sync.InitialUploadPrefs
import fr.cklla.feuillet.data.sync.InitialUploadStore
import fr.cklla.feuillet.data.sync.OutboxScheduler
import fr.cklla.feuillet.data.sync.WorkManagerOutboxScheduler
import fr.cklla.feuillet.domain.repository.AuthRepository
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.domain.repository.PendingWrites
import fr.cklla.feuillet.domain.repository.VolumeRepository
import javax.inject.Singleton

/**
 * Lie les interfaces de repository à leur implémentation concrète, pour que les ViewModels ne
 * dépendent jamais d'une classe concrète.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindBookRepository(impl: BookRepositoryImpl): BookRepository

    @Binds
    @Singleton
    abstract fun bindVolumeRepository(impl: VolumeRepositoryImpl): VolumeRepository

    @Binds
    @Singleton
    abstract fun bindPendingWrites(impl: PendingWritesImpl): PendingWrites

    @Binds
    @Singleton
    abstract fun bindAuthRepository(impl: AuthRepositoryImpl): AuthRepository

    @Binds
    @Singleton
    abstract fun bindRemoteBookDataSource(impl: SupabaseBookDataSource): RemoteBookDataSource

    @Binds
    @Singleton
    abstract fun bindOutboxScheduler(impl: WorkManagerOutboxScheduler): OutboxScheduler

    @Binds
    @Singleton
    abstract fun bindCoverAttemptStore(impl: CoverAttemptPrefs): CoverAttemptStore

    @Binds
    @Singleton
    abstract fun bindInitialUploadStore(impl: InitialUploadPrefs): InitialUploadStore
}
