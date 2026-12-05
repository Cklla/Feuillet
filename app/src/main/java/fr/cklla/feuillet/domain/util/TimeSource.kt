package fr.cklla.feuillet.domain.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Horloge injectable, pour figer le temps dans les tests. */
fun interface TimeSource {
    fun nowMillis(): Long

    /** Fuseau dans lequel se lisent les années ; celui de l'appareil sauf dans les tests. */
    val zone: ZoneId get() = ZoneId.systemDefault()
}

/** Date du jour de cette horloge, dans le fuseau [zone] (celui de l'horloge par défaut). */
fun TimeSource.today(zone: ZoneId = this.zone): LocalDate =
    Instant.ofEpochMilli(nowMillis()).atZone(zone).toLocalDate()
