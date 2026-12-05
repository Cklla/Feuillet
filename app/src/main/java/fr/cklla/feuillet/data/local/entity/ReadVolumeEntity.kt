package fr.cklla.feuillet.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/**
 * Marque un tome d'une série de manga comme lu. Pas de colonne « lu » : l'existence de la ligne
 * suffit (un tome non lu n'a pas de ligne), si bien que décocher revient à supprimer la ligne.
 *
 * `onDelete = CASCADE` : retirer un livre supprime ses tomes lus, comme le fait le serveur.
 */
@Entity(
    tableName = "read_volume",
    primaryKeys = ["bookId", "volume"],
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("bookId")],
)
data class ReadVolumeEntity(
    val bookId: String,
    val volume: Int,
)
