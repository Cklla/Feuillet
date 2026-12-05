package fr.cklla.feuillet.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Saga de romans telle que stockée dans Room (mêmes conventions que [BookEntity]). */
@Entity(tableName = "saga")
data class SagaEntity(
    @PrimaryKey val id: String,
    val title: String,
    val synopsis: String?,
    val synopsisSource: String?,
    val synopsisFetchedAt: Long?,
    val coverUrl: String?,
    val bnfArk: String?,
)
