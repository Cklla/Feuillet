package fr.cklla.feuillet.domain.repository

import kotlinx.coroutines.flow.Flow

/** Écritures faites sur l'appareil et pas encore reçues par le serveur. */
interface PendingWrites {

    /** Nombre d'écritures en attente, mis à jour à chaque changement de la file d'envoi. */
    val count: Flow<Int>
}
