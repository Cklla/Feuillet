package fr.cklla.feuillet.domain.repository

import fr.cklla.feuillet.domain.search.SearchResult


/** Catalogue consulté par une recherche. */
enum class SearchSource { BNF, MANGABAKA, GOOGLE_BOOKS }

/**
 * Réponse à une recherche : les résultats, et les sources qui n'ont pas répondu (réseau, limite de
 * débit, réponse illisible). Une source muette ne vide pas la liste : les autres répondent quand même,
 * et l'écran peut dire ce qui manque.
 */
data class SearchOutcome(
    val results: List<SearchResult>,
    val unavailable: Set<SearchSource> = emptySet(),
)

/** Recherche d'un livre par son titre français, son auteur, son éditeur, son année ou son ISBN. */
interface BookSearchRepository {
    suspend fun search(query: String): SearchOutcome

    /**
     * Complète un roman avec la couverture (et l'identifiant) de Google Books, la BnF n'en fournissant
     * aucune. Une seule requête, par ISBN quand il est connu ; sans réponse, le résultat est rendu tel quel.
     */
    suspend fun withCover(result: SearchResult): SearchResult

    /**
     * Comme [withCover], mais distingue une panne (réseau, quota) d'une absence de couverture : une
     * panne ne doit pas compter comme un essai.
     */
    suspend fun lookupCover(result: SearchResult): CoverLookup
}

/** Issue d'une recherche de couverture. */
sealed interface CoverLookup {
    /** Les catalogues ont répondu ; [result] porte la couverture trouvée, ou aucune. */
    data class Done(val result: SearchResult) : CoverLookup

    /** Aucune réponse exploitable : on pourra réessayer. */
    data object Failed : CoverLookup
}
