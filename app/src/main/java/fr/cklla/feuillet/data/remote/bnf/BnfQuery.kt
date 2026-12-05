package fr.cklla.feuillet.data.remote.bnf

/**
 * Construction des requêtes CQL du Catalogue général de la BnF.
 *
 * Deux filtres sont toujours posés : texte imprimé (sans eux, la BnF remonte aussi DVD, disques et
 * singles du même titre) et langue française (les premières notices d'une saga mêlent sinon éditions
 * anglaises et éditions de club).
 */
object BnfQuery {

    private const val FILTERS = """bib.doctype all "a" and bib.language all "fre""""
    private const val MIN_LENGTH = 2
    private const val MAX_LENGTH = 200

    /** Requête par titre ; `null` si la saisie est trop courte pour chercher. */
    fun byTitle(input: String): String? = clean(input)?.let { text ->
        if (isbnDigits(text) != null) byIsbn(text) else """bib.title all "$text" and $FILTERS"""
    }

    /**
     * Requête de secours quand le titre seul ne donne rien : la saisie peut mêler titre et auteur
     * (« Shining Stephen King »), que seul l'index général retrouve.
     */
    fun anywhere(input: String): String? = clean(input)?.let { text ->
        if (isbnDigits(text) != null) byIsbn(text) else """bib.anywhere all "$text" and $FILTERS"""
    }

    /** Les chiffres d'un ISBN-10 ou ISBN-13 saisi avec ou sans tirets, `null` si la saisie n'en est pas un. */
    fun isbnDigits(input: String): String? {
        val compact = input.trim().replace("-", "").replace(" ", "")
        return compact.takeIf { Regex("^(\\d{13}|\\d{9}[0-9Xx])$").matches(it) }?.uppercase()
    }

    private fun byIsbn(text: String): String = """bib.isbn adj "${isbnDigits(text)}""""

    /** Saisie sans guillemet ni barre oblique inverse (ils fermeraient la chaîne CQL), espaces ramenés à un seul. */
    private fun clean(input: String): String? {
        val text = input.replace("\"", " ").replace("\\", " ").replace(Regex("\\s+"), " ").trim().take(MAX_LENGTH).trim()
        return text.takeIf { it.length >= MIN_LENGTH }
    }
}
