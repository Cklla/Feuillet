package fr.cklla.feuillet.domain.util

/** Horloge injectable, pour figer le temps dans les tests. */
fun interface TimeSource {
    fun nowMillis(): Long
}
