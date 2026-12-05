package fr.cklla.feuillet.data.remote.bnf

import fr.cklla.feuillet.data.remote.bytesLimited

/**
 * Recherche dans le Catalogue général de la BnF. Le titre seul est essayé d'abord ; quand il ne donne
 * rien, la même saisie est cherchée dans tout le catalogue (elle peut mêler titre et auteur).
 */
class BnfCatalog(private val api: BnfApi) {

    suspend fun search(input: String): BnfPage {
        val byTitle = BnfQuery.byTitle(input) ?: return BnfPage(0, emptyList())
        val first = fetch(byTitle)
        if (first.records.isNotEmpty()) return first
        val anywhere = BnfQuery.anywhere(input)
        return if (anywhere != null && anywhere != byTitle) fetch(anywhere) else first
    }

    private suspend fun fetch(query: String): BnfPage =
        api.search(query, MAX_RECORDS).use { BnfUnimarcParser.parse(it.bytesLimited(MAX_BODY_BYTES).inputStream()) }

    private companion object {
        const val MAX_RECORDS = 30
        const val MAX_BODY_BYTES = 3L * 1024 * 1024
    }
}
