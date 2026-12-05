package fr.cklla.feuillet.domain.saga

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.domain.search.normalizeTitle

/**
 * Une saga et ses tomes présents dans la bibliothèque. La progression ne porte que sur ces tomes :
 * aucune source ne dit combien la saga en compte au total.
 */
data class SagaSummary(
    val saga: Saga,
    /** Tomes de la saga, dans l'ordre de lecture (voir [orderedTomes]). */
    val tomes: List<Book>,
) {
    /** Nombre de tomes lus. */
    val readCount: Int get() = tomes.count { it.status == ReadStatus.LU }

    val totalCount: Int get() = tomes.size

    /** Couverture de la saga, sinon celle du premier tome qui en a une. */
    val coverUrl: String? get() = saga.coverUrl ?: tomes.firstNotNullOfOrNull { it.coverUrl }

    /** Premier auteur du premier tome qui en a un : une saga n'a pas d'auteur propre. */
    val author: String? get() = tomes.firstNotNullOfOrNull { it.authors.firstOrNull() }
}

/**
 * Tomes d'une saga : rang croissant, les tomes sans rang à la fin, puis par titre (accents, casse et
 * article ignorés) pour un ordre stable. Seuls les romans peuvent appartenir à une saga.
 */
fun orderedTomes(books: List<Book>, sagaId: String): List<Book> =
    books.filter { it.sagaId == sagaId && it.kind == BookKind.ROMAN }
        .sortedWith(
            compareBy<Book> { it.sagaPosition ?: Int.MAX_VALUE }.thenBy { normalizeTitle(it.title) },
        )

/**
 * Les sagas qui ont au moins un tome dans la bibliothèque, par titre : une saga sans tome (le dernier
 * a été retiré ailleurs, le serveur ne la supprime pas) n'a rien à montrer.
 */
fun sagaSummaries(sagas: List<Saga>, books: List<Book>): List<SagaSummary> =
    sagas.map { SagaSummary(it, orderedTomes(books, it.id)) }
        .filter { it.tomes.isNotEmpty() }
        .sortedBy { normalizeTitle(it.saga.title) }

/** Une saga répond à un statut si au moins un de ses tomes l'a. */
fun SagaSummary.hasTomeWith(status: ReadStatus): Boolean = tomes.any { it.status == status }

/**
 * Saga déjà connue pour ce titre (accents, casse et article ignorés), pour y rattacher un nouveau
 * tome au lieu d'en créer une seconde.
 */
fun findSagaByTitle(sagas: List<Saga>, title: String): Saga? {
    val wanted = normalizeTitle(title)
    if (wanted.isEmpty()) return null
    return sagas.firstOrNull { normalizeTitle(it.title) == wanted }
}
