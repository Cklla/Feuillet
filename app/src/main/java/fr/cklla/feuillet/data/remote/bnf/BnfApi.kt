package fr.cklla.feuillet.data.remote.bnf

import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Query

/** SRU du Catalogue général de la BnF (sans clé), notices en UNIMARC. */
interface BnfApi {

    @GET("api/SRU?version=1.2&operation=searchRetrieve&recordSchema=unimarcXchange")
    suspend fun search(
        @Query("query") query: String,
        @Query("maximumRecords") maximumRecords: Int,
    ): ResponseBody
}
