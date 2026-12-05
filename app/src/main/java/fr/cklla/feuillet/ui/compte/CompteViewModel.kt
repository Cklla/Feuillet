package fr.cklla.feuillet.ui.compte

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.cklla.feuillet.domain.model.AuthUser
import fr.cklla.feuillet.domain.repository.AuthRepository
import fr.cklla.feuillet.domain.repository.PendingWrites
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Compte Google connecté et déconnexion. Se déconnecter vide les données locales : les écritures
 * encore dans la file d'envoi seraient perdues, d'où une confirmation quand il en reste.
 */
@HiltViewModel
class CompteViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val pendingWrites: PendingWrites,
) : ViewModel() {

    val currentUser: StateFlow<AuthUser?> = authRepository.currentUser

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
