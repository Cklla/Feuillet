package fr.cklla.feuillet.ui.bibliotheque

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.domain.repository.VolumeRepository
import fr.cklla.feuillet.domain.usecase.SetVolumeReadUseCase
import fr.cklla.feuillet.domain.util.TimeSource
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class BibliothequeViewModel @Inject constructor(
    bookRepository: BookRepository,
    volumeRepository: VolumeRepository,
    private val setVolumeRead: SetVolumeReadUseCase,
    private val timeSource: TimeSource,
) : ViewModel() {

    private val selectedFilter = MutableStateFlow(BibliothequeFilter.TOUS)
    private val selectedYear = MutableStateFlow<Int?>(null)
    private val selectedKind = MutableStateFlow<BookKind?>(null)

    val uiState: StateFlow<BibliothequeUiState> = combine(
        bookRepository.observeBooks(),
        selectedFilter,
        selectedYear,
        selectedKind,
        volumeRepository.observeAllReadVolumes(),
    ) { books, filter, year, kind, readVolumes ->
        val zone = timeSource.zone
        BibliothequeUiState(
            isLoading = false,
            visibleBooks = filterBooks(books, filter, zone, year, kind),
            selectedFilter = filter,
            filterCounts = countByFilter(books),
            availableYears = availableFinishedYears(books, filter, zone),
            selectedYear = year,
            selectedKind = kind,
            nextVolumes = nextVolumes(books, readVolumes),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BibliothequeUiState(),
    )

    /** « +1 » d'une carte : marque lu le prochain tome affiché (l'écriture et le statut passent par le cas d'usage). */
    fun onReadNextVolume(bookId: String) {
        val volume = uiState.value.nextVolumes[bookId] ?: return
        viewModelScope.launch { setVolumeRead(bookId, volume, read = true) }
    }

    fun onFilterSelected(filter: BibliothequeFilter) {
        selectedFilter.value = filter
        // L'année n'a de sens que sous Lu et Abandonné : changer de filtre repart d'une sélection
        // propre plutôt que de garder un choix invisible. Le type, lui, reste actif sur tous les statuts.
        selectedYear.value = null
    }

    /** Re-sélectionner l'année déjà active la désélectionne (retour à « Toutes les années »). */
    fun onYearSelected(year: Int?) {
        selectedYear.value = if (year != null && selectedYear.value == year) null else year
    }

    /** Re-sélectionner le type déjà actif le désélectionne (retour à « Tous les types »). */
    fun onKindSelected(kind: BookKind?) {
        selectedKind.value = if (kind != null && selectedKind.value == kind) null else kind
    }
}
