package fr.cklla.feuillet.ui.synopsis

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.SynopsisSource
import fr.cklla.feuillet.domain.synopsis.SynopsisOutcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SynopsisControllerTest {

    private val scope = TestScope(StandardTestDispatcher())
    private val calls = mutableListOf<String>()
    private var answer = CompletableDeferred<SynopsisOutcome>()
    private val controller = SynopsisController(scope) { id ->
        calls += id
        answer.await()
    }

    private val roman = Book(id = "r1", kind = BookKind.ROMAN, title = "La Ligne verte", status = ReadStatus.A_LIRE, googleBooksId = "abc")

    @Test
    fun `ouvrir la fiche ne demande rien, le resume est replie par defaut`() {
        scope.runCurrent()
        assertFalse(controller.state.value.expanded)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun `le deroule demande une traduction et le texte non enregistre s'affiche`() {
        controller.onToggle(roman)
        assertTrue(controller.state.value.loading)
        scope.runCurrent()
        assertEquals(listOf("r1"), calls)
        answer.complete(SynopsisOutcome.Shown("Un roman."))
        scope.runCurrent()
        val state = controller.state.value
        assertEquals(SynopsisUiState(expanded = true, loading = false, translatedText = "Un roman."), state)
        assertEquals(SynopsisContent.Transient("Un roman.", translated = true), synopsisContent(roman, state))
    }

    @Test
    fun `replier puis redeplier relit un texte Google Books, une seule demande par deroule`() {
        controller.onToggle(roman)
        scope.runCurrent()
        answer.complete(SynopsisOutcome.Shown("Un roman."))
        scope.runCurrent()
        controller.onToggle(roman)
        assertNull(controller.state.value.translatedText)
        assertEquals(1, calls.size)
        answer = CompletableDeferred(SynopsisOutcome.Shown("Un roman."))
        controller.onToggle(roman)
        scope.runCurrent()
        assertEquals(2, calls.size)
    }

    @Test
    fun `une demande en cours n'est pas doublee par un repli et un nouveau deroule`() {
        controller.onToggle(roman)
        scope.runCurrent()
        controller.onToggle(roman)
        controller.onToggle(roman)
        scope.runCurrent()
        assertEquals(1, calls.size)
        answer.complete(SynopsisOutcome.Shown("Un roman."))
        scope.runCurrent()
        assertEquals("Un roman.", controller.state.value.translatedText)
    }

    @Test
    fun `une panne est signalee et le deroule suivant reessaie`() {
        controller.onToggle(roman)
        scope.runCurrent()
        answer.complete(SynopsisOutcome.Unavailable)
        scope.runCurrent()
        assertEquals(SynopsisContent.Failed, synopsisContent(roman, controller.state.value))
        controller.onToggle(roman)
        answer = CompletableDeferred(SynopsisOutcome.Shown("Un roman."))
        controller.onToggle(roman)
        scope.runCurrent()
        assertEquals(2, calls.size)
        assertFalse(controller.state.value.failed)
    }

    @Test
    fun `un livre sans resume ni source n'appelle rien`() {
        val sans = roman.copy(googleBooksId = null)
        controller.onToggle(sans)
        scope.runCurrent()
        assertTrue(calls.isEmpty())
        assertEquals(SynopsisContent.None, synopsisContent(sans, controller.state.value))
    }

    @Test
    fun `un resume enregistre ne declenche rien et indique s'il est traduit`() {
        val traduit = roman.copy(synopsis = "Traduit.", synopsisSource = SynopsisSource.TRADUIT)
        controller.onToggle(traduit)
        scope.runCurrent()
        assertTrue(calls.isEmpty())
        assertEquals(SynopsisContent.Stored("Traduit.", translated = true), synopsisContent(traduit, controller.state.value))
        val editeur = roman.copy(synopsis = "Éditeur.", synopsisSource = SynopsisSource.EDITEUR)
        assertEquals(SynopsisContent.Stored("Éditeur.", translated = false), synopsisContent(editeur, controller.state.value))
    }

    @Test
    fun `un resume Google Books deja francais s'affiche sans mention de traduction`() {
        controller.onToggle(roman)
        scope.runCurrent()
        answer.complete(SynopsisOutcome.Shown("Un roman.", translated = false))
        scope.runCurrent()
        assertEquals(SynopsisContent.Transient("Un roman.", translated = false), synopsisContent(roman, controller.state.value))
    }

    @Test
    fun `une reponse arrivee apres le repli est ecartee`() {
        controller.onToggle(roman)
        scope.runCurrent()
        controller.onToggle(roman)
        answer.complete(SynopsisOutcome.Shown("Un roman."))
        scope.runCurrent()
        assertNull(controller.state.value.translatedText)
        assertFalse(controller.state.value.loading)
    }
}
