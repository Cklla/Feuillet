package fr.cklla.feuillet.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fr.cklla.feuillet.R
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.ui.filterLabelRes
import fr.cklla.feuillet.ui.theme.AccentPurpleMuted
import fr.cklla.feuillet.ui.theme.BorderHairline
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.TextPrimary
import fr.cklla.feuillet.ui.theme.TextTertiary

/**
 * Rangées de chips secondaires (année de lecture, type de livre), partagées entre la
 * Bibliothèque et l'écran Statistiques : même présentation, même comportement de sélection.
 */

@Composable
fun YearChipsRow(
    years: List<Int>,
    selectedYear: Int?,
    onYearSelected: (Int?) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SecondaryChip(
                label = stringResource(R.string.filter_annee_toutes),
                selected = selectedYear == null,
                onClick = { onYearSelected(null) },
            )
        }
        items(items = years, key = { it }) { year ->
            SecondaryChip(
                label = year.toString(),
                selected = year == selectedYear,
                onClick = { onYearSelected(year) },
            )
        }
    }
}

@Composable
fun SecondaryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(16.dp))
            .then(
                if (selected) Modifier.background(AccentPurpleMuted)
                else Modifier.border(BorderStroke(0.5.dp, BorderHairline.copy(alpha = 0.4f)), RoundedCornerShape(16.dp))
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = FeuilletTextStyles.chipLabel,
            color = if (selected) TextPrimary else TextTertiary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
fun KindChipsRow(
    selectedKind: BookKind?,
    onKindSelected: (BookKind?) -> Unit,
    sagasSelected: Boolean = false,
    onSagasSelected: (() -> Unit)? = null,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SecondaryChip(
                label = stringResource(R.string.filter_type_tous),
                selected = selectedKind == null && !sagasSelected,
                onClick = { onKindSelected(null) },
            )
        }
        items(items = BookKind.entries, key = { it.name }) { kind ->
            SecondaryChip(
                label = stringResource(kind.filterLabelRes()),
                selected = kind == selectedKind,
                onClick = { onKindSelected(kind) },
            )
        }
        // Les statistiques ne distinguent pas les sagas : sans action, la puce n'est pas proposée.
        if (onSagasSelected != null) {
            item {
                SecondaryChip(
                    label = stringResource(R.string.filter_kind_sagas),
                    selected = sagasSelected,
                    onClick = onSagasSelected,
                )
            }
        }
    }
}
