package fr.cklla.feuillet.data.remote.mangabaka

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestBudgetTest {

    private var now = 0L
    private fun budget(max: Int = 3) = RequestBudget(maxPerWindow = max, windowMillis = 60_000, now = { now })

    @Test
    fun `le plafond de la fenetre est respecte puis liberé avec le temps`() {
        val budget = budget()
        repeat(3) { assertTrue(budget.tryAcquire()) }
        assertFalse(budget.tryAcquire())
        now = 59_999
        assertFalse(budget.tryAcquire())
        now = 60_000
        assertTrue(budget.tryAcquire())
    }

    @Test
    fun `apres un refus du serveur plus rien ne part avant la fin du delai`() {
        val budget = budget(max = 10)
        budget.blockFor(10_000)
        assertFalse(budget.tryAcquire())
        now = 9_999
        assertFalse(budget.tryAcquire())
        now = 10_000
        assertTrue(budget.tryAcquire())
    }

    @Test
    fun `un delai demande demesure est borne`() {
        val budget = budget(max = 10)
        budget.blockFor(Long.MAX_VALUE / 4)
        now = 5 * 60_000
        assertTrue(budget.tryAcquire())
    }
}
