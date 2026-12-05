package fr.cklla.feuillet.data.repository

import fr.cklla.feuillet.domain.model.AuthState
import fr.cklla.feuillet.domain.model.AuthUser
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.auth.user.UserInfo
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

internal fun UserInfo.toAuthUser() = AuthUser(uid = id, displayName = userMetadata.displayName())

// Google renseigne `full_name` et `name` ; l'un ou l'autre suffit pour un simple affichage.
private fun JsonObject?.displayName(): String? =
    listOf("full_name", "name").firstNotNullOfOrNull { key ->
        runCatching { this?.get(key)?.jsonPrimitive?.contentOrNull }.getOrNull()?.takeIf { it.isNotBlank() }
    }

/**
 * Traduit l'état de session du SDK en [AuthState].
 *
 * `RefreshFailure` (jeton expiré qu'on ne peut pas renouveler, typiquement hors ligne) n'est **pas**
 * une déconnexion : la session enregistrée existe toujours et sera renouvelée au retour du réseau.
 * Le SDK n'expose alors plus l'utilisateur, d'où [storedUser], lu dans la session enregistrée :
 * sans lui l'application afficherait l'écran de connexion à un utilisateur hors ligne.
 */
internal fun SessionStatus.toAuthState(storedUser: UserInfo?): AuthState = when (this) {
    is SessionStatus.Initializing -> AuthState.Initializing
    is SessionStatus.NotAuthenticated -> AuthState.SignedOut
    is SessionStatus.Authenticated -> session.user.toSignedInOrOut()
    is SessionStatus.RefreshFailure -> storedUser.toSignedInOrOut()
}

/**
 * Un compte anonyme (session créée sans identité Google) n'est jamais une connexion valide pour
 * l'app : seule une identité Google autorisée donne accès à la bibliothèque. Il est traité comme
 * une absence de session, ce qui renvoie à l'écran de connexion.
 */
private fun UserInfo?.toSignedInOrOut(): AuthState =
    if (this == null || isAnonymous == true) AuthState.SignedOut else AuthState.SignedIn(toAuthUser())
