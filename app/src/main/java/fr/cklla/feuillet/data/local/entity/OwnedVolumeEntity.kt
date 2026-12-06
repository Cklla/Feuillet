package fr.cklla.feuillet.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/**
 * Marque un tome d'une série de manga comme possédé (collection). Même principe que
 * [ReadVolumeEntity] : l'existence de la ligne suffit, décocher revient à la supprimer. Un tome
 * possédé peut ne pas être lu, et inversement.
 *
 * `onDelete = CASCADE` : retirer un livre supprime ses tomes possédés, comme le fait le serveur.
 */
@Entity(
    tableName = "owned_volume",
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
data class OwnedVolumeEntity(
    val bookId: String,
    val volume: Int,
)
