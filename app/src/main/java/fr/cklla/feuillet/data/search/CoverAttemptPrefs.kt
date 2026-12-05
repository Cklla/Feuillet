package fr.cklla.feuillet.data.search

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import fr.cklla.feuillet.domain.cover.CoverAttemptStore
import javax.inject.Inject
import javax.inject.Singleton

/** Dates des recherches de couverture sans résultat, une par livre : de simples `SharedPreferences` suffisent. */
@Singleton
class CoverAttemptPrefs @Inject constructor(@ApplicationContext context: Context) : CoverAttemptStore {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun lastAttempt(bookId: String): Long? =
        if (prefs.contains(bookId)) prefs.getLong(bookId, 0L) else null

    override fun markAttempt(bookId: String, atMillis: Long) {
        prefs.edit { putLong(bookId, atMillis) }
    }

    private companion object {
        const val PREFS_NAME = "cover_attempts"
    }
}
