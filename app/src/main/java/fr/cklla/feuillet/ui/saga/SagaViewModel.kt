package fr.cklla.feuillet.ui.saga

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.domain.saga.SagaSummary
import fr.cklla.feuillet.domain.saga.orderedTomes
import fr.cklla.feuillet.ui.navigation.FeuilletDestinations
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * État de la fiche d'une saga. Tant que [isLoading] est vrai, rien n'est encore connu ; ensuite un
 * [summary] `null` veut dire que la saga n'existe plus ou n'a plus aucun tome, et l'écran se ferme.
 */
data class SagaUiState(
    val isLoading: Boolean = true,
    val summary: SagaSummary? = null,
)

@HiltViewModel
class SagaViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    books: BookRepository,
) : ViewModel() {

    private val sagaId: String = savedStateHandle[FeuilletDestinations.SAGA_ARG_ID] ?: ""

    val uiState: StateFlow<SagaUiState> = combine(books.observeSagaById(sagaId), books.observeBooks()) { saga, all ->
        val tomes = saga?.let { orderedTomes(all, it.id) }.orEmpty()
        SagaUiState(isLoading = false, summary = saga?.takeIf { tomes.isNotEmpty() }?.let { SagaSummary(it, tomes) })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SagaUiState())
}
