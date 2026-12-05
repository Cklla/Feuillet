package fr.cklla.feuillet.domain

import fr.cklla.feuillet.domain.model.NextVolume
import fr.cklla.feuillet.domain.model.ReadStatus

/**
 * Détermine le tome à lire ensuite : celui qui suit le plus avancé des tomes déjà lus (ou le tome 1
 * quand rien n'est lu). Un trou dans l'historique n'est donc pas proposé, pour qu'une série commencée
 * en cours de route ne reste pas bloquée sur son premier tome.
 *
 * Le tome 0 (prologue, hors série) est ignoré des deux côtés : il n'est jamais proposé et, coché,
 * il n'avance pas la position.
 *
 * Sans nombre de tomes parus ([volumeCount] `null`, cas d'une série encore en cours chez l'éditeur
 * japonais), le tome suivant est seulement [NextVolume.Unconfirmed] : on ne peut pas conclure que la
 * série est terminée.
 */
fun computeNextVolume(volumeCount: Int?, read: Set<Int>): NextVolume {
    val next = (read.filter { it >= 1 }.maxOrNull() ?: 0) + 1
    return when {
        volumeCount == null -> NextVolume.Unconfirmed(next)
        next <= volumeCount -> NextVolume.Available(next)
        else -> NextVolume.Completed
    }
}

/**
 * Statut global après avoir coché ([read] à `true`) ou décoché un tome, [next] étant le prochain tome
 * recalculé sur les tomes lus *après* ce changement.
 *
 * Cocher fait progresser (À lire → En cours, et → Lu quand plus aucun tome paru ne reste après celui
 * atteint). Un livre Lu ne repasse En cours que si le tome coché laisse derrière lui un tome paru :
 * c'est le cas d'un nouveau tome sorti après la dernière lecture. Décocher repasse un livre Lu à En
 * cours. Sans nombre de tomes parus, rien ne fait passer à Lu.
 *
 * Un livre Abandonné est un choix explicite : cocher ne le change pas, sauf quand le dernier tome
 * paru est lu (il devient alors Lu).
 */
fun statusAfterVolumeChange(current: ReadStatus, read: Boolean, next: NextVolume): ReadStatus = when {
    !read -> if (current == ReadStatus.LU) ReadStatus.EN_COURS else current
    next == NextVolume.Completed -> ReadStatus.LU
    current == ReadStatus.A_LIRE -> ReadStatus.EN_COURS
    current == ReadStatus.LU && next is NextVolume.Available -> ReadStatus.EN_COURS
    else -> current
}
