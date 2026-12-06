package fr.cklla.feuillet.ui.fiche

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import fr.cklla.feuillet.R
import fr.cklla.feuillet.ui.components.SecondaryChip
import fr.cklla.feuillet.domain.model.MAX_VOLUME_COUNT
import fr.cklla.feuillet.domain.model.MIN_VOLUME_COUNT
import fr.cklla.feuillet.domain.model.NextVolume
import fr.cklla.feuillet.ui.theme.AccentPurple
import fr.cklla.feuillet.ui.theme.AccentPurpleLight
import fr.cklla.feuillet.ui.theme.BackgroundDark
import fr.cklla.feuillet.ui.theme.BorderHairline
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.SurfaceCard
import fr.cklla.feuillet.ui.theme.SurfaceCardPressed
import fr.cklla.feuillet.ui.theme.TextMuted
import fr.cklla.feuillet.ui.theme.TextPrimary
import fr.cklla.feuillet.ui.theme.TextSecondary
import fr.cklla.feuillet.ui.theme.TextTertiary
import fr.cklla.feuillet.ui.theme.TypeManga

/** Ce que les cases de la grille modifient : les tomes lus ou les tomes possédés. */
private enum class VolumeMode { READ, OWNED }

/**
 * Tomes d'une série : progression, prochain tome, nombre de tomes parus (modifiable : la source ne le
 * donne pas toujours) et une case par tome. Pour une série (pas un tome unique), un sélecteur choisit
 * si les cases modifient les tomes lus ou les tomes possédés ; chaque case montre toujours les deux
 * états (remplie pour le mode actif, pastille pour l'autre).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VolumesSection(
    state: VolumesUiState,
    onToggle: (Int) -> Unit,
    onMarkAll: () -> Unit,
    onToggleOwned: (Int) -> Unit,
    onMarkAllOwned: () -> Unit,
    onEditCount: () -> Unit,
) {
    var chosenMode by rememberSaveable { mutableStateOf(VolumeMode.READ) }
    // Un tome unique (ou un nombre de tomes passé à 1 pendant que « Possédés » était choisi) n'a plus
    // de collection à suivre : retour aux tomes lus.
    val mode = if (state.tracksOwnership) chosenMode else VolumeMode.READ

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel(stringResource(R.string.fiche_volumes_label))

        Text(
            text = if (state.volumeCount != null) {
                pluralStringResource(R.plurals.fiche_volumes_progress, state.readCount, state.readCount, state.volumeCount)
            } else {
                pluralStringResource(R.plurals.fiche_volumes_progress_unknown, state.readCount, state.readCount)
            },
            style = FeuilletTextStyles.cardTitle,
            color = TextPrimary,
        )
        if (state.tracksOwnership) {
            Text(
                text = if (state.volumeCount != null) {
                    pluralStringResource(R.plurals.fiche_volumes_owned_progress, state.ownedCount, state.ownedCount, state.volumeCount)
                } else {
                    pluralStringResource(R.plurals.fiche_volumes_owned_progress_unknown, state.ownedCount, state.ownedCount)
                },
                style = FeuilletTextStyles.cardSubtitle,
                color = TypeManga,
            )
        }
        when (val next = state.next) {
            is NextVolume.Available -> NextVolumeLabel(next.volume)
            is NextVolume.Unconfirmed -> NextVolumeLabel(next.volume)
            NextVolume.Completed -> Text(
                text = stringResource(R.string.fiche_volumes_completed),
                style = FeuilletTextStyles.cardSubtitle,
                color = TextSecondary,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (state.volumeCount != null) {
                    stringResource(R.string.fiche_volumes_count_known, state.volumeCount)
                } else {
                    stringResource(R.string.fiche_volumes_count_unknown)
                },
                style = FeuilletTextStyles.cardSubtitle,
                color = TextMuted,
                modifier = Modifier.weight(1f),
            )
            LinkAction(
                text = stringResource(if (state.volumeCount != null) R.string.fiche_volumes_count_edit else R.string.fiche_volumes_count_define),
                color = AccentPurpleLight,
                onClick = onEditCount,
            )
        }

        if (state.tracksOwnership) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryChip(
                    label = stringResource(R.string.fiche_volumes_mode_read),
                    selected = mode == VolumeMode.READ,
                    onClick = { chosenMode = VolumeMode.READ },
                )
                SecondaryChip(
                    label = stringResource(R.string.fiche_volumes_mode_owned),
                    selected = mode == VolumeMode.OWNED,
                    onClick = { chosenMode = VolumeMode.OWNED },
                )
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.cells.forEach { volume ->
                val isRead = volume in state.read
                val isOwned = volume in state.owned
                val owning = mode == VolumeMode.OWNED
                VolumeCell(
                    volume = volume,
                    read = isRead,
                    owned = isOwned,
                    // Le cercle du prochain tome ne concerne que la lecture.
                    isNext = !owning && ((state.next as? NextVolume.Available)?.volume == volume ||
                        (state.next as? NextVolume.Unconfirmed)?.volume == volume),
                    owning = owning,
                    showOwnership = state.tracksOwnership,
                    onToggle = { if (owning) onToggleOwned(volume) else onToggle(volume) },
                )
            }
        }

        if (mode == VolumeMode.OWNED) {
            if (state.canMarkAllOwned) {
                LinkAction(text = stringResource(R.string.fiche_volumes_mark_all), color = AccentPurpleLight, onClick = onMarkAllOwned)
            }
        } else if (state.canMarkAll) {
            LinkAction(text = stringResource(R.string.fiche_volumes_mark_all), color = AccentPurpleLight, onClick = onMarkAll)
        }
    }
}

@Composable
private fun NextVolumeLabel(volume: Int) {
    Text(
        text = stringResource(R.string.fiche_volumes_next, volume),
        style = FeuilletTextStyles.cardSubtitle,
        color = TextSecondary,
    )
}

@Composable
private fun LinkAction(text: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier.heightIn(min = 48.dp).clickable(onClick = onClick).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = FeuilletTextStyles.linkLabel.copy(textDecoration = TextDecoration.Underline), color = color)
    }
}

/**
 * Une case de tome. Le mode actif ([owning] : possédés, sinon lus) la remplit ; l'état de l'autre
 * s'affiche en pastille dans le coin. Cerclée quand c'est le prochain tome à lire.
 */
