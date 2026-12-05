package fr.cklla.feuillet.domain.recap

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.ui.bibliotheque.BibliothequeFilter
import fr.cklla.feuillet.ui.bibliotheque.filterBooks
import fr.cklla.feuillet.ui.stats.computeStats
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Logique pure du récap en images : sélection des coups de cœur, dates approximatives, faits de
 * l'année et liste des slides. Rien ici ne dépend d'Android ni de l'horloge : le fuseau est un
 * paramètre (celui de `TimeSource` à l'appel).
 */

/** Plafond de coups de cœur par type : au-delà, on garde les livres 5 étoiles lus le plus récemment. */
const val MAX_FAVORITES = 10

/** Nombre minimal de coups de cœur visé par type : en dessous, on complète avec des notes de 4. */
const val MIN_FAVORITES = 3

/** Au plus ce nombre de coups de cœur, la grille passe à 2 colonnes pour garder des couvertures lisibles. */
const val FAVORITES_TWO_COLUMNS_MAX = 4

/** Colonnes de la grille des coups de cœur selon leur nombre. */
fun favoritesGridColumns(count: Int): Int = if (count <= FAVORITES_TWO_COLUMNS_MAX) 2 else 3

/** Livres au statut Lu d'une année, tous types confondus. */
private fun readIn(books: List<Book>, year: Int, zone: ZoneId): List<Book> =
    filterBooks(books, BibliothequeFilter.LU, zone, year)

private val mostRecentlyReadFirst: Comparator<Book> =
    compareByDescending<Book> { it.finishedAt ?: Long.MIN_VALUE }.thenBy { it.id }

private val chronological: Comparator<Book> =
    compareBy<Book> { it.finishedAt ?: Long.MAX_VALUE }.thenBy { it.title }.thenBy { it.id }

/**
 * Coups de cœur d'un type pour une année. Seuls comptent les livres Lu de ce type dont l'année de fin
 * de lecture est [year] ; les notes `null` sont ignorées.
 *
 * - tous les livres notés 5, du plus récemment lu au plus ancien, plafonnés à [MAX_FAVORITES] ;
 * - s'il y en a moins de [MIN_FAVORITES], complétés par des livres notés 4 (même ordre) jusqu'à en
 *   avoir [MIN_FAVORITES], les 5 étoiles restant devant ;
 * - liste vide si aucun livre n'est noté 4 ou 5.
 */
fun selectFavorites(books: List<Book>, year: Int, kind: BookKind, zone: ZoneId): List<Book> {
    val rated = readIn(books, year, zone).filter { it.kind == kind && it.rating != null }
    val fives = rated.filter { it.rating == 5 }.sortedWith(mostRecentlyReadFirst).take(MAX_FAVORITES)
    if (fives.size >= MIN_FAVORITES) return fives
    val fours = rated.filter { it.rating == 4 }.sortedWith(mostRecentlyReadFirst)
    return fives + fours.take(MIN_FAVORITES - fives.size)
}

/**
 * Vrai si [finishedAt] est exactement le 1er juillet à 12:00:00.000 dans [zone] : l'horodatage posé
 * quand l'année de lecture est choisie à la main (`finishedAtForYear`), donc sans jour ni mois réels.
 */
fun isApproximateFinishedAt(finishedAt: Long, zone: ZoneId): Boolean {
    val dateTime = Instant.ofEpochMilli(finishedAt).atZone(zone)
    return dateTime.monthValue == Month.JULY.value &&
        dateTime.dayOfMonth == 1 &&
        dateTime.toLocalTime() == LocalTime.NOON
}

/** Un livre et le jour où il a été fini. */
data class DatedBook(val book: Book, val date: LocalDate)

/** Mois le plus chargé de l'année et le nombre de livres lus ce mois-là. */
data class BusiestMonth(val month: Month, val count: Int)

/**
 * Faits de l'année ; chacun vaut `null` quand la donnée n'existe pas.
 *
 * @param first premier livre fini de l'année (date exacte uniquement).
 * @param last dernier livre fini ; `null` s'il n'y a qu'un livre à date exacte, pour ne pas
 *   présenter le même livre comme premier et dernier.
 * @param busiestMonth mois qui compte le plus de lectures (date exacte uniquement).
 */
data class RecapFacts(
    val first: DatedBook? = null,
    val last: DatedBook? = null,
    val busiestMonth: BusiestMonth? = null,
) {
    val isEmpty: Boolean get() = first == null && last == null && busiestMonth == null
}

/**
 * Faits de l'année [year]. Les livres dont l'année a été choisie à la main ([isApproximateFinishedAt])
 * sont exclus : leur jour est fictif.
 */
fun computeRecapFacts(books: List<Book>, year: Int, zone: ZoneId): RecapFacts {
    val exact = readIn(books, year, zone)
        .filter { it.finishedAt != null && !isApproximateFinishedAt(it.finishedAt, zone) }
        .sortedWith(chronological)

    val first = exact.firstOrNull()?.datedIn(zone)
    val last = exact.lastOrNull()?.takeIf { it.id != first?.book?.id }?.datedIn(zone)

    val busiestMonth = exact
        .groupingBy { Instant.ofEpochMilli(checkNotNull(it.finishedAt)).atZone(zone).month }
        .eachCount()
        .entries
        .maxWithOrNull(compareBy<Map.Entry<Month, Int>> { it.value }.thenBy { it.key.value })
        ?.let { BusiestMonth(it.key, it.value) }

    return RecapFacts(first = first, last = last, busiestMonth = busiestMonth)
}

private fun Book.datedIn(zone: ZoneId): DatedBook =
    DatedBook(this, Instant.ofEpochMilli(checkNotNull(finishedAt)).atZone(zone).toLocalDate())

/** Tous les livres lus de l'année, tous types confondus, du plus ancien au plus récent. */
fun mosaicBooks(books: List<Book>, year: Int, zone: ZoneId): List<Book> =
    readIn(books, year, zone).sortedWith(chronological)

/** Une slide du récap en images. [key] est stable : il identifie la page du pager entre deux recompositions. */
sealed interface RecapSlide {
    val key: String

    /** Total de l'année et répartition par type (tous les types, éventuellement à 0). */
    data class Total(val year: Int, val total: Int, val countsByKind: Map<BookKind, Int>) : RecapSlide {
        override val key: String = "total"
    }

    /** Coups de cœur d'un type, avec le nombre de livres lus de ce type dans l'année. */
    data class KindFavorites(val kind: BookKind, val readCount: Int, val favorites: List<Book>) : RecapSlide {
        override val key: String = "type-${kind.name}"
        val columns: Int get() = favoritesGridColumns(favorites.size)
    }

    data class Facts(val facts: RecapFacts) : RecapSlide {
        override val key: String = "facts"
    }

    /** Mosaïque finale : [books] est dans l'ordre chronologique des lectures. */
    data class Mosaic(val books: List<Book>) : RecapSlide {
        override val key: String = "mosaic"
    }
}

/**
 * Slides du récap de [year], dans l'ordre : total, un slide par type qui a des coups de cœur, faits
 * de l'année, mosaïque. Une slide sans rien à montrer est omise ; sans aucun livre lu, la liste
 * est vide.
 */
fun buildRecapSlides(books: List<Book>, year: Int, zone: ZoneId): List<RecapSlide> {
    if (readIn(books, year, zone).isEmpty()) return emptyList()
    val stats = computeStats(books, readVolumes = emptyMap(), zone = zone, selectedYear = year)
    val facts = computeRecapFacts(books, year, zone)
    return buildList {
        add(RecapSlide.Total(year = year, total = stats.readCount, countsByKind = stats.countsByKind))
        BookKind.entries.forEach { kind ->
            val favorites = selectFavorites(books, year, kind, zone)
            if (favorites.isNotEmpty()) {
                add(RecapSlide.KindFavorites(kind, readCount = stats.countsByKind.getValue(kind), favorites = favorites))
            }
        }
        if (!facts.isEmpty) add(RecapSlide.Facts(facts))
        add(RecapSlide.Mosaic(mosaicBooks(books, year, zone)))
    }
}

private val DAY_AND_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM", Locale.FRENCH)

/** « 12 janvier », avec « 1er » pour le premier du mois. */
fun formatRecapDate(date: LocalDate): String =
    if (date.dayOfMonth == 1) "1er ${date.month.frenchName()}" else date.format(DAY_AND_MONTH)

/** Nom du mois en français, en minuscules (« janvier »). */
fun Month.frenchName(): String =
    getDisplayName(java.time.format.TextStyle.FULL, Locale.FRENCH)
