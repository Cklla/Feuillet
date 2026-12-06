package fr.cklla.feuillet.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migrations de la base locale. Jamais de migration destructive : la file d'envoi y vit, et la vider
 * perdrait des écritures pas encore parties.
 */
object AppMigrations {

    /** Ajoute les tomes possédés des séries de manga. Rien d'existant n'est touché. */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(CREATE_OWNED_VOLUME)
            db.execSQL(CREATE_OWNED_VOLUME_INDEX)
        }
    }

    // Identiques, au nom de la table près, au SQL du schéma exporté de la version 2 : Room compare la
    // structure obtenue à celle de l'entité au premier accès et refuse d'ouvrir la base au moindre écart.
    internal const val CREATE_OWNED_VOLUME =
        "CREATE TABLE IF NOT EXISTS `owned_volume` (`bookId` TEXT NOT NULL, `volume` INTEGER NOT NULL, " +
            "PRIMARY KEY(`bookId`, `volume`), " +
            "FOREIGN KEY(`bookId`) REFERENCES `book`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
    internal const val CREATE_OWNED_VOLUME_INDEX =
        "CREATE INDEX IF NOT EXISTS `index_owned_volume_bookId` ON `owned_volume` (`bookId`)"

    val ALL = arrayOf(MIGRATION_1_2)
}
