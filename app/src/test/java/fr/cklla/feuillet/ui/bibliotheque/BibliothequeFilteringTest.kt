package fr.cklla.feuillet.ui.bibliotheque

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class BibliothequeFilteringTest {

    private val zone = ZoneOffset.UTC

    // Milieu d'année en UTC : hors de portée d'un changement de fuseau (au plus ±14 h autour de l'UTC).
    private val in2023 = 1_688_169_600_000L // 2023-07-01T00:00:00Z
    private val in2024 = 1_719_792_000_000L // 2024-07-01T00:00:00Z

    private val dune = Book(id = "1", kind = BookKind.ROMAN, title = "Dune", status = ReadStatus.LU, finishedAt = in2023)
    private val punpun = Book(id = "2", kind = BookKind.MANGA, title = "Punpun", status = ReadStatus.EN_COURS)
    private val emma = Book(id = "3", kind = BookKind.ROMAN, title = "Emma", status = ReadStatus.A_LIRE)
    private val ligne = Book(id = "4", kind = BookKind.ROMAN, title = "La Ligne verte", status = ReadStatus.ABANDONNE, finishedAt = in2024)
    private val books = listOf(dune, punpun, emma, ligne)

    @Test
    fun `le filtre Tous renvoie toute la collection`() {
        assertEquals(books, filterBooks(books, BibliothequeFilter.TOUS, zone))
    }

    @Test
    fun `chaque filtre de statut ne renvoie que ses livres`() {
        assertEquals(listOf(dune), filterBooks(books, BibliothequeFilter.LU, zone))
        assertEquals(listOf(punpun), filterBooks(books, BibliothequeFilter.EN_COURS, zone))
        assertEquals(listOf(emma), filterBooks(books, BibliothequeFilter.A_LIRE, zone))
        assertEquals(listOf(ligne), filterBooks(books, BibliothequeFilter.ABANDONNE, zone))
    }

    @Test
    fun `les compteurs comptent chaque statut et Tous compte l'ensemble`() {
        val counts = countByFilter(books)

        assertEquals(4, counts[BibliothequeFilter.TOUS])
        assertEquals(1, counts[BibliothequeFilter.LU])
        assertEquals(1, counts[BibliothequeFilter.EN_COURS])
        assertEquals(1, counts[BibliothequeFilter.A_LIRE])
        assertEquals(1, counts[BibliothequeFilter.ABANDONNE])
    }

    @Test
    fun `l'annee de fin se lit dans le fuseau demande`() {
        assertEquals(2023, finishedYear(dune, zone))
        assertEquals(null, finishedYear(emma, zone))
        // 2023-12-31 23:30 UTC : déjà 2024 à Paris.
        val nye = dune.copy(finishedAt = 1_704_065_400_000L)
        assertEquals(2023, finishedYear(nye, ZoneOffset.UTC))
        assertEquals(2024, finishedYear(nye, java.time.ZoneId.of("Europe/Paris")))
    }

    @Test
    fun `les annees proposees sont celles des livres du filtre, sans doublon, du plus recent au plus ancien`() {
        val lu2024 = dune.copy(id = "5", finishedAt = in2024)
        val lu2023bis = dune.copy(id = "6")
        val all = listOf(dune, lu2023bis, lu2024, ligne, emma)

        assertEquals(listOf(2024, 2023), availableFinishedYears(all, BibliothequeFilter.LU, zone))
        assertEquals(listOf(2024), availableFinishedYears(all, BibliothequeFilter.ABANDONNE, zone))
    }

    @Test
    fun `aucune annee proposee hors Lu et Abandonne`() {
        assertEquals(emptyList<Int>(), availableFinishedYears(books, BibliothequeFilter.TOUS, zone))
        assertEquals(emptyList<Int>(), availableFinishedYears(books, BibliothequeFilter.EN_COURS, zone))
    }

    @Test
    fun `un livre lu sans date de fin n'ajoute aucune annee`() {
        assertEquals(emptyList<Int>(), availableFinishedYears(listOf(dune.copy(finishedAt = null)), BibliothequeFilter.LU, zone))
    }

    @Test
    fun `le filtre par annee ne garde que les livres finis cette annee-la`() {
        val lu2024 = dune.copy(id = "5", finishedAt = in2024)

        assertEquals(listOf(lu2024), filterBooks(listOf(dune, lu2024), BibliothequeFilter.LU, zone, selectedYear = 2024))
        assertEquals(listOf(ligne), filterBooks(listOf(ligne, dune), BibliothequeFilter.ABANDONNE, zone, selectedYear = 2024))
    }

    @Test
    fun `l'annee choisie est ignoree hors Lu et Abandonne`() {
        assertEquals(books, filterBooks(books, BibliothequeFilter.TOUS, zone, selectedYear = 1999))
        assertEquals(listOf(punpun), filterBooks(books, BibliothequeFilter.EN_COURS, zone, selectedYear = 1999))
    }

    @Test
    fun `le filtre par type se combine avec le statut et s'applique partout`() {
        assertEquals(listOf(punpun), filterBooks(books, BibliothequeFilter.TOUS, zone, selectedKind = BookKind.MANGA))
        assertEquals(listOf(dune, emma, ligne), filterBooks(books, BibliothequeFilter.TOUS, zone, selectedKind = BookKind.ROMAN))
        assertEquals(listOf(dune), filterBooks(books, BibliothequeFilter.LU, zone, selectedKind = BookKind.ROMAN))
        assertEquals(emptyList<Book>(), filterBooks(books, BibliothequeFilter.LU, zone, selectedKind = BookKind.MANGA))
    }

    @Test
    fun `les compteurs ignorent le type et l'annee choisis`() {
        // Le compteur d'un statut compte la collection entière, comme sur Pellicule.
        assertEquals(1, countByFilter(books)[BibliothequeFilter.LU])
    }
}
