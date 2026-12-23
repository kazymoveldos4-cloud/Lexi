package kz.lexi.data.network.api.translation

import kz.lexi.data.network.dto.translation.TranslationDto
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

interface TranslationApi {
    @GET("get")
    suspend fun translate(@Query("q") query: String, @Query("langpair") pair: String): Response<TranslationDto>
}
