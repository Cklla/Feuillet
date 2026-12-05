package fr.cklla.feuillet.ui.bibliotheque

import fr.cklla.feuillet.domain.computeNextVolume
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.NextVolume
import fr.cklla.feuillet.domain.model.ReadStatus

/**
 * Prochain tome à proposer sur la carte de chaque série de manga En cours, par id de livre. Les autres
 * livres (romans, séries à lire, lues ou abandonnées) n'en ont pas : le « +1 » ne sert qu'à suivre une
 * lecture commencée. Un tome seulement probable (nombre de tomes parus inconnu) est proposé comme les
 * autres : c'est le cas d'une série encore en cours chez l'éditeur japonais.
 */
fun nextVolumes(books: List<Book>, readVolumes: Map<String, Set<Int>>): Map<String, Int> =
    buildMap {
        books.forEach { book ->
            if (book.kind != BookKind.MANGA || book.status != ReadStatus.EN_COURS) return@forEach
            when (val next = computeNextVolume(book.volumeCount, readVolumes[book.id].orEmpty())) {
                is NextVolume.Available -> put(book.id, next.volume)
                is NextVolume.Unconfirmed -> put(book.id, next.volume)
                NextVolume.Completed -> Unit
            }
        }
    }
