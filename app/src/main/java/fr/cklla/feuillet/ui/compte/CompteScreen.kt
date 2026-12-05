package fr.cklla.feuillet.ui.compte

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.cklla.feuillet.R
import fr.cklla.feuillet.ui.components.ScreenHeader
import fr.cklla.feuillet.ui.theme.AccentPurple
import fr.cklla.feuillet.ui.theme.AccentPurpleLight
import fr.cklla.feuillet.ui.theme.BorderHairline
import fr.cklla.feuillet.ui.theme.ErrorCoral
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.FeuilletTheme
import fr.cklla.feuillet.ui.theme.SurfaceCard
import fr.cklla.feuillet.ui.theme.TextMuted
import fr.cklla.feuillet.ui.theme.TextPrimary
import fr.cklla.feuillet.ui.theme.TextSecondary

@Composable
fun CompteScreen(
    onStatsClick: () -> Unit,
    onRecapClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CompteViewModel = hiltViewModel(),
) {
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val recap by viewModel.recap.collectAsStateWithLifecycle()
    val unsentWrites by viewModel.unsentWrites.collectAsStateWithLifecycle()
    CompteContent(
        signedInAs = currentUser?.displayName,
        onSignOutClick = viewModel::onSignOutClicked,
        onStatsClick = onStatsClick,
        recap = recap,
        onRecapClick = onRecapClick,
        modifier = modifier,
    )
    unsentWrites?.let { count ->
        UnsentWritesDialog(
            count = count,
            onConfirm = viewModel::onSignOutConfirmed,
            onDismiss = viewModel::onSignOutDismissed,
        )
    }
}

@Composable
private fun CompteContent(
    signedInAs: String?,
    onSignOutClick: () -> Unit,
    onStatsClick: () -> Unit,
    recap: RecapCardState?,
    onRecapClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(
            kicker = stringResource(R.string.compte_kicker),
            title = stringResource(R.string.compte_title),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (signedInAs != null) {
                AccountRow(signedInAs = signedInAs, onSignOutClick = onSignOutClick)
            }
            StatsCard(onClick = onStatsClick)
            if (recap != null) {
                RecapCard(recap = recap, onClick = { onRecapClick(recap.year) })
            }
            SourcesSection()
        }
    }
}

@Composable
private fun AccountRow(signedInAs: String, onSignOutClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.compte_signed_in_as, signedInAs),
            style = FeuilletTextStyles.cardSubtitle,
            color = TextMuted,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.compte_sign_out),
            style = FeuilletTextStyles.cardSubtitle,
            color = AccentPurpleLight,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onSignOutClick)
                .padding(start = 12.dp)
                .wrapContentHeight(Alignment.CenterVertically),
        )
    }
}

@Composable
private fun StatsCard(onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceCard)
            .border(BorderStroke(0.5.dp, BorderHairline.copy(alpha = 0.6f)), RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(text = stringResource(R.string.compte_stats_action), style = FeuilletTextStyles.cardTitle, color = TextPrimary)
        Text(text = stringResource(R.string.compte_stats_subtitle), style = FeuilletTextStyles.cardSubtitle, color = TextMuted)
    }
}

/**
 * Carte du récap annuel, mise en avant par la teinte violette : elle n'apparaît que dans la fenêtre
 * du récap (voir `recapTargetYear`), quelques semaines par an.
 */
@Composable
private fun RecapCard(recap: RecapCardState, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(AccentPurple.copy(alpha = 0.14f))
            .border(BorderStroke(1.dp, AccentPurple.copy(alpha = 0.5f)), RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(text = stringResource(R.string.compte_recap_kicker), style = FeuilletTextStyles.kicker, color = AccentPurpleLight)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = stringResource(R.string.compte_recap_title, recap.year),
                    style = FeuilletTextStyles.statValueMedium,
                    color = TextPrimary,
                )
                Text(
                    text = pluralStringResource(R.plurals.compte_recap_subtitle, recap.readCount, recap.readCount),
                    style = FeuilletTextStyles.cardSubtitle,
                    color = TextSecondary,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = AccentPurpleLight,
            )
        }
    }
}

/** Attributions exigées par les conditions des sources : nom cliquable vers leur site, et ce qu'on en tire. */
@Composable
private fun SourcesSection() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text = stringResource(R.string.compte_sources_title), style = FeuilletTextStyles.cardTitle, color = TextPrimary)
        SourceItem(
            name = stringResource(R.string.compte_source_bnf_name),
            text = stringResource(R.string.compte_source_bnf_text),
            url = "https://catalogue.bnf.fr",
        )
        SourceItem(
            name = stringResource(R.string.compte_source_mangabaka_name),
            text = stringResource(R.string.compte_source_mangabaka_text),
            url = "https://mangabaka.org",
        )
        SourceItem(
            name = stringResource(R.string.compte_source_google_books_name),
            text = stringResource(R.string.compte_source_google_books_text),
            url = "https://books.google.com",
        )
    }
}

@Composable
private fun SourceItem(name: String, text: String, url: String) {
    val uriHandler = LocalUriHandler.current
    val description = stringResource(R.string.compte_source_open_description, name)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = name,
            style = FeuilletTextStyles.cardSubtitle,
            color = AccentPurpleLight,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button) { runCatching { uriHandler.openUri(url) } }
                .semantics { contentDescription = description }
                .wrapContentHeight(Alignment.CenterVertically),
        )
        Text(text = text, style = FeuilletTextStyles.cardSubtitle, color = TextMuted)
    }
}

@Composable
private fun UnsentWritesDialog(count: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.compte_sign_out_unsent_title)) },
        text = { Text(pluralStringResource(R.plurals.compte_sign_out_unsent_message, count, count)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.compte_sign_out_unsent_confirm), color = ErrorCoral)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.compte_sign_out_unsent_cancel)) }
        },
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0812)
@Composable
private fun CompteScreenPreview() {
    FeuilletTheme { CompteContent(
            signedInAs = "Lecteur",
            onSignOutClick = {},
            onStatsClick = {},
            recap = RecapCardState(year = 2026, readCount = 12),
            onRecapClick = {},
        ) }
}
