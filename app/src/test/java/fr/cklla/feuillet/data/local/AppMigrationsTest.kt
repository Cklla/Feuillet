package fr.cklla.feuillet.data.local

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * La migration écrite à la main doit produire exactement la table que Room attend : un écart
 * empêcherait d'ouvrir la base d'un téléphone déjà installé. Le schéma exporté sert de référence.
 */
class AppMigrationsTest {

    private val database: JsonObject =
        Json.parseToJsonElement(File("schemas/fr.cklla.feuillet.data.local.AppDatabase/2.json").readText())
            .jsonObject.getValue("database").jsonObject

    private fun createSql(element: JsonObject): String =
        element.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", "owned_volume")

    @Test
    fun `la migration 1 vers 2 crée la table des tomes possédés telle que l'entité la décrit`() {
        val entities: JsonArray = database.getValue("entities").jsonArray
        val owned = entities.map { it.jsonObject }.first { it.getValue("tableName").jsonPrimitive.content == "owned_volume" }

        assertEquals(createSql(owned), AppMigrations.CREATE_OWNED_VOLUME)
        assertEquals(createSql(owned.getValue("indices").jsonArray.first().jsonObject), AppMigrations.CREATE_OWNED_VOLUME_INDEX)
    }

    @Test
    fun `la version 2 est enregistrée et la migration couvre le saut 1 vers 2`() {
        assertEquals(2, database.getValue("version").jsonPrimitive.int)
        assertEquals(listOf(1 to 2), AppMigrations.ALL.map { it.startVersion to it.endVersion })
    }
}
