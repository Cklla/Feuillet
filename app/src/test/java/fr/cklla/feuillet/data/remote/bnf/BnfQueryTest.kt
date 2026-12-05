package fr.cklla.feuillet.data.remote.bnf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BnfQueryTest {

    @Test
    fun `la recherche par titre filtre sur les textes imprimes en francais`() {
        assertEquals(
            """bib.title all "La Ligne Verte" and bib.doctype all "a" and bib.language all "fre"""",
            BnfQuery.byTitle("La Ligne Verte"),
        )
    }

    @Test
    fun `les guillemets et barres obliques de la saisie ne sortent pas de la chaine`() {
        val query = BnfQuery.byTitle("""Le "Loup" \ chante""")!!
        assertTrue(query.startsWith("""bib.title all "Le Loup chante" and"""))
        // Un seul couple de guillemets pour le titre, plus ceux des filtres.
        assertEquals(6, query.count { it == '"' })
    }

    @Test
    fun `une saisie trop courte ou vide ne lance aucune requete`() {
        assertNull(BnfQuery.byTitle(""))
        assertNull(BnfQuery.byTitle("  a "))
        assertNull(BnfQuery.anywhere("\" \""))
    }

    @Test
    fun `un ISBN saisi avec des tirets devient une recherche par ISBN`() {
        assertEquals("""bib.isbn adj "9782811649937"""", BnfQuery.byTitle("978-2-8116-4993-7"))
        assertEquals("""bib.isbn adj "207036002X"""", BnfQuery.anywhere("2 07 036002 x"))
    }

    @Test
    fun `un titre composé de chiffres n'est pas pris pour un ISBN`() {
        assertEquals(
            """bib.title all "1984" and bib.doctype all "a" and bib.language all "fre"""",
            BnfQuery.byTitle("1984"),
        )
    }

    @Test
    fun `la requete de secours cherche dans tout le catalogue`() {
        assertEquals(
            """bib.anywhere all "Shining Stephen King" and bib.doctype all "a" and bib.language all "fre"""",
            BnfQuery.anywhere("Shining   Stephen King"),
        )
    }

    @Test
    fun `la saisie est bornee`() {
        val query = BnfQuery.byTitle("a".repeat(500))!!
        assertTrue(query.length < 300)
    }
}
