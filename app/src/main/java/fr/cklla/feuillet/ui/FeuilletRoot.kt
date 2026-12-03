package fr.cklla.feuillet.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import fr.cklla.feuillet.ui.bibliotheque.BibliothequeScreen
import fr.cklla.feuillet.ui.components.BottomNavBar
import fr.cklla.feuillet.ui.compte.CompteScreen
import fr.cklla.feuillet.ui.navigation.FeuilletDestinations
import fr.cklla.feuillet.ui.navigation.route
import fr.cklla.feuillet.ui.recherche.RechercheScreen
import fr.cklla.feuillet.ui.theme.BackgroundDark

/**
 * Racine de l'interface : graphe de navigation et barre basse. Les 3 onglets sont des
 * destinations de premier niveau, dont l'état est conservé d'un onglet à l'autre
 * (`saveState` / `restoreState`).
 */
@Composable
fun FeuilletRoot() {
    val navController = rememberNavController()
    val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
    val selectedTab = AppTab.entries.find { it.route == currentRoute }

    Scaffold(
        containerColor = BackgroundDark,
        bottomBar = {
            if (selectedTab != null) {
                BottomNavBar(
                    selectedTab = selectedTab,
                    onTabSelected = { tab ->
                        navController.navigate(tab.route) {
                            popUpTo(FeuilletDestinations.BIBLIOTHEQUE) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = FeuilletDestinations.BIBLIOTHEQUE,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(FeuilletDestinations.BIBLIOTHEQUE) { BibliothequeScreen() }
            composable(FeuilletDestinations.RECHERCHE) { RechercheScreen() }
            composable(FeuilletDestinations.COMPTE) { CompteScreen() }
        }
    }
}
