package fr.cklla.feuillet.data.remote.supabase

import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.MAX_NOTES_LENGTH
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.domain.model.SynopsisSource
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SupabaseRowsTest {

    // Même configuration que le client par défaut du SDK.
    private val json = Json { ignoreUnknownKeys = true }

    private val roman = Book(
        id = "5d1a7a3e-0000-4000-8000-000000000001",
        kind = BookKind.ROMAN,
        title = "Les Misérables",
        originalTitle = null,
        authors = listOf("Victor Hugo"),
        publisher = "Gallimard",
        isbn13 = "9782070409228",
        coverUrl = "https://exemple.fr/c.jpg",
        synopsis = "Jean Valjean, forçat libéré.",
        synopsisSource = SynopsisSource.EDITEUR,
        synopsisFetchedAt = 1_700_000_000_000,
        ownsPaper = true,
        ownsDigital = true,
        status = ReadStatus.LU,
        rating = 5,
        notes = "Un classique.",
        finishedAt = 1_700_000_000_000,
        sagaId = "5d1a7a3e-0000-4000-8000-000000000009",
        sagaPosition = 1,
        googleBooksId = "gb1",
        bnfArk = "ark:/12148/cb1",
    )

    private fun BookRow.toJson() = json.parseToJsonElement(json.encodeToString(BookRow.serializer(), this)).jsonObject

    @Test
    fun `un livre fait l'aller-retour par son JSON`() {
        val row = json.decodeFromString<BookRow>(json.encodeToString(BookRow.serializer(), roman.toRow()))

        assertEquals(roman, row.toBookOrNull())
    }

    @Test
    fun `les colonnes portent les noms de la base et user_id est absent`() {
        val row = roman.toRow().toJson()

        assertEquals("ROMAN", row.getValue("kind").jsonPrimitive.content)
        assertEquals("LU", row.getValue("status").jsonPrimitive.content)
        assertEquals("EDITEUR", row.getValue("synopsis_source").jsonPrimitive.content)
        assertEquals("1700000000000", row.getValue("finished_at").jsonPrimitive.content)
        assertEquals("true", row.getValue("owns_paper").jsonPrimitive.content)
        assertEquals("true", row.getValue("owns_digital").jsonPrimitive.content)
        assertEquals("Victor Hugo", row.getValue("authors").jsonArray.single().jsonPrimitive.content)
        assertFalse(row.containsKey("user_id"))
        assertFalse(row.containsKey("created_at"))
        assertFalse(row.containsKey("updated_at"))
    }

    @Test
    fun `une valeur absente est envoyee comme null pour effacer la colonne`() {
        val cleared = roman.copy(rating = null, finishedAt = null, sagaId = null, sagaPosition = null, publisher = null, coverUrl = null)

        val row = cleared.toRow().toJson()

        // Sans le null explicite, une écriture laisserait l'ancienne valeur en base.
        listOf("rating", "finished_at", "saga_id", "saga_position", "publisher", "cover_url", "volume_count").forEach { column ->
            assertEquals("colonne $column", JsonNull, row[column])
        }
    }

    @Test
    fun `des notes effacees sont envoyees comme null et lues comme chaine vide`() {
        val row = roman.copy(notes = "").toRow()

        assertNull(row.notes)
        assertEquals("", row.toBookOrNull()?.notes)
    }

    @Test
    fun `des auteurs absents partent comme tableau vide`() {
        val row = roman.copy(authors = emptyList()).toRow().toJson()

        assertEquals(JsonArray(emptyList()), row.getValue("authors"))
    }

    @Test
    fun `des notes trop longues sont coupees a la limite du serveur avant l'envoi`() {
        val row = roman.copy(notes = "x".repeat(MAX_NOTES_LENGTH + 10)).toRow()

        assertEquals(MAX_NOTES_LENGTH, row.notes?.length)
    }

    @Test
    fun `une ligne serveur avec des colonnes en plus est lue`() {
        val raw = """{"id":"x","user_id":"u","kind":"MANGA","title":"Blue Lock","original_title":null,"authors":[],
            "publisher":null,"isbn13":null,"cover_url":null,"synopsis":null,"synopsis_source":null,
            "synopsis_fetched_at":null,"owns_paper":false,"owns_digital":false,"status":"EN_COURS","rating":null,
            "notes":null,"finished_at":null,"saga_id":null,"saga_position":null,"volume_count":30,"mangabaka_id":1,
            "google_books_id":null,"bnf_ark":null,"created_at":"2026-10-10T12:00:00Z","updated_at":"2026-10-10T12:00:00Z"}"""

        val result = json.decodeFromString<BookRow>(raw).toBookOrNull()

        assertEquals(
            Book(id = "x", kind = BookKind.MANGA, title = "Blue Lock", status = ReadStatus.EN_COURS, volumeCount = 30, mangabakaId = 1),
            result,
        )
    }

    @Test
    fun `une ligne au type ou au statut inconnu est ignoree`() {
        val row = roman.toRow()

        assertNull(row.copy(kind = "LIGHT_NOVEL").toBookOrNull())
        assertNull(row.copy(status = "EN_PAUSE").toBookOrNull())
    }

    @Test
    fun `une origine de synopsis inconnue garde le livre sans son synopsis`() {
        val result = roman.toRow().copy(synopsisSource = "WIKIPEDIA").toBookOrNull()

        assertEquals(roman.title, result?.title)
        assertNull(result?.synopsis)
        assertNull(result?.synopsisSource)
    }

    @Test
    fun `une couverture qui n'est pas en https est ecartee a la lecture`() {
        assertNull(roman.toRow().copy(coverUrl = "http://exemple.fr/a.jpg").toBookOrNull()?.coverUrl)
        assertNull(roman.toRow().copy(coverUrl = "file:///etc/passwd").toBookOrNull()?.coverUrl)
    }

    @Test
    fun `un element nul ou vide dans les auteurs n'ecarte pas le livre`() {
        val result = roman.toRow().copy(authors = listOf("A", null, "", "B")).toBookOrNull()

        assertEquals(listOf("A", "B"), result?.authors)
    }

    @Test
    fun `un rang de saga reste en base sans saga mais n'est pas lu`() {
        // La suppression d'une saga remet `saga_id` à null et laisse `saga_position`.
        val result = roman.toRow().copy(sagaId = null, sagaPosition = 3).toBookOrNull()

        assertNull(result?.sagaId)
        assertNull(result?.sagaPosition)
    }

    @Test
    fun `un livre hors bornes est ramene dans les bornes a l'envoi`() {
        val row = roman.copy(rating = 9, isbn13 = "abc", synopsisSource = null).toRow()

        assertNull(row.rating)
        assertNull(row.isbn13)
        assertNull(row.synopsis)
        assertNull(row.synopsisSource)
    }

    @Test
    fun `une saga fait l'aller-retour par son JSON`() {
        val saga = Saga(
            id = "s1",
            title = "Harry Potter",
            synopsis = "Un jeune sorcier.",
            synopsisSource = SynopsisSource.EDITEUR,
            synopsisFetchedAt = 1_700_000_000_000,
            coverUrl = "https://exemple.fr/hp.jpg",
            bnfArk = "ark:/12148/cb2",
        )

        val row = json.decodeFromString<SagaRow>(json.encodeToString(SagaRow.serializer(), saga.toRow()))

        assertEquals(saga, row.toSaga())
    }

    @Test
    fun `un tome lu fait l'aller-retour, numeros eleves compris`() {
        val row = 1243.toReadVolumeRow("m")

        val raw = json.parseToJsonElement(json.encodeToString(ReadVolumeRow.serializer(), row)).jsonObject

        assertEquals(setOf("book_id", "volume"), raw.keys)
        assertEquals(ReadVolumeRow("m", 1243), json.decodeFromString<ReadVolumeRow>(json.encodeToString(ReadVolumeRow.serializer(), row)))
    }

    // --- pagination ---

    @Test
    fun `une lecture plus grande qu'une page est lue en entier`() = runTest {
        val source = (1..2500).toList()
        val requested = mutableListOf<Pair<Long, Long>>()

        val all = fetchAllPages(1000) { from, to ->
            requested += from to to
            source.subList(from.toInt(), minOf(to.toInt() + 1, source.size))
        }

        assertEquals(source, all)
        assertEquals(listOf(0L to 999L, 1000L to 1999L, 2000L to 2999L), requested)
    }

    @Test
    fun `une lecture d'exactement une page demande la page suivante pour confirmer la fin`() = runTest {
        val source = (1..1000).toList()
        var calls = 0

        val all = fetchAllPages(1000) { from, to ->
            calls++
            source.subList(minOf(from.toInt(), source.size), minOf(to.toInt() + 1, source.size))
        }

        assertEquals(source, all)
        assertEquals(2, calls)
    }

    @Test
    fun `une lecture vide renvoie une liste vide`() = runTest {
        assertTrue(fetchAllPages(1000) { _, _ -> emptyList<Int>() }.isEmpty())
    }

    @Test
    fun `l'echec d'une page fait echouer toute la lecture au lieu de renvoyer un morceau`() = runTest {
        val failure = runCatching {
            fetchAllPages(2) { from, _ ->
                if (from >= 2) error("coupure") else listOf(1, 2)
            }
        }.exceptionOrNull()

        assertEquals("coupure", failure?.message)
    }

    // --- classification des erreurs ---

    @Test
    fun `les refus de fond sont definitifs, le reste se reessaie`() {
        // CHECK, NOT NULL, clé étrangère, unicité, texte trop long, identifiant mal formé.
        listOf("23514", "23502", "23503", "23505", "22001", "22P02").forEach { assertTrue(it, isPermanentFailure(it)) }
        // Colonne ou table inconnue du schéma déployé, droits (RLS ou GRANT), JWT expiré, code absent.
        listOf("PGRST204", "PGRST205", "42501", "42703", "PGRST301", "", "23").forEach {
            assertFalse(it, isPermanentFailure(it))
        }
        assertFalse(isPermanentFailure(null))
    }

    // --- colonnes modifiées ---

    @Test
    fun `deux livres identiques n'ont aucune colonne modifiee`() {
        assertTrue(changedBookColumns(roman, roman.copy()).isEmpty())
    }

    @Test
    fun `seules les colonnes qui different sont reperees`() {
        val avant = roman.copy(status = ReadStatus.EN_COURS, finishedAt = null, rating = null)
        val changed = changedBookColumns(avant, avant.copy(status = ReadStatus.LU, finishedAt = 5L, rating = 4))

        assertEquals(setOf("status", "finished_at", "rating"), changed)
    }

    @Test
    fun `une note effacee compte comme une colonne modifiee`() {
        assertEquals(setOf("rating"), changedBookColumns(roman.copy(rating = 3), roman.copy(rating = null)))
    }

    @Test
    fun `des notes vides avant et apres ne sont pas une modification`() {
        assertTrue(changedBookColumns(roman.copy(notes = ""), roman.copy(notes = "")).isEmpty())
        assertEquals(setOf("notes"), changedBookColumns(roman.copy(notes = ""), roman.copy(notes = "Bien")))
    }

    @Test
    fun `sans etat precedent toutes les colonnes sont modifiees sauf l'identifiant`() {
        val changed = changedBookColumns(null, roman)

        assertFalse("id" in changed)
        assertFalse("user_id" in changed)
        assertTrue(setOf("title", "status", "authors", "owns_paper", "saga_id").all { it in changed })
    }

    @Test
    fun `un changement que les bornes effacent n'est pas une modification`() {
        val tropLong = "x".repeat(MAX_NOTES_LENGTH + 50)
        val avant = roman.copy(notes = tropLong)

        assertTrue(changedBookColumns(avant, avant.copy(notes = tropLong + "y")).isEmpty())
    }

    @Test
    fun `le corps d'une modification ne contient que les colonnes demandees`() {
        val patch = roman.copy(rating = 4, status = ReadStatus.LU).patchFor(setOf("rating", "status"))

        assertEquals(setOf("rating", "status"), patch.keys)
        assertEquals("4", patch.getValue("rating").jsonPrimitive.content)
        assertEquals("LU", patch.getValue("status").jsonPrimitive.content)
    }

    @Test
    fun `le corps d'une modification envoie explicitement null pour une valeur effacee`() {
        val patch = roman.copy(rating = null).patchFor(setOf("rating"))

        assertEquals(JsonNull, patch.getValue("rating"))
    }

    @Test
    fun `le corps d'une modification n'envoie jamais l'identifiant ni une colonne inconnue`() {
        val patch = roman.patchFor(setOf("id", "user_id", "inconnue", "title"))

        assertEquals(setOf("title"), patch.keys)
    }

    @Test
    fun `les colonnes d'une saga se reperent comme celles d'un livre`() {
        val saga = Saga(id = "s", title = "Harry Potter")

        assertEquals(setOf("title"), changedSagaColumns(saga, saga.copy(title = "Harry Potter, l'intégrale")))
        assertEquals(setOf("title"), saga.copy(title = "Autre").patchFor(setOf("title", "id")).keys)
    }

    @Test
    fun `seule la violation d'unicite signifie que la ligne existe deja`() {
        assertTrue(isAlreadyExists("23505"))
        assertFalse(isAlreadyExists("23503"))
        assertFalse(isAlreadyExists("23514"))
        assertFalse(isAlreadyExists(null))
    }
}
