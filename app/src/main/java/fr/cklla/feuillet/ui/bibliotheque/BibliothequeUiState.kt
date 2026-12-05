package fr.cklla.feuillet.ui.bibliotheque

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.saga.SagaSummary

data class BibliothequeUiState(
    val isLoading: Boolean = true,
    val visibleBooks: List<Book> = emptyList(),
    val selectedFilter: BibliothequeFilter = BibliothequeFilter.TOUS,
    val filterCounts: Map<BibliothequeFilter, Int> = emptyMap(),
    /** Années de fin disponibles, non vides seulement sous Lu et Abandonné. */
    val availableYears: List<Int> = emptyList(),
    val selectedYear: Int? = null,
    /** Filtre par type, `null` = tous les types. S'applique sur tous les statuts. */
    val selectedKind: BookKind? = null,
    /**
     * Filtre « Sagas » actif : la liste montre une carte par saga ([visibleSagas]) au lieu des livres. Il
     * remplace le filtre de type (une saga ne contient que des romans) ; le statut s'applique, l'année non.
     */
    val showSagas: Boolean = false,
    val visibleSagas: List<SagaSummary> = emptyList(),
    /** Prochain tome à lire des séries de manga En cours, par id de livre (voir [nextVolumes]). */
    val nextVolumes: Map<String, Int> = emptyMap(),
)
