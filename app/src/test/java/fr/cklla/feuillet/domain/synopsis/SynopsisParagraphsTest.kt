package fr.cklla.feuillet.domain.synopsis

import org.junit.Assert.assertEquals
import org.junit.Test

class SynopsisParagraphsTest {

    @Test
    fun `un nom suivi sans espace du paragraphe suivant est coupe en deux paragraphes`() {
        val raw = "à quelques coups de théâtre. » Brandon SandersonToute l'économie de l'opulente cité repose sur la magie."
        assertEquals(
            listOf("à quelques coups de théâtre. » Brandon Sanderson", "Toute l'économie de l'opulente cité repose sur la magie."),
            paragraphsOf(splitGluedParagraphs(raw)),
        )
    }

    @Test
    fun `un texte bien forme n'est pas modifie`() {
        val raw = "Sancia Grado est une jeune voleuse. Engagée par une grande famille, elle ignore la suite."
        assertEquals(raw, splitGluedParagraphs(raw))
    }

    @Test
    fun `les noms a majuscule interne courts ne sont pas coupes`() {
        val raw = "Chez McDonald et sur YouTube, l'histoire d'iPhone et de d'Artagnan."
        assertEquals(raw, splitGluedParagraphs(raw))
    }

    @Test
    fun `plusieurs jonctions donnent plusieurs paragraphes`() {
        assertEquals("Premier texteDeuxième".let(::splitGluedParagraphs), "Premier texte\n\nDeuxième")
        assertEquals(3, paragraphsOf(splitGluedParagraphs("une phraseSecond blocTroisième bloc")).size)
    }

    @Test
    fun `les paragraphes sont separes par les lignes vides, un simple retour reste dans le paragraphe`() {
        assertEquals(
            listOf("un\ndeux", "trois"),
            paragraphsOf("un\ndeux\n\n  \n trois \n\n"),
        )
    }

    @Test
    fun `un texte vide ne donne aucun paragraphe`() {
        assertEquals(emptyList<String>(), paragraphsOf("  \n\n "))
    }
}
