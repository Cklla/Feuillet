package fr.cklla.feuillet.data.remote.mangabaka

import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Query

/** API publique de MangaBaka (sans clé). La réponse est lue à la main par [MangaBakaParser]. */
interface MangaBakaApi {

    @GET("v2/series/search")
    suspend fun search(
        @Query("q") query: String,
        /** Types demandés ; un paramètre répété par valeur (`type=manga&type=manhwa`). */
        @Query("type") types: List<String>,
        @Query("limit") limit: Int,
    ): ResponseBody
}
