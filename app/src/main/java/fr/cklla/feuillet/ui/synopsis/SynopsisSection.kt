package fr.cklla.feuillet.ui.synopsis

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fr.cklla.feuillet.R
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.ui.theme.AccentPurpleLight
import fr.cklla.feuillet.ui.theme.ErrorCoral
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.TextMuted
import fr.cklla.feuillet.ui.theme.TextSecondary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Résumé repliable d'une fiche. Replié par défaut ; [onToggle] est appelé au déroulé comme au repli, et
 * c'est le déroulé seul qui peut déclencher la traduction (voir [SynopsisController]).
 */
@Composable
fun SynopsisSection(
    book: Book,
    state: SynopsisUiState,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = stringResource(R.string.apercu_synopsis_label), style = FeuilletTextStyles.sectionLabel, color = AccentPurpleLight)
            Icon(
                imageVector = if (state.expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = stringResource(if (state.expanded) R.string.synopsis_collapse else R.string.synopsis_expand),
                tint = AccentPurpleLight,
            )
        }
        if (state.expanded) {
            when (val content = synopsisContent(book, state)) {
                is SynopsisContent.Stored -> {
                    Text(text = content.text, style = FeuilletTextStyles.notesText, color = TextSecondary)
                    if (content.translated) Mention(R.string.synopsis_translated)
                    content.editorFetchedAt?.let { fetched ->
                        Text(
                            text = stringResource(R.string.apercu_synopsis_source, formatDate(fetched)),
                            style = FeuilletTextStyles.cardSubtitle,
                            color = TextMuted,
                        )
                    }
                }
                is SynopsisContent.Transient -> {
                    Text(text = content.text, style = FeuilletTextStyles.notesText, color = TextSecondary)
                    if (content.translated) Mention(R.string.synopsis_translated)
                }
                SynopsisContent.Loading -> Text(text = stringResource(R.string.synopsis_loading), style = FeuilletTextStyles.notesText, color = TextMuted)
                SynopsisContent.Failed -> Text(text = stringResource(R.string.synopsis_failed), style = FeuilletTextStyles.notesText, color = ErrorCoral)
                SynopsisContent.None -> Text(text = stringResource(R.string.apercu_synopsis_none), style = FeuilletTextStyles.notesText, color = TextMuted)
            }
        }
    }
}

private fun formatDate(epochMillis: Long): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.FRENCH)
        .format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))

@Composable
private fun Mention(textRes: Int) {
    Text(text = stringResource(textRes), style = FeuilletTextStyles.cardSubtitle, color = TextMuted, modifier = Modifier.padding(top = 2.dp))
}
