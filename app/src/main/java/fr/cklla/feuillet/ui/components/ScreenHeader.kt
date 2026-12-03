package fr.cklla.feuillet.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.cklla.feuillet.ui.theme.AccentPurpleLight
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.TextPrimary

/** En-tête d'un écran de premier niveau : petit surtitre en italique, puis titre. */
@Composable
fun ScreenHeader(kicker: String, title: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp),
    ) {
        Text(text = kicker, style = FeuilletTextStyles.kicker, color = AccentPurpleLight)
        Text(text = title, style = FeuilletTextStyles.screenTitle, color = TextPrimary)
    }
}
