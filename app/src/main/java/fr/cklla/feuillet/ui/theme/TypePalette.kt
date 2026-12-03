package fr.cklla.feuillet.ui.theme

import androidx.compose.ui.graphics.Color
import fr.cklla.feuillet.domain.model.BookKind

/** Couleur associée à un type de livre dans les statistiques. */
fun BookKind.color(): Color = when (this) {
    BookKind.ROMAN -> TypeRoman
    BookKind.MANGA -> TypeManga
}
