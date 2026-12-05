package fr.cklla.feuillet.domain.repository

/** Source d'où la fonction de traduction relit elle-même le synopsis anglais. */
enum class TranslationSource { MANGABAKA, GOOGLE_BOOKS }

sealed interface TranslationResult {
    /**
     * Synopsis français, déjà borné et sans HTML. [automatic] est faux quand la source était déjà en
     * français et que rien n'a été traduit.
     */
    data class Translated(val text: String, val automatic: Boolean = true) : TranslationResult

    /** La source n'a pas de synopsis : réponse définitive. */
    data object NoSynopsis : TranslationResult
}

/**
 * Demande la traduction française du synopsis d'un livre. L'application n'envoie qu'une source et un
 * identifiant, jamais de texte. Toute panne (réseau, quota, erreur du serveur, réponse inattendue)
 * lève une exception : elle ne doit rien enregistrer.
 */
interface SynopsisTranslator {
    suspend fun translate(source: TranslationSource, id: String): TranslationResult
}
