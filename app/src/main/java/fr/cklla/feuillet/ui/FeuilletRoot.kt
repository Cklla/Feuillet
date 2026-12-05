package fr.cklla.feuillet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import fr.cklla.feuillet.domain.model.AuthState
import fr.cklla.feuillet.notification.NotificationDestination
import fr.cklla.feuillet.ui.bibliotheque.BibliothequeScreen
import fr.cklla.feuillet.ui.components.BottomNavBar
import fr.cklla.feuillet.ui.compte.CompteScreen
import fr.cklla.feuillet.ui.fiche.FicheLivreScreen
import fr.cklla.feuillet.ui.saga.SagaScreen
import fr.cklla.feuillet.ui.permission.RequestNotificationPermissionOnce
import fr.cklla.feuillet.ui.stats.RecapBooksScreen
import fr.cklla.feuillet.ui.stats.RecapScreen
import fr.cklla.feuillet.ui.stats.RecapStoryScreen
import fr.cklla.feuillet.ui.stats.StatsScreen
import fr.cklla.feuillet.ui.login.AuthGateViewModel
import fr.cklla.feuillet.ui.login.LoginScreen
import fr.cklla.feuillet.ui.navigation.FeuilletDestinations
import fr.cklla.feuillet.ui.navigation.route
import fr.cklla.feuillet.ui.navigation.toRoute
import fr.cklla.feuillet.ui.recherche.ApercuScreen
import fr.cklla.feuillet.ui.recherche.RechercheScreen
import fr.cklla.feuillet.ui.recherche.RechercheViewModel
import fr.cklla.feuillet.ui.theme.BackgroundDark

/**
 * Racine de l'interface : graphe de navigation et barre basse. Les 3 onglets sont des
 * destinations de premier niveau, dont l'état est conservé d'un onglet à l'autre
 * (`saveState` / `restoreState`).
 *
 * La connexion Google est obligatoire : tant que personne n'est connecté, [LoginScreen] remplace
 * toute la navigation. Le temps que la session enregistrée se charge, rien n'est affiché (ni écran
 * de connexion, l'utilisateur est peut-être déjà connecté, ni application).
 */
@Composable
fun FeuilletRoot(
    authGateViewModel: AuthGateViewModel = hiltViewModel(),
    pendingDestination: NotificationDestination? = null,
    onPendingDestinationConsumed: () -> Unit = {},
) {
    val authState by authGateViewModel.authState.collectAsStateWithLifecycle()
    when (authState) {
        AuthState.Initializing -> {
            Box(Modifier.fillMaxSize().background(BackgroundDark))
            return
        }
        AuthState.SignedOut -> {
            LoginScreen()
            return
        }
        is AuthState.SignedIn -> Unit
    }

    // Une seule fois après la connexion, jamais à un moment arbitraire : la notification du récap
    // ne part pas sans cette permission, mais rien d'autre n'en dépend.
    RequestNotificationPermissionOnce()

    val navController = rememberNavController()

    // Notification tapée : ouvre l'écran visé, puis se déclare consommée pour ne pas re-naviguer à
    // chaque recomposition. Placé après le portail de connexion : une destination reçue avant la
    // connexion est ouverte dès qu'elle aboutit.
    LaunchedEffect(pendingDestination) {
        pendingDestination?.let { destination ->
            destination.toRoute()?.let { route -> navController.navigate(route) }
            onPendingDestinationConsumed()
        }
    }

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
            composable(FeuilletDestinations.BIBLIOTHEQUE) {
                BibliothequeScreen(
                    onBookClick = { id -> navController.navigate(FeuilletDestinations.livre(id)) },
                    onSagaClick = { id -> navController.navigate(FeuilletDestinations.saga(id)) },
                )
            }
            composable(
                route = FeuilletDestinations.LIVRE,
                arguments = listOf(navArgument(FeuilletDestinations.LIVRE_ARG_ID) { type = NavType.StringType }),
            ) {
                FicheLivreScreen(
                    onBack = { navController.popBackStack() },
                    onSagaClick = { id -> navController.navigate(FeuilletDestinations.saga(id)) },
                )
            }
            composable(
                route = FeuilletDestinations.SAGA,
                arguments = listOf(navArgument(FeuilletDestinations.SAGA_ARG_ID) { type = NavType.StringType }),
            ) {
                SagaScreen(
                    onBack = { navController.popBackStack() },
                    onBookClick = { id -> navController.navigate(FeuilletDestinations.livre(id)) },
                )
            }
            composable(FeuilletDestinations.RECHERCHE) {
                val viewModel: RechercheViewModel = hiltViewModel()
                RechercheScreen(
                    viewModel = viewModel,
                    onOpenPreview = { key ->
                        viewModel.openPreview(key)
                        navController.navigate(FeuilletDestinations.APERCU)
                    },
                )
            }
            composable(FeuilletDestinations.APERCU) { entry ->
                // Même ViewModel que la Recherche : l'aperçu lit le résultat choisi et l'état « Ajouté ».
                val searchEntry = remember(entry) { navController.getBackStackEntry(FeuilletDestinations.RECHERCHE) }
                val viewModel: RechercheViewModel = hiltViewModel(searchEntry)
                ApercuScreen(
                    viewModel = viewModel,
                    onBack = {
                        viewModel.closePreview()
                        navController.popBackStack()
                    },
                )
            }
            composable(FeuilletDestinations.COMPTE) {
                CompteScreen(
                    onStatsClick = { navController.navigate(FeuilletDestinations.STATS) },
                    onRecapClick = { year -> navController.navigate(FeuilletDestinations.recap(year)) },
                )
            }
            composable(FeuilletDestinations.STATS) {
                StatsScreen(onBack = { navController.popBackStack() })
            }
            composable(
                route = FeuilletDestinations.RECAP,
                arguments = listOf(navArgument(FeuilletDestinations.RECAP_ARG_YEAR) { type = NavType.IntType }),
            ) {
                RecapScreen(
                    onBackClick = { navController.popBackStack() },
                    onBookListClick = { year, kind -> navController.navigate(FeuilletDestinations.recapBooks(year, kind)) },
                    onStoryClick = { year -> navController.navigate(FeuilletDestinations.recapStory(year)) },
                )
            }
            composable(
                route = FeuilletDestinations.RECAP_STORY,
                arguments = listOf(navArgument(FeuilletDestinations.RECAP_ARG_YEAR) { type = NavType.IntType }),
            ) {
                RecapStoryScreen(
                    onCloseClick = { navController.popBackStack() },
                    onBookClick = { id -> navController.navigate(FeuilletDestinations.livre(id)) },
                )
            }
            composable(
                route = FeuilletDestinations.RECAP_BOOKS,
                arguments = listOf(
                    navArgument(FeuilletDestinations.RECAP_ARG_YEAR) { type = NavType.IntType },
                    navArgument(FeuilletDestinations.RECAP_ARG_KIND) { type = NavType.StringType },
                ),
            ) {
                RecapBooksScreen(
                    onBackClick = { navController.popBackStack() },
                    onBookClick = { id -> navController.navigate(FeuilletDestinations.livre(id)) },
                )
            }
        }
    }
}
