package fr.cklla.feuillet.ui.fiche

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.cklla.feuillet.R
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.ui.components.BookCoverPlaceholder
import fr.cklla.feuillet.ui.labelRes
import fr.cklla.feuillet.ui.synopsis.SynopsisSection
import fr.cklla.feuillet.ui.theme.AccentPurpleLight
import fr.cklla.feuillet.ui.theme.BackgroundDark
import fr.cklla.feuillet.ui.theme.ErrorCoral
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.TextMuted
import fr.cklla.feuillet.ui.theme.TextPrimary
import fr.cklla.feuillet.ui.theme.TextSecondary
import fr.cklla.feuillet.ui.theme.color

/** Fiche d'un livre : identité, statut, année, note, format possédé, résumé, notes libres et retrait. */
@Composable
fun FicheLivreScreen(
    onBack: () -> Unit,
    onSagaClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: FicheLivreViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Les notes en attente partent quand l'écran quitte le premier plan, avant même que le délai de frappe soit écoulé.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.flushNotes() }
    val back = {
        viewModel.flushNotes()
        onBack()
    }
    BackHandler(onBack = back)
    // Livre retiré (ici ou depuis un autre appareil) : plus rien à montrer.
    LaunchedEffect(state.isLoading, state.book == null) {
        if (!state.isLoading && state.book == null) onBack()
    }

    Column(modifier = modifier.fillMaxSize().background(BackgroundDark)) {
        Text(
            text = "‹ " + stringResource(R.string.apercu_back),
            style = FeuilletTextStyles.backLabel,
            color = AccentPurpleLight,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(onClick = back)
                .padding(horizontal = 20.dp, vertical = 12.dp),
        )
        val book = state.book ?: return@Column
        FicheContent(book = book, state = state, viewModel = viewModel, onSagaClick = onSagaClick)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FicheContent(book: Book, state: FicheLivreUiState, viewModel: FicheLivreViewModel, onSagaClick: (String) -> Unit) {
    var showYearDialog by rememberSaveable { mutableStateOf(false) }
    var showRemoveDialog by rememberSaveable { mutableStateOf(false) }
    var showVolumeCountDialog by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            BookCoverPlaceholder(title = book.title, width = 104.dp, height = 150.dp, coverUrl = book.coverUrl)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = book.title, style = FeuilletTextStyles.detailTitle, color = TextPrimary)
                if (book.authors.isNotEmpty()) {
                    Text(text = book.authors.joinToString(", "), style = FeuilletTextStyles.detailSubtitle, color = TextSecondary)
                }
                book.publisher?.let { Text(text = it, style = FeuilletTextStyles.cardSubtitle, color = TextMuted) }
                Text(text = stringResource(book.kind.labelRes()), style = FeuilletTextStyles.badgeLabel, color = book.kind.color())
                state.saga?.let { saga ->
                    val position = book.sagaPosition
                    Text(
                        text = if (position != null) stringResource(R.string.apercu_saga, position, saga.title)
                        else stringResource(R.string.apercu_saga_unnumbered, saga.title),
                        style = FeuilletTextStyles.linkLabel,
                        color = AccentPurpleLight,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable(role = Role.Button, onClick = { onSagaClick(saga.id) })
                            .wrapContentHeight(Alignment.CenterVertically),
                    )
                }
            }
        }

        if (state.writeFailed) {
            Text(text = stringResource(R.string.fiche_write_failed), style = FeuilletTextStyles.cardSubtitle, color = ErrorCoral)
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel(stringResource(R.string.fiche_status_label))
            StatusPills(selected = book.status, onSelected = viewModel::onStatusSelected)
            if (state.canEditYear) {
                FinishedYearRow(status = book.status, year = state.finishedYear, onClick = { showYearDialog = true })
            }
        }

        state.volumes?.let { volumes ->
            VolumesSection(
                state = volumes,
                onToggle = viewModel::onVolumeToggled,
                onMarkAll = viewModel::onMarkAllVolumesRead,
                onToggleOwned = viewModel::onVolumeOwnedToggled,
                onMarkAllOwned = viewModel::onMarkAllVolumesOwned,
                onEditCount = { showVolumeCountDialog = true },
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel(stringResource(R.string.fiche_rating_label))
            RatingStars(rating = book.rating, onSelected = viewModel::onRatingSelected)
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel(stringResource(R.string.fiche_owned_label))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CheckPill(stringResource(R.string.fiche_owned_paper), book.ownsPaper, viewModel::onOwnsPaperToggled)
                CheckPill(stringResource(R.string.fiche_owned_digital), book.ownsDigital, viewModel::onOwnsDigitalToggled)
            }
        }

        SynopsisSection(book = book, state = state.synopsis, onToggle = viewModel::onSynopsisToggled)

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel(stringResource(R.string.fiche_notes_label))
            NotesField(notes = state.notes, onChanged = viewModel::onNotesChanged)
        }

        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { showRemoveDialog = true },
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = stringResource(R.string.fiche_remove_action),
                style = FeuilletTextStyles.linkLabel.copy(textDecoration = TextDecoration.Underline),
                color = ErrorCoral,
            )
        }
    }

    if (showYearDialog && state.canEditYear) {
        FinishedYearDialog(
            status = book.status,
            years = state.yearChoices,
            selectedYear = state.finishedYear,
            onSelected = {
                showYearDialog = false
                viewModel.onYearSelected(it)
            },
            onDismiss = { showYearDialog = false },
        )
    }
    if (showVolumeCountDialog && state.volumes != null) {
        VolumeCountDialog(
            current = state.volumes.volumeCount,
            onConfirm = {
                showVolumeCountDialog = false
                viewModel.onVolumeCountChanged(it)
            },
            onDismiss = { showVolumeCountDialog = false },
        )
    }
    if (showRemoveDialog) {
        RemoveConfirmDialog(
            title = book.title,
            onConfirm = {
                showRemoveDialog = false
                viewModel.onRemove()
            },
            onDismiss = { showRemoveDialog = false },
        )
    }
}
