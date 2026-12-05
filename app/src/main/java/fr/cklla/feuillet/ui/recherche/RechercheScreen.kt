package fr.cklla.feuillet.ui.recherche

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.cklla.feuillet.R
import fr.cklla.feuillet.domain.repository.SearchSource
import fr.cklla.feuillet.ui.components.BookCoverPlaceholder
import fr.cklla.feuillet.ui.components.EmptyState
import fr.cklla.feuillet.ui.components.ScreenHeader
import fr.cklla.feuillet.ui.labelRes
import fr.cklla.feuillet.ui.theme.AccentPurple
import fr.cklla.feuillet.ui.theme.BorderHairline
import fr.cklla.feuillet.ui.theme.ErrorCoral
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.SuccessGreen
import fr.cklla.feuillet.ui.theme.SurfaceCard
import fr.cklla.feuillet.ui.theme.TextMuted
import fr.cklla.feuillet.ui.theme.TextPrimary
import fr.cklla.feuillet.ui.theme.color
import kotlinx.coroutines.delay

/** Recherche de livres dans les catalogues français, avec ajout direct à la bibliothèque. */
@Composable
fun RechercheScreen(
    onOpenPreview: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RechercheViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // L'erreur d'ajout s'affiche quelques secondes puis s'efface d'elle-même.
    LaunchedEffect(state.addFailed) {
        if (state.addFailed) {
            delay(ERROR_DISPLAY_MS)
            viewModel.onAddErrorShown()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(
            kicker = stringResource(R.string.recherche_kicker),
            title = stringResource(R.string.recherche_title),
        )
        SearchField(
            query = state.query,
            onQueryChange = viewModel::onQueryChange,
            onSubmit = viewModel::onSearchSubmit,
        )
        if (state.phase == SearchPhase.Loading) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                color = AccentPurple,
                trackColor = SurfaceCard,
            )
        }
        if (state.addFailed) {
            Text(
                text = stringResource(R.string.result_add_failed),
                style = FeuilletTextStyles.cardSubtitle,
                color = ErrorCoral,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }
        Body(state = state, onOpenPreview = onOpenPreview, onAdd = viewModel::add)
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit, onSubmit: () -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.recherche_hint), color = TextMuted) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.recherche_icon_description), tint = TextMuted) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.recherche_clear), tint = TextMuted)
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        shape = RoundedCornerShape(10.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            focusedContainerColor = SurfaceCard,
            unfocusedContainerColor = SurfaceCard,
            focusedBorderColor = AccentPurple,
            unfocusedBorderColor = BorderHairline,
            cursorColor = AccentPurple,
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
    )
}

@Composable
private fun Body(state: RechercheUiState, onOpenPreview: (String) -> Unit, onAdd: (String) -> Unit) {
    val phase = state.phase
    when {
        phase is SearchPhase.Idle ->
            EmptyState(
                title = stringResource(R.string.empty_title),
                message = stringResource(R.string.recherche_idle_message),
                modifier = Modifier.fillMaxSize(),
            )
        state.items.isEmpty() && phase is SearchPhase.Loading ->
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                CircularProgressIndicator(color = AccentPurple)
            }
        state.items.isEmpty() && phase is SearchPhase.Done -> {
            val allDown = phase.unavailable.containsAll(listOf(SearchSource.BNF, SearchSource.MANGABAKA))
            EmptyState(
                title = stringResource(R.string.empty_title),
                message = if (allDown) {
                    stringResource(R.string.recherche_unavailable_all)
                } else {
                    stringResource(R.string.recherche_no_results, phase.query)
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        else -> LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            val unavailable = (phase as? SearchPhase.Done)?.unavailable.orEmpty()
            if (unavailable.isNotEmpty()) {
                item(key = "unavailable") { UnavailableNotice(unavailable) }
            }
            items(state.items, key = { it.result.key }) { item ->
                ResultCard(item = item, onClick = { onOpenPreview(item.result.key) }, onAdd = { onAdd(item.result.key) })
            }
        }
    }
}

@Composable
private fun UnavailableNotice(unavailable: Set<SearchSource>) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (source in unavailable) {
            val text = when (source) {
                SearchSource.BNF -> R.string.recherche_unavailable_bnf
                SearchSource.MANGABAKA -> R.string.recherche_unavailable_mangabaka
                SearchSource.GOOGLE_BOOKS -> R.string.recherche_unavailable_google
            }
            Text(text = stringResource(text), style = FeuilletTextStyles.cardSubtitle, color = ErrorCoral)
        }
    }
}

/** Carte d'un résultat : couverture, titre français, auteur, type et année, et l'ajout direct. */
@Composable
private fun ResultCard(item: ResultItem, onClick: () -> Unit, onAdd: () -> Unit) {
    val result = item.result
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceCard)
            .border(BorderStroke(0.5.dp, BorderHairline.copy(alpha = 0.4f)), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BookCoverPlaceholder(
            title = result.title,
            width = 56.dp,
            height = 76.dp,
            coverUrl = result.coverUrl,
            letterStyle = FeuilletTextStyles.coverLetterListCard,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = result.title,
                style = FeuilletTextStyles.cardTitle,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = result.authors.joinToString(", ").ifBlank { stringResource(result.kind.labelRes()) },
                style = FeuilletTextStyles.cardSubtitle,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(result.kind.labelRes()),
                    style = FeuilletTextStyles.badgeLabel,
                    color = result.kind.color(),
                )
                result.year?.let { Text(text = it.toString(), style = FeuilletTextStyles.cardSubtitle, color = TextMuted) }
            }
            Spacer(Modifier.height(6.dp))
            AddButton(item = item, onAdd = onAdd)
        }
    }
}

/** Bouton d'ajout, ou état « Ajouté » : cible d'au moins 48 dp de haut. */
@Composable
internal fun AddButton(item: ResultItem, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    if (item.added) {
        OutlinedButton(
            onClick = {},
            enabled = false,
            modifier = modifier.heightIn(min = 48.dp),
            border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.5f)),
            colors = ButtonDefaults.outlinedButtonColors(disabledContentColor = SuccessGreen),
        ) { Text(stringResource(R.string.result_added)) }
    } else {
        Button(
            onClick = onAdd,
            enabled = !item.adding,
            modifier = modifier.heightIn(min = 48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AccentPurple, contentColor = TextPrimary),
        ) { Text(stringResource(if (item.adding) R.string.result_adding else R.string.result_add)) }
    }
}

private const val ERROR_DISPLAY_MS = 4_000L
