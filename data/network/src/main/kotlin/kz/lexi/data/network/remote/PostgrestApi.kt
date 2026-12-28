package kz.lexi.data.network.remote

import retrofit2.Response
import retrofit2.http.*

internal interface PostgrestApi {
    @GET("user_profiles")
    suspend fun readProfile(
        @Header("Authorization") bearer: String,
        @QueryMap filters: Map<String, String>,
    ): Response<List<ProfileDto>>

    @POST("user_profiles")
    @Headers("Prefer: return=representation")
    suspend fun createProfile(
        @Header("Authorization") bearer: String,
        @QueryMap filters: Map<String, String>,
        @Body input: CreateProfile,
    ): Response<List<ProfileDto>>

    @PATCH("user_profiles")
    @Headers("Prefer: return=representation")
    suspend fun editProfile(
        @Header("Authorization") bearer: String,
        @QueryMap filters: Map<String, String>,
        @Body input: EditProfile,
    ): Response<List<ProfileDto>>

    @GET("user_settings")
    suspend fun readSettings(
        @Header("Authorization") bearer: String,
        @QueryMap filters: Map<String, String>,
    ): Response<List<SettingsDto>>

    @POST("user_settings")
    @Headers("Prefer: return=representation")
    suspend fun createSettings(
        @Header("Authorization") bearer: String,
        @QueryMap filters: Map<String, String>,
        @Body input: CreateSettings,
    ): Response<List<SettingsDto>>

    @PATCH("user_settings")
    @Headers("Prefer: return=representation")
    suspend fun editSettings(
        @Header("Authorization") bearer: String,
        @QueryMap filters: Map<String, String>,
        @Body input: EditSettings,
    ): Response<List<SettingsDto>>

    @GET("learning_preferences")
    suspend fun readPreference(
        @Header("Authorization") bearer: String,
        @QueryMap filters: Map<String, String>,
    ): Response<List<PreferenceDto>>

    @POST("learning_preferences")
    @Headers("Prefer: return=representation")
    suspend fun createPreference(
        @Header("Authorization") bearer: String,
        @QueryMap filters: Map<String, String>,
        @Body input: CreatePreference,
    ): Response<List<PreferenceDto>>

    @PATCH("learning_preferences")
    @Headers("Prefer: return=representation")
    suspend fun editPreference(
        @Header("Authorization") bearer: String,
        @QueryMap filters: Map<String, String>,
        @Body input: EditPreference,
    ): Response<List<PreferenceDto>>

    @GET("words")
    suspend fun readWord(
        @Header("Authorization") bearer: String,
        @QueryMap filters: Map<String, String>,
    ): Response<List<WordDto>>

    @POST("words")
    @Headers("Prefer: return=representation")
    suspend fun createWord(
        @Header("Authorization") bearer: String,
        @QueryMap filters: Map<String, String>,
        @Body input: CreateWord,
    ): Response<List<WordDto>>

    @PATCH("words")
    @Headers("Prefer: return=representation")
    suspend fun editWord(
        @Header("Authorization") bearer: String,
        @QueryMap filters: Map<String, String>,
        @Body input: EditWord,
    ): Response<List<WordDto>>

    @PATCH("words")
    @Headers("Prefer: return=representation")
    suspend fun deleteWord(
        @Header("Authorization") bearer: String,
        @QueryMap filters: Map<String, String>,
        @Body input: DeleteWord,
    ): Response<List<WordDto>>

    @GET("word_progress")
    suspend fun readProgress(
        @Header("Authorization") bearer: String,
        @QueryMap filters: Map<String, String>,
    ): Response<List<ProgressDto>>

    @GET("learning_sessions")
    suspend fun readSession(
        @Header("Authorization") bearer: String,
        @QueryMap filters: Map<String, String>,
    ): Response<List<SessionDto>>

    @POST("learning_sessions")
    @Headers("Prefer: return=representation")
    suspend fun createSession(
        @Header("Authorization") bearer: String,
        @QueryMap filters: Map<String, String>,
        @Body input: CreateSession,
    ): Response<List<SessionDto>>

    @GET("review_history")
    suspend fun readReview(
        @Header("Authorization") bearer: String,
        @QueryMap filters: Map<String, String>,
    ): Response<List<ReviewDto>>

    @POST("rpc/commit_review")
    suspend fun commit(@Header("Authorization") bearer: String, @Body input: CommitReview): Response<ReceiptDto>

    @POST("rpc/finish_session")
    suspend fun finish(@Header("Authorization") bearer: String, @Body input: FinishSession): Response<SessionDto>
}
