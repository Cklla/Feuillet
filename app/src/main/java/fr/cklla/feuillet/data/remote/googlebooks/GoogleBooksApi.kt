package fr.cklla.feuillet.data.remote.googlebooks

/** Google Books, joint uniquement par la fonction `feuillet-google-books` (la clé de l'API n'est jamais dans l'application). */
interface GoogleBooksApi {
    suspend fun search(query: String): List<GoogleBookHit>
    suspend fun byIsbn(isbn13: String): List<GoogleBookHit>
}
