package fr.cklla.feuillet

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import fr.cklla.feuillet.ui.FeuilletRoot
import fr.cklla.feuillet.ui.theme.FeuilletTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Thème sombre définitif : les barres système gardent des icônes claires, visibles sur
        // notre fond quasi-noir, quel que soit le réglage clair ou sombre de l'appareil.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            FeuilletTheme {
                FeuilletRoot()
            }
        }
    }
}
