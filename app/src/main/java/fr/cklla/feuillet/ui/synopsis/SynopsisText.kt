package fr.cklla.feuillet.ui.synopsis

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.cklla.feuillet.domain.synopsis.paragraphsOf
import fr.cklla.feuillet.domain.synopsis.splitGluedParagraphs
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.TextSecondary

/**
 * Corps d'un résumé : un bloc justifié par paragraphe, avec une respiration entre eux. [fromEditor]
 * vaut `true` pour le résumé d'éditeur de la BnF, dont les paragraphes arrivent parfois collés
 * (voir [splitGluedParagraphs]).
 */
@Composable
fun SynopsisText(text: String, fromEditor: Boolean, modifier: Modifier = Modifier) {
    val paragraphs = remember(text, fromEditor) { paragraphsOf(if (fromEditor) splitGluedParagraphs(text) else text) }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        paragraphs.forEach { paragraph ->
            Text(text = paragraph, style = FeuilletTextStyles.synopsisText, color = TextSecondary, modifier = Modifier.fillMaxWidth())
        }
    }
}
