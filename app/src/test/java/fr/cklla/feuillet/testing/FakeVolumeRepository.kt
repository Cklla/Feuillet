package fr.cklla.feuillet.testing

import fr.cklla.feuillet.domain.model.Resource
import fr.cklla.feuillet.domain.repository.VolumeRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * Dépôt de tomes en mémoire pour les tests : les tomes lus de chaque livre sont un flux modifiable, et
 * chaque écriture est enregistrée dans [calls] avant d'être appliquée.
 */
class FakeVolumeRepository(
    val read: MutableStateFlow<Map<String, Set<Int>>> = MutableStateFlow(emptyMap()),
) : VolumeRepository {

    val owned = MutableStateFlow<Map<String, Set<Int>>>(emptyMap())

    val calls = mutableListOf<String>()
    var failWrites = false

    /** Appelé à chaque écriture réussie, pour observer l'ordre par rapport aux autres dépôts. */
    var onWrite: () -> Unit = {}

    private fun update(bookId: String, transform: (Set<Int>) -> Set<Int>): Resource<Unit> {
        if (failWrites) return Resource.Error("échec")
        read.value = read.value + (bookId to transform(read.value[bookId].orEmpty()))
        onWrite()
        return Resource.Success(Unit)
    }

    private fun updateOwned(bookId: String, transform: (Set<Int>) -> Set<Int>): Resource<Unit> {
        if (failWrites) return Resource.Error("échec")
        owned.value = owned.value + (bookId to transform(owned.value[bookId].orEmpty()))
        onWrite()
        return Resource.Success(Unit)
    }

    override fun observeOwnedVolumes(bookId: String): Flow<Set<Int>> = owned.map { it[bookId].orEmpty() }

    override suspend fun setVolumeOwned(bookId: String, volume: Int, owned: Boolean): Resource<Unit> {
        calls += "setVolumeOwned($bookId, $volume, $owned)"
        return updateOwned(bookId) { if (owned) it + volume else it - volume }
    }

    override suspend fun markVolumesOwned(bookId: String, volumes: Set<Int>): Resource<Unit> {
        calls += "markVolumesOwned($bookId, ${volumes.sorted()})"
        return updateOwned(bookId) { it + volumes }
    }

    override fun observeReadVolumes(bookId: String): Flow<Set<Int>> = read.map { it[bookId].orEmpty() }
    override fun observeAllReadVolumes(): Flow<Map<String, Set<Int>>> = read

    override suspend fun setVolumeRead(bookId: String, volume: Int, read: Boolean): Resource<Unit> {
        calls += "setVolumeRead($bookId, $volume, $read)"
        return update(bookId) { if (read) it + volume else it - volume }
    }

    override suspend fun markVolumesRead(bookId: String, volumes: Set<Int>): Resource<Unit> {
        calls += "markVolumesRead($bookId, ${volumes.sorted()})"
        return update(bookId) { it + volumes }
    }
}
