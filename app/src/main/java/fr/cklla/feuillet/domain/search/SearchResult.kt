package fr.cklla.feuillet.domain.search

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.SynopsisSource

/**
 * Un résultat de recherche, avant ajout à la bibliothèque. Il est déjà « résolu » : le titre est le
 * titre français, les identifiants des catalogues consultés sont rassemblés ici pour que la fiche
 * puisse plus tard relire un synopsis à la bonne source.
 *
 * @param key identité stable dans la liste (le même livre garde la même clé d'une recherche à l'autre).
 * @param synopsis résumé **français** seulement (zone 330 de la BnF) ; un synopsis anglais n'est jamais
 *   porté ici, il est relu et traduit à la demande depuis la fiche.
 * @param synopsisFetchedAt date de récupération de [synopsis], exigée par la Licence ouverte de la BnF.
 * @param sagaTitle titre de la saga d'un roman, d'après la notice de la BnF.
 * @param sagaPosition rang du tome dans la saga.
 */
data class SearchResult(
    val key: String,
    val kind: BookKind,
    val title: String,
    val originalTitle: String? = null,
    val authors: List<String> = emptyList(),
    val publisher: String? = null,
    val year: Int? = null,
    val isbn13: String? = null,
    val coverUrl: String? = null,
    val synopsis: String? = null,
    val synopsisFetchedAt: Long? = null,
    val volumeCount: Int? = null,
    val sagaTitle: String? = null,
    val sagaPosition: Int? = null,
    val mangabakaId: Long? = null,
    val googleBooksId: String? = null,
    val bnfArk: String? = null,
) {
    /** Le livre à enregistrer pour ce résultat (statut « À lire » par défaut, sans saga : elle est rattachée à part). */
    fun toBook(status: ReadStatus = ReadStatus.A_LIRE): Book = Book(
        kind = kind,
        title = title,
        originalTitle = originalTitle,
        authors = authors,
        publisher = publisher,
        isbn13 = isbn13,
        coverUrl = coverUrl,
        synopsis = synopsis,
        synopsisSource = if (synopsis != null) SynopsisSource.EDITEUR else null,
        synopsisFetchedAt = if (synopsis != null) synopsisFetchedAt else null,
        status = status,
        volumeCount = if (kind == BookKind.MANGA) volumeCount else null,
        mangabakaId = mangabakaId,
        googleBooksId = googleBooksId,
        bnfArk = bnfArk,
    )
}
