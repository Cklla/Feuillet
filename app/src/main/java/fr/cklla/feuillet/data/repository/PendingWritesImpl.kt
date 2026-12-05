package fr.cklla.feuillet.data.repository

import fr.cklla.feuillet.data.local.OutboxDao
import fr.cklla.feuillet.domain.repository.PendingWrites
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

/** Lit la taille de la file d'envoi locale. */
class PendingWritesImpl @Inject constructor(outboxDao: OutboxDao) : PendingWrites {
    override val count: Flow<Int> = outboxDao.observeCount()
}
