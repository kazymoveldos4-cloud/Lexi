package kz.lexi.data.network.api.dictionary

import kz.lexi.data.network.dto.dictionary.EntryDto
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path

interface DictionaryApi {
    @GET("api/v2/entries/en/{word}")
    suspend fun entries(@Path("word") word: String): Response<List<EntryDto>>
}
