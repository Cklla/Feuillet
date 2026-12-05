package fr.cklla.feuillet.ui.fiche

import fr.cklla.feuillet.domain.computeNextVolume
import fr.cklla.feuillet.domain.model.NextVolume

/**
 * Tomes d'une série de manga tels que la fiche les montre.
 *
 * @param cells numéros de tomes proposés à la case, dans l'ordre. Avec un nombre de tomes parus : de 1 à
 *   ce nombre (ou au plus avancé des tomes lus s'il le dépasse). Sans : jusqu'au tome qui suit le plus
 *   avancé des tomes lus, pour pouvoir cocher la suite.
 * @param read tomes lus (numéro 0 compris, même s'il n'a pas de case).
 * @param readCount nombre de tomes lus parmi les [cells].
 * @param volumeCount nombre de tomes parus, `null` s'il est inconnu.
 */
data class VolumesUiState(
    val cells: List<Int>,
    val read: Set<Int>,
    val readCount: Int,
    val volumeCount: Int?,
    val next: NextVolume,
) {
    /** « Tout cocher » n'a de sens qu'avec un nombre de tomes connu et tant qu'il en reste un à lire. */
    val canMarkAll: Boolean = volumeCount != null && (1..volumeCount).any { it !in read }
}

fun volumesUiState(volumeCount: Int?, read: Set<Int>): VolumesUiState {
    val next = computeNextVolume(volumeCount, read)
    val furthestRead = read.filter { it >= 1 }.maxOrNull() ?: 0
    val last = if (volumeCount != null) maxOf(volumeCount, furthestRead) else furthestRead + 1
    val cells = (1..last).toList()
    return VolumesUiState(
        cells = cells,
        read = read,
        readCount = cells.count { it in read },
        volumeCount = volumeCount,
        next = next,
    )
}
