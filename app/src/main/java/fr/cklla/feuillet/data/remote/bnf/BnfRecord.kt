package fr.cklla.feuillet.data.remote.bnf

/**
 * Une notice bibliographique de la BnF, réduite à ce que l'application utilise. Toutes les valeurs
 * sont déjà nettoyées (texte brut, sans balise).
 *
 * @param ark identifiant stable de la notice (`ark:/12148/cb…`).
 * @param title titre de l'ouvrage (zone 200 `$a`), sans le numéro de tome.
 * @param partNumber rang du tome (zone 200 `$h`).
 * @param seriesTitle titre de la série ou de la saga (zone 461 `$t`) ; la zone 225 n'est pas lue : elle
 *   porte la collection de l'éditeur (« Shônen », « Folio »…), pas une saga.
 * @param seriesNumber rang du tome dans la série (zone 461 `$v`).
 * @param synopsis résumé français de l'éditeur (zone 330).
 * @param hasImages vrai quand la notice déclare du contenu en image fixe (zone 181) : bande dessinée,
 *   manga, mais aussi roman illustré, donc simple indice.
 * @param recordDate date de la notice (zone 801 `$c`, `AAAAMMJJ`).
 */
data class BnfRecord(
    val ark: String,
    val title: String,
    val partNumber: Int?,
    val seriesTitle: String?,
    val seriesNumber: Int?,
    val authors: List<String>,
    val publisher: String?,
    val year: Int?,
    val isbn13: String?,
    val synopsis: String?,
    val hasImages: Boolean,
    val recordDate: String?,
)

/** Une page de résultats : [total] est le nombre de notices du catalogue pour la requête, pas celui de [records]. */
data class BnfPage(val total: Int, val records: List<BnfRecord>)