@Composable
private fun VolumeCell(
    volume: Int,
    read: Boolean,
    owned: Boolean,
    isNext: Boolean,
    owning: Boolean,
    showOwnership: Boolean,
    onToggle: () -> Unit,
) {
    val description = stringResource(R.string.fiche_volume_description, volume)
    val states = buildList {
        if (read) add(stringResource(R.string.fiche_volume_state_read))
        if (showOwnership && owned) add(stringResource(R.string.fiche_volume_state_owned))
    }
    val stateText = states.joinToString(", ").ifEmpty { stringResource(R.string.fiche_volume_state_none) }
    val active = if (owning) owned else read
    val fill = if (owning) TypeManga else AccentPurple
    val marker = if (owning) read else owned && showOwnership
    val markerColor = if (owning) AccentPurpleLight else TypeManga
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .size(width = 52.dp, height = 48.dp)
            .clip(shape)
            .then(
                when {
                    active -> Modifier.background(fill)
                    isNext -> Modifier.background(SurfaceCardPressed).border(BorderStroke(1.dp, AccentPurpleLight), shape)
                    else -> Modifier.background(SurfaceCardPressed).border(BorderStroke(0.5.dp, BorderHairline.copy(alpha = 0.6f)), shape)
                },
            )
            .toggleable(value = active, onValueChange = { onToggle() }, role = Role.Checkbox)
            .semantics {
                contentDescription = description
                stateDescription = stateText
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = volume.toString(),
            style = FeuilletTextStyles.statusPillLabel,
            color = if (active) BackgroundDark else TextSecondary,
        )
        if (marker) {
            // Pastille de l'autre état. Sur une case remplie, un liseré sombre la détache du fond.
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(markerColor)
                    .border(BorderStroke(1.dp, BackgroundDark), CircleShape),
            )
        }
    }
}

/**
 * Saisie du nombre de tomes parus. Un champ vide l'efface (« inconnu »). Seuls des chiffres sont
 * acceptés, et la valeur doit rester dans les bornes du serveur pour pouvoir être enregistrée.
 */
@Composable
fun VolumeCountDialog(current: Int?, onConfirm: (Int?) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(current?.toString().orEmpty()) }
    val parsed = text.toIntOrNull()
    val valid = text.isEmpty() || (parsed != null && parsed in MIN_VOLUME_COUNT..MAX_VOLUME_COUNT)
    val label = stringResource(R.string.fiche_volume_count_field)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        titleContentColor = TextPrimary,
        textContentColor = TextTertiary,
        title = { Text(stringResource(R.string.fiche_volume_count_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text = stringResource(R.string.fiche_volume_count_hint), style = FeuilletTextStyles.cardSubtitle, color = TextTertiary)
                BasicTextField(
                    value = text,
                    onValueChange = { input -> text = input.filter { it.isDigit() }.take(MAX_VOLUME_COUNT.toString().length) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = FeuilletTextStyles.cardTitle.copy(color = TextPrimary),
                    cursorBrush = SolidColor(AccentPurple),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(SurfaceCardPressed)
                        .border(BorderStroke(0.5.dp, AccentPurple), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .semantics { contentDescription = label },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(parsed) }, enabled = valid) {
                Text(stringResource(R.string.fiche_volume_count_save), color = if (valid) AccentPurpleLight else TextMuted)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.fiche_cancel), color = TextTertiary) } },
    )
}
