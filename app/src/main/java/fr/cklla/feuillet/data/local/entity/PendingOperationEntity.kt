package fr.cklla.feuillet.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Écriture locale pas encore confirmée par le serveur (file d'envoi).
 *
 * [seq] donne l'ordre de rejeu : une saga est envoyée avant les livres qui s'y rattachent, un livre
 * avant ses tomes lus. Pas de clé étrangère : une suppression en attente doit survivre à la ligne
 * qu'elle supprime.
 *
 * Une opération de livre ou de saga ne porte que l'identifiant [targetId] : l'état envoyé est relu
 * dans Room au moment de l'envoi, donc toujours le plus récent. Une modification porte en plus le nom
 * des colonnes changées dans [columns] (séparées par des virgules) : seules celles-là partent, une
 * ligne locale périmée n'efface rien d'autre côté serveur. Les opérations de tomes portent leurs
 * numéros dans [volumes], séparés par des virgules.
 */
@Entity(tableName = "pending_operation")
data class PendingOperationEntity(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    val kind: String,
    val targetId: String,
    val volumes: String? = null,
    val columns: String? = null,
)
