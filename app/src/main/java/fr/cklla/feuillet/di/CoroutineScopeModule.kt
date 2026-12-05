package fr.cklla.feuillet.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Qualifie le [CoroutineScope] vivant aussi longtemps que l'application, utilisé par
 * [fr.cklla.feuillet.data.repository.BookRepositoryImpl] pour piloter la synchro avec le serveur en
 * arrière-plan (pas de `viewModelScope` pour un singleton Hilt). Injecté plutôt que construit en dur
 * pour pouvoir le remplacer par un scope de test déterministe.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object CoroutineScopeModule {

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}
