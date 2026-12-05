package fr.cklla.feuillet.domain.synopsis

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.domain.model.SynopsisSource
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.domain.repository.SynopsisTranslator
import fr.cklla.feuillet.domain.repository.TranslationResult
import fr.cklla.feuillet.domain.repository.TranslationSource
import fr.cklla.feuillet.domain.util.TimeSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class TranslateSynopsisUseCaseTest {

    private class FakeBooks(var book: Book?, var updateFails: Boolean = false) : BookRepository {
        val updates = mutableListOf<Book>()

        /** Appelé pendant la traduction : simule ce que l'utilisateur fait entre-temps. */
        var meanwhile: (() -> Unit)? = null
        override fun observeBookById(id: String): Flow<Book?> = flowOf(book)
        override suspend fun updateSynopsis(id: String, synopsis: String?, source: SynopsisSource, fetchedAt: Long): Resource<Unit> {
            if (updateFails) return Resource.Error("échec")
            // Comme le vrai dépôt : seul le synopsis change, sur la ligne telle qu'elle est maintenant.
            val current = book!!.copy(synopsis = synopsis, synopsisSource = source, synopsisFetchedAt = fetchedAt)
            updates += current
            book = current
            return Resource.Success(Unit)
        }
        override suspend fun updateBook(book: Book): Resource<Unit> = error("le résumé s'enregistre par updateSynopsis")
        override fun observeBooks(): Flow<List<Book>> = error("inutilisé")
        override fun observeSagas(): Flow<List<Saga>> = error("inutilisé")
        override fun observeSagaById(id: String): Flow<Saga?> = error("inutilisé")
        override suspend fun addBook(book: Book): Resource<String> = error("inutilisé")
        override suspend fun addBookInSaga(book: Book, sagaTitle: String): Resource<String> = error("inutilisé")
        override suspend fun deleteBook(id: String): Resource<Unit> = error("inutilisé")
        override suspend fun addSaga(saga: Saga): Resource<String> = error("inutilisé")
        override suspend fun updateSaga(saga: Saga): Resource<Unit> = error("inutilisé")
        override suspend fun deleteSaga(id: String): Resource<Unit> = error("inutilisé")
        override suspend fun setStatus(id: String, status: ReadStatus): Resource<Unit> = error("inutilisé")
        override suspend fun setFinishedYear(id: String, year: Int): Resource<Unit> = error("inutilisé")
        override suspend fun setRating(id: String, rating: Int?): Resource<Unit> = error("inutilisé")
        override suspend fun setNotes(id: String, notes: String): Resource<Unit> = error("inutilisé")
        override suspend fun setOwnsPaper(id: String, owns: Boolean): Resource<Unit> = error("inutilisé")
        override suspend fun setOwnsDigital(id: String, owns: Boolean): Resource<Unit> = error("inutilisé")
        override suspend fun setVolumeCount(id: String, count: Int?): Resource<Unit> = error("inutilisé")
        override suspend fun setCover(id: String, coverUrl: String, googleBooksId: String?): Resource<Unit> = error("inutilisé")
    }

    private class FakeTranslator(var answer: () -> TranslationResult) : SynopsisTranslator {
        val calls = mutableListOf<Pair<TranslationSource, String>>()
        var onCall: () -> Unit = {}
        override suspend fun translate(source: TranslationSource, id: String): TranslationResult {
            calls += source to id
            onCall()
            return answer()
        }
    }

    private val manga = Book(id = "m1", kind = BookKind.MANGA, title = "Fullmetal Alchemist", status = ReadStatus.A_LIRE, mangabakaId = 8312)
    private val roman = Book(id = "r1", kind = BookKind.ROMAN, title = "La Ligne verte", status = ReadStatus.A_LIRE, googleBooksId = "abc_DEF-123")

    private fun run(book: Book?, translator: FakeTranslator, books: FakeBooks = FakeBooks(book)): Pair<SynopsisOutcome, FakeBooks> =
        runBlocking { UseCase(books, translator).invoke(book?.id ?: "absent") to books }

    private fun UseCase(books: FakeBooks, translator: FakeTranslator) = TranslateSynopsisUseCase(books, translator, TimeSource { 1_700_000_000_000L })

    @Test
    fun `la cible suit le type du livre`() {
        assertEquals(TranslationTarget(TranslationSource.MANGABAKA, "8312"), translationTargetFor(manga))
        assertEquals(TranslationTarget(TranslationSource.GOOGLE_BOOKS, "abc_DEF-123"), translationTargetFor(roman))
        assertNull(translationTargetFor(manga.copy(mangabakaId = null)))
        assertNull(translationTargetFor(roman.copy(googleBooksId = null)))
        // Un manga n'est jamais cherché chez Google Books, ni un roman chez MangaBaka.
        assertNull(translationTargetFor(manga.copy(mangabakaId = null, googleBooksId = "x")))
        assertNull(translationTargetFor(roman.copy(googleBooksId = null, mangabakaId = 1)))
    }

    @Test
    fun `rien n'est demande quand un resume existe ou que la source a deja dit qu'elle n'en a pas`() {
        assertNull(translationTargetFor(manga.copy(synopsis = "Résumé de la BnF.", synopsisSource = SynopsisSource.EDITEUR)))
        assertNull(translationTargetFor(manga.copy(synopsis = "Déjà traduit.", synopsisSource = SynopsisSource.TRADUIT)))
        assertNull(translationTargetFor(manga.copy(synopsisSource = SynopsisSource.AUCUN)))
    }

    @Test
    fun `une traduction MangaBaka est enregistree avec son origine et sa date`() {
        val translator = FakeTranslator { TranslationResult.Translated("Deux frères.") }
        val (outcome, books) = run(manga, translator)
        assertEquals(SynopsisOutcome.Stored, outcome)
        assertEquals(listOf(TranslationSource.MANGABAKA to "8312"), translator.calls)
        val saved = books.updates.single()
        assertEquals("Deux frères.", saved.synopsis)
        assertEquals(SynopsisSource.TRADUIT, saved.synopsisSource)
        assertEquals(1_700_000_000_000L, saved.synopsisFetchedAt)
    }

    @Test
    fun `l'absence de synopsis chez MangaBaka est enregistree comme definitive`() {
        val (outcome, books) = run(manga, FakeTranslator { TranslationResult.NoSynopsis })
        assertEquals(SynopsisOutcome.NoSynopsis, outcome)
        val saved = books.updates.single()
        assertNull(saved.synopsis)
        assertEquals(SynopsisSource.AUCUN, saved.synopsisSource)
        assertTrue(translationTargetFor(saved) == null)
    }

    @Test
    fun `un texte Google Books n'est jamais ecrit, ni l'absence de texte`() {
        val (shown, books) = run(roman, FakeTranslator { TranslationResult.Translated("Un roman.") })
        assertEquals(SynopsisOutcome.Shown("Un roman."), shown)
        assertTrue(books.updates.isEmpty())
        val (none, booksNone) = run(roman, FakeTranslator { TranslationResult.NoSynopsis })
        assertEquals(SynopsisOutcome.NoSynopsis, none)
        assertTrue(booksNone.updates.isEmpty())
    }

    @Test
    fun `une panne n'enregistre rien et ne consomme pas l'essai`() {
        for (failure in listOf<() -> TranslationResult>({ throw IOException("réseau") }, { throw IllegalStateException("502") })) {
            val (outcome, books) = run(manga, FakeTranslator(failure))
            assertEquals(SynopsisOutcome.Unavailable, outcome)
            assertTrue(books.updates.isEmpty())
            assertNull(books.book!!.synopsisSource)
        }
    }

    @Test
    fun `un enregistrement impossible affiche quand meme la traduction`() {
        val books = FakeBooks(manga, updateFails = true)
        val (outcome, _) = run(manga, FakeTranslator { TranslationResult.Translated("Deux frères.") }, books)
        assertEquals(SynopsisOutcome.Shown("Deux frères."), outcome)
    }

    @Test
    fun `livre disparu ou deja resume, aucun appel`() {
        val translator = FakeTranslator { TranslationResult.Translated("x") }
        assertEquals(SynopsisOutcome.NotApplicable, run(null, translator).first)
        val summarized = manga.copy(synopsis = "Déjà là.", synopsisSource = SynopsisSource.EDITEUR)
        assertEquals(SynopsisOutcome.NotApplicable, run(summarized, translator).first)
        assertTrue(translator.calls.isEmpty())
    }

    @Test
    fun `une note donnee pendant la traduction n'est pas remise a l'ancienne valeur`() {
        val books = FakeBooks(manga)
        val translator = FakeTranslator { TranslationResult.Translated("Deux frères.") }
        // Le livre change pendant l'appel, après la lecture initiale.
        translator.onCall = { books.book = books.book!!.copy(rating = 4, status = ReadStatus.EN_COURS, notes = "Super") }
        run(manga, translator, books)
        val saved = books.book!!
        assertEquals(4, saved.rating)
        assertEquals(ReadStatus.EN_COURS, saved.status)
        assertEquals("Super", saved.notes)
        assertEquals("Deux frères.", saved.synopsis)
    }

    @Test
    fun `un resume deja francais n'est pas presente comme traduit`() {
        val translator = FakeTranslator { TranslationResult.Translated("Un résumé français.", automatic = false) }
        val (outcome, _) = run(roman, translator)
        assertEquals(SynopsisOutcome.Shown("Un résumé français.", translated = false), outcome)
    }
}
