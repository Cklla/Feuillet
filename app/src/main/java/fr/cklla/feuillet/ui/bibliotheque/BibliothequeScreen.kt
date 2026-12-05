package fr.cklla.feuillet.ui.bibliotheque

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.cklla.feuillet.R
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.ui.components.BookCard
import fr.cklla.feuillet.ui.components.EmptyState
import fr.cklla.feuillet.ui.components.KindChipsRow
import fr.cklla.feuillet.ui.components.SagaCard
import fr.cklla.feuillet.ui.components.ScreenHeader
import fr.cklla.feuillet.ui.components.YearChipsRow
import fr.cklla.feuillet.ui.theme.AccentPurple
import fr.cklla.feuillet.ui.theme.BackgroundDark
import fr.cklla.feuillet.ui.theme.BorderHairline
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.FeuilletTheme
import fr.cklla.feuillet.ui.theme.TextPrimary
import fr.cklla.feuillet.ui.theme.TextTertiary

/** Bibliothèque : toute la collection, filtrable par statut, type et année de fin. */
@Composable
fun BibliothequeScreen(
    modifier: Modifier = Modifier,
    onBookClick: (String) -> Unit = {},
    onSagaClick: (String) -> Unit = {},
    viewModel: BibliothequeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    BibliothequeContent(
        uiState = uiState,
        onFilterSelected = viewModel::onFilterSelected,
        onYearSelected = viewModel::onYearSelected,
        onKindSelected = viewModel::onKindSelected,
        onSagasSelected = viewModel::onSagasSelected,
        onBookClick = onBookClick,
        onSagaClick = onSagaClick,
        onReadNextVolume = viewModel::onReadNextVolume,
        modifier = modifier,
    )
}

@Composable
private fun BibliothequeContent(
    uiState: BibliothequeUiState,
    onFilterSelected: (BibliothequeFilter) -> Unit,
    onYearSelected: (Int?) -> Unit,
    onKindSelected: (BookKind?) -> Unit,
    onSagasSelected: () -> Unit,
    onBookClick: (String) -> Unit,
    onSagaClick: (String) -> Unit,
    onReadNextVolume: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().background(BackgroundDark)) {
        ScreenHeader(
            kicker = stringResource(R.string.bibliotheque_kicker),
            title = stringResource(R.string.bibliotheque_title),
        )
        FilterChipsRow(
            selectedFilter = uiState.selectedFilter,
            counts = uiState.filterCounts,
            onFilterSelected = onFilterSelected,
        )
        KindChipsRow(
            selectedKind = uiState.selectedKind,
            onKindSelected = onKindSelected,
            sagasSelected = uiState.showSagas,
            onSagasSelected = onSagasSelected,
        )
        if (uiState.selectedFilter.hasYears && uiState.availableYears.isNotEmpty()) {
            YearChipsRow(years = uiState.availableYears, selectedYear = uiState.selectedYear, onYearSelected = onYearSelected)
        }
        when {
            uiState.isLoading -> Box(Modifier.weight(1f))
            uiState.showSagas && uiState.visibleSagas.isEmpty() -> EmptyState(
                title = stringResource(R.string.empty_title),
                message = stringResource(R.string.empty_message_sagas),
                modifier = Modifier.weight(1f),
            )
            uiState.showSagas -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(items = uiState.visibleSagas, key = { it.saga.id }) { summary ->
                    SagaCard(
                        title = summary.saga.title,
                        author = summary.author,
                        coverUrl = summary.coverUrl,
                        readCount = summary.readCount,
                        totalCount = summary.totalCount,
                        onClick = { onSagaClick(summary.saga.id) },
                    )
                }
            }
            uiState.visibleBooks.isEmpty() -> EmptyState(
                title = stringResource(R.string.empty_title),
                message = stringResource(emptyMessageRes(uiState.selectedFilter)),
                modifier = Modifier.weight(1f),
            )
            else -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(items = uiState.visibleBooks, key = { it.id }) { book ->
                    BookCard(
                        title = book.title,
                        author = book.authors.firstOrNull(),
                        kind = book.kind,
                        status = book.status,
                        coverUrl = book.coverUrl,
                        onClick = { onBookClick(book.id) },
                        nextVolume = uiState.nextVolumes[book.id],
                        onReadNext = { onReadNextVolume(book.id) },
                    )
                }
            }
        }
    }
}

private fun emptyMessageRes(filter: BibliothequeFilter): Int = when (filter) {
    BibliothequeFilter.TOUS -> R.string.bibliotheque_empty_message
    BibliothequeFilter.A_LIRE -> R.string.empty_message_a_lire
    BibliothequeFilter.EN_COURS -> R.string.empty_message_en_cours
    BibliothequeFilter.LU -> R.string.empty_message_lu
    BibliothequeFilter.ABANDONNE -> R.string.empty_message_abandonne
}

@Composable
private fun FilterChipsRow(
    selectedFilter: BibliothequeFilter,
    counts: Map<BibliothequeFilter, Int>,
    onFilterSelected: (BibliothequeFilter) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(items = BibliothequeFilter.entries, key = { it.name }) { filter ->
            FilterChip(
                filter = filter,
                count = counts[filter] ?: 0,
                selected = filter == selectedFilter,
                onClick = { onFilterSelected(filter) },
            )
        }
    }
}

@Composable
private fun FilterChip(filter: BibliothequeFilter, count: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(20.dp))
            .then(
                if (selected) Modifier.background(AccentPurple)
                else Modifier.border(BorderStroke(0.5.dp, BorderHairline.copy(alpha = 0.6f)), RoundedCornerShape(20.dp)),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.filter_chip_label, stringResource(filter.labelRes), count),
            style = FeuilletTextStyles.chipLabel.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = if (selected) TextPrimary else TextTertiary,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0812)
@Composable
private fun BibliothequeContentPreview() {
    val books = listOf(
        Book(id = "1", kind = BookKind.ROMAN, title = "Le Petit Prince", authors = listOf("Antoine de Saint-Exupéry"), status = ReadStatus.LU),
        Book(id = "2", kind = BookKind.MANGA, title = "Bonne nuit Punpun", authors = listOf("Inio Asano"), status = ReadStatus.EN_COURS),
    )
    FeuilletTheme {
        BibliothequeContent(
            uiState = BibliothequeUiState(isLoading = false, visibleBooks = books, filterCounts = countByFilter(books)),
            onFilterSelected = {},
            onYearSelected = {},
            onKindSelected = {},
            onSagasSelected = {},
            onBookClick = {},
            onSagaClick = {},
            onReadNextVolume = {},
        )
    }
}
