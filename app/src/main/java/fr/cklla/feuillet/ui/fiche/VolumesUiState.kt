package fr.cklla.feuillet.ui.fiche

import fr.cklla.feuillet.domain.computeNextVolume
import fr.cklla.feuillet.domain.model.NextVolume

/**
 * Tomes d'une série de manga tels que la fiche les montre.
 *
 * @param cells numéros de tomes proposés à la case, dans l'ordre. Avec un nombre de tomes parus : de 1 à
 *   ce nombre (ou au plus avancé des tomes lus ou possédés s'il le dépasse). Sans : jusqu'au tome qui
 *   suit le plus avancé, pour pouvoir cocher la suite.
 * @param read tomes lus (numéro 0 compris, même s'il n'a pas de case).
 * @param owned tomes possédés (numéro 0 compris, même s'il n'a pas de case).
 * @param readCount nombre de tomes lus parmi les [cells].
 * @param ownedCount nombre de tomes possédés parmi les [cells].
 * @param volumeCount nombre de tomes parus, `null` s'il est inconnu.
 */
data class VolumesUiState(
    val cells: List<Int>,
    val read: Set<Int>,
    val owned: Set<Int>,
    val readCount: Int,
    val ownedCount: Int,
    val volumeCount: Int?,
    val next: NextVolume,
) {
    /**
     * La collection ne se suit que pour une série : un tome unique (nombre de tomes parus égal à 1) se
     * résume au « format possédé » de la fiche.
     */
    val tracksOwnership: Boolean = !isOneShot(volumeCount)

    /** « Tout cocher » n'a de sens qu'avec un nombre de tomes connu et tant qu'il en reste un à lire. */
    val canMarkAll: Boolean = volumeCount != null && (1..volumeCount).any { it !in read }

    /** Même condition pour les tomes possédés. */
    val canMarkAllOwned: Boolean = tracksOwnership && volumeCount != null && (1..volumeCount).any { it !in owned }
}

/** Un manga dont le dernier tome est le premier est un tome unique, pas une série. */
fun isOneShot(volumeCount: Int?): Boolean = volumeCount == 1

fun volumesUiState(volumeCount: Int?, read: Set<Int>, ownedVolumes: Set<Int> = emptySet()): VolumesUiState {
    // Un tome unique ne montre pas sa collection : des tomes possédés restés d'une époque où la série
    // en comptait davantage ne doivent ni agrandir la grille ni être comptés.
    val owned = if (isOneShot(volumeCount)) emptySet() else ownedVolumes
    val next = computeNextVolume(volumeCount, read)
    val furthest = (read + owned).filter { it >= 1 }.maxOrNull() ?: 0
    val last = if (volumeCount != null) maxOf(volumeCount, furthest) else furthest + 1
    val cells = (1..last).toList()
    return VolumesUiState(
        cells = cells,
        read = read,
        owned = owned,
        readCount = cells.count { it in read },
        ownedCount = cells.count { it in owned },
        volumeCount = volumeCount,
        next = next,
    )
}
