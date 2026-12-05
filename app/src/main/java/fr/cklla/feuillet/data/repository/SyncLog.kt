package fr.cklla.feuillet.data.repository

import android.util.Log
import fr.cklla.feuillet.data.remote.PermanentRemoteException
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.exception.PostgrestRestException

/**
 * Journal des échecs de synchro (logcat, balise `FeuilletSync`). Les erreurs réseau ou serveur y sont
 * avalées pour ne jamais gêner la bibliothèque locale ; sans trace, une synchro qui échoue à chaque
 * lancement reste invisible. Ne reçoit ni jeton ni contenu de livre : seulement la nature de
 * l'opération, un identifiant, la classe de l'exception, le statut HTTP et le code d'erreur. Le
 * message d'une erreur du serveur reproduit la ligne refusée et des en-têtes : il n'est jamais écrit.
 */
internal object SyncLog {

    const val TAG = "FeuilletSync"

    /**
     * Destination des messages. `android.util.Log` n'existe pas dans un test JVM : l'appel y échoue, et
     * ce journal ne doit jamais faire échouer la synchro qu'il décrit.
     */
    var sink: (priority: Int, message: String, error: Throwable?) -> Unit = { priority, message, error ->
        runCatching { Log.println(priority, TAG, if (error == null) message else "$message : ${error.describe()}") }
    }

    fun info(message: String) = sink(Log.INFO, message, null)

    fun warn(message: String, error: Throwable) = sink(Log.WARN, message, error)

    internal fun Throwable.describe(): String = buildString {
        append(this@describe::class.java.simpleName)
        if (this@describe is RestException) append(" HTTP ").append(statusCode)
        if (this@describe is PostgrestRestException) code?.let { append(" ").append(it) }
        // Seul ce message est écrit par l'application : il ne contient que le statut et le code.
        if (this@describe is PermanentRemoteException) append(": ").append(message)
    }
}
