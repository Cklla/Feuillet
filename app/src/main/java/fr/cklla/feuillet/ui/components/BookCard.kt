package fr.cklla.feuillet.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.cklla.feuillet.R
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.ui.labelRes
import fr.cklla.feuillet.ui.theme.AccentPurpleLight
import fr.cklla.feuillet.ui.theme.BorderHairline
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.SurfaceCard
import fr.cklla.feuillet.ui.theme.SurfaceCardPressed
import fr.cklla.feuillet.ui.theme.TextMuted
import fr.cklla.feuillet.ui.theme.TextPrimary
import fr.cklla.feuillet.ui.theme.TextSecondary

/**
 * Carte d'un livre de la Bibliothèque : couverture, titre, auteur, type et badge de statut.
 * Les paramètres sont volontairement simples : la carte ne dépend pas du modèle de données.
 *
 * [nextVolume] : sur une série de manga en cours, le prochain tome à lire, avec un bouton « +1 » qui
 * le marque lu ([onReadNext]).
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
    nextVolume: Int? = null,
    onReadNext: () -> Unit = {},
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
            if (nextVolume != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.book_card_next_volume, nextVolume),
                    style = FeuilletTextStyles.cardSubtitle,
                    color = TextSecondary,
                )
            }
        }
        if (nextVolume != null) {
            ReadNextButton(nextVolume = nextVolume, onClick = onReadNext, modifier = Modifier.align(Alignment.CenterVertically))
        }
    }
}

@Composable
private fun ReadNextButton(nextVolume: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.book_card_read_next_description, nextVolume)
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(SurfaceCardPressed)
            .border(BorderStroke(1.dp, AccentPurpleLight), RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(text = stringResource(R.string.book_card_read_next_label), style = FeuilletTextStyles.statusPillLabel, color = AccentPurpleLight)
    }
}
