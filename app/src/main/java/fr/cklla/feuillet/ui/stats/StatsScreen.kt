package fr.cklla.feuillet.ui.stats

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.cklla.feuillet.R
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.ui.components.KindChipsRow
import fr.cklla.feuillet.ui.components.YearChipsRow
import fr.cklla.feuillet.ui.labelRes
import fr.cklla.feuillet.ui.theme.AccentPurpleLight
import fr.cklla.feuillet.ui.theme.BackgroundDark
import fr.cklla.feuillet.ui.theme.BorderHairline
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.FeuilletTheme
import fr.cklla.feuillet.ui.theme.SurfaceCard
import fr.cklla.feuillet.ui.theme.TextMuted
import fr.cklla.feuillet.ui.theme.TextPrimary
import fr.cklla.feuillet.ui.theme.TextSecondary
import fr.cklla.feuillet.ui.theme.color
import java.util.Locale

@Composable
fun StatsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StatsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(onBack = onBack)
    StatsContent(
        uiState = uiState,
        onYearSelected = viewModel::onYearSelected,
        onKindSelected = viewModel::onKindSelected,
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
private fun StatsContent(
    uiState: StatsUiState,
    onYearSelected: (Int?) -> Unit,
    onKindSelected: (BookKind?) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stats = uiState.stats
    Column(modifier = modifier.fillMaxSize().background(BackgroundDark)) {
        Text(
            text = "‹ " + stringResource(R.string.stats_back),
            style = FeuilletTextStyles.backLabel,
            color = AccentPurpleLight,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(onClick = onBack)
                .padding(horizontal = 20.dp, vertical = 12.dp),
        )
        Column(modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 4.dp)) {
            Text(text = stringResource(R.string.stats_kicker), style = FeuilletTextStyles.kicker, color = AccentPurpleLight)
            Text(text = stringResource(R.string.stats_title), style = FeuilletTextStyles.screenTitle, color = TextPrimary)
        }
        if (uiState.availableYears.isNotEmpty()) {
            YearChipsRow(years = uiState.availableYears, selectedYear = stats.selectedYear, onYearSelected = onYearSelected)
        }
        KindChipsRow(selectedKind = stats.selectedKind, onKindSelected = onKindSelected)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            KindDonutChart(stats = stats)
            KindLegend(stats = stats)
            // Seule la fin d'une lecture est datée : avec une année choisie, les autres chiffres
            // (en cours, à lire, tomes, part lue) n'auraient pas de sens.
            if (stats.selectedYear == null) {
                SnapshotCards(stats = stats)
            }
        }
    }
}

/**
 * Anneau de répartition par type : un segment par type, dans l'ordre de [BookKind.entries], en
 * partant du haut dans le sens horaire. Anneau gris de bordure quand il n'y a rien à répartir.
 * Quand un type est sélectionné, son segment reste plein et l'autre est atténué ; le nombre au
 * centre est celui de la sélection.
 */
@Composable
internal fun KindDonutChart(stats: StatsData, modifier: Modifier = Modifier) {
    val segments = donutSegments(stats.countsByKind)
    Box(modifier = modifier.size(150.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidthPx = 23.dp.toPx()
            val diameter = size.minDimension - strokeWidthPx
            val topLeft = Offset(strokeWidthPx / 2, strokeWidthPx / 2)
            val arcSize = Size(diameter, diameter)
            if (segments.isEmpty()) {
                drawArc(
                    color = BorderHairline,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidthPx),
                )
            } else {
                segments.forEach { segment ->
                    val dimmed = stats.selectedKind != null && stats.selectedKind != segment.kind
                    drawArc(
                        color = segment.kind.color().copy(alpha = if (dimmed) DIMMED_ALPHA else 1f),
                        startAngle = segment.startAngle,
                        sweepAngle = segment.sweepAngle,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidthPx),
                    )
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = stats.readCount.toString(), style = FeuilletTextStyles.donutValue, color = TextPrimary)
            Text(
                text = stringResource(R.string.stats_donut_label).uppercase(Locale.FRENCH),
                style = FeuilletTextStyles.donutLabel,
                color = TextMuted,
            )
        }
    }
}

private const val DIMMED_ALPHA = 0.3f

@Composable
internal fun KindLegend(stats: StatsData, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BookKind.entries.forEach { kind ->
            val dimmed = stats.selectedKind != null && stats.selectedKind != kind
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(kind.color().copy(alpha = if (dimmed) DIMMED_ALPHA else 1f)),
                )
                Text(
                    text = stringResource(kind.labelRes()),
                    style = FeuilletTextStyles.legendLabel,
                    color = if (dimmed) TextMuted else TextSecondary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = (stats.countsByKind[kind] ?: 0).toString(),
                    style = FeuilletTextStyles.legendCount,
                    color = if (dimmed) TextMuted else TextPrimary,
                )
            }
        }
    }
}

/** Cartes de l'état actuel de la bibliothèque : tomes lus, en cours, à lire, et part lue. */
@Composable
private fun SnapshotCards(stats: StatsData) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Le type Roman n'a pas de tomes à cocher : la carte n'aurait rien à compter.
        val showVolumes = stats.selectedKind != BookKind.ROMAN
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(label = stringResource(R.string.stats_card_in_progress), value = stats.inProgressCount, modifier = Modifier.weight(1f))
            StatCard(label = stringResource(R.string.stats_card_to_read), value = stats.toReadCount, modifier = Modifier.weight(1f))
        }
        if (showVolumes) {
            StatCard(label = stringResource(R.string.stats_card_volumes), value = stats.readVolumeCount, modifier = Modifier.fillMaxWidth())
        }
        stats.readPercent?.let { percent ->
            Text(
                text = stringResource(R.string.stats_percent, percent),
                style = FeuilletTextStyles.cardSubtitle,
                color = TextMuted,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun StatCard(label: String, value: Int, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceCard)
            .border(BorderStroke(0.5.dp, BorderHairline.copy(alpha = 0.6f)), RoundedCornerShape(8.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(text = value.toString(), style = FeuilletTextStyles.statValueMedium, color = TextPrimary)
        Text(text = label, style = FeuilletTextStyles.cardSubtitle, color = TextMuted)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0812)
@Composable
private fun StatsContentPreview() {
    FeuilletTheme {
        StatsContent(
            uiState = StatsUiState(
                stats = StatsData(
                    readCount = 12,
                    countsByKind = mapOf(BookKind.ROMAN to 8, BookKind.MANGA to 4),
                    inProgressCount = 3,
                    toReadCount = 9,
                    readVolumeCount = 41,
                    readPercent = 38,
                ),
                availableYears = listOf(2026, 2025),
            ),
            onYearSelected = {},
            onKindSelected = {},
            onBack = {},
        )
    }
}
