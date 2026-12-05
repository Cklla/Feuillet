package fr.cklla.feuillet.domain.util

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** Année la plus ancienne proposée pour la fin d'une lecture. */
const val EARLIEST_FINISHED_YEAR = 1950

/** Année (fuseau [zone]) d'un instant en millisecondes. */
fun yearOf(millis: Long, zone: ZoneId): Int = Instant.ofEpochMilli(millis).atZone(zone).year

/**
 * Années que l'on peut attribuer à une lecture terminée ou abandonnée, de la plus récente à la plus
 * ancienne : de l'année en cours jusqu'à [EARLIEST_FINISHED_YEAR]. On ne propose jamais d'année future.
 */
fun selectableFinishedYears(timeSource: TimeSource): List<Int> {
    val currentYear = yearOf(timeSource.nowMillis(), timeSource.zone)
    return (currentYear downTo EARLIEST_FINISHED_YEAR).toList()
}

/**
 * Horodatage (epoch millis) à enregistrer pour qu'un livre soit classé dans l'année [year], ou `null`
 * si cette année n'est pas permise (future, ou antérieure à [EARLIEST_FINISHED_YEAR]) : l'appelant ne
 * doit alors rien écrire.
 *
 * - si [currentFinishedAt] tombe déjà dans [year], il est conservé tel quel ;
 * - année en cours sinon : l'instant présent ;
 * - année passée sinon : le 1er juillet à midi dans le fuseau de l'horloge. Le milieu de l'année laisse
 *   six mois de marge de chaque côté, donc relire l'année de cet horodatage dans un fuseau quelconque
 *   (de UTC-12 à UTC+14) redonne toujours [year].
 */
fun finishedAtForYear(year: Int, currentFinishedAt: Long?, timeSource: TimeSource): Long? {
    val zone = timeSource.zone
    val now = timeSource.nowMillis()
    val currentYear = yearOf(now, zone)
    if (year > currentYear || year < EARLIEST_FINISHED_YEAR) return null

    return when {
        currentFinishedAt != null && yearOf(currentFinishedAt, zone) == year -> currentFinishedAt
        year == currentYear -> now
        else -> ZonedDateTime.of(year, 7, 1, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
    }
}
