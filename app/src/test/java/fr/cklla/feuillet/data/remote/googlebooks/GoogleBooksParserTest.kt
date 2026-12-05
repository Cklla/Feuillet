package fr.cklla.feuillet.data.remote.googlebooks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class GoogleBooksParserTest {

    @Test
    fun `un livre complet est lu tel que la fonction l'envoie`() {
        val hits = GoogleBooksParser.parse(
            """{"items":[{"id":"abc_DEF-123","title":"La Ligne verte","authors":["Stephen King"],"publisher":"Librio","year":2010,
                "isbn13":"9782290016374","coverUrl":"https://books.google.com/books/content?id=abc_DEF-123&zoom=1"}]}""",
        )
        assertEquals(
            GoogleBookHit("abc_DEF-123", "La Ligne verte", listOf("Stephen King"), "Librio", 2010, "9782290016374", "https://books.google.com/books/content?id=abc_DEF-123&zoom=1"),
            hits.single(),
        )
    }

    @Test
    fun `les valeurs hors bornes sont ecartees sans perdre le livre`() {
        val hit = GoogleBooksParser.parse(
            """{"items":[{"id":"a1","title":"<b>Titre</b>","year":99999,"isbn13":"123","coverUrl":"http://books.google.com/c.jpg","authors":["", "Auteur"]}]}""",
        ).single()
        assertEquals("Titre", hit.title)
        assertNull(hit.year)
        assertNull(hit.isbn13)
        assertNull(hit.coverUrl)
        assertEquals(listOf("Auteur"), hit.authors)
    }

    @Test
    fun `un livre mal forme est ignore, les autres restent`() {
        val ids = GoogleBooksParser.parse(
            """{"items":["texte",{"id":"id invalide","title":"X"},{"id":"ok1","title":"   "},{"id":7,"title":"Y"},{"id":"ok2","title":"Bon"}]}""",
        ).map { it.id }
        assertEquals(listOf("ok2"), ids)
    }

    @Test
    fun `une reponse vide ou sans liste est une erreur de lecture, pas une liste vide`() {
        assertEquals(0, GoogleBooksParser.parse("""{"items":[]}""").size)
        for (body in listOf("""{"error":"x"}""", "<html>", "")) {
            try {
                GoogleBooksParser.parse(body)
                fail("attendu : GoogleBooksParseException pour « $body »")
            } catch (_: GoogleBooksParseException) {
            }
        }
    }
}
