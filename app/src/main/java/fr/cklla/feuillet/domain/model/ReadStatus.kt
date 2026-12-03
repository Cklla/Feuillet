package fr.cklla.feuillet.domain.model

/** Statut de lecture d'un livre. Les noms sont ceux stockés côté serveur (colonne `status`). */
enum class ReadStatus {
    A_LIRE,
    EN_COURS,
    LU,
    ABANDONNE,
}
