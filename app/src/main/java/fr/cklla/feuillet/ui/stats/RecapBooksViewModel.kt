package fr.cklla.feuillet.ui.stats

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.domain.util.TimeSource
import fr.cklla.feuillet.ui.bibliotheque.BibliothequeFilter
import fr.cklla.feuillet.ui.bibliotheque.filterBooks
import fr.cklla.feuillet.ui.navigation.FeuilletDestinations
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Livres lus d'une année, ouverts depuis l'écran du récap en tapant le total ou le compteur d'un
 * type. [year] et [kind] viennent de la route ; le filtrage est celui de la Bibliothèque
 * ([filterBooks] sous Lu), donc identique à son onglet Lu filtré sur cette année et ce type.
 */
@HiltViewModel
class RecapBooksViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    bookRepository: BookRepository,
    timeSource: TimeSource,
) : ViewModel() {

    val year: Int = checkNotNull(savedStateHandle[FeuilletDestinations.RECAP_ARG_YEAR])

    /** `null` = tous les types. */
    val kind: BookKind? = parseRecapKind(savedStateHandle[FeuilletDestinations.RECAP_ARG_KIND])

    val books: StateFlow<List<Book>> = bookRepository.observeBooks()
        .map { books -> filterBooks(books, BibliothequeFilter.LU, timeSource.zone, year, kind) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )
}

/** Type porté par la route du récap : `null` pour « tous » ou pour toute valeur inconnue. */
internal fun parseRecapKind(value: String?): BookKind? =
    BookKind.entries.firstOrNull { it.name == value }
