package fr.cklla.feuillet.ui.bibliotheque

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.saga.SagaSummary
import fr.cklla.feuillet.domain.saga.hasTomeWith
import fr.cklla.feuillet.domain.util.yearOf
import java.time.ZoneId

/**
 * Logique de filtrage et de comptage extraite du ViewModel et des composables, pour rester testable en
 * pur Kotlin.
 */

/** Année de fin de lecture ou d'abandon d'un livre (fuseau [zone]) ; `null` tant qu'il n'est ni lu ni abandonné. */
fun finishedYear(book: Book, zone: ZoneId): Int? = book.finishedAt?.let { yearOf(it, zone) }

/** Années proposées sous le filtre [filter], de la plus récente à la plus ancienne ; vides hors Lu et Abandonné. */
fun availableFinishedYears(books: List<Book>, filter: BibliothequeFilter, zone: ZoneId): List<Int> {
    if (!filter.hasYears) return emptyList()
    return books.filter { filter.matches(it.status) }
        .mapNotNull { finishedYear(it, zone) }
        .distinct()
        .sortedDescending()
}

/**
 * [selectedYear] ne s'applique que sous Lu et Abandonné : sur les autres filtres, un livre n'a pas
 * forcément de date de fin, filtrer par année n'aurait pas de sens. [selectedKind] s'applique partout.
 */
fun filterBooks(
    books: List<Book>,
    filter: BibliothequeFilter,
    zone: ZoneId,
    selectedYear: Int? = null,
    selectedKind: BookKind? = null,
): List<Book> =
    books.filter { filter.matches(it.status) }
        .filter { !filter.hasYears || selectedYear == null || finishedYear(it, zone) == selectedYear }
        .filter { selectedKind == null || it.kind == selectedKind }

fun countByFilter(books: List<Book>): Map<BibliothequeFilter, Int> =
    BibliothequeFilter.entries.associateWith { filter -> books.count { filter.matches(it.status) } }

/** Sous le filtre « Sagas », une saga répond à un statut si au moins un de ses tomes l'a ([BibliothequeFilter.TOUS] : toutes). */
fun filterSagas(sagas: List<SagaSummary>, filter: BibliothequeFilter): List<SagaSummary> =
    sagas.filter { saga -> filter.matches(saga) }

fun countSagasByFilter(sagas: List<SagaSummary>): Map<BibliothequeFilter, Int> =
    BibliothequeFilter.entries.associateWith { filter -> sagas.count { filter.matches(it) } }

private fun BibliothequeFilter.matches(saga: SagaSummary): Boolean = when (this) {
    BibliothequeFilter.TOUS -> true
    BibliothequeFilter.A_LIRE -> saga.hasTomeWith(ReadStatus.A_LIRE)
    BibliothequeFilter.EN_COURS -> saga.hasTomeWith(ReadStatus.EN_COURS)
    BibliothequeFilter.LU -> saga.hasTomeWith(ReadStatus.LU)
    BibliothequeFilter.ABANDONNE -> saga.hasTomeWith(ReadStatus.ABANDONNE)
}
