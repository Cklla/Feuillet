package fr.cklla.feuillet.data.remote.bnf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BnfUnimarcParserTest {

    private fun page(name: String): BnfPage =
        BnfUnimarcParser.parse(checkNotNull(javaClass.getResourceAsStream("/bnf/$name")) { "ressource $name absente" })

    @Test
    fun `un manga en tomes donne un enregistrement par tome avec sa serie et son rang`() {
        val page = page("pancreas.xml")
        assertEquals(4, page.total)
        assertEquals(4, page.records.size)

        val tome2 = page.records.single { it.ark == "ark:/12148/cb45869137k" }
        assertEquals("Je veux manger ton pancréas", tome2.title)
        assertEquals(2, tome2.partNumber)
        assertEquals("Je veux manger ton pancréas", tome2.seriesTitle)
        assertEquals(2, tome2.seriesNumber)
        assertEquals("9782811649937", tome2.isbn13)
        assertEquals("Pika édition", tome2.publisher)
        assertEquals(2020, tome2.year)
        assertTrue(tome2.hasImages)
        assertEquals("20200218".length, tome2.recordDate?.length)
        assertTrue(tome2.synopsis!!.startsWith("- Nous deux"))
    }

    @Test
    fun `le traducteur et l'illustrateur ne sont pas des auteurs`() {
        val page = page("pancreas.xml")
        // Le dessinateur (702, fonction 440) est écarté, l'auteur de l'œuvre originale reste.
        assertEquals(listOf("Yoru Sumino"), page.records.first { it.partNumber == 1 }.authors)
        // Le roman : le traducteur (702, fonction 730) est écarté.
        val roman = page.records.single { !it.hasImages }
        assertEquals(listOf("Yoru Sumino"), roman.authors)
    }

    @Test
    fun `le roman se distingue du manga par l'absence d'image et de serie`() {
        val roman = page("pancreas.xml").records.single { !it.hasImages }
        assertEquals("Pika roman", roman.publisher)
        assertEquals(2019, roman.year)
        assertEquals("9782376320340", roman.isbn13)
        assertNull(roman.seriesTitle)
        assertTrue(roman.synopsis!!.startsWith("“Je veux manger ton pancréas"))
    }

    @Test
    fun `une notice sans ISBN garde ses autres champs`() {
        val sansIsbn = page("pancreas.xml").records.single { it.ark == "ark:/12148/cb45842794z" }
        assertNull(sansIsbn.isbn13)
        assertNull(sansIsbn.synopsis)
        assertEquals("Pika édition", sansIsbn.publisher)
    }

    @Test
    fun `une saga se lit dans la zone 461 et le titre de la serie perd son point final`() {
        val page = page("ligne_verte.xml")
        val caffey = page.records.single { it.title == "Caffey sur la ligne" }
        assertEquals("La ligne verte", caffey.seriesTitle)
        assertEquals(6, caffey.seriesNumber)
        assertEquals(listOf("Stephen King"), caffey.authors)
    }

    @Test
    fun `une collection d'editeur n'est pas prise pour une saga`() {
        // Zone 225 « Shônen » : collection de l'éditeur, jamais le titre d'une série.
        assertTrue(page("pancreas.xml").records.none { it.seriesTitle == "Shônen" })
    }

    @Test
    fun `une reponse sans resultat donne une page vide`() {
        val page = page("vide.xml")
        assertEquals(0, page.total)
        assertTrue(page.records.isEmpty())
    }

    @Test
    fun `une recherche par ISBN retrouve la notice`() {
        val page = page("isbn.xml")
        assertEquals(1, page.total)
        assertEquals("9782811649937", page.records.single().isbn13)
    }

    @Test
    fun `les notices de Harry Potter portent leur rang et un titre non vide`() {
        val page = page("harry_potter.xml")
        assertTrue(page.records.isNotEmpty())
        assertTrue(page.records.all { it.title.isNotBlank() && it.ark.startsWith("ark:/") })
        val chambre = page.records.single { it.title == "Harry Potter et la chambre des secrets" }
        assertEquals("Harry Potter", chambre.seriesTitle)
        assertEquals(2, chambre.seriesNumber)
    }

    @Test
    fun `une page HTML ou tronquee leve une erreur de lecture`() {
        try {
            BnfUnimarcParser.parse("<html><body>Service indisponible")
            fail("une réponse qui n'est pas du XML bien formé doit lever BnfParseException")
        } catch (e: BnfParseException) {
            assertNotNull(e.message)
        }
    }

    @Test
    fun `une notice sans titre ou sans identifiant est ignoree`() {
        val xml = """
            <srw:searchRetrieveResponse xmlns:srw="http://www.loc.gov/zing/srw/" xmlns:mxc="info:lc/xmlns/marcxchange-v2">
              <srw:numberOfRecords>2</srw:numberOfRecords>
              <srw:records>
                <srw:record><srw:recordData>
                  <mxc:record id="ark:/12148/cbA"><mxc:datafield tag="010" ind1=" " ind2=" "><mxc:subfield code="a">978-2-8116-4993-7</mxc:subfield></mxc:datafield></mxc:record>
                </srw:recordData></srw:record>
                <srw:record><srw:recordData>
                  <mxc:record id=""><mxc:datafield tag="200" ind1="1" ind2=" "><mxc:subfield code="a">Sans identifiant</mxc:subfield></mxc:datafield></mxc:record>
                </srw:recordData></srw:record>
              </srw:records>
            </srw:searchRetrieveResponse>
        """.trimIndent()
        val page = BnfUnimarcParser.parse(xml)
        assertEquals(2, page.total)
        assertTrue(page.records.isEmpty())
    }

    @Test
    fun `une declaration de type de document externe n'est pas suivie`() {
        val xml = """<?xml version="1.0"?><!DOCTYPE x [<!ENTITY e SYSTEM "file:///etc/hostname">]>
            <srw:searchRetrieveResponse xmlns:srw="http://www.loc.gov/zing/srw/"><srw:numberOfRecords>&e;</srw:numberOfRecords></srw:searchRetrieveResponse>"""
        // Soit la déclaration est refusée, soit l'entité n'est pas résolue : dans les deux cas, rien de local ne ressort.
        val total = try { BnfUnimarcParser.parse(xml).total } catch (_: BnfParseException) { 0 }
        assertEquals(0, total)
    }

    @Test
    fun `une entite externe n'est jamais lue meme quand le moteur la permet`() {
        val secret = java.io.File.createTempFile("entite", ".txt").apply {
            writeText("42")
            deleteOnExit()
        }
        val xml = """<?xml version="1.0"?><!DOCTYPE x [<!ENTITY e SYSTEM "${secret.toURI()}">]>
            <srw:searchRetrieveResponse xmlns:srw="http://www.loc.gov/zing/srw/"><srw:numberOfRecords>&e;</srw:numberOfRecords></srw:searchRetrieveResponse>"""
        // Moteur sans aucun des réglages de durcissement : seule la résolution d'entités du gestionnaire protège.
        val permissive = javax.xml.parsers.SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser()
        assertEquals(0, BnfUnimarcParser.parse(xml.byteInputStream(Charsets.UTF_8), permissive).total)
    }

    @Test
    fun `l'ISBN-10 est converti et une cle de controle fausse est refusee`() {
        assertEquals("9782811649937", BnfUnimarcParser.toIsbn13("978-2-8116-4993-7"))
        assertEquals("9782070360024", BnfUnimarcParser.toIsbn13("2-07-036002-4"))
        assertNull(BnfUnimarcParser.toIsbn13("978-2-8116-4993-8"))
        assertNull(BnfUnimarcParser.toIsbn13("12345"))
        assertNull(BnfUnimarcParser.toIsbn13(""))
    }
}
