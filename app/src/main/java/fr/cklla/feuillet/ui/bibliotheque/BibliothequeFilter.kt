package fr.cklla.feuillet.ui.bibliotheque

import androidx.annotation.StringRes
import fr.cklla.feuillet.R
import fr.cklla.feuillet.domain.model.ReadStatus

/** Filtre de statut appliqué à la Bibliothèque (« Tous » en plus des quatre [ReadStatus]). */
enum class BibliothequeFilter(@param:StringRes val labelRes: Int) {
    TOUS(R.string.filter_tous),
    A_LIRE(R.string.filter_a_lire),
    EN_COURS(R.string.filter_en_cours),
    LU(R.string.filter_lu),
    ABANDONNE(R.string.filter_abandonne),
}

fun BibliothequeFilter.matches(status: ReadStatus): Boolean = when (this) {
    BibliothequeFilter.TOUS -> true
    BibliothequeFilter.A_LIRE -> status == ReadStatus.A_LIRE
    BibliothequeFilter.EN_COURS -> status == ReadStatus.EN_COURS
    BibliothequeFilter.LU -> status == ReadStatus.LU
    BibliothequeFilter.ABANDONNE -> status == ReadStatus.ABANDONNE
}

/** Les puces d'année n'ont de sens que sous Lu et Abandonné : seuls ces livres ont une année de fin. */
val BibliothequeFilter.hasYears: Boolean
    get() = this == BibliothequeFilter.LU || this == BibliothequeFilter.ABANDONNE
