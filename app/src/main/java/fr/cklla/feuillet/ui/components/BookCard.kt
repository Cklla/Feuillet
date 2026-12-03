package fr.cklla.feuillet.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.cklla.feuillet.R
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.ui.labelRes
import fr.cklla.feuillet.ui.theme.BorderHairline
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.SurfaceCard
import fr.cklla.feuillet.ui.theme.TextMuted
import fr.cklla.feuillet.ui.theme.TextPrimary

/**
 * Carte d'un livre de la Bibliothèque : couverture, titre, auteur, type et badge de statut.
 * Les paramètres sont volontairement simples : la carte ne dépend pas du modèle de données.
 */
@Composable
fun BookCard(
    title: String,
    author: String?,
    kind: BookKind,
    status: ReadStatus,
    coverUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceCard)
            .border(BorderStroke(0.5.dp, BorderHairline.copy(alpha = 0.4f)), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BookCoverPlaceholder(
            title = title,
            width = 56.dp,
            height = 76.dp,
            coverUrl = coverUrl,
            letterStyle = FeuilletTextStyles.coverLetterListCard,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = FeuilletTextStyles.cardTitle,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (author.isNullOrBlank()) {
                    stringResource(kind.labelRes())
                } else {
                    stringResource(R.string.book_card_kind_author, stringResource(kind.labelRes()), author)
                },
                style = FeuilletTextStyles.cardSubtitle,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(6.dp))
            StatusBadge(status = status)
        }
    }
}
