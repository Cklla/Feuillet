package fr.cklla.feuillet.data.remote.bnf

import fr.cklla.feuillet.domain.model.isbn13OrNull
import fr.cklla.feuillet.domain.search.cleanSourceText
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import java.io.StringReader
import javax.xml.parsers.SAXParser
import javax.xml.parsers.SAXParserFactory

/** La réponse n'est pas du XML de la BnF exploitable (corps tronqué, page d'erreur HTML…). */
class BnfParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Lecture d'une réponse SRU de la BnF au format UNIMARC (`unimarcXchange`).
 *
 * Le parseur est défensif : une notice incomplète donne des champs `null`, une notice sans titre ou
 * sans identifiant est ignorée, aucune ne fait échouer la page. Seule une réponse qui n'est pas du XML
 * lève [BnfParseException].
 */
object BnfUnimarcParser {

    private const val MARCXCHANGE_NS = "info:lc/xmlns/marcxchange-v2"
    private const val SRU_NS = "http://www.loc.gov/zing/srw/"

    // Fonctions (zone $4) qui ne font pas d'un nom un auteur : préfacier, traducteur, illustrateur…
    private val EXCLUDED_ROLES = setOf("080", "020", "440", "730")
    private const val AUTHOR_ROLE = "070"

    private class Subfield(val code: String, val text: String)

    private class Field(val tag: String, val ind2: String, val subfields: List<Subfield>) {
        fun first(code: String): String? = subfields.firstOrNull { it.code == code }?.text?.takeIf { it.isNotBlank() }
        fun all(code: String): List<String> = subfields.filter { it.code == code && it.text.isNotBlank() }.map { it.text }
    }

    private class RawRecord(val ark: String, val fields: MutableList<Field> = mutableListOf())

    fun parse(stream: InputStream): BnfPage = parse(stream, newParser())

    /** Le moteur est injectable pour tester le résolveur d'entités sans le refus de DTD du moteur par défaut. */
    internal fun parse(stream: InputStream, parser: SAXParser): BnfPage {
        val handler = Handler()
        try {
            parser.parse(InputSource(stream), handler)
        } catch (e: Exception) {
            throw BnfParseException("Réponse BnF illisible", e)
        }
        return BnfPage(handler.total, handler.records.mapNotNull(::toRecord))
    }

    fun parse(xml: String): BnfPage = parse(xml.byteInputStream(Charsets.UTF_8))

    private fun newParser() = SAXParserFactory.newInstance().apply {
        isNamespaceAware = true
        // Pas de DTD ni d'entités externes : la réponse est une donnée, jamais une consigne de lecture.
        // Tous les moteurs ne reconnaissent pas ces réglages ; ceux qui les ignorent n'en résolvent pas non plus.
        for (feature in listOf("http://apache.org/xml/features/disallow-doctype-decl")) {
            try { setFeature(feature, true) } catch (_: Exception) { /* réglage inconnu de ce moteur */ }
        }
        for (feature in listOf(
            "http://xml.org/sax/features/external-general-entities",
            "http://xml.org/sax/features/external-parameter-entities",
        )) {
            try { setFeature(feature, false) } catch (_: Exception) { /* idem */ }
        }
    }.newSAXParser()

    private class Handler : DefaultHandler() {
        var total = 0
        val records = mutableListOf<RawRecord>()

        private var current: RawRecord? = null
        private var tag = ""
        private var ind2 = ""
        private var subfields = mutableListOf<Subfield>()
        private var subfieldCode: String? = null
        private val text = StringBuilder()
        private var inTotal = false

        // Le moteur d'Android (Expat) ignore les réglages Xerces ci-dessus : quoi que déclare la
        // réponse, aucune entité externe n'est résolue, elle est lue comme vide.
        override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
            InputSource(StringReader(""))

        override fun startElement(uri: String?, localName: String, qName: String?, attributes: Attributes) {
            when {
                uri == MARCXCHANGE_NS && localName == "record" ->
                    current = RawRecord(ark = attributes.getValue("id").orEmpty())
                uri == MARCXCHANGE_NS && localName == "datafield" && current != null -> {
                    tag = attributes.getValue("tag").orEmpty()
                    ind2 = attributes.getValue("ind2").orEmpty()
                    subfields = mutableListOf()
                }
                uri == MARCXCHANGE_NS && localName == "subfield" && current != null -> {
                    subfieldCode = attributes.getValue("code")
                    text.setLength(0)
                }
                uri == SRU_NS && localName == "numberOfRecords" -> {
                    inTotal = true
                    text.setLength(0)
                }
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (subfieldCode != null || inTotal) text.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String, qName: String?) {
            when {
                uri == MARCXCHANGE_NS && localName == "subfield" -> {
                    subfieldCode?.let { subfields += Subfield(it, text.toString().trim()) }
                    subfieldCode = null
                }
                uri == MARCXCHANGE_NS && localName == "datafield" -> {
                    current?.fields?.add(Field(tag, ind2, subfields))
                }
                uri == MARCXCHANGE_NS && localName == "record" -> {
                    current?.let { records += it }
                    current = null
                }
                uri == SRU_NS && localName == "numberOfRecords" -> {
                    total = text.toString().trim().toIntOrNull() ?: 0
                    inTotal = false
                }
            }
        }
    }

