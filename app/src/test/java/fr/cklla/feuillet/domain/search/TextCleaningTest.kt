package fr.cklla.feuillet.domain.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextCleaningTest {

    @Test
    fun `les balises sont retirees et les sauts de ligne gardes`() {
        assertEquals("Il était *une fois*\nune ville", cleanSourceText("Il était <i>*une fois*</i><br>une ville"))
        assertEquals("Un\n\nDeux", cleanSourceText("<p>Un</p><p>Deux</p>"))
    }

    @Test
    fun `les entites sont decodees sans double decodage`() {
        assertEquals("Tom & Jerry <3 \"ok\" 'ok'", cleanSourceText("Tom &amp; Jerry &lt;3 &quot;ok&quot; &#39;ok&#39;"))
        assertEquals("&lt;script&gt;", cleanSourceText("&amp;lt;script&amp;gt;"))
        assertEquals("é", cleanSourceText("&#233;"))
    }

    @Test
    fun `une balise ne survit pas a l'entite qui l'imite`() {
        // Le texte affiché est brut : un « <b> » issu d'une entité reste du texte, il n'est pas interprété ensuite.
        assertEquals("<b>gras</b>", cleanSourceText("&lt;b&gt;gras&lt;/b&gt;"))
    }

    @Test
    fun `les marques de non-tri de la BnF et les espaces multiples disparaissent`() {
        assertEquals("La Ligne verte", cleanSourceText("\u0098La\u009C   Ligne verte  "))
    }

    @Test
    fun `un texte vide ou sans contenu donne null`() {
        assertNull(cleanSourceText(null))
        assertNull(cleanSourceText("  <br> <i></i> "))
    }

    @Test
    fun `les titres se comparent sans accent, casse, ponctuation ni article`() {
        assertEquals(normalizeTitle("La Ligne verte"), normalizeTitle("ligne verte"))
        assertEquals(normalizeTitle("Nausicaä de la vallée du vent"), normalizeTitle("NAUSICAA DE LA VALLEE DU VENT"))
        assertEquals("gunnm", normalizeTitle("GUNNM"))
        assertEquals("histoire sans fin", normalizeTitle("L'Histoire sans Fin"))
    }

    @Test
    fun `un titre qui n'est qu'un article est conserve`() {
        assertEquals("la", normalizeTitle("La"))
    }
}
