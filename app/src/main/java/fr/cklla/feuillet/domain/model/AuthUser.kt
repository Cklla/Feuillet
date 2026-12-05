package fr.cklla.feuillet.domain.model

/**
 * Utilisateur connecté, tel que manipulé par l'UI et les ViewModels.
 *
 * Volontairement minimal : seul [uid] est réellement utilisé (identifie le compte pour la synchro et
 * ses règles d'accès par ligne). [displayName] ne sert qu'à un affichage de courtoisie, jamais stocké.
 */
data class AuthUser(
    val uid: String,
    val displayName: String?,
)
