package fr.cklla.feuillet

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dagger.hilt.android.AndroidEntryPoint
import fr.cklla.feuillet.notification.NotificationDestination
import fr.cklla.feuillet.ui.FeuilletRoot
import fr.cklla.feuillet.ui.theme.FeuilletTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    // Écran à ouvrir si l'activité a été lancée, ou ramenée au premier plan (voir onNewIntent),
    // depuis une notification ; `null` pour un lancement normal. `mutableStateOf` pour que
    // FeuilletRoot y réagisse par recomposition.
    private var pendingDestination by mutableStateOf<NotificationDestination?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Thème sombre définitif : les barres système gardent des icônes claires, visibles sur
        // notre fond quasi-noir, quel que soit le réglage clair ou sombre de l'appareil.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        // Relu seulement au premier lancement : après une recréation (rotation), l'intent d'origine
        // est toujours là et rouvrirait l'écran déjà consommé.
        if (savedInstanceState == null) pendingDestination = NotificationDestination.fromIntent(intent)
        setContent {
            FeuilletTheme {
                FeuilletRoot(
                    pendingDestination = pendingDestination,
                    onPendingDestinationConsumed = { pendingDestination = null },
                )
            }
        }
    }

    // `launchMode="singleTask"` (voir le manifeste) : si l'app tourne déjà, taper une notification
    // ramène cette même instance au premier plan via onNewIntent plutôt que d'en recréer une.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingDestination = NotificationDestination.fromIntent(intent)
    }
}
