package fr.cklla.feuillet.ui.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.cklla.feuillet.R
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.ui.filterLabelRes
import fr.cklla.feuillet.ui.theme.AccentPurple
import fr.cklla.feuillet.ui.theme.AccentPurpleLight
import fr.cklla.feuillet.ui.theme.BackgroundDark
import fr.cklla.feuillet.ui.theme.BorderHairline
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.FeuilletTheme
import fr.cklla.feuillet.ui.theme.SuccessGreen
import fr.cklla.feuillet.ui.theme.SurfaceCard
import fr.cklla.feuillet.ui.theme.TextPrimary
import fr.cklla.feuillet.ui.theme.TextTertiary
import fr.cklla.feuillet.ui.theme.color

/**
 * Bilan d'une année : total de livres lus et répartition par type, calculés par [computeStats]
 * sur l'année ciblée. Le total et chaque compteur ouvrent la liste correspondante (voir
 * [RecapBooksScreen]) ; `null` désigne tous les types.
 */
@Composable
fun RecapScreen(
    onBackClick: () -> Unit,
    onBookListClick: (year: Int, kind: BookKind?) -> Unit,
    onStoryClick: (year: Int) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RecapViewModel = hiltViewModel(),
) {
    val stats by viewModel.uiState.collectAsStateWithLifecycle()
    RecapContent(
        year = viewModel.year,
        stats = stats,
        onBackClick = onBackClick,
        onBookListClick = { kind -> onBookListClick(viewModel.year, kind) },
        onStoryClick = { onStoryClick(viewModel.year) },
        modifier = modifier,
    )
}

@Composable
private fun RecapContent(
    year: Int,
    stats: StatsData,
    onBackClick: () -> Unit,
    onBookListClick: (BookKind?) -> Unit,
    onStoryClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BackgroundDark),
    ) {
        StatsBackHeader(label = stringResource(R.string.recap_back), onBackClick = onBackClick)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Column {
                Text(text = stringResource(R.string.recap_kicker), style = FeuilletTextStyles.kicker, color = AccentPurpleLight)
                Text(text = stringResource(R.string.recap_title, year), style = FeuilletTextStyles.screenTitle, color = TextPrimary)
            }
            Button(
                onClick = onStoryClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentPurple, contentColor = TextPrimary),
            ) {
                Text(text = stringResource(R.string.recap_story_button), style = FeuilletTextStyles.statusPillLabel)
            }
            RecapHeroCard(stats = stats, onBookListClick = onBookListClick)
        }
    }
}

/**
 * Total mis en avant (gros chiffre central) puis un compteur par type. Les valeurs viennent telles
 * quelles de [stats], aucun calcul ici. Total et compteurs sont cliquables, désactivés à 0 : inutile
 * d'ouvrir une liste qu'on sait vide.
 */
@Composable
private fun RecapHeroCard(stats: StatsData, onBookListClick: (BookKind?) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceCard)
            .border(BorderStroke(0.5.dp, BorderHairline.copy(alpha = 0.5f)), RoundedCornerShape(12.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = stats.readCount > 0) { onBookListClick(null) }
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = stats.readCount.toString(), style = FeuilletTextStyles.donutValue, color = SuccessGreen)
            Text(text = stringResource(R.string.recap_total_label), style = FeuilletTextStyles.cardSubtitle, color = TextTertiary)
        }
        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(color = BorderHairline.copy(alpha = 0.5f), thickness = 0.5.dp)
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            BookKind.entries.forEach { kind ->
                val count = stats.countsByKind[kind] ?: 0
                RecapKindStat(
                    value = count.toString(),
                    label = stringResource(kind.filterLabelRes()),
                    valueColor = kind.color(),
                    onClick = if (count > 0) ({ onBookListClick(kind) }) else null,
                )
            }
        }
    }
}

@Composable
private fun RecapKindStat(value: String, label: String, valueColor: Color, onClick: (() -> Unit)?) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = value, style = FeuilletTextStyles.statValueMedium, color = valueColor)
        Text(text = label, style = FeuilletTextStyles.cardSubtitle, color = TextTertiary)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0812)
@Composable
private fun RecapContentPreview() {
    val books = listOf(
        Book(id = "1", title = "Dune", kind = BookKind.ROMAN, status = ReadStatus.LU),
        Book(id = "2", title = "Vagabond", kind = BookKind.MANGA, status = ReadStatus.LU),
        Book(id = "3", title = "Monster", kind = BookKind.MANGA, status = ReadStatus.LU),
    )
    FeuilletTheme {
        RecapContent(
            year = 2026,
            stats = computeStats(
                books = books.map { it.copy(finishedAt = 1_790_000_000_000L) },
                readVolumes = emptyMap(),
                zone = java.time.ZoneId.systemDefault(),
                selectedYear = 2026,
            ),
            onBackClick = {},
            onBookListClick = {},
            onStoryClick = {},
        )
    }
}
