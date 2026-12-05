package fr.cklla.feuillet.ui.recherche

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.domain.repository.BookSearchRepository
import fr.cklla.feuillet.domain.repository.SearchSource
import fr.cklla.feuillet.domain.search.SearchResult
import fr.cklla.feuillet.domain.search.isAlreadyAdded
import fr.cklla.feuillet.domain.search.otherSagaTomes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Où en est la recherche. */
sealed interface SearchPhase {
    data object Idle : SearchPhase
    data object Loading : SearchPhase
    /** Terminée : [results] peut être vide, [unavailable] dit quelles sources n'ont pas répondu. */
    data class Done(val query: String, val unavailable: Set<SearchSource>) : SearchPhase
}

/** Un résultat tel que l'écran l'affiche. */
data class ResultItem(
    val result: SearchResult,
    val added: Boolean,
    val adding: Boolean,
    /** Autres tomes de la même saga trouvés par cette recherche et pas encore ajoutés (voir [otherSagaTomes]). */
    val otherSagaTomes: Int = 0,
)

data class RechercheUiState(
    val query: String = "",
    val phase: SearchPhase = SearchPhase.Idle,
    val items: List<ResultItem> = emptyList(),
    /** Résultat ouvert dans l'aperçu, avec sa couverture une fois cherchée. */
    val preview: ResultItem? = null,
    /** Dernier ajout refusé : l'écran l'annonce une fois puis appelle [RechercheViewModel.onAddErrorShown]. */
    val addFailed: Boolean = false,
)

/**
 * Recherche d'un livre et ajout à la bibliothèque. Une seule recherche vit à la fois : une nouvelle
 * saisie annule la précédente. La frappe déclenche la recherche après une pause, la touche de
 * validation la lance tout de suite ; les saisies trop courtes ne partent pas, ce qui borne le débit
 * vers les catalogues.
 */
