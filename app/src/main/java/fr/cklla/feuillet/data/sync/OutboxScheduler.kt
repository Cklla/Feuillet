package fr.cklla.feuillet.data.sync

/** Demande l'envoi des écritures en attente, dès que le réseau le permet. */
fun interface OutboxScheduler {
    fun requestFlush()
}
