package fr.cklla.feuillet.data.search

import fr.cklla.feuillet.data.remote.bnf.BnfRecord
import fr.cklla.feuillet.data.remote.bnf.BnfUnimarcParser
import fr.cklla.feuillet.data.remote.mangabaka.MangaBakaParser
import fr.cklla.feuillet.data.remote.mangabaka.MangaBakaSeries
import fr.cklla.feuillet.domain.model.BookKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchResolverTest {

    private val now = 1_800_000_000_000L

    private fun bnf(name: String) =
        BnfUnimarcParser.parse(checkNotNull(javaClass.getResourceAsStream("/bnf/$name"))).records

    private fun series(name: String) =
        MangaBakaParser.parse(checkNotNull(javaClass.getResource("/mangabaka/$name")).readText())

    private fun record(
        title: String,
        ark: String = "ark:/12148/cb$title",
        part: Int? = null,
        seriesTitle: String? = null,
        seriesNumber: Int? = null,
        authors: List<String> = listOf("Auteur"),
        isbn13: String? = null,
        synopsis: String? = null,
        hasImages: Boolean = false,
    ) = BnfRecord(ark, title, part, seriesTitle, seriesNumber, authors, "Éditeur", 2020, isbn13, synopsis, hasImages, "20200101")

    private fun manga(id: Long, vararg titles: String, french: String? = null, volumes: Int? = 5) = MangaBakaSeries(
        id = id, titles = titles.toList(), frenchTitle = french, displayTitle = french ?: titles.first(),
        originalTitle = null, authors = listOf("Mangaka"), coverUrl = "https://exemple.test/c.jpg", status = "completed",
        finalVolume = volumes, frenchPublisher = null, startYear = 1990,
    )

    @Test
    fun `un titre existant en roman et en manga donne deux resultats de types distincts`() {
        val results = SearchResolver.resolve(
            "Je veux manger ton pancréas", bnf("pancreas.xml"), series("pancreas.json"), now,
        )
        assertEquals(listOf(BookKind.MANGA, BookKind.ROMAN), results.map { it.kind })

        val manga = results.first()
        assertEquals("mb:25933", manga.key)
        assertEquals("Je veux manger ton pancréas", manga.title)
        assertEquals(25933L, manga.mangabakaId)
        assertEquals(2, manga.volumeCount)
        assertEquals("Pika édition", manga.publisher)
        // ISBN, résumé et notice sont ceux du tome 1 : ceux du tome 2 raconteraient la suite.
        assertEquals("9782811649913", manga.isbn13)
        assertEquals("ark:/12148/cb45841043w", manga.bnfArk)
        assertTrue(manga.synopsis!!.startsWith("Sakura est"))
        assertEquals(now, manga.synopsisFetchedAt)
        assertTrue(manga.coverUrl!!.startsWith("https://"))

        val roman = results.last()
        assertEquals("9782376320340", roman.isbn13)
        assertEquals("Pika roman", roman.publisher)
        assertNull(roman.mangabakaId)
        assertNull(roman.volumeCount)
    }

    @Test
    fun `les notices des tomes du manga ne deviennent pas des resultats a part`() {
        val results = SearchResolver.resolve("pancréas", bnf("pancreas.xml"), series("pancreas.json"), now)
        assertEquals(2, results.size)
    }

    @Test
    fun `le titre francais de la BnF remplace le titre anglais quand MangaBaka n'en a pas`() {
        val gunnm = manga(8221, "Battle Angel Alita", "GUNNM", "Gunnm")
        val tome1 = record("Gunnm", part = 1, seriesTitle = "Gunnm", seriesNumber = 1, isbn13 = "9782723431453", hasImages = true)
        val result = SearchResolver.resolve("gunnm", listOf(tome1), listOf(gunnm), now).single()
        assertEquals("Gunnm", result.title)
        assertEquals("9782723431453", result.isbn13)
    }

    @Test
    fun `sans notice francaise MangaBaka fournit le titre francais puis le titre anglais`() {
        val avecFr = SearchResolver.resolve("punpun", emptyList(), listOf(manga(1, "Goodnight Punpun", french = "Bonne Nuit Punpun")), now)
        assertEquals("Bonne Nuit Punpun", avecFr.single().title)
        val sansFr = SearchResolver.resolve("alita", emptyList(), listOf(manga(2, "Battle Angel Alita")), now)
        assertEquals("Battle Angel Alita", sansFr.single().title)
        assertNull(sansFr.single().isbn13)
        assertNull(sansFr.single().synopsis)
    }

    @Test
    fun `sans tome 1 dans la BnF ni ISBN ni resume ne sont repris`() {
        val tome2 = record("Gunnm", part = 2, seriesTitle = "Gunnm", seriesNumber = 2, isbn13 = "9782723431460", synopsis = "La suite.", hasImages = true)
        val result = SearchResolver.resolve("gunnm", listOf(tome2), listOf(manga(8221, "GUNNM")), now).single()
        assertNull(result.isbn13)
        assertNull(result.synopsis)
        assertNull(result.bnfArk)
        assertEquals("Gunnm", result.title)
    }

    @Test
    fun `un roman en saga garde le titre et le rang de la saga`() {
        val results = SearchResolver.resolve("harry potter", bnf("harry_potter.xml"), emptyList(), now)
        val chambre = results.single { it.title == "Harry Potter et la chambre des secrets" }
        assertEquals(BookKind.ROMAN, chambre.kind)
        assertEquals("Harry Potter", chambre.sagaTitle)
        assertEquals(2, chambre.sagaPosition)
    }

    @Test
    fun `les rééditions d'un meme tome de saga ne font qu'un resultat, la plus complete est gardee`() {
        val a = record("Tome un", ark = "ark:/a", seriesTitle = "Saga", seriesNumber = 1)
        val b = record("Tome un", ark = "ark:/b", seriesTitle = "Saga", seriesNumber = 1, isbn13 = "9782070360024", synopsis = "Résumé.")
        val c = record("Tome deux", ark = "ark:/c", seriesTitle = "Saga", seriesNumber = 2)
        val results = SearchResolver.resolve("saga", listOf(a, b, c), emptyList(), now)
        assertEquals(listOf("bnf:ark:/b", "bnf:ark:/c"), results.map { it.key })
    }

    @Test
    fun `deux livres de meme titre mais d'auteurs differents restent distincts`() {
        val a = record("La ligne verte", ark = "ark:/a", authors = listOf("Stephen King"))
        val b = record("La ligne verte", ark = "ark:/b", authors = listOf("Henri Pourrat"))
        assertEquals(2, SearchResolver.resolve("la ligne verte", listOf(a, b), emptyList(), now).size)
    }

    @Test
    fun `le titre egal a la saisie passe en tete, le reste garde l'ordre des sources`() {
        val long = record("Les aventures de Shining", ark = "ark:/long")
        val exact = record("Shining", ark = "ark:/exact")
        val prefix = record("Shining Girl", ark = "ark:/prefix")
        val keys = SearchResolver.resolve("shining", listOf(prefix, long, exact), emptyList(), now).map { it.key }
        assertEquals(listOf("bnf:ark:/exact", "bnf:ark:/prefix", "bnf:ark:/long"), keys)
    }

    @Test
    fun `les manga passent avant les romans a rang egal`() {
        val roman = record("Autre chose", ark = "ark:/r")
        val keys = SearchResolver.resolve("punpun", listOf(roman), listOf(manga(1, "Goodnight Punpun", french = "Bonne nuit Punpun")), now).map { it.key }
        assertEquals(listOf("mb:1", "bnf:ark:/r"), keys)
    }

    @Test
    fun `la liste est bornee`() {
        val many = (1..100).map { record("Livre $it", ark = "ark:/$it", authors = listOf("A$it")) }
        assertEquals(SearchResolver.MAX_RESULTS, SearchResolver.resolve("livre", many, emptyList(), now).size)
    }

    @Test
    fun `aucune source ne donne une liste vide`() {
        assertTrue(SearchResolver.resolve("rien", emptyList(), emptyList(), now).isEmpty())
    }
}