    private fun toRecord(raw: RawRecord): BnfRecord? {
        if (raw.ark.isBlank()) return null
        val f = raw.fields
        val titleField = f.firstOrNull { it.tag == "200" } ?: return null
        val title = cleanSourceText(titleField.first("a")) ?: return null
        val series = f.firstOrNull { it.tag == "461" }
        val publication = f.firstOrNull { (it.tag == "214" || it.tag == "210") && it.ind2 != "3" && it.first("c") != null }

        return BnfRecord(
            ark = raw.ark,
            title = title,
            partNumber = leadingNumber(titleField.first("h")),
            seriesTitle = cleanSourceText(series?.first("t"))?.trimEnd('.', ' ', ',')?.takeIf { it.isNotEmpty() },
            seriesNumber = leadingNumber(series?.first("v")),
            authors = authors(f),
            publisher = cleanSourceText(publication?.first("c")),
            year = year(f, publication),
            isbn13 = f.firstOrNull { it.tag == "010" && it.first("a") != null }?.first("a")?.let(::toIsbn13),
            synopsis = cleanSourceText(f.filter { it.tag == "330" }.flatMap { it.all("a") }.joinToString("\n\n")),
            hasImages = f.any { it.tag == "181" && it.all("c").contains("sti") },
            recordDate = f.firstOrNull { it.tag == "801" }?.first("c")?.takeIf { it.length == 8 && it.all(Char::isDigit) },
        )
    }

    private fun authors(fields: List<Field>): List<String> {
        val names = fields.mapNotNull { field ->
            val role = field.first("4")
            val accepted = when (field.tag) {
                "700", "701" -> role !in EXCLUDED_ROLES
                "702" -> role == AUTHOR_ROLE
                else -> false
            }
            if (!accepted) return@mapNotNull null
            val family = cleanSourceText(field.first("a"))
            val given = cleanSourceText(field.first("b"))
            listOfNotNull(given, family).joinToString(" ").takeIf { it.isNotBlank() }
        }
        return names.distinct()
    }

    private val YEAR_REGEX = Regex("(1[5-9]|20)\\d{2}")

    private fun year(fields: List<Field>, publication: Field?): Int? {
        publication?.first("d")?.let { date -> YEAR_REGEX.find(date)?.value?.toInt()?.let { return it } }
        // Zone de données générales : l'année de début occupe les positions 9 à 12 après la date de saisie.
        val general = fields.firstOrNull { it.tag == "100" }?.first("a") ?: return null
        return general.takeIf { it.length >= 13 }?.substring(9, 13)?.takeIf { YEAR_REGEX.matches(it) }?.toInt()
    }

    private fun leadingNumber(value: String?): Int? =
        value?.let { Regex("^\\D*(\\d{1,4})").find(it)?.groupValues?.get(1)?.toIntOrNull() }

    /** ISBN-13 à 13 chiffres d'une zone 010 (avec ou sans tirets, ISBN-10 converti), `null` si la clé de contrôle est fausse. */
    internal fun toIsbn13(raw: String): String? {
        val compact = raw.filter { it.isDigit() || it == 'X' || it == 'x' }.uppercase()
        return when (compact.length) {
            13 -> compact.takeIf { checkDigit13(it.take(12)) == it.last() }?.let(::isbn13OrNull)
            10 -> {
                val digits = compact.take(9)
                if (!digits.all(Char::isDigit) || !validIsbn10(compact)) return null
                val base = "978$digits"
                isbn13OrNull(base + checkDigit13(base))
            }
            else -> null
        }
    }

    private fun checkDigit13(twelve: String): Char {
        val sum = twelve.mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 1 else 3 }.sum()
        return ('0' + (10 - sum % 10) % 10)
    }

    private fun validIsbn10(isbn: String): Boolean {
        val sum = isbn.mapIndexed { i, c -> (if (c == 'X') 10 else c - '0') * (10 - i) }.sum()
        return sum % 11 == 0
    }
}
