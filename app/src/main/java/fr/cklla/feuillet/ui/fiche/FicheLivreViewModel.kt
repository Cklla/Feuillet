package fr.cklla.feuillet.ui.fiche

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.cklla.feuillet.domain.cover.RefreshCoverUseCase
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.MAX_NOTES_LENGTH
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.model.takeWithinLimit
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.domain.repository.VolumeRepository
import fr.cklla.feuillet.domain.synopsis.TranslateSynopsisUseCase
import fr.cklla.feuillet.domain.usecase.SetVolumeReadUseCase
import fr.cklla.feuillet.domain.util.TimeSource
import fr.cklla.feuillet.domain.util.selectableFinishedYears
import fr.cklla.feuillet.ui.bibliotheque.finishedYear
import fr.cklla.feuillet.ui.navigation.FeuilletDestinations
import fr.cklla.feuillet.ui.synopsis.SynopsisController
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Délai entre la dernière frappe et l'enregistrement des notes. */
const val NOTES_SAVE_DELAY_MILLIS = 600L

/**
 * Fiche d'un livre (roman ou série de manga). L'affichage vient du dépôt, et chaque action n'envoie que ce
 * qu'elle change : l'écran ne garde aucune copie du livre à renvoyer, donc rien n'est remis à son ancienne
 * valeur si un champ a changé entre-temps (traduction du résumé, autre appareil).
 *
 * Les notes sont les seules à passer par un brouillon : le champ de texte reste fluide pendant la frappe, et
 * l'enregistrement part après une courte pause, à la fermeture de l'écran ou au passage en arrière-plan
 * ([flushNotes]).
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class FicheLivreViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val books: BookRepository,
    private val volumeRepository: VolumeRepository,
    private val setVolumeRead: SetVolumeReadUseCase,
    private val timeSource: TimeSource,
    translateSynopsis: TranslateSynopsisUseCase,
    refreshCover: RefreshCoverUseCase,
) : ViewModel() {

    private val bookId: String = savedStateHandle[FeuilletDestinations.LIVRE_ARG_ID] ?: ""

    private val notesDraft = MutableStateFlow<String?>(null)
    private val writeFailed = MutableStateFlow(false)
    private val synopsisController = SynopsisController(viewModelScope) { translateSynopsis(it) }

    private val bookFlow: Flow<Book?> = books.observeBookById(bookId)

    private val readVolumes: Flow<Set<Int>> = bookFlow
        .map { it?.takeIf { book -> book.kind == BookKind.MANGA }?.id }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(emptySet()) else volumeRepository.observeReadVolumes(id) }

    private val ownedVolumes: Flow<Set<Int>> = bookFlow
        .map { it?.takeIf { book -> book.kind == BookKind.MANGA }?.id }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(emptySet()) else volumeRepository.observeOwnedVolumes(id) }

    private val bookState: Flow<FicheLivreUiState> = combine(
        bookFlow,
        bookFlow.flatMapLatest { book -> book?.sagaId?.let(books::observeSagaById) ?: flowOf(null) },
        notesDraft,
        synopsisController.state,
        writeFailed,
    ) { book, saga, draft, synopsis, failed ->
        val finished = book != null && book.status in FINISHED_STATUSES
        FicheLivreUiState(
            isLoading = false,
            book = book,
            saga = saga,
            notes = draft ?: book?.notes.orEmpty(),
            finishedYear = book?.takeIf { finished }?.let { finishedYear(it, timeSource.zone) },
            canEditYear = finished,
            yearChoices = if (finished) selectableFinishedYears(timeSource) else emptyList(),
            synopsis = synopsis,
            writeFailed = failed,
        )
    }

    val uiState: StateFlow<FicheLivreUiState> = combine(bookState, readVolumes, ownedVolumes) { state, read, owned ->
        val manga = state.book?.takeIf { it.kind == BookKind.MANGA }
        state.copy(volumes = manga?.let { volumesUiState(it.volumeCount, read, owned) })
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FicheLivreUiState(),
    )

    init {
        // Une seule tentative par ouverture de la fiche ; le cas d'usage décide s'il y a quelque chose à chercher.
        viewModelScope.launch { refreshCover(bookId) }
        viewModelScope.launch {
            notesDraft.filterNotNull().debounce(NOTES_SAVE_DELAY_MILLIS).collect { saveNotes(it) }
        }
        // Le brouillon s'efface une fois que Room a repris le même texte : jusque-là, le champ ne doit pas
        // repasser par l'ancienne valeur (le curseur sauterait).
        viewModelScope.launch {
            bookFlow.collect { book -> if (book != null) notesDraft.update { if (it == book.notes) null else it } }
        }
    }

    fun onStatusSelected(status: ReadStatus) = write { books.setStatus(bookId, status) }

    /** Re-toucher l'étoile qui correspond déjà à la note l'efface (« aucune note »). */
    fun onRatingSelected(star: Int) {
        val current = uiState.value.book?.rating
        write { books.setRating(bookId, if (current == star) null else star) }
    }

    fun onYearSelected(year: Int) = write { books.setFinishedYear(bookId, year) }

    fun onOwnsPaperToggled() {
        val owns = uiState.value.book?.ownsPaper ?: return
        write { books.setOwnsPaper(bookId, !owns) }
    }

    fun onOwnsDigitalToggled() {
        val owns = uiState.value.book?.ownsDigital ?: return
        write { books.setOwnsDigital(bookId, !owns) }
    }

    /** Coche le tome s'il n'est pas lu, le décoche sinon. */
    fun onVolumeToggled(volume: Int) {
        val read = uiState.value.volumes?.read ?: return
        write { setVolumeRead(bookId, volume, volume !in read) }
    }

    fun onMarkAllVolumesRead() = write { setVolumeRead.markAllRead(bookId) }

    /**
     * Coche le tome s'il n'est pas possédé, le décoche sinon. La possession n'a aucun effet sur le
     * statut : elle ne passe pas par le cas d'usage des tomes lus.
     */
    fun onVolumeOwnedToggled(volume: Int) {
        val volumes = uiState.value.volumes?.takeIf { it.tracksOwnership } ?: return
        write { volumeRepository.setVolumeOwned(bookId, volume, volume !in volumes.owned) }
    }

    /** Marque possédés tous les tomes parus ; sans nombre de tomes parus, il n'y a rien de borné à cocher. */
    fun onMarkAllVolumesOwned() {
        val volumes = uiState.value.volumes?.takeIf { it.tracksOwnership } ?: return
        val count = volumes.volumeCount ?: return
        write { volumeRepository.markVolumesOwned(bookId, (1..count).toSet()) }
    }

    /** Nombre de tomes parus ; `null` pour dire qu'il est inconnu. Ne change jamais le statut. */
    fun onVolumeCountChanged(count: Int?) = write { books.setVolumeCount(bookId, count) }

    // Coupé à la saisie, sous les yeux de l'utilisateur, plutôt qu'à l'envoi où la fin disparaîtrait sans qu'il le voie.
    fun onNotesChanged(text: String) {
        notesDraft.value = text.takeWithinLimit(MAX_NOTES_LENGTH)
    }

    /** Enregistre tout de suite la saisie en attente (fermeture de l'écran, passage en arrière-plan). */
    fun flushNotes() {
        val draft = notesDraft.value ?: return
        viewModelScope.launch { saveNotes(draft) }
    }

    fun onSynopsisToggled() {
        val book = uiState.value.book ?: return
        synopsisController.onToggle(book)
    }

    fun onRemove() = write { books.deleteBook(bookId) }

    private suspend fun saveNotes(text: String) {
        report(books.setNotes(bookId, text))
    }

    private fun write(action: suspend () -> Resource<Unit>) {
        viewModelScope.launch { report(action()) }
    }

    private fun report(result: Resource<Unit>) {
        writeFailed.value = result is Resource.Error
    }

    private companion object {
        val FINISHED_STATUSES = setOf(ReadStatus.LU, ReadStatus.ABANDONNE)
    }
}
