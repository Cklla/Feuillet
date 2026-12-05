package fr.cklla.feuillet.ui.navigation

import fr.cklla.feuillet.domain.model.BookKind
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

    /**
     * Récap annuel (sans barre basse) : le bilan d'une année, la liste des livres lus ce année-là
     * (tous types, ou un seul) et le récap en images. Le type vaut [RECAP_KIND_ALL] pour tous les types,
     * sinon un nom de `BookKind`.
     */
    const val RECAP_ARG_YEAR = "year"
    const val RECAP_ARG_KIND = "kind"
    const val RECAP_KIND_ALL = "TOUS"
    const val RECAP = "recap/{$RECAP_ARG_YEAR}"
    const val RECAP_BOOKS = "recap/{$RECAP_ARG_YEAR}/livres/{$RECAP_ARG_KIND}"
    const val RECAP_STORY = "recap/{$RECAP_ARG_YEAR}/images"

    fun recap(year: Int): String = "recap/$year"

    fun recapStory(year: Int): String = "recap/$year/images"

    fun recapBooks(year: Int, kind: BookKind?): String = "recap/$year/livres/${kind?.name ?: RECAP_KIND_ALL}"
}

/** Route associée à chaque onglet de la navigation basse. */
val AppTab.route: String
    get() = when (this) {
        AppTab.BIBLIOTHEQUE -> FeuilletDestinations.BIBLIOTHEQUE
        AppTab.RECHERCHE -> FeuilletDestinations.RECHERCHE
        AppTab.COMPTE -> FeuilletDestinations.COMPTE
    }
