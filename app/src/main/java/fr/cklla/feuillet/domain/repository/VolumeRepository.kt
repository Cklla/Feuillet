package fr.cklla.feuillet.domain.repository

import fr.cklla.feuillet.domain.model.Resource
import kotlinx.coroutines.flow.Flow

/**
 * Tomes lus des séries de manga. Séparé de [BookRepository] : il ne connaît que les numéros de tome
 * lus, pas le livre lui-même. Un roman n'a jamais de tome lu.
 */
interface VolumeRepository {

    /** Tomes lus d'une série, mis à jour à chaque changement. */
    fun observeReadVolumes(bookId: String): Flow<Set<Int>>

    /** Tomes lus de toutes les séries, par id de livre : une seule requête pour toute la Bibliothèque. */
    fun observeAllReadVolumes(): Flow<Map<String, Set<Int>>>

    /** Marque un tome lu ou non lu. Sans effet si le livre n'existe pas ou n'est pas un manga. */
    suspend fun setVolumeRead(bookId: String, volume: Int, read: Boolean): Resource<Unit>

    /**
     * Marque lus [volumes] en une seule transaction (et un seul envoi groupé). Les tomes déjà lus
     * sont laissés tels quels et n'ajoutent rien à la file d'envoi.
     */
    suspend fun markVolumesRead(bookId: String, volumes: Set<Int>): Resource<Unit>
}
