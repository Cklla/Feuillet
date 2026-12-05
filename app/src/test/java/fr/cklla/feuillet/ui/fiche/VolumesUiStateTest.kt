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
}
