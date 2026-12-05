package fr.cklla.feuillet.ui.saga

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.cklla.feuillet.R
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.saga.SagaSummary
import fr.cklla.feuillet.ui.components.BookCoverPlaceholder
import fr.cklla.feuillet.ui.components.StatusBadge
import fr.cklla.feuillet.ui.fiche.SectionLabel
import fr.cklla.feuillet.ui.theme.AccentPurpleLight
import fr.cklla.feuillet.ui.theme.BackgroundDark
import fr.cklla.feuillet.ui.theme.BorderHairline
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.SurfaceCard
import fr.cklla.feuillet.ui.theme.TextMuted
import fr.cklla.feuillet.ui.theme.TextPrimary
import fr.cklla.feuillet.ui.theme.TextSecondary

/** Fiche d'une saga : titre, résumé général s'il existe, progression et liste des tomes, chacun ouvrable. */
@Composable
fun SagaScreen(
    onBack: () -> Unit,
    onBookClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SagaViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(onBack = onBack)
    // Saga disparue (ou vidée) ici ou depuis un autre appareil : plus rien à montrer.
    LaunchedEffect(state.isLoading, state.summary == null) {
        if (!state.isLoading && state.summary == null) onBack()
    }

    Column(modifier = modifier.fillMaxSize().background(BackgroundDark)) {
        Text(
            text = "‹ " + stringResource(R.string.apercu_back),
            style = FeuilletTextStyles.backLabel,
            color = AccentPurpleLight,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(onClick = onBack)
                .padding(horizontal = 20.dp, vertical = 12.dp),
        )
        val summary = state.summary ?: return@Column
        SagaContent(summary = summary, onBookClick = onBookClick)
    }
}

@Composable
private fun SagaContent(summary: SagaSummary, onBookClick: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            BookCoverPlaceholder(title = summary.saga.title, width = 104.dp, height = 150.dp, coverUrl = summary.coverUrl)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = summary.saga.title, style = FeuilletTextStyles.detailTitle, color = TextPrimary)
                summary.author?.let { Text(text = it, style = FeuilletTextStyles.detailSubtitle, color = TextSecondary) }
                Text(text = stringResource(R.string.saga_kind_label), style = FeuilletTextStyles.badgeLabel, color = AccentPurpleLight)
                Text(
                    text = pluralStringResource(R.plurals.fiche_volumes_progress, summary.readCount, summary.readCount, summary.totalCount),
                    style = FeuilletTextStyles.cardSubtitle,
                    color = TextMuted,
                )
            }
        }

        summary.saga.synopsis?.takeIf { it.isNotBlank() }?.let { synopsis ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(stringResource(R.string.apercu_synopsis_label))
                Text(text = synopsis, style = FeuilletTextStyles.notesText, color = TextSecondary)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel(stringResource(R.string.fiche_volumes_label))
            summary.tomes.forEach { tome -> TomeRow(tome = tome, onClick = { onBookClick(tome.id) }) }
        }
    }
}

@Composable
private fun TomeRow(tome: Book, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceCard)
            .border(BorderStroke(0.5.dp, BorderHairline.copy(alpha = 0.4f)), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = tome.sagaPosition?.toString() ?: stringResource(R.string.saga_tome_unnumbered),
            style = FeuilletTextStyles.cardTitle,
            color = AccentPurpleLight,
            modifier = Modifier.width(28.dp),
        )
        Text(
            text = tome.title,
            style = FeuilletTextStyles.cardTitle,
            color = TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        StatusBadge(status = tome.status)
    }
}
