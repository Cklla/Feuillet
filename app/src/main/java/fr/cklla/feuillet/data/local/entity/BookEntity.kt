package fr.cklla.feuillet.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Livre tel que stocké dans Room. [kind], [status] et [synopsisSource] sont stockés par le nom de
 * leur énumération (lisible à l'inspection, insensible à un changement d'ordre des valeurs).
 * [authors] est un tableau JSON : une liste ordonnée dans une seule colonne, sans table de liaison.
 *
 * Pas de clé étrangère vers `saga` : le serveur détache les romans d'une saga supprimée, et le miroir
 * recopie les sagas et les livres sans ordre imposé.
 *
 * [id] est un UUID généré côté client : le même identifiant sert dans Room et sur le serveur, ce qui
 * rend le rejeu d'un envoi idempotent.
 */
@Entity(tableName = "book", indices = [Index("sagaId")])
data class BookEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val title: String,
    val originalTitle: String?,
    val authors: String,
    val publisher: String?,
    val isbn13: String?,
    val coverUrl: String?,
    val synopsis: String?,
    val synopsisSource: String?,
    val synopsisFetchedAt: Long?,
    val ownsPaper: Boolean,
    val ownsDigital: Boolean,
    val status: String,
    val rating: Int?,
    @ColumnInfo(defaultValue = "''") val notes: String,
    val finishedAt: Long?,
    val sagaId: String?,
    val sagaPosition: Int?,
    val volumeCount: Int?,
    val mangabakaId: Long?,
    val googleBooksId: String?,
    val bnfArk: String?,
)
