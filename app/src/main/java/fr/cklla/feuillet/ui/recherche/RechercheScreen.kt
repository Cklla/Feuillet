package fr.cklla.feuillet.ui.recherche

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import fr.cklla.feuillet.R
import fr.cklla.feuillet.ui.components.EmptyState
import fr.cklla.feuillet.ui.components.ScreenHeader
import fr.cklla.feuillet.ui.theme.FeuilletTheme

/** Recherche : écran vide, les catalogues sont branchés dans une étape ultérieure. */
@Composable
fun RechercheScreen(modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(
            kicker = stringResource(R.string.recherche_kicker),
            title = stringResource(R.string.recherche_title),
        )
        EmptyState(
            title = stringResource(R.string.empty_title),
            message = stringResource(R.string.recherche_empty_message),
            modifier = Modifier.weight(1f),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0812)
@Composable
private fun RechercheScreenPreview() {
    FeuilletTheme { RechercheScreen() }
}
