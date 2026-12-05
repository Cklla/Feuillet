package fr.cklla.feuillet

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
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

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(hiltWorkerFactory).build()
}
