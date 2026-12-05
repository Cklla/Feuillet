package fr.cklla.feuillet.domain.model

/**
 * Origine du synopsis enregistré. Les noms sont ceux stockés côté serveur (colonne
 * `synopsis_source`) : [EDITEUR] pour le résumé français d'une notice de la BnF, [TRADUIT] pour un
 * synopsis anglais traduit, [AUCUN] quand la source consultée n'en a pas (réponse définitive, à ne
 * plus redemander).
 */
enum class SynopsisSource {
    EDITEUR,
    TRADUIT,
    AUCUN,
}

/**
 * Un livre suivi : un roman (une entrée par tome) ou une série de manga (une seule entrée, dont les
 * tomes lus vivent à part). C'est le modèle manipulé par l'UI et les ViewModels ; il ne dépend ni de
 * Room ni du serveur ni des API de recherche.
 *
 * @param id UUID généré à la création, chaîne vide tant que le livre n'est pas persisté. Sert aussi
 *   d'identifiant de la ligne côté serveur.
 * @param title titre français.
 * @param isbn13 13 chiffres ; pour un manga, celui du tome 1 français.
 * @param synopsis résumé affiché, `null` s'il n'y en a pas (ou pas encore). Jamais de texte venant
 *   de Google Books : les conditions de ses API interdisent d'en garder une copie.
 * @param synopsisFetchedAt date de récupération du synopsis (epoch ms), exigée par la Licence
 *   ouverte de la BnF.
 * @param ownsPaper format possédé : papier. Indépendant de [ownsDigital] (aucun, l'un, l'autre ou les deux).
 * @param rating note personnelle de 1 à 5, ou `null`.
 * @param notes notes libres, chaîne vide s'il n'y en a pas (la colonne serveur est nullable).
 * @param finishedAt fin de lecture ou abandon (epoch ms), `null` tant que le livre n'est ni [ReadStatus.LU]
 *   ni [ReadStatus.ABANDONNE].
 * @param sagaId saga d'un roman ; `null` pour un manga ou un roman isolé.
 * @param sagaPosition rang du tome dans la saga ; sans signification si [sagaId] est `null`.
 * @param volumeCount nombre de tomes parus d'une série de manga (`null` tant qu'il est inconnu).
 */
data class Book(
    val id: String = "",
    val kind: BookKind,
    val title: String,
    val originalTitle: String? = null,
    val authors: List<String> = emptyList(),
    val publisher: String? = null,
    val isbn13: String? = null,
    val coverUrl: String? = null,
    val synopsis: String? = null,
    val synopsisSource: SynopsisSource? = null,
    val synopsisFetchedAt: Long? = null,
    val ownsPaper: Boolean = false,
    val ownsDigital: Boolean = false,
    val status: ReadStatus,
    val rating: Int? = null,
    val notes: String = "",
    val finishedAt: Long? = null,
    val sagaId: String? = null,
    val sagaPosition: Int? = null,
    val volumeCount: Int? = null,
    val mangabakaId: Long? = null,
    val googleBooksId: String? = null,
    val bnfArk: String? = null,
)

/** Une saga de romans (ex. Harry Potter) : sa propre fiche, ses tomes sont des [Book]. */
data class Saga(
    val id: String = "",
    val title: String,
    val synopsis: String? = null,
    val synopsisSource: SynopsisSource? = null,
    val synopsisFetchedAt: Long? = null,
    val coverUrl: String? = null,
    val bnfArk: String? = null,
)
