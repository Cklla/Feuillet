package fr.cklla.feuillet.ui.compte

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.cklla.feuillet.domain.model.AuthUser
import fr.cklla.feuillet.domain.recap.recapTargetYear
import fr.cklla.feuillet.domain.repository.AuthRepository
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.domain.repository.PendingWrites
import fr.cklla.feuillet.domain.util.TimeSource
import fr.cklla.feuillet.domain.util.today
import fr.cklla.feuillet.ui.stats.computeStats
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Contenu de la carte « Récap » de l'onglet Compte. */
data class RecapCardState(val year: Int, val readCount: Int)

/**
 * Compte Google connecté et déconnexion. Se déconnecter vide les données locales : les écritures
 * encore dans la file d'envoi seraient perdues, d'où une confirmation quand il en reste.
 */
@HiltViewModel
class CompteViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val pendingWrites: PendingWrites,
    bookRepository: BookRepository,
    private val timeSource: TimeSource,
) : ViewModel() {

    val currentUser: StateFlow<AuthUser?> = authRepository.currentUser

    // Année du récap pour la date du jour, calculée une fois à la création : `null` hors fenêtre,
    // alors aucune carte n'est affichée. Le nombre de livres lus est suivi en direct.
    private val recapYear: Int? = recapTargetYear(timeSource.today())

    val recap: StateFlow<RecapCardState?> =
        if (recapYear == null) {
            MutableStateFlow(null)
        } else {
            bookRepository.observeBooks()
                .map { books ->
                    val stats = computeStats(books, readVolumes = emptyMap(), zone = timeSource.zone, selectedYear = recapYear)
                    RecapCardState(recapYear, stats.readCount)
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5_000),
                    initialValue = RecapCardState(recapYear, readCount = 0),
                )
        }

    private val _unsentWrites = MutableStateFlow<Int?>(null)

    /** Nombre d'écritures qui seraient perdues, tant que la confirmation de déconnexion est ouverte ; `null` sinon. */
    val unsentWrites: StateFlow<Int?> = _unsentWrites.asStateFlow()

    fun onSignOutClicked() {
        viewModelScope.launch {
            val pending = pendingWrites.count.first()
            if (pending > 0) _unsentWrites.value = pending else authRepository.signOut()
        }
    }

    fun onSignOutConfirmed() {
        _unsentWrites.value = null
        viewModelScope.launch { authRepository.signOut() }
    }

    fun onSignOutDismissed() {
        _unsentWrites.value = null
    }
}
