package fr.cklla.feuillet.domain.search

import java.text.Normalizer

private val BR_REGEX = Regex("(?i)<br\\s*/?>")
private val PARAGRAPH_END_REGEX = Regex("(?i)</p\\s*>")
private val TAG_REGEX = Regex("<[^>]*>")
private val NUMERIC_ENTITY_REGEX = Regex("&#(x[0-9a-fA-F]+|[0-9]+);")
private val CONTROL_REGEX = Regex("[\\u0080-\\u009F\\u200B-\\u200D\\uFEFF]")
private val BLANK_LINES_REGEX = Regex("\\n{3,}")
private val COMBINING_MARKS_REGEX = Regex("\\p{Mn}+")
private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}]+")

private val NAMED_ENTITIES = mapOf(
    "&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&apos;" to "'", "&#39;" to "'", "&nbsp;" to " ",
)

/**
 * Texte brut d'un champ venu d'une source : balises retirées (les synopsis contiennent des `<br>` et
 * des `<i>`), entités décodées, caractères de contrôle écartés (la BnF y glisse des marques de non-tri),
 * espaces et lignes vides ramenés à l'essentiel. Le résultat est affiché tel quel, jamais interprété.
 * Retourne `null` si rien n'en reste.
 */
fun cleanSourceText(raw: String?): String? {
    if (raw == null) return null
    var text = raw.replace(BR_REGEX, "\n").replace(PARAGRAPH_END_REGEX, "\n\n").replace(TAG_REGEX, "")
    text = NUMERIC_ENTITY_REGEX.replace(text) { match ->
        val value = match.groupValues[1]
        val code = if (value.startsWith("x") || value.startsWith("X")) value.drop(1).toIntOrNull(16) else value.toIntOrNull()
        if (code != null && Character.isValidCodePoint(code) && code > 0) String(Character.toChars(code)) else ""
    }
    // `&amp;` en dernier : décoder d'abord le « & » ferait lire `&amp;lt;` comme un `<`.
    for ((entity, replacement) in NAMED_ENTITIES) if (entity != "&amp;") text = text.replace(entity, replacement)
    text = text.replace("&amp;", "&")
    text = CONTROL_REGEX.replace(text, "")
    text = text.lines().joinToString("\n") { it.replace(Regex("[ \\t\\u00A0]+"), " ").trim() }
    text = BLANK_LINES_REGEX.replace(text, "\n\n").trim()
    return text.takeIf { it.isNotEmpty() }
}

private val LEADING_ARTICLES = setOf("le", "la", "les", "l", "un", "une", "des", "the", "a", "an")

/**
 * Forme comparable d'un titre : sans accents ni casse ni ponctuation, sans article en tête. Sert à
 * reconnaître qu'une notice de la BnF et une fiche MangaBaka parlent de la même série
 * (« La Ligne verte » et « ligne verte », « Nausicaä » et « Nausicaa »).
 */
fun normalizeTitle(title: String): String {
    val folded = Normalizer.normalize(title, Normalizer.Form.NFD).replace(COMBINING_MARKS_REGEX, "").lowercase()
    val words = folded.split(NON_ALNUM_REGEX).filter { it.isNotEmpty() }
    return (if (words.size > 1 && words.first() in LEADING_ARTICLES) words.drop(1) else words).joinToString(" ")
}
