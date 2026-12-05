package fr.cklla.feuillet.di

import android.os.SystemClock
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import fr.cklla.feuillet.data.remote.bnf.BnfApi
import fr.cklla.feuillet.data.remote.bnf.BnfCatalog
import fr.cklla.feuillet.data.remote.googlebooks.GoogleBooksApi
import fr.cklla.feuillet.data.remote.googlebooks.SupabaseGoogleBooksApi
import fr.cklla.feuillet.data.remote.mangabaka.MangaBakaApi
import fr.cklla.feuillet.data.remote.mangabaka.MangaBakaCatalog
import fr.cklla.feuillet.data.remote.mangabaka.RequestBudget
import fr.cklla.feuillet.data.remote.translation.SupabaseSynopsisTranslator
import fr.cklla.feuillet.domain.repository.SynopsisTranslator
import fr.cklla.feuillet.data.search.BookSearchRepositoryImpl
import fr.cklla.feuillet.domain.repository.BookSearchRepository
import fr.cklla.feuillet.domain.util.TimeSource
import io.github.jan.supabase.SupabaseClient
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/**
 * Accès aux catalogues de livres. Ces appels n'emportent ni jeton ni identifiant de compte : la BnF
 * et MangaBaka sont publiques et sans clé. Les en-têtes se limitent à un nom d'application générique.
 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    private const val BNF_BASE_URL = "https://catalogue.bnf.fr/"
    private const val MANGABAKA_BASE_URL = "https://api.mangabaka.org/"

    @Provides
    @Singleton
    fun provideCatalogHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        // Une redirection de https vers http ne serait pas suivie.
        .followSslRedirects(false)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", "Feuillet-Android").build())
        }
        .build()

    @Provides
    @Singleton
    fun provideBnfApi(client: OkHttpClient): BnfApi =
        Retrofit.Builder().baseUrl(BNF_BASE_URL).client(client).build().create(BnfApi::class.java)

    @Provides
    @Singleton
    fun provideMangaBakaApi(client: OkHttpClient): MangaBakaApi =
        Retrofit.Builder().baseUrl(MANGABAKA_BASE_URL).client(client).build().create(MangaBakaApi::class.java)

    @Provides
    @Singleton
    fun provideBnfCatalog(api: BnfApi): BnfCatalog = BnfCatalog(api)

    @Provides
    @Singleton
    fun provideMangaBakaCatalog(api: MangaBakaApi): MangaBakaCatalog =
        // Horloge monotone : un changement d'heure du téléphone ne doit pas rouvrir ni fermer la fenêtre.
        MangaBakaCatalog(api, RequestBudget(now = SystemClock::elapsedRealtime))

    @Provides
    @Singleton
    fun provideGoogleBooksApi(client: SupabaseClient): GoogleBooksApi =
        SupabaseGoogleBooksApi(client, RequestBudget(now = SystemClock::elapsedRealtime))

    @Provides
    @Singleton
    fun provideSynopsisTranslator(client: SupabaseClient): SynopsisTranslator =
        // Une traduction coûte : au plus 5 demandes par minute, très au-dessus d'un usage réel (un
        // déroulé à la fois) et assez bas pour qu'une boucle ne vide pas le plafond de dépense.
        SupabaseSynopsisTranslator(client, RequestBudget(maxPerWindow = 5, now = SystemClock::elapsedRealtime))

    @Provides
    @Singleton
    fun provideBookSearchRepository(
        bnf: BnfCatalog,
        mangaBaka: MangaBakaCatalog,
        googleBooks: GoogleBooksApi,
        time: TimeSource,
    ): BookSearchRepository = BookSearchRepositoryImpl(bnf, mangaBaka, googleBooks, time)
}
