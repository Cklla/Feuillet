package fr.cklla.feuillet.ui.stats

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.domain.util.TimeSource
import fr.cklla.feuillet.ui.navigation.FeuilletDestinations
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Année reçue par la route de navigation. Les chiffres sont calculés en direct sur la
 * bibliothèque courante par [computeStats], jamais figés au moment de l'ouverture.
 */
@HiltViewModel
class RecapViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    bookRepository: BookRepository,
    timeSource: TimeSource,
) : ViewModel() {

    val year: Int = checkNotNull(savedStateHandle[FeuilletDestinations.RECAP_ARG_YEAR])

    val uiState: StateFlow<StatsData> = bookRepository.observeBooks()
        .map { books -> computeStats(books, readVolumes = emptyMap(), zone = timeSource.zone, selectedYear = year) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = StatsData(selectedYear = year),
        )
}
