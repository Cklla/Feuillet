package fr.cklla.feuillet.ui

import androidx.annotation.StringRes
import fr.cklla.feuillet.R
import fr.cklla.feuillet.domain.model.BookKind

@StringRes
fun BookKind.labelRes(): Int = when (this) {
    BookKind.ROMAN -> R.string.book_kind_roman
    BookKind.MANGA -> R.string.book_kind_manga
}

/** Libellé pluriel d'un type, pour les puces de filtre (« Romans », « Manga »). */
@StringRes
fun BookKind.filterLabelRes(): Int = when (this) {
    BookKind.ROMAN -> R.string.filter_kind_roman
    BookKind.MANGA -> R.string.filter_kind_manga
}
