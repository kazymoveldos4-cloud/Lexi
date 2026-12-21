package kz.lexi.data.network.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.*

@Serializable class Credentials(val email: String, val password: String)
@Serializable class Code(val email: String, val token: String, val type: String)
@Serializable class Address(val email: String, val type: String? = null)
@Serializable class Rotation(@SerialName("refresh_token") val refresh: String)
@Serializable class Password(val password: String)
@Serializable class Identity(
    val id: String,
    @SerialName("email_confirmed_at") val confirmed: String? = null,
    @SerialName("is_anonymous") val anonymous: Boolean = false,
)
@Serializable class Grant(
    @SerialName("access_token") val access: String? = null,
    @SerialName("refresh_token") val refresh: String? = null,
    @SerialName("expires_in") val lifetime: Long? = null,
    @SerialName("expires_at") val expiry: Long? = null,
    val user: Identity? = null,
    val id: String? = null,
)
@Serializable internal class AuthProblem(
    @SerialName("error_code") val code: String? = null,
    val error: String? = null,
)

interface AuthApi {
    @POST("signup") suspend fun signup(@Body input: Credentials): Response<Grant>
    @POST("verify") suspend fun verify(@Body input: Code): Response<Grant>
    @POST("token?grant_type=password") suspend fun login(@Body input: Credentials): Response<Grant>
    @POST("token?grant_type=refresh_token") suspend fun refresh(@Body input: Rotation): Response<Grant>
    @GET("user") suspend fun user(@Header("Authorization") bearer: String): Response<Identity>
    @POST("logout?scope=local") suspend fun logout(@Header("Authorization") bearer: String): Response<Unit>
    @POST("recover") suspend fun recover(@Body input: Address): Response<Unit>
    @POST("resend") suspend fun resend(@Body input: Address): Response<Unit>
    @PUT("user") suspend fun change(@Header("Authorization") bearer: String, @Body input: Password): Response<Identity>
}
