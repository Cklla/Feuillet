package fr.cklla.feuillet.domain.usecase

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.testing.FakeBookRepository
import fr.cklla.feuillet.testing.FakeVolumeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SetVolumeReadUseCaseTest {

    private fun manga(status: ReadStatus, volumeCount: Int? = 3) =
        Book(id = "m", kind = BookKind.MANGA, title = "Série", status = status, volumeCount = volumeCount)

    private val roman = Book(id = "r", kind = BookKind.ROMAN, title = "Roman", status = ReadStatus.A_LIRE)

    private fun fixtures(vararg books: Book, read: Map<String, Set<Int>> = emptyMap()): Triple<FakeBookRepository, FakeVolumeRepository, SetVolumeReadUseCase> {
        val bookRepo = FakeBookRepository(MutableStateFlow(books.toList()))
        val volumeRepo = FakeVolumeRepository(MutableStateFlow(read))
        return Triple(bookRepo, volumeRepo, SetVolumeReadUseCase(bookRepo, volumeRepo))
    }

    private fun FakeBookRepository.statusOf(id: String) = library.value.first { it.id == id }.status

    @Test
    fun `premier tome coche passe A lire a En cours`() = runTest {
        val (books, volumes, useCase) = fixtures(manga(ReadStatus.A_LIRE))

        val result = useCase("m", 1, read = true)

        assertEquals(Resource.Success(Unit), result)
        assertEquals(setOf(1), volumes.read.value["m"])
        assertEquals(ReadStatus.EN_COURS, books.statusOf("m"))
    }

    @Test
    fun `dernier tome paru coche passe a Lu`() = runTest {
        val (books, _, useCase) = fixtures(manga(ReadStatus.EN_COURS), read = mapOf("m" to setOf(1, 2)))

        useCase("m", 3, read = true)

        assertEquals(ReadStatus.LU, books.statusOf("m"))
    }

    @Test
    fun `decocher un tome d'un livre Lu le repasse En cours`() = runTest {
        val (books, volumes, useCase) = fixtures(manga(ReadStatus.LU), read = mapOf("m" to setOf(1, 2, 3)))

        useCase("m", 3, read = false)

        assertEquals(setOf(1, 2), volumes.read.value["m"])
        assertEquals(ReadStatus.EN_COURS, books.statusOf("m"))
    }

    @Test
    fun `decocher le seul tome lu d'un livre Lu le repasse aussi En cours`() = runTest {
        val (books, _, useCase) = fixtures(manga(ReadStatus.LU), read = mapOf("m" to setOf(1)))

        useCase("m", 1, read = false)

        assertEquals(ReadStatus.EN_COURS, books.statusOf("m"))
    }

    @Test
    fun `sans nombre de tomes parus cocher ne fait jamais passer a Lu`() = runTest {
        val (books, _, useCase) = fixtures(manga(ReadStatus.EN_COURS, volumeCount = null), read = mapOf("m" to setOf(1, 2)))

        useCase("m", 3, read = true)

        assertEquals(ReadStatus.EN_COURS, books.statusOf("m"))
    }

    @Test
    fun `le tome est ecrit avant le statut`() = runTest {
        val (books, volumes, useCase) = fixtures(manga(ReadStatus.A_LIRE))
        var statusWhenVolumeWritten: ReadStatus? = null
        volumes.onWrite = { statusWhenVolumeWritten = books.statusOf("m") }

        useCase("m", 1, read = true)

        assertEquals(ReadStatus.A_LIRE, statusWhenVolumeWritten)
        assertEquals(listOf("setStatus(m, EN_COURS)"), books.calls)
    }

    @Test
    fun `aucune ecriture de statut quand il ne change pas`() = runTest {
        val (books, _, useCase) = fixtures(manga(ReadStatus.EN_COURS), read = mapOf("m" to setOf(1)))

        useCase("m", 2, read = true)

        assertTrue(books.calls.isEmpty())
    }

    @Test
    fun `tout cocher marque tous les tomes parus et passe a Lu`() = runTest {
        val (books, volumes, useCase) = fixtures(manga(ReadStatus.A_LIRE, volumeCount = 4))

        useCase.markAllRead("m")

        assertEquals(setOf(1, 2, 3, 4), volumes.read.value["m"])
        assertEquals(listOf("markVolumesRead(m, [1, 2, 3, 4])"), volumes.calls)
        assertEquals(ReadStatus.LU, books.statusOf("m"))
    }

    @Test
    fun `tout cocher est refuse sans nombre de tomes parus`() = runTest {
        val (books, volumes, useCase) = fixtures(manga(ReadStatus.EN_COURS, volumeCount = null))

        val result = useCase.markAllRead("m")

        assertTrue(result is Resource.Error)
        assertTrue(volumes.calls.isEmpty())
        assertTrue(books.calls.isEmpty())
    }

    @Test
    fun `une ecriture de tome en echec ne touche pas au statut`() = runTest {
        val (books, volumes, useCase) = fixtures(manga(ReadStatus.A_LIRE))
        volumes.failWrites = true

        val result = useCase("m", 1, read = true)

        assertTrue(result is Resource.Error)
        assertEquals(ReadStatus.A_LIRE, books.statusOf("m"))
    }

    @Test
    fun `un roman n'a pas de tome a cocher`() = runTest {
        val (_, volumes, useCase) = fixtures(roman)

        val result = useCase("r", 1, read = true)

        assertTrue(result is Resource.Error)
        assertTrue(volumes.calls.isEmpty())
    }

    @Test
    fun `un livre disparu est une erreur sans ecriture`() = runTest {
        val (_, volumes, useCase) = fixtures()

        assertTrue(useCase("absent", 1, read = true) is Resource.Error)
        assertTrue(volumes.calls.isEmpty())
    }

    @Test
    fun `un nouveau tome paru repasse un livre Lu a En cours`() = runTest {
        val (books, _, useCase) = fixtures(manga(ReadStatus.LU, volumeCount = 3), read = mapOf("m" to setOf(1, 2, 3)))

        useCase.setVolumeCount("m", 4)

        assertEquals(4, books.library.value.first().volumeCount)
        assertEquals(ReadStatus.EN_COURS, books.statusOf("m"))
    }

    @Test
    fun `baisser le nombre de tomes sous le dernier lu fait passer a Lu`() = runTest {
        val (books, _, useCase) = fixtures(manga(ReadStatus.EN_COURS, volumeCount = 5), read = mapOf("m" to setOf(1, 2, 3)))

        useCase.setVolumeCount("m", 3)

        assertEquals(ReadStatus.LU, books.statusOf("m"))
    }

    @Test
    fun `effacer le nombre de tomes laisse le statut`() = runTest {
        val (books, _, useCase) = fixtures(manga(ReadStatus.LU, volumeCount = 3), read = mapOf("m" to setOf(1, 2, 3)))

        useCase.setVolumeCount("m", null)

        assertEquals(null, books.library.value.first().volumeCount)
        assertEquals(ReadStatus.LU, books.statusOf("m"))
    }

    @Test
    fun `fixer le nombre de tomes d'une serie sans lecture ne change pas le statut`() = runTest {
        val (books, _, useCase) = fixtures(manga(ReadStatus.A_LIRE, volumeCount = null))

        useCase.setVolumeCount("m", 10)

        assertEquals(ReadStatus.A_LIRE, books.statusOf("m"))
    }
}
