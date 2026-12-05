package fr.cklla.feuillet.ui.synopsis

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.SynopsisSource
import fr.cklla.feuillet.domain.synopsis.SynopsisOutcome
import fr.cklla.feuillet.domain.synopsis.translationTargetFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * État du résumé d'une fiche. Il est replié à l'ouverture et la traduction n'est demandée qu'au
 * déroulé, jamais à l'ouverture de la fiche.
 *
 * @param translatedText traduction affichée sans être enregistrée (Google Books) ; effacée au repli, pour
 *   qu'un nouveau déroulé la relise.
 * @param translatedAutomatically faux si ce texte était déjà en français (pas de mention de traduction).
 * @param failed la dernière demande a échoué ; le déroulé suivant réessaiera.
 */
data class SynopsisUiState(
    val expanded: Boolean = false,
    val loading: Boolean = false,
    val translatedText: String? = null,
    val translatedAutomatically: Boolean = true,
    val failed: Boolean = false,
)

/** Ce que la section affiche, une fois déroulée. */
sealed interface SynopsisContent {
    /**
     * Résumé enregistré dans le livre ; [translated] pour la mention « Traduit automatiquement ».
     * [editorFetchedAt] : date de récupération du résumé de la BnF, à mentionner avec sa source.
     */
    data class Stored(val text: String, val translated: Boolean, val editorFetchedAt: Long? = null) : SynopsisContent
    data class Transient(val text: String, val translated: Boolean) : SynopsisContent
    data object Loading : SynopsisContent
    data object Failed : SynopsisContent
    data object None : SynopsisContent
}

fun synopsisContent(book: Book, state: SynopsisUiState): SynopsisContent = when {
    book.synopsis != null -> SynopsisContent.Stored(
        text = book.synopsis,
        translated = book.synopsisSource == SynopsisSource.TRADUIT,
        editorFetchedAt = book.synopsisFetchedAt.takeIf { book.synopsisSource == SynopsisSource.EDITEUR },
    )
    state.translatedText != null -> SynopsisContent.Transient(state.translatedText, state.translatedAutomatically)
    state.loading -> SynopsisContent.Loading
    state.failed -> SynopsisContent.Failed
    else -> SynopsisContent.None
}

/**
 * Règle « au plus une demande par déroulé » : une demande part au passage de replié à déroulé, si le
 * livre n'a pas de résumé et si une source peut en fournir un, et pas tant qu'une demande est en cours.
 * Une panne n'enregistre rien : replier puis dérouler de nouveau réessaie.
 */
class SynopsisController(
    private val scope: CoroutineScope,
    private val translate: suspend (bookId: String) -> SynopsisOutcome,
) {
    private val _state = MutableStateFlow(SynopsisUiState())
    val state: StateFlow<SynopsisUiState> = _state.asStateFlow()
    private var job: Job? = null

    /** [book] est l'état courant du livre (il change quand la traduction est enregistrée). */
    fun onToggle(book: Book) {
        if (_state.value.expanded) {
            _state.update { it.copy(expanded = false, translatedText = null, translatedAutomatically = true, failed = false) }
            return
        }
        _state.update { it.copy(expanded = true, failed = false) }
        if (job?.isActive == true || translationTargetFor(book) == null) return
        _state.update { it.copy(loading = true) }
        job = scope.launch {
            val outcome = try {
                translate(book.id)
            } finally {
                _state.update { it.copy(loading = false) }
            }
            // Une réponse arrivée après le repli n'a plus d'écran où s'afficher ; si elle a été
            // enregistrée, le résumé est déjà dans le livre.
            if (!_state.value.expanded) return@launch
            when (outcome) {
                is SynopsisOutcome.Shown -> _state.update { it.copy(translatedText = outcome.text, translatedAutomatically = outcome.translated) }
                SynopsisOutcome.Unavailable -> _state.update { it.copy(failed = true) }
                SynopsisOutcome.Stored, SynopsisOutcome.NoSynopsis, SynopsisOutcome.NotApplicable -> Unit
            }
        }
    }
}
