package fr.cklla.feuillet.ui.navigation

import fr.cklla.feuillet.ui.AppTab

/**
 * Routes de navigation de l'app (Navigation Compose).
 *
 * Les 3 onglets sont des destinations de premier niveau, empilées une seule fois grâce à
 * `popUpTo` / `restoreState` dans `FeuilletRoot`. Les fiches viendront par-dessus, sans barre
 * de navigation basse.
 */
object FeuilletDestinations {
    const val BIBLIOTHEQUE = "bibliotheque"
    const val RECHERCHE = "recherche"
    const val COMPTE = "compte"

    /** Statistiques, ouvertes depuis le Compte (sans barre basse). */
    const val STATS = "stats"

    /** Aperçu d'un résultat de recherche, au-dessus de la Recherche (sans barre basse). */
    const val APERCU = "apercu"

    /** Fiche d'un livre de la bibliothèque, au-dessus de l'onglet d'où on l'ouvre (sans barre basse). */
    const val LIVRE_ARG_ID = "id"
    const val LIVRE = "livre/{$LIVRE_ARG_ID}"

    fun livre(id: String): String = "livre/$id"

    /** Fiche d'une saga, ouverte depuis la Bibliothèque ou depuis la fiche d'un de ses tomes (sans barre basse). */
    const val SAGA_ARG_ID = "id"
    const val SAGA = "saga/{$SAGA_ARG_ID}"

    fun saga(id: String): String = "saga/$id"
}

/** Route associée à chaque onglet de la navigation basse. */
val AppTab.route: String
    get() = when (this) {
        AppTab.BIBLIOTHEQUE -> FeuilletDestinations.BIBLIOTHEQUE
        AppTab.RECHERCHE -> FeuilletDestinations.RECHERCHE
        AppTab.COMPTE -> FeuilletDestinations.COMPTE
    }
