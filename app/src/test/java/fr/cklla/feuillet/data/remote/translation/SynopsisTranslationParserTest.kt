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
    fun `le HTML d'une traduction est retire`() {
        val result = SynopsisTranslationParser.parse("""{"original":"x","translated":"Un <b>vœu</b>&amp; un prix.","model":null}""")
        assertEquals(TranslationResult.Translated("Un vœu& un prix."), result)
    }

    @Test
    fun `une reponse sans traduction exploitable n'est jamais prise pour pas de synopsis`() {
        for (raw in listOf(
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
