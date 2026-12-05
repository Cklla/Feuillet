package fr.cklla.feuillet

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.HiltAndroidApp
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.notification.RECAP_CHECK_HOUR
import fr.cklla.feuillet.notification.RecapNotificationWorker
import fr.cklla.feuillet.notification.createNotificationChannels
import fr.cklla.feuillet.notification.delayUntilNextHour
import java.util.concurrent.TimeUnit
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

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels(this)
        // Contrôle quotidien de la notification du récap, calé sur le prochain 9 h local à la
        // première planification (WorkManager peut décaler l'exécution selon l'économie d'énergie).
        // `KEEP` : relancer l'app ne doit ni réinitialiser le cycle ni décaler le job déjà planifié.
        // Le job ne fait rien hors de la fenêtre du récap, ni une fois l'année notifiée.
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            RecapNotificationWorker.UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RecapNotificationWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(delayUntilNextHour(System.currentTimeMillis(), RECAP_CHECK_HOUR), TimeUnit.MILLISECONDS)
                .build(),
        )
    }
}
