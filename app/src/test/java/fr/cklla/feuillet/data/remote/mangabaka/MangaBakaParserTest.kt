package fr.cklla.feuillet.data.remote.mangabaka

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class MangaBakaParserTest {

    private fun body(name: String): String =
        checkNotNull(javaClass.getResource("/mangabaka/$name"), { "ressource $name absente" }).readText()

    @Test
    fun `une serie avec titre francais, couverture et nombre de tomes`() {
        val punpun = MangaBakaParser.parse(body("punpun.json")).single()
        assertEquals(1357L, punpun.id)
        assertEquals("Bonne Nuit Punpun", punpun.frenchTitle)
        assertEquals("Bonne Nuit Punpun", punpun.displayTitle)
        assertEquals("Oyasumi Punpun", punpun.originalTitle)
        assertEquals(listOf("Inio Asano"), punpun.authors)
        assertEquals(13, punpun.finalVolume)
        assertEquals("Big Kana", punpun.frenchPublisher)
        assertEquals(2007, punpun.startYear)
        assertTrue(punpun.coverUrl!!.startsWith("https://"))
        assertTrue("Goodnight Punpun" in punpun.titles)
    }

    @Test
    fun `sans titre francais, le titre anglais est affiche et tous les titres restent comparables`() {
        val gunnm = MangaBakaParser.parse(body("gunnm.json")).single()
        assertNull(gunnm.frenchTitle)
        assertEquals("Battle Angel Alita", gunnm.displayTitle)
        assertTrue("GUNNM" in gunnm.titles)
    }

    @Test
    fun `les romans et light novels sont ecartes, le meme titre en manga reste`() {
        val series = MangaBakaParser.parse(body("pancreas.json"))
        assertEquals(listOf(25933L), series.map { it.id })
        assertEquals("Je veux manger ton pancréas", series.single().frenchTitle)
        assertEquals(2, series.single().finalVolume)
        // Auteur et dessinatrice sans doublon.
        assertEquals(listOf("Izumi Kirihara", "Yoru Sumino"), series.single().authors)
    }

    @Test
    fun `les manhwa et manhua sont des series de manga, les romans et autres types non`() {
        val json = """{"data":[
            {"id":1,"type":"manhwa","state":"active","titles":[{"language":"en","title":"Un manhwa"}]},
            {"id":2,"type":"manhua","state":"active","titles":[{"language":"en","title":"Un manhua"}]},
            {"id":3,"type":"novel","state":"active","titles":[{"language":"en","title":"Un roman"}]},
            {"id":4,"type":"oel","state":"active","titles":[{"language":"en","title":"Un autre"}]},
            {"id":5,"state":"active","titles":[{"language":"en","title":"Sans type"}]}
        ]}"""
        assertEquals(listOf(1L, 2L), MangaBakaParser.parse(json).map { it.id })
    }

    @Test
    fun `une recherche sans resultat donne une liste vide`() {
        assertTrue(MangaBakaParser.parse(body("vide.json")).isEmpty())
    }

    @Test
    fun `une serie mal formee est ignoree sans perdre les autres`() {
        val json = """{"data":[
            {"id":"pas-un-nombre","type":"manga","titles":[{"language":"fr","title":"Cassée"}]},
            "texte",
            {"id":5,"type":"manga","state":"active","titles":[{"language":"fr","title":"Bonne <i>série</i>"}],"cover":{"x350":"http://exemple.test/c.jpg","x250":"https://exemple.test/c250.jpg"},"final_volume":0},
            {"id":6,"type":"manga","state":"active","merged_with":5,"titles":[{"language":"en","title":"Fusionnée"}]},
            {"id":7,"type":"manga","state":"deleted","titles":[{"language":"en","title":"Supprimée"}]},
            {"id":8,"type":"manga","state":"active","titles":[]}
        ]}"""
        val series = MangaBakaParser.parse(json)
        assertEquals(listOf(5L), series.map { it.id })
        assertEquals("Bonne série", series.single().displayTitle)
        // Une couverture en http est refusée au profit de la suivante, un nombre de tomes nul n'est pas un nombre.
        assertEquals("https://exemple.test/c250.jpg", series.single().coverUrl)
        assertNull(series.single().finalVolume)
    }

    @Test
    fun `un corps qui n'est pas du JSON leve une erreur de lecture`() {
        try {
            MangaBakaParser.parse("<html>Bad gateway</html>")
            fail("attendu : MangaBakaParseException")
        } catch (_: MangaBakaParseException) {
        }
    }
}
