package fr.cklla.feuillet.data.remote.mangabaka

/**
 * Plafond de requêtes sur une fenêtre glissante. MangaBaka limite la recherche à 30 requêtes par
 * minute et par adresse (rafale de 5) : l'application se garde une marge et renonce à une requête
 * plutôt que d'attendre ou de se faire refuser. Après un refus (429), plus aucune requête n'est
 * envoyée avant la fin du délai annoncé par le serveur.
 *
 * Pas de verrou propre : l'accès est sérialisé par l'appelant (une recherche à la fois).
 */
class RequestBudget(
    private val maxPerWindow: Int = 20,
    private val windowMillis: Long = 60_000,
    private val now: () -> Long,
) {
    private val sent = ArrayDeque<Long>()
    private var blockedUntil = 0L

    /** Réserve une requête ; `false` si le plafond est atteint ou si un refus récent impose d'attendre. */
    @Synchronized
    fun tryAcquire(): Boolean {
        val t = now()
        if (t < blockedUntil) return false
        while (sent.isNotEmpty() && t - sent.first() >= windowMillis) sent.removeFirst()
        if (sent.size >= maxPerWindow) return false
        sent.addLast(t)
        return true
    }

    /** Suspend les requêtes pendant [retryAfterMillis] (valeur de l'en-tête `Retry-After` du serveur). */
    @Synchronized
    fun blockFor(retryAfterMillis: Long) {
        blockedUntil = maxOf(blockedUntil, now() + retryAfterMillis.coerceIn(1_000, 5 * 60_000))
    }
}
