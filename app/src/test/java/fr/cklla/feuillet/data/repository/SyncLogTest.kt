package fr.cklla.feuillet.data.repository

import fr.cklla.feuillet.data.remote.PermanentRemoteException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SyncLogTest {

    private val defaultSink = SyncLog.sink

    @After
    fun tearDown() {
        SyncLog.sink = defaultSink
    }

    @Test
    fun `une erreur quelconque est decrite par sa classe sans son message`() {
        val description = with(SyncLog) {
            IllegalStateException("Authorization: Bearer abc.def.ghi, notes privees").describe()
        }

        assertEquals("IllegalStateException", description)
    }

    @Test
    fun `un refus definitif garde son message, qui ne contient que le statut et le code`() {
        val description = with(SyncLog) {
            PermanentRemoteException("Écriture refusée (400, 23514)", IllegalStateException("ligne avec notes privees")).describe()
        }

        assertEquals("PermanentRemoteException: Écriture refusée (400, 23514)", description)
        assertFalse(description.contains("notes privees"))
    }

    @Test
    fun `la destination par defaut ne fait jamais echouer l'appelant`() {
        SyncLog.warn("Envoi impossible", IllegalStateException("x"))
    }
}
