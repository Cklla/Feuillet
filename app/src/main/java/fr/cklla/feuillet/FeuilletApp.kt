package fr.cklla.feuillet

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import fr.cklla.feuillet.domain.repository.BookRepository
import javax.inject.Inject

/**
 * Point d'entrée de Hilt : génère le graphe de dépendances de toute l'application.
 *
 * Implémente `Configuration.Provider` pour que WorkManager (initialisé à la demande, voir le
 * manifeste) utilise `HiltWorkerFactory` : sans elle, le worker d'envoi des écritures ne pourrait
 * pas recevoir ses dépendances et ne s'instancierait pas.
 */
@HiltAndroidApp
class FeuilletApp : Application(), Configuration.Provider {

    @Inject lateinit var hiltWorkerFactory: HiltWorkerFactory

    // Injecté ici pour que le dépôt existe dès le lancement : sa synchro avec le serveur et la purge
    // des données locales à la déconnexion ne doivent pas dépendre de l'écran qui l'utilise en premier.
    @Inject lateinit var bookRepository: BookRepository

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(hiltWorkerFactory).build()
}
