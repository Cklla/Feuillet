package fr.cklla.feuillet.domain.synopsis

// Un mot de trois minuscules ou plus, collé à un mot qui commence par une majuscule suivie d'au
// moins deux minuscules : « SandersonToute ». Trois minuscules évitent de couper « McDonald » ou « YouTube ».
private val GLUED_PARAGRAPHS = Regex("(?<=\\p{Ll}{3})(?=\\p{Lu}\\p{Ll}{2})")

/**
 * Rétablit les coupures de paragraphe que le catalogue de la BnF a perdues. Une notice recopie parfois
 * la 4e de couverture d'un éditeur (citation, signature, paragraphe) sans aucun séparateur : le texte
 * arrive alors « … Brandon SandersonToute l'économie … ». Chaque jonction de ce genre devient un saut
 * de paragraphe. À réserver au résumé d'éditeur : un texte déjà bien formé, lui, n'en a pas besoin.
 */
fun splitGluedParagraphs(text: String): String = GLUED_PARAGRAPHS.replace(text, "\n\n")

/** Paragraphes d'un texte, séparés par des lignes vides ; un simple retour à la ligne reste dans son paragraphe. */
fun paragraphsOf(text: String): List<String> =
    text.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