@HiltViewModel
class RechercheViewModel @Inject constructor(
    private val search: BookSearchRepository,
    private val books: BookRepository,
) : ViewModel() {

    private data class SearchState(
        val query: String = "",
        val phase: SearchPhase = SearchPhase.Idle,
        val results: List<SearchResult> = emptyList(),
    )

    private val searchState = MutableStateFlow(SearchState())
    private val adding = MutableStateFlow<Set<String>>(emptySet())
    private val previewKey = MutableStateFlow<String?>(null)
    /** Résultats enrichis (couverture), par clé : la version enrichie remplace celle de la liste. */
    private val enriched = MutableStateFlow<Map<String, SearchResult>>(emptyMap())
    private val addFailed = MutableStateFlow(false)
    private var searchJob: Job? = null
    private var coverJob: Job? = null
    private var sagaBatchJob: Job? = null

    val uiState: StateFlow<RechercheUiState> = combine(
        searchState, books.observeBooks(), adding, previewKey, combine(enriched, addFailed) { e, f -> e to f },
    ) { state, library, addingKeys, preview, extras ->
        val (enrichedByKey, failed) = extras
        fun item(result: SearchResult): ResultItem {
            val shown = enrichedByKey[result.key] ?: result
            return ResultItem(
                shown,
                added = isAlreadyAdded(shown, library),
                adding = result.key in addingKeys,
                otherSagaTomes = otherSagaTomes(shown, state.results, library).size,
            )
        }
        RechercheUiState(
            query = state.query,
            phase = state.phase,
            items = state.results.map(::item),
            preview = preview?.let { key -> state.results.firstOrNull { it.key == key }?.let(::item) },
            addFailed = failed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), RechercheUiState())

    /** Saisie : met le texte à jour et programme la recherche après une pause. */
    fun onQueryChange(text: String) {
        searchState.update { it.copy(query = text) }
        searchJob?.cancel()
        if (text.trim().length < MIN_AUTO_LENGTH) {
            if (text.isBlank()) searchState.update { SearchState(query = text) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(DEBOUNCE_MS)
            runSearch(text.trim())
        }
    }

    /** Touche de validation du clavier : recherche immédiate dès deux caractères. */
    fun onSearchSubmit() {
        val text = searchState.value.query.trim()
        if (text.length < MIN_SUBMIT_LENGTH) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch { runSearch(text) }
    }

    private suspend fun runSearch(text: String) {
        searchState.update { it.copy(phase = SearchPhase.Loading) }
        val outcome = try {
            search.search(text)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        searchState.update {
            if (it.query.trim() != text) it else SearchState(
                query = it.query,
                phase = SearchPhase.Done(text, outcome?.unavailable ?: SearchSource.entries.toSet()),
                results = outcome?.results.orEmpty(),
            )
        }
        enriched.value = emptyMap()
    }

    /** Ouvre l'aperçu d'un résultat ; un roman sans couverture en cherche une (une requête au plus par ouverture). */
    fun openPreview(key: String) {
        val result = searchState.value.results.firstOrNull { it.key == key } ?: return
        previewKey.value = key
        coverJob?.cancel()
        if (enriched.value.containsKey(key)) return
        coverJob = viewModelScope.launch {
            val withCover = search.withCover(result)
            if (withCover != result) enriched.update { it + (key to withCover) }
        }
    }

    fun closePreview() {
        coverJob?.cancel()
        previewKey.value = null
    }

    /** Ajoute le résultat à la bibliothèque, statut « À lire ». Sans effet s'il y est déjà ou en cours d'ajout. */
    fun add(key: String) {
        val item = uiState.value.items.firstOrNull { it.result.key == key } ?: return
        if (item.added || item.adding) return
        adding.update { it + key }
        viewModelScope.launch {
            val outcome = addResult(item.result)
            adding.update { it - key }
            if (outcome is Resource.Error) addFailed.value = true
        }
    }

    /**
     * Ajoute d'un coup les autres tomes de la saga du résultat [key] trouvés par cette recherche, l'un
     * après l'autre : la saga est créée par le premier et retrouvée par les suivants. S'arrête à
     * la première erreur (annoncée comme un ajout refusé) ; les tomes déjà ajoutés restent ajoutés.
     */
    fun addOtherSagaTomes(key: String) {
        if (sagaBatchJob?.isActive == true) return
        val results = uiState.value.items.map { it.result }
        val result = results.firstOrNull { it.key == key } ?: return
        sagaBatchJob = viewModelScope.launch {
            val library = books.observeBooks().first()
            val others = otherSagaTomes(result, results, library).filter { it.key !in adding.value }
            val keys = others.map(SearchResult::key).toSet()
            adding.update { it + keys }
            try {
                for (sibling in others) {
                    val outcome = addResult(sibling)
                    adding.update { it - sibling.key }
                    if (outcome is Resource.Error) {
                        addFailed.value = true
                        break
                    }
                }
            } finally {
                adding.update { it - keys }
            }
        }
    }

    // Un roman de saga entre par la saga (créée ou retrouvée) ; tout le reste entre seul. Un roman de
    // la BnF n'a pas de couverture : on la cherche ici aussi, car l'ajout direct depuis la liste et
    // l'ajout groupé des tomes d'une saga n'ont jamais ouvert l'aperçu qui la cherche d'habitude.
    // Sans réponse de Google Books, le livre entre quand même, avec le gabarit de couverture.
    private suspend fun addResult(result: SearchResult): Resource<String> {
        val complete = search.withCover(result)
        val sagaTitle = complete.sagaTitle
        return if (complete.kind == BookKind.ROMAN && sagaTitle != null) {
            books.addBookInSaga(complete.toBook().copy(sagaPosition = complete.sagaPosition), sagaTitle)
        } else {
            books.addBook(complete.toBook())
        }
    }

    fun onAddErrorShown() {
        addFailed.value = false
    }

    private companion object {
        const val MIN_AUTO_LENGTH = 3
        const val MIN_SUBMIT_LENGTH = 2
        const val DEBOUNCE_MS = 700L
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
