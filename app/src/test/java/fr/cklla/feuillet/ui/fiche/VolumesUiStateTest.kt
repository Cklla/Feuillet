package fr.cklla.feuillet.ui.fiche

import fr.cklla.feuillet.domain.model.NextVolume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumesUiStateTest {

    @Test
    fun `avec un nombre de tomes la liste va de 1 a ce nombre`() {
        val state = volumesUiState(volumeCount = 4, read = setOf(1, 2))

        assertEquals(listOf(1, 2, 3, 4), state.cells)
        assertEquals(2, state.readCount)
        assertEquals(NextVolume.Available(3), state.next)
    }

    @Test
    fun `un tome lu au-dela du nombre de tomes reste visible`() {
        val state = volumesUiState(volumeCount = 3, read = setOf(1, 5))

        assertEquals(listOf(1, 2, 3, 4, 5), state.cells)
        assertEquals(2, state.readCount)
    }

    @Test
    fun `sans nombre de tomes la liste s'arrete au tome qui suit le dernier lu`() {
        assertEquals(listOf(1), volumesUiState(null, emptySet()).cells)
        assertEquals(listOf(1, 2, 3, 4), volumesUiState(null, setOf(1, 3)).cells)
    }

    @Test
    fun `le tome 0 n'a pas de case et n'est pas compte`() {
        val state = volumesUiState(volumeCount = 2, read = setOf(0, 1))

        assertEquals(listOf(1, 2), state.cells)
        assertEquals(1, state.readCount)
    }

    @Test
    fun `tout cocher est propose seulement avec un nombre de tomes et un tome restant`() {
        assertTrue(volumesUiState(3, setOf(1)).canMarkAll)
        assertFalse(volumesUiState(3, setOf(1, 2, 3)).canMarkAll)
        assertFalse(volumesUiState(null, setOf(1)).canMarkAll)
    }

    @Test
    fun `un trou plus bas que le nombre de tomes reste a cocher`() {
        assertTrue(volumesUiState(3, setOf(2, 3)).canMarkAll)
    }

    @Test
    fun `les tomes possedes se comptent parmi les cases`() {
        val state = volumesUiState(volumeCount = 5, read = setOf(1), ownedVolumes = setOf(1, 2, 4))

        assertEquals(3, state.ownedCount)
        assertEquals(1, state.readCount)
        assertEquals(setOf(1, 2, 4), state.owned)
    }

    @Test
    fun `un tome possede au-dela du nombre de tomes parus agrandit la grille`() {
        assertEquals(listOf(1, 2, 3, 4, 5, 6), volumesUiState(volumeCount = 3, read = setOf(1), ownedVolumes = setOf(6)).cells)
    }

    @Test
    fun `sans nombre de tomes parus la grille propose le tome qui suit le plus avance possede`() {
        assertEquals(listOf(1, 2, 3, 4, 5), volumesUiState(volumeCount = null, read = setOf(1), ownedVolumes = setOf(4)).cells)
    }

    @Test
    fun `seule une serie suit sa collection`() {
        assertFalse(volumesUiState(volumeCount = 1, read = emptySet()).tracksOwnership)
        assertTrue(volumesUiState(volumeCount = 2, read = emptySet()).tracksOwnership)
        assertTrue(volumesUiState(volumeCount = null, read = emptySet()).tracksOwnership)
    }

    @Test
    fun `tout marquer possede suppose un nombre de tomes connu et un tome manquant`() {
        assertTrue(volumesUiState(3, emptySet(), ownedVolumes = setOf(1)).canMarkAllOwned)
        assertFalse(volumesUiState(3, emptySet(), ownedVolumes = setOf(1, 2, 3)).canMarkAllOwned)
        assertFalse(volumesUiState(null, emptySet(), ownedVolumes = setOf(1)).canMarkAllOwned)
        assertFalse(volumesUiState(1, emptySet()).canMarkAllOwned)
    }

    @Test
    fun `un tome unique ignore les tomes possedes restes d'une serie plus longue`() {
        val state = volumesUiState(volumeCount = 1, read = emptySet(), ownedVolumes = setOf(1, 2, 5))

        assertEquals(listOf(1), state.cells)
        assertEquals(0, state.ownedCount)
        assertTrue(state.owned.isEmpty())
    }
}
