package fr.cklla.feuillet.ui.permission

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit

/**
 * Vrai si l'app peut afficher des notifications : permission `POST_NOTIFICATIONS` accordée
 * (Android 13+) et notifications non désactivées dans les réglages système (toutes versions).
 */
fun canPostNotifications(context: Context): Boolean =
    NotificationManagerCompat.from(context).areNotificationsEnabled()

/**
 * Demande la permission de notification une seule fois pour toute la vie de l'installation, à
 * l'arrivée dans l'app connectée. Le refus ne bloque rien : la notification du récap ne part
 * simplement pas, la carte du récap reste disponible dans le Compte. Avant Android 13, il n'y a
 * rien à demander.
 */
@Composable
fun RequestNotificationPermissionOnce() {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@LaunchedEffect
        if (canPostNotifications(context)) return@LaunchedEffect
        val prefs = context.getSharedPreferences(PERMISSION_PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_PERMISSION_ASKED, false)) return@LaunchedEffect
        prefs.edit { putBoolean(KEY_PERMISSION_ASKED, true) }
        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

private const val PERMISSION_PREFS_NAME = "notification_permission"
private const val KEY_PERMISSION_ASKED = "asked"
