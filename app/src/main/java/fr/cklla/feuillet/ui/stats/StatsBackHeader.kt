package fr.cklla.feuillet.ui.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.cklla.feuillet.ui.theme.AccentPurpleLight
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles

/** Lien « retour » commun aux écrans du récap (bilan et liste des livres). */
@Composable
internal fun StatsBackHeader(label: String, onBackClick: () -> Unit) {
    Text(
        text = "‹ $label",
        style = FeuilletTextStyles.backLabel,
        color = AccentPurpleLight,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(onClick = onBackClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    )
}
