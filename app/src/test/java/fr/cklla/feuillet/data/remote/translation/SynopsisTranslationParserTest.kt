package fr.cklla.feuillet.data.remote.translation

import fr.cklla.feuillet.domain.repository.TranslationResult
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class SynopsisTranslationParserTest {

    @Test
    fun `une traduction est lue telle que la fonction l'envoie`() {
        val result = SynopsisTranslationParser.parse(
            """{"original":"Two brothers.","translated":"Deux frères.\n\nUn vœu.","model":"un-modele"}""",
        )
        assertEquals(TranslationResult.Translated("Deux frères.\n\nUn vœu."), result)
    }

    @Test
    fun `original nul veut dire que la source n'a pas de synopsis`() {
        assertEquals(TranslationResult.NoSynopsis, SynopsisTranslationParser.parse("""{"original":null,"translated":null,"model":null}"""))
    }

    @Test
    fun `une reponse sans modele indique que rien n'a ete traduit`() {
        assertEquals(
            TranslationResult.Translated("Un résumé français.", automatic = false),
            SynopsisTranslationParser.parse("""{"original":"Un résumé français.","translated":"Un résumé français.","model":null}"""),
        )
        assertEquals(TranslationResult.Translated("Deux frères.", automatic = true), SynopsisTranslationParser.parse("""{"original":"x","translated":"Deux frères.","model":"m"}"""))
    }

    @Test
    fun `le HTML d'une traduction est retire`() {
        val result = SynopsisTranslationParser.parse("""{"original":"x","translated":"Un <b>vœu</b>&amp; un prix.","model":"m"}""")
        assertEquals(TranslationResult.Translated("Un vœu& un prix."), result)
    }

    @Test
    fun `une reponse sans traduction exploitable n'est jamais prise pour pas de synopsis`() {
        for (raw in listOf(
            """{}""",
            """{"error":{"message":"quota"}}""",
            """{"translated":"Une traduction sans original."}""",
            """{"original":1,"translated":"x"}""",
            """{"original":"x","translated":null}""",
            """{"original":"x","translated":"   "}""",
            """{"original":"x","translated":"<br>"}""",
            """{"original":"x"}""",
            """{"original":"x","translated":"${"a".repeat(10_001)}"}""",
            "pas du json",
            "[]",
            "",
        )) {
            try {
                SynopsisTranslationParser.parse(raw)
                fail("accepté : ${raw.take(40)}")
            } catch (_: SynopsisTranslationParseException) {
            }
        }
    }
}
