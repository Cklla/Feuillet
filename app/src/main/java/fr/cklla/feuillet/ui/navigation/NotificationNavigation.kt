package fr.cklla.feuillet.ui.navigation

import fr.cklla.feuillet.notification.NotificationDestination
import fr.cklla.feuillet.notification.NotificationDestinationType

// Un extra forgé par une autre application ne doit pas pouvoir fabriquer une route arbitraire :
// seule une année sur quatre chiffres est acceptée.
private val YEAR = Regex("\\d{4}")

/** Route de navigation de la destination d'une notification, ou `null` si son identifiant est invalide. */
fun NotificationDestination.toRoute(): String? = when (type) {
    NotificationDestinationType.RECAP -> if (YEAR.matches(id)) FeuilletDestinations.recap(id.toInt()) else null
}
