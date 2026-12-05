package fr.cklla.feuillet.ui.fiche

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fr.cklla.feuillet.R
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.ui.theme.AccentPurple
import fr.cklla.feuillet.ui.theme.AccentPurpleLight
import fr.cklla.feuillet.ui.theme.AccentPurpleMuted
import fr.cklla.feuillet.ui.theme.BackgroundDark
import fr.cklla.feuillet.ui.theme.BorderHairline
import fr.cklla.feuillet.ui.theme.ErrorCoral
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.SurfaceCard
import fr.cklla.feuillet.ui.theme.SurfaceCardPressed
import fr.cklla.feuillet.ui.theme.TextPrimary
import fr.cklla.feuillet.ui.theme.TextSecondary
import fr.cklla.feuillet.ui.theme.TextTertiary
import fr.cklla.feuillet.ui.theme.labelRes
import fr.cklla.feuillet.ui.theme.palette
import java.util.Locale

@Composable
fun SectionLabel(text: String) {
    Text(text = text.uppercase(Locale.FRENCH), style = FeuilletTextStyles.sectionLabel, color = TextTertiary)
}

/** Les quatre statuts en pastilles à choix unique ; la pastille choisie prend la couleur du statut. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatusPills(selected: ReadStatus, onSelected: (ReadStatus) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.selectableGroup(),
    ) {
        ReadStatus.entries.forEach { status ->
            val palette = status.palette()
            val isSelected = status == selected
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .then(
                        if (isSelected) Modifier.background(palette.color)
                        else Modifier.background(palette.badgeBackground).border(BorderStroke(0.5.dp, palette.badgeBorder), RoundedCornerShape(20.dp)),
                    )
                    .selectable(selected = isSelected, onClick = { onSelected(status) }, role = Role.RadioButton),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(status.labelRes()),
                    style = FeuilletTextStyles.statusPillLabel,
                    color = if (isSelected) BackgroundDark else palette.color,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
    }
}

/** Année de lecture (Lu) ou d'abandon (Abandonné), avec le lien pour la modifier. */
@Composable
fun FinishedYearRow(status: ReadStatus, year: Int?, onClick: () -> Unit) {
    val abandoned = status == ReadStatus.ABANDONNE
    val text = when {
        year == null && abandoned -> stringResource(R.string.fiche_year_abandoned_unknown)
        year == null -> stringResource(R.string.fiche_year_read_unknown)
        abandoned -> stringResource(R.string.fiche_year_abandoned_known, year)
        else -> stringResource(R.string.fiche_year_read_known, year)
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = text,
            style = FeuilletTextStyles.cardTitle,
            color = if (year != null) TextPrimary else TextTertiary,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(onClickLabel = stringResource(R.string.fiche_year_action_label), role = Role.Button, onClick = onClick)
                .padding(start = 16.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Text(
                text = stringResource(if (year != null) R.string.fiche_year_edit else R.string.fiche_year_define),
                style = FeuilletTextStyles.linkLabel,
                color = AccentPurpleLight,
            )
        }
    }
}

@Composable
fun RatingStars(rating: Int?, onSelected: (Int) -> Unit) {
    Row {
        for (star in 1..5) {
            val filled = rating != null && star <= rating
            Box(
                modifier = Modifier.size(48.dp).clickable(role = Role.Button, onClick = { onSelected(star) }),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (filled) Icons.Filled.Star else Icons.Outlined.Star,
                    contentDescription = stringResource(R.string.fiche_rating_star_description, star),
                    tint = if (filled) AccentPurpleLight else AccentPurpleMuted,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

/** Case à cocher en pastille : le format possédé (papier, numérique), cumulable. */
@Composable
fun CheckPill(label: String, checked: Boolean, onToggled: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(20.dp))
            .then(
                if (checked) Modifier.background(AccentPurple)
                else Modifier.background(SurfaceCardPressed).border(BorderStroke(0.5.dp, BorderHairline.copy(alpha = 0.6f)), RoundedCornerShape(20.dp)),
            )
            .toggleable(value = checked, onValueChange = { onToggled() }, role = Role.Checkbox),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (checked) Icon(Icons.Filled.Check, contentDescription = null, tint = BackgroundDark, modifier = Modifier.size(16.dp))
            Text(text = label, style = FeuilletTextStyles.statusPillLabel, color = if (checked) BackgroundDark else TextSecondary)
        }
    }
}

@Composable
fun NotesField(notes: String, onChanged: (String) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val label = stringResource(R.string.fiche_notes_label)
    BasicTextField(
        value = notes,
        onValueChange = onChanged,
        interactionSource = interaction,
        textStyle = FeuilletTextStyles.notesText.copy(color = TextSecondary),
        cursorBrush = SolidColor(AccentPurple),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 96.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceCard)
            .border(BorderStroke(0.5.dp, if (focused) AccentPurple else BorderHairline.copy(alpha = 0.6f)), RoundedCornerShape(8.dp))
            .padding(12.dp)
            .semantics { contentDescription = label },
        decorationBox = { inner ->
            if (notes.isEmpty()) {
                Text(text = stringResource(R.string.fiche_notes_placeholder), style = FeuilletTextStyles.notesText, color = AccentPurpleMuted)
            }
            inner()
        },
    )
}

@Composable
fun RemoveConfirmDialog(title: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        titleContentColor = TextPrimary,
        textContentColor = TextTertiary,
        title = { Text(stringResource(R.string.fiche_remove_confirm_title, title)) },
        text = { Text(stringResource(R.string.fiche_remove_confirm_message)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.fiche_remove_confirm), color = ErrorCoral) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.fiche_cancel), color = TextTertiary) } },
    )
}

/** Choix de l'année : une liste défilante, qui s'ouvre sur l'année enregistrée (la liste remonte jusqu'à 1950). */
@Composable
fun FinishedYearDialog(
    status: ReadStatus,
    years: List<Int>,
    selectedYear: Int?,
    onSelected: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (years.indexOf(selectedYear) - 2).coerceAtLeast(0))
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        titleContentColor = TextPrimary,
        textContentColor = TextTertiary,
        title = {
            Text(stringResource(if (status == ReadStatus.ABANDONNE) R.string.fiche_year_abandoned_dialog_title else R.string.fiche_year_read_dialog_title))
        },
        text = {
            LazyColumn(state = listState, modifier = Modifier.heightIn(max = 320.dp).selectableGroup()) {
                items(years, key = { it }) { year ->
                    val selected = year == selectedYear
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .then(if (selected) Modifier.background(AccentPurpleMuted) else Modifier)
                            .selectable(selected = selected, onClick = { onSelected(year) }, role = Role.RadioButton)
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(text = year.toString(), style = FeuilletTextStyles.cardTitle, color = if (selected) TextPrimary else TextTertiary)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.fiche_cancel), color = TextTertiary) } },
    )
}
