package fr.cklla.feuillet.domain.model

/** Prochain tome à lire d'une série de manga. */
sealed interface NextVolume {

    /** Le tome [volume] existe et peut être lu. */
    data class Available(val volume: Int) : NextVolume

    /**
     * Le nombre de tomes parus est inconnu : le tome [volume] suit le plus avancé des tomes lus, mais
     * rien ne garantit qu'il existe. Il peut être proposé, jamais servir à conclure que la série est finie.
     */
    data class Unconfirmed(val volume: Int) : NextVolume

    /** Tous les tomes parus sont lus. */
    data object Completed : NextVolume
}
