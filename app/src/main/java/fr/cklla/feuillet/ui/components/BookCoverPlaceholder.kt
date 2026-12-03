package fr.cklla.feuillet.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import fr.cklla.feuillet.ui.theme.CoverGradients
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.TextPrimary

/**
 * Couverture d'un livre : l'image ([coverUrl]) si elle est connue, sinon un dégradé choisi selon
 * le titre (couleur stable par livre) avec sa première lettre en filigrane.
 *
 * [width] et [height] fixent une taille précise (carte liste) ; laissés à `null`, la taille suit
 * le [modifier] fourni par l'appelant.
 */
@Composable
fun BookCoverPlaceholder(
    title: String,
    modifier: Modifier = Modifier,
    width: Dp? = null,
    height: Dp? = null,
    coverUrl: String? = null,
    letterStyle: TextStyle = FeuilletTextStyles.coverLetter,
    letterAlpha: Float = 0.16f,
) {
    val shapedModifier = modifier
        .let { if (width != null && height != null) it.size(width, height) else it }
        .clip(RoundedCornerShape(6.dp))

    if (coverUrl != null) {
        AsyncImage(
            model = coverUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = shapedModifier,
        )
        return
    }

    val gradient = remember(title) {
        CoverGradients[title.hashCode().mod(CoverGradients.size)]
    }
    Box(
        modifier = shapedModifier.background(Brush.linearGradient(listOf(gradient.first, gradient.second))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title.firstOrNull()?.uppercase() ?: "?",
            style = letterStyle,
            color = TextPrimary.copy(alpha = letterAlpha),
        )
    }
}
