package fr.cklla.feuillet.ui.stats

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.ui.bibliotheque.BibliothequeFilter
import fr.cklla.feuillet.ui.bibliotheque.filterBooks
import java.time.ZoneId

/**
 * Statistiques de lecture d'une sélection (année et/ou type).
 *
 * Seule la fin d'une lecture est datée : les livres En cours ou À lire et les tomes cochés n'ont pas
 * d'année. Leurs chiffres décrivent donc la bibliothèque telle qu'elle est (sans année sélectionnée)
 * et ne sont à afficher que dans ce cas.
 *
 * @param readCount livres lus sur la sélection complète (année **et** type) : un roman, ou une série
 *   de manga passée au statut Lu.
 * @param countsByKind livres lus par type sur l'année sélectionnée seule : le type sélectionné n'en
 *   restreint pas la répartition, qui garde ses deux entrées (éventuellement à 0).
 * @param readVolumeCount tomes de manga cochés lus, toutes séries confondues.
 * @param readPercent part des livres lus parmi ceux de la bibliothèque (arrondie), `null` quand la
 *   bibliothèque, restreinte au type sélectionné, est vide.
 */
data class StatsData(
    val selectedYear: Int? = null,
    val selectedKind: BookKind? = null,
    val readCount: Int = 0,
    val countsByKind: Map<BookKind, Int> = BookKind.entries.associateWith { 0 },
    val inProgressCount: Int = 0,
    val toReadCount: Int = 0,
    val readVolumeCount: Int = 0,
    val readPercent: Int? = null,
)

/**
 * Calcule les statistiques des livres au statut Lu. L'année est celle de fin de lecture
 * ([fr.cklla.feuillet.ui.bibliotheque.finishedYear], fuseau [zone]) : un livre passé en Lu sans date
 * n'a pas d'année et ne compte donc que sans année sélectionnée. S'appuie sur [filterBooks] pour que
 * les chiffres coïncident toujours avec la liste de la Bibliothèque filtrée de la même façon.
 *
 * [readVolumes] associe l'id d'une série de manga à ses tomes lus ; un identifiant qui ne correspond à
 * aucun manga de [books] (livre supprimé entre-temps, roman) est ignoré.
 */
fun computeStats(
    books: List<Book>,
    readVolumes: Map<String, Set<Int>>,
    zone: ZoneId,
    selectedYear: Int? = null,
    selectedKind: BookKind? = null,
): StatsData {
    val readInYear = filterBooks(books, BibliothequeFilter.LU, zone, selectedYear)
    val readCount = filterBooks(books, BibliothequeFilter.LU, zone, selectedYear, selectedKind).size
    val ofKind = books.filter { selectedKind == null || it.kind == selectedKind }
    val mangaIds = ofKind.filter { it.kind == BookKind.MANGA }.map { it.id }.toSet()
    return StatsData(
        selectedYear = selectedYear,
        selectedKind = selectedKind,
        readCount = readCount,
        countsByKind = BookKind.entries.associateWith { kind -> readInYear.count { it.kind == kind } },
        inProgressCount = ofKind.count { it.status == ReadStatus.EN_COURS },
        toReadCount = ofKind.count { it.status == ReadStatus.A_LIRE },
        readVolumeCount = readVolumes.filterKeys { it in mangaIds }.values.sumOf { volumes -> volumes.count { it >= 1 } },
        readPercent = if (ofKind.isEmpty()) null else percentOf(ofKind.count { it.status == ReadStatus.LU }, ofKind.size),
    )
}

/** Pourcentage entier arrondi à l'unité la plus proche (0 à 100). */
internal fun percentOf(part: Int, total: Int): Int = Math.round(100f * part / total)

/** Portion de l'anneau d'un type : angles en degrés, départ en haut (-90°), sens horaire. */
data class DonutSegment(val kind: BookKind, val startAngle: Float, val sweepAngle: Float)

/** Segments de l'anneau, dans l'ordre de [BookKind.entries] ; vide s'il n'y a rien à dessiner. */
fun donutSegments(countsByKind: Map<BookKind, Int>): List<DonutSegment> {
    val total = countsByKind.values.sum()
    if (total == 0) return emptyList()
    var start = -90f
    return BookKind.entries.mapNotNull { kind ->
        val count = countsByKind[kind] ?: 0
        if (count == 0) return@mapNotNull null
        val sweep = 360f * count / total
        DonutSegment(kind, start, sweep).also { start += sweep }
    }
}
