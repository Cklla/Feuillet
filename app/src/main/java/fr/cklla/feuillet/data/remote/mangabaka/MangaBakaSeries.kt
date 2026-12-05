package fr.cklla.feuillet.data.remote.mangabaka

/**
 * Une série de manga de MangaBaka, réduite à ce que l'application utilise.
 *
 * @param titles tous les titres connus de la série, toutes langues et variantes confondues : ils
 *   servent à reconnaître la même série dans une notice de la BnF, pas à l'affichage.
 * @param frenchTitle titre français quand MangaBaka le renseigne (ce n'est pas toujours le cas).
 * @param displayTitle titre à afficher à défaut de titre français : le titre anglais, sinon le premier connu.
 * @param finalVolume nombre de tomes de l'édition **japonaise** (absent tant que la série est en cours).
 * @param frenchPublisher éditeur de l'édition française, s'il est connu.
 */
data class MangaBakaSeries(
    val id: Long,
    val titles: List<String>,
    val frenchTitle: String?,
    val displayTitle: String,
    val originalTitle: String?,
    val authors: List<String>,
    val coverUrl: String?,
    val status: String?,
    val finalVolume: Int?,
    val frenchPublisher: String?,
    val startYear: Int?,
)
