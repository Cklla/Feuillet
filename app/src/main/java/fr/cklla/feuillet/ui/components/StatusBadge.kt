package fr.cklla.feuillet.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.labelRes
import fr.cklla.feuillet.ui.theme.palette
import java.util.Locale

/** Pilule affichant le statut de lecture d'un livre, colorée selon [ReadStatus]. */
@Composable
fun StatusBadge(status: ReadStatus, modifier: Modifier = Modifier) {
    val palette = status.palette()
    Text(
        text = stringResource(status.labelRes()).uppercase(Locale.FRENCH),
        style = FeuilletTextStyles.badgeLabel,
        color = palette.color,
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(palette.badgeBackground)
            .border(BorderStroke(0.5.dp, palette.badgeBorder), RoundedCornerShape(5.dp))
            .padding(PaddingValues(horizontal = 8.dp, vertical = 3.dp)),
    )
}
