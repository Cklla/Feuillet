package fr.cklla.feuillet.ui.theme

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import fr.cklla.feuillet.R
import fr.cklla.feuillet.domain.model.ReadStatus

/** Couleur de statut + fond/bordure du badge associé. */
data class StatusPalette(
    val color: Color,
    val badgeBackground: Color,
    val badgeBorder: Color,
)

@StringRes
fun ReadStatus.labelRes(): Int = when (this) {
    ReadStatus.A_LIRE -> R.string.filter_a_lire
    ReadStatus.EN_COURS -> R.string.filter_en_cours
    ReadStatus.LU -> R.string.filter_lu
    ReadStatus.ABANDONNE -> R.string.filter_abandonne
}

fun ReadStatus.palette(): StatusPalette = when (this) {
    ReadStatus.A_LIRE -> StatusPalette(
        color = TextMuted,
        badgeBackground = TextMuted.copy(alpha = 0.12f),
        badgeBorder = TextMuted.copy(alpha = 0.4f),
    )
    ReadStatus.EN_COURS -> StatusPalette(
        color = AccentPurpleLight,
        badgeBackground = AccentPurple.copy(alpha = 0.16f),
        badgeBorder = AccentPurple.copy(alpha = 0.45f),
    )
    ReadStatus.LU -> StatusPalette(
        color = SuccessGreen,
        badgeBackground = SuccessGreen.copy(alpha = 0.14f),
        badgeBorder = SuccessGreen.copy(alpha = 0.4f),
    )
    ReadStatus.ABANDONNE -> StatusPalette(
        color = ErrorCoral,
        badgeBackground = ErrorCoral.copy(alpha = 0.12f),
        badgeBorder = ErrorCoral.copy(alpha = 0.4f),
    )
}
