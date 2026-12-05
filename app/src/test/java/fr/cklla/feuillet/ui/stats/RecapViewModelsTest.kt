package fr.cklla.feuillet.ui.stats

import androidx.lifecycle.SavedStateHandle
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.util.TimeSource
import fr.cklla.feuillet.testing.FakeBookRepository
import fr.cklla.feuillet.ui.navigation.FeuilletDestinations
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** Lectures fixées dans le fuseau UTC, celui de [timeSource] : l'année lue ne dépend pas de la machine. */
internal fun finishedOn(year: Int): Long =
    ZonedDateTime.of(year, 6, 15, 12, 30, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()

internal val utcTimeSource = object : TimeSource {
    override fun nowMillis() = finishedOn(2026)
    override val zone: ZoneId = ZoneOffset.UTC
}

@OptIn(ExperimentalCoroutinesApi::class)
class RecapViewModelsTest {

    private val dispatcher = StandardTestDispatcher()
    private val library = MutableStateFlow(
        listOf(
            Book(id = "roman-26", title = "Dune", kind = BookKind.ROMAN, status = ReadStatus.LU, finishedAt = finishedOn(2026)),
            Book(id = "manga-26", title = "Vagabond", kind = BookKind.MANGA, status = ReadStatus.LU, finishedAt = finishedOn(2026)),
            Book(id = "manga-25", title = "Monster", kind = BookKind.MANGA, status = ReadStatus.LU, finishedAt = finishedOn(2025)),
            Book(id = "a-lire", title = "Akira", kind = BookKind.MANGA, status = ReadStatus.A_LIRE),
            Book(id = "abandonne", title = "Ulysse", kind = BookKind.ROMAN, status = ReadStatus.ABANDONNE, finishedAt = finishedOn(2026)),
        ),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun handle(year: Int, kind: String? = null) = SavedStateHandle(
        buildMap {
            put(FeuilletDestinations.RECAP_ARG_YEAR, year)
            if (kind != null) put(FeuilletDestinations.RECAP_ARG_KIND, kind)
        },
    )

    @Test
    fun `le recap calcule les stats de l'annee ciblee en direct`() = runTest(dispatcher) {
        val viewModel = RecapViewModel(handle(2026), FakeBookRepository(library), utcTimeSource)
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        assertEquals(2026, viewModel.year)
        assertEquals(2, viewModel.uiState.value.readCount)
        assertEquals(mapOf(BookKind.ROMAN to 1, BookKind.MANGA to 1), viewModel.uiState.value.countsByKind)

        library.value += Book(id = "roman-2", title = "Germinal", kind = BookKind.ROMAN, status = ReadStatus.LU, finishedAt = finishedOn(2026))
        advanceUntilIdle()
        assertEquals(3, viewModel.uiState.value.readCount)
    }

    @Test
    fun `la liste du recap sans type contient tous les livres lus de l'annee`() = runTest(dispatcher) {
        val viewModel = RecapBooksViewModel(handle(2026, FeuilletDestinations.RECAP_KIND_ALL), FakeBookRepository(library), utcTimeSource)
        backgroundScope.launch { viewModel.books.collect {} }
        advanceUntilIdle()

        assertNull(viewModel.kind)
        assertEquals(setOf("roman-26", "manga-26"), viewModel.books.value.map { it.id }.toSet())
    }

    @Test
    fun `la liste du recap par type ne contient que ce type pour l'annee`() = runTest(dispatcher) {
        val viewModel = RecapBooksViewModel(handle(2026, BookKind.MANGA.name), FakeBookRepository(library), utcTimeSource)
        backgroundScope.launch { viewModel.books.collect {} }
        advanceUntilIdle()

        assertEquals(BookKind.MANGA, viewModel.kind)
        assertEquals(listOf("manga-26"), viewModel.books.value.map { it.id })
    }

    @Test
    fun `parseRecapKind ignore toute valeur inconnue`() {
        assertEquals(BookKind.MANGA, parseRecapKind("MANGA"))
        assertNull(parseRecapKind("TOUS"))
        assertNull(parseRecapKind("n'importe quoi"))
        assertNull(parseRecapKind(null))
    }
}
