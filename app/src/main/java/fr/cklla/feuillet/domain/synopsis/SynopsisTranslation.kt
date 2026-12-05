package fr.cklla.feuillet.domain.synopsis

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.model.SynopsisSource
import fr.cklla.feuillet.domain.repository.BookRepository
import fr.cklla.feuillet.domain.repository.SynopsisTranslator
import fr.cklla.feuillet.domain.repository.TranslationResult
import fr.cklla.feuillet.domain.repository.TranslationSource
import fr.cklla.feuillet.domain.util.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Ce que la traduction attend : la source à interroger et l'identifiant du livre chez elle. */
data class TranslationTarget(val source: TranslationSource, val id: String)

/**
 * Où relire le synopsis anglais d'un livre qui n'a pas de résumé français : MangaBaka pour un manga,
 * Google Books pour un roman. `null` quand il n'y a rien à demander : un résumé existe déjà, la source
 * a déjà répondu qu'elle n'en a pas (réponse définitive), ou le livre n'a pas d'identifiant chez la source.
 */
fun translationTargetFor(book: Book): TranslationTarget? {
    if (book.synopsis != null || book.synopsisSource == SynopsisSource.AUCUN) return null
    return when (book.kind) {
        BookKind.MANGA -> book.mangabakaId?.let { TranslationTarget(TranslationSource.MANGABAKA, it.toString()) }
        BookKind.ROMAN -> book.googleBooksId?.let { TranslationTarget(TranslationSource.GOOGLE_BOOKS, it) }
    }
}

/** Issue d'une demande de traduction. */
sealed interface SynopsisOutcome {
    /** Rien à demander (voir [translationTargetFor]) ou livre disparu. */
    data object NotApplicable : SynopsisOutcome

    /** Traduction enregistrée dans le livre : l'écran la lit comme n'importe quel résumé. */
    data object Stored : SynopsisOutcome

    /**
     * Traduction à afficher sans l'enregistrer (Google Books, ou enregistrement impossible).
     * [translated] est faux quand la source était déjà en français : pas de mention « Traduit automatiquement ».
     */
    data class Shown(val text: String, val translated: Boolean = true) : SynopsisOutcome

    /** La source n'a pas de synopsis. */
    data object NoSynopsis : SynopsisOutcome

    /** Panne : rien n'a été enregistré, le déroulé suivant réessaiera. */
    data object Unavailable : SynopsisOutcome
}

/**
 * Traduit à la demande le synopsis d'un livre. Les règles d'écriture :
 * - MangaBaka : la traduction est enregistrée (`TRADUIT`, date de récupération) et plus jamais
 *   redemandée ; « pas de synopsis » l'est aussi (`AUCUN`), parce que la réponse est définitive ;
 * - Google Books : jamais écrit en base (ses conditions interdisent les copies permanentes), ni le texte
 *   ni l'absence de texte ;
 * - une panne n'enregistre rien.
 */
class TranslateSynopsisUseCase @Inject constructor(
    private val books: BookRepository,
    private val translator: SynopsisTranslator,
    private val time: TimeSource,
) {
    suspend operator fun invoke(bookId: String): SynopsisOutcome {
        // Relu au moment de la demande : l'écran a pu garder une copie périmée du livre.
        val book = books.observeBookById(bookId).first() ?: return SynopsisOutcome.NotApplicable
        val target = translationTargetFor(book) ?: return SynopsisOutcome.NotApplicable
        val result = try {
            translator.translate(target.source, target.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return SynopsisOutcome.Unavailable
        }
        val persist = target.source == TranslationSource.MANGABAKA
        return when (result) {
            is TranslationResult.Translated ->
                if (persist && save(book.id, result.text, SynopsisSource.TRADUIT)) {
                    SynopsisOutcome.Stored
                } else {
                    SynopsisOutcome.Shown(result.text, translated = result.automatic)
                }
            TranslationResult.NoSynopsis -> {
                if (persist) save(book.id, null, SynopsisSource.AUCUN)
                SynopsisOutcome.NoSynopsis
            }
        }
    }

    // Écriture du seul synopsis, après la traduction : le livre lu avant l'appel (qui peut durer une
    // demi-minute) ne sert plus à rien, et le réécrire effacerait ce que l'utilisateur a modifié entre-temps.
    private suspend fun save(bookId: String, synopsis: String?, source: SynopsisSource): Boolean =
        books.updateSynopsis(bookId, synopsis, source, time.nowMillis()) is Resource.Success
}
