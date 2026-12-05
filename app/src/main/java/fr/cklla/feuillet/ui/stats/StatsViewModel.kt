package fr.cklla.feuillet.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.domain.repository.VolumeRepository
import fr.cklla.feuillet.domain.util.TimeSource
import fr.cklla.feuillet.ui.bibliotheque.BibliothequeFilter
import fr.cklla.feuillet.ui.bibliotheque.availableFinishedYears
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class StatsUiState(
    val stats: StatsData = StatsData(),
    /** Années de fin de lecture disponibles, de la plus récente à la plus ancienne. */
    val availableYears: List<Int> = emptyList(),
)

@HiltViewModel
class StatsViewModel @Inject constructor(
    bookRepository: BookRepository,
    volumeRepository: VolumeRepository,
    private val timeSource: TimeSource,
) : ViewModel() {

    private val selectedYear = MutableStateFlow<Int?>(null)
    private val selectedKind = MutableStateFlow<BookKind?>(null)

    val uiState: StateFlow<StatsUiState> = combine(
        bookRepository.observeBooks(),
        volumeRepository.observeAllReadVolumes(),
        selectedYear,
        selectedKind,
    ) { books, readVolumes, year, kind ->
        val zone = timeSource.zone
        val years = availableFinishedYears(books, BibliothequeFilter.LU, zone)
        // Une année qui n'a plus aucune lecture (livre repassé hors de Lu) n'apparaît plus dans les
        // puces : la garder sélectionnée donnerait un filtre invisible.
        StatsUiState(
            stats = computeStats(books, readVolumes, zone, year?.takeIf { it in years }, kind),
            availableYears = years,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StatsUiState(),
    )

    /** Re-sélectionner l'année déjà active la désélectionne (retour à « Toutes les années »). */
    fun onYearSelected(year: Int?) {
        selectedYear.value = if (year != null && selectedYear.value == year) null else year
    }

    /** Re-sélectionner le type déjà actif le désélectionne (retour à « Tous les types »). */
    fun onKindSelected(kind: BookKind?) {
        selectedKind.value = if (kind != null && selectedKind.value == kind) null else kind
    }
}
