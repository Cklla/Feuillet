package fr.cklla.feuillet.data.remote.googlebooks

/**
 * Un livre trouvé par Google Books, tel que la fonction `feuillet-google-books` le renvoie : jamais de
 * description (les conditions des API Google interdisent d'en garder une copie).
 */
data class GoogleBookHit(
    val id: String,
    val title: String,
    val authors: List<String>,
    val publisher: String?,
    val year: Int?,
    val isbn13: String?,
    val coverUrl: String?,
)
