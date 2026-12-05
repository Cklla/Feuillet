package fr.cklla.feuillet.testing

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.domain.model.SynopsisSource
import fr.cklla.feuillet.domain.repository.BookRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * Dépôt en mémoire pour les tests de ViewModels : la collection est un flux modifiable, et chaque
 * écriture ciblée est enregistrée dans [calls] (nom et arguments) avant de modifier le livre concerné.
 * Les règles de date de fin et de bornes sont celles du vrai dépôt, testées dans ses propres tests ;
 * ici seule la valeur écrite compte.
 */
class FakeBookRepository(
    val library: MutableStateFlow<List<Book>> = MutableStateFlow(emptyList()),
    val sagas: MutableStateFlow<List<Saga>> = MutableStateFlow(emptyList()),
) : BookRepository {

    val calls = mutableListOf<String>()
    var failWrites = false

    private fun change(id: String, call: String, transform: (Book) -> Book): Resource<Unit> {
        calls += call
        if (failWrites) return Resource.Error("échec")
        library.value = library.value.map { if (it.id == id) transform(it) else it }
        return Resource.Success(Unit)
    }

    override fun observeBooks(): Flow<List<Book>> = library
    override fun observeBookById(id: String): Flow<Book?> = library.map { books -> books.find { it.id == id } }
    override fun observeSagas(): Flow<List<Saga>> = sagas
    override fun observeSagaById(id: String): Flow<Saga?> = sagas.map { list -> list.find { it.id == id } }

    override suspend fun addBook(book: Book): Resource<String> = error("inutilisé")
    override suspend fun addBookInSaga(book: Book, sagaTitle: String): Resource<String> = error("inutilisé")
    override suspend fun updateBook(book: Book): Resource<Unit> = error("les écrans passent par les écritures ciblées")

    override suspend fun setStatus(id: String, status: ReadStatus): Resource<Unit> =
        change(id, "setStatus($id, $status)") { it.copy(status = status) }

    override suspend fun setFinishedYear(id: String, year: Int): Resource<Unit> =
        change(id, "setFinishedYear($id, $year)") { it }

    override suspend fun setRating(id: String, rating: Int?): Resource<Unit> =
        change(id, "setRating($id, $rating)") { it.copy(rating = rating) }

    override suspend fun setNotes(id: String, notes: String): Resource<Unit> =
        change(id, "setNotes($id, $notes)") { it.copy(notes = notes) }

    override suspend fun setOwnsPaper(id: String, owns: Boolean): Resource<Unit> =
        change(id, "setOwnsPaper($id, $owns)") { it.copy(ownsPaper = owns) }

    override suspend fun setOwnsDigital(id: String, owns: Boolean): Resource<Unit> =
        change(id, "setOwnsDigital($id, $owns)") { it.copy(ownsDigital = owns) }

    override suspend fun setVolumeCount(id: String, count: Int?): Resource<Unit> =
        change(id, "setVolumeCount($id, $count)") { it.copy(volumeCount = count) }

    override suspend fun setCover(id: String, coverUrl: String, googleBooksId: String?): Resource<Unit> =
        change(id, "setCover($id, $coverUrl, $googleBooksId)") {
            if (it.coverUrl != null) it else it.copy(coverUrl = coverUrl, googleBooksId = it.googleBooksId ?: googleBooksId)
        }

    override suspend fun updateSynopsis(id: String, synopsis: String?, source: SynopsisSource, fetchedAt: Long): Resource<Unit> =
        change(id, "updateSynopsis($id, $source)") { it.copy(synopsis = synopsis, synopsisSource = source, synopsisFetchedAt = fetchedAt) }

    override suspend fun deleteBook(id: String): Resource<Unit> {
        calls += "deleteBook($id)"
        if (failWrites) return Resource.Error("échec")
        library.value = library.value.filterNot { it.id == id }
        return Resource.Success(Unit)
    }

    override suspend fun addSaga(saga: Saga): Resource<String> = error("inutilisé")
    override suspend fun updateSaga(saga: Saga): Resource<Unit> = error("inutilisé")
    override suspend fun deleteSaga(id: String): Resource<Unit> = error("inutilisé")
}
