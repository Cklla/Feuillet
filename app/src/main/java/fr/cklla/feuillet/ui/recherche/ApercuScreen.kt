package fr.cklla.feuillet.ui.recherche

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.cklla.feuillet.R
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.ui.components.BookCoverPlaceholder
import fr.cklla.feuillet.ui.labelRes
import fr.cklla.feuillet.ui.synopsis.SynopsisText
import fr.cklla.feuillet.ui.theme.AccentPurpleLight
import fr.cklla.feuillet.ui.theme.BackgroundDark
import fr.cklla.feuillet.ui.theme.ErrorCoral
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.TextMuted
import fr.cklla.feuillet.ui.theme.TextPrimary
import fr.cklla.feuillet.ui.theme.TextSecondary
import fr.cklla.feuillet.ui.theme.color
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Aperçu d'un résultat avant ajout : couverture, titre, auteurs, saga, résumé quand la BnF en a un, et
 * le bouton « Ajouter ». Le ViewModel est celui de la recherche (même entrée de navigation), pour que
 * l'état « Ajouté » suive la bibliothèque.
 */
@Composable
fun ApercuScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RechercheViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(onBack = onBack)
    val item = state.preview

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "‹ " + stringResource(R.string.apercu_back),
            style = FeuilletTextStyles.backLabel,
            color = AccentPurpleLight,
            modifier = Modifier.heightIn(min = 48.dp).clickable(onClick = onBack).padding(vertical = 12.dp),
        )
        // Le résultat peut manquer un instant (l'état suit l'ouverture de quelques millisecondes) ou pour de bon
        // (nouvelle recherche, processus relancé) : l'écran n'affiche alors que le retour.
        if (item == null) return@Column
        val result = item.result
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            BookCoverPlaceholder(title = result.title, width = 104.dp, height = 150.dp, coverUrl = result.coverUrl)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = result.title, style = FeuilletTextStyles.detailTitle, color = TextPrimary)
                if (result.authors.isNotEmpty()) {
                    Text(text = result.authors.joinToString(", "), style = FeuilletTextStyles.detailSubtitle, color = TextSecondary)
                }
                val line = listOfNotNull(result.publisher, result.year?.toString()).joinToString(" · ")
                if (line.isNotEmpty()) Text(text = line, style = FeuilletTextStyles.cardSubtitle, color = TextMuted)
                Text(text = stringResource(result.kind.labelRes()), style = FeuilletTextStyles.badgeLabel, color = result.kind.color())
                result.sagaTitle?.let { saga ->
                    val position = result.sagaPosition
                    Text(
                        text = if (position != null) stringResource(R.string.apercu_saga, position, saga) else stringResource(R.string.apercu_saga_unnumbered, saga),
                        style = FeuilletTextStyles.linkLabel,
                        color = AccentPurpleLight,
                    )
                }
                if (result.kind == BookKind.MANGA) {
                    result.volumeCount?.let { Text(text = stringResource(R.string.apercu_volumes, it), style = FeuilletTextStyles.cardSubtitle, color = TextMuted) }
                }
                result.isbn13?.let { Text(text = stringResource(R.string.apercu_isbn, it), style = FeuilletTextStyles.cardSubtitle, color = TextMuted) }
            }
        }

        Text(text = stringResource(R.string.apercu_synopsis_label), style = FeuilletTextStyles.sectionLabel, color = AccentPurpleLight)
        if (result.synopsis != null) {
            SynopsisText(text = result.synopsis, fromEditor = result.synopsisFetchedAt != null)
            result.synopsisFetchedAt?.let { fetched ->
                Text(text = stringResource(R.string.apercu_synopsis_source, formatDate(fetched)), style = FeuilletTextStyles.cardSubtitle, color = TextMuted)
            }
        } else {
            Text(text = stringResource(R.string.apercu_synopsis_none), style = FeuilletTextStyles.notesText, color = TextMuted)
        }

        Spacer(Modifier.height(4.dp))
        if (state.addFailed) {
            Text(text = stringResource(R.string.result_add_failed), style = FeuilletTextStyles.cardSubtitle, color = ErrorCoral)
        }
        AddButton(item = item, onAdd = { viewModel.add(result.key) }, modifier = Modifier.fillMaxWidth())
        if (item.otherSagaTomes > 0) {
            Text(
                text = pluralStringResource(R.plurals.apercu_add_other_tomes, item.otherSagaTomes, item.otherSagaTomes),
                style = FeuilletTextStyles.linkLabel,
                color = AccentPurpleLight,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = { viewModel.addOtherSagaTomes(result.key) })
                    .padding(vertical = 12.dp),
            )
        }
    }
}

private fun formatDate(epochMillis: Long): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.FRENCH)
        .format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))
