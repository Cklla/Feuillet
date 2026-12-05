package fr.cklla.feuillet.di

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import fr.cklla.feuillet.BuildConfig
import fr.cklla.feuillet.data.local.EncryptedSessionManager
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import javax.inject.Singleton

/**
 * Fournit le client Supabase. URL et clé publishable viennent de la configuration de build, jamais
 * du code source : la clé est publique par conception (elle se trouve dans l'APK), c'est le RLS
 * côté base qui protège les données.
 */
@Module
@InstallIn(SingletonComponent::class)
object SupabaseModule {

    private const val SESSION_PREFS_NAME = "supabase_session"

    @Provides
    @Singleton
    fun provideSessionManager(@ApplicationContext context: Context): SessionManager =
        EncryptedSessionManager(
            EncryptedSharedPreferences.create(
                context,
                SESSION_PREFS_NAME,
                MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            ),
        )

    @Provides
    @Singleton
    fun provideSupabaseClient(sessionManager: SessionManager): SupabaseClient = createSupabaseClient(
        supabaseUrl = BuildConfig.SUPABASE_URL,
        supabaseKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY,
    ) {
        install(Auth) {
            this.sessionManager = sessionManager
        }
        // Le SDK vise `public` par défaut : on le remplace par `feuillet` pour qu'une requête qui
        // oublierait de désigner son schéma ne touche jamais celui d'une autre application.
        install(Postgrest) {
            defaultSchema = "feuillet"
        }
        install(Realtime)
        install(Functions)
    }
}
