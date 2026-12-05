package fr.cklla.feuillet.ui.fiche

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.ui.synopsis.SynopsisUiState

/**
 * État de la fiche d'un livre. Tant que [isLoading] est vrai, rien n'est encore connu ; ensuite un [book]
 * `null` veut dire que le livre n'existe plus (retiré ici ou ailleurs) et l'écran se ferme.
 *
 * @param notes texte affiché dans le champ de notes : la saisie en cours tant qu'elle n'est pas enregistrée.
 * @param finishedYear année de lecture ou d'abandon, `null` si inconnue ou si le livre n'est ni lu ni abandonné.
 * @param canEditYear vrai pour un livre lu ou abandonné.
 * @param yearChoices années proposées, de la plus récente à la plus ancienne ; vides si [canEditYear] est faux.
 * @param volumes tomes de la série, `null` pour un roman.
 * @param writeFailed la dernière modification n'a pas pu être enregistrée.
 */
data class FicheLivreUiState(
    val isLoading: Boolean = true,
    val book: Book? = null,
    val saga: Saga? = null,
    val notes: String = "",
    val finishedYear: Int? = null,
    val canEditYear: Boolean = false,
    val yearChoices: List<Int> = emptyList(),
    val synopsis: SynopsisUiState = SynopsisUiState(),
    val volumes: VolumesUiState? = null,
    val writeFailed: Boolean = false,
)
