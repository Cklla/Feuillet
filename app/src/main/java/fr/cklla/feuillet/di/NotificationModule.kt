package fr.cklla.feuillet.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import fr.cklla.feuillet.domain.notification.RecapNotificationStore
import fr.cklla.feuillet.domain.notification.RecapNotifier
import fr.cklla.feuillet.notification.RecapNotificationNotifier
import fr.cklla.feuillet.notification.RecapNotificationPrefs
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class NotificationModule {

    @Binds
    @Singleton
    abstract fun bindRecapNotifier(impl: RecapNotificationNotifier): RecapNotifier

    @Binds
    @Singleton
    abstract fun bindRecapNotificationStore(impl: RecapNotificationPrefs): RecapNotificationStore
}
