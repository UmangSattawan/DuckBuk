package com.duckbuk.app.network

import com.duckbuk.app.data.AppConfig
import com.duckbuk.app.data.AutoLoginResponse
import com.duckbuk.app.data.BootstrapResponse
import com.duckbuk.app.data.CheckRoomResponse
import com.duckbuk.app.data.CheckUsernameResponse
import com.duckbuk.app.data.CreateRoomResponse
import com.duckbuk.app.data.FriendsListResponse
import com.duckbuk.app.data.GenericSuccessResponse
import com.duckbuk.app.data.InviteRespondResponse
import com.duckbuk.app.data.InvitesListResponse
import com.duckbuk.app.data.ProfileResponse
import com.duckbuk.app.data.SearchUsersResponse
import com.squareup.moshi.Moshi
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.DELETE
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Query
import retrofit2.http.Url
import java.util.concurrent.TimeUnit

interface DuckBukApi {

    @GET("bootstrap")
    suspend fun bootstrap(
        @Query("v") version: String = AppConfig.APP_VERSION
    ): Response<BootstrapResponse>

    @FormUrlEncoded
    @POST
    suspend fun autoLogin(
        @Url url: String,
        @Field("device_id") deviceId: String,
        @Field("fcm_token") fcmToken: String? = null
    ): Response<AutoLoginResponse>

    @FormUrlEncoded
    @POST
    suspend fun saveFcmToken(
        @Url url: String,
        @Field("device_id") deviceId: String,
        @Field("fcm_token") fcmToken: String
    ): Response<GenericSuccessResponse>

    @GET
    suspend fun checkUsername(
        @Url url: String,
        @Query("username") username: String
    ): Response<CheckUsernameResponse>

    @Multipart
    @POST
    suspend fun register(
        @Url url: String,
        @Part("device_id") deviceId: RequestBody,
        @Part("username") username: RequestBody,
        @Part("display_name") displayName: RequestBody?,
        @Part photo: MultipartBody.Part?
    ): Response<ProfileResponse>

    @DELETE
    suspend fun deleteAccount(
        @Url url: String,
        @Query("device_id") deviceId: String
    ): Response<GenericSuccessResponse>

    @Multipart
    @POST
    suspend fun updateProfile(
        @Url url: String,
        @Part("device_id") deviceId: RequestBody,
        @Part("username") username: RequestBody?,
        @Part("display_name") displayName: RequestBody?,
        @Part photo: MultipartBody.Part?
    ): Response<ProfileResponse>

    @FormUrlEncoded
    @POST
    suspend fun removePhoto(
        @Url url: String,
        @Field("device_id") deviceId: String
    ): Response<ProfileResponse>

    @GET
    suspend fun searchUsers(
        @Url url: String,
        @Query("q") query: String
    ): Response<SearchUsersResponse>

    // Friends & Friend Request endpoints
    @GET
    suspend fun listFriends(
        @Url url: String,
        @Query("device_id") deviceId: String
    ): Response<FriendsListResponse>

    @FormUrlEncoded
    @POST
    suspend fun sendFriendRequest(
        @Url url: String,
        @Field("from_id") fromId: String,
        @Field("to_id") toId: String
    ): Response<GenericSuccessResponse>

    @FormUrlEncoded
    @POST
    suspend fun respondFriendRequest(
        @Url url: String,
        @Field("device_id") deviceId: String,
        @Field("request_id") requestId: String,
        @Field("action") action: String
    ): Response<GenericSuccessResponse>

    @DELETE
    suspend fun removeFriend(
        @Url url: String,
        @Query("device_id") deviceId: String
    ): Response<GenericSuccessResponse>

    @GET
    suspend fun listInvites(
        @Url url: String,
        @Query("device_id") deviceId: String
    ): Response<InvitesListResponse>

    @FormUrlEncoded
    @POST
    suspend fun sendInvite(
        @Url url: String,
        @Field("from_id") fromId: String,
        @Field("to_id") toId: String,
        @Field("room_id") roomId: String,
        @Field("invite_type") inviteType: String = "room"
    ): Response<GenericSuccessResponse>

    @FormUrlEncoded
    @POST
    suspend fun respondInvite(
        @Url url: String,
        @Field("device_id") deviceId: String,
        @Field("invite_id") inviteId: String,
        @Field("action") action: String
    ): Response<InviteRespondResponse>

    @FormUrlEncoded
    @POST
    suspend fun createRoom(
        @Url url: String,
        @Field("device_id") deviceId: String,
        @Field("room_name") roomName: String,
        @Field("is_private") isPrivate: Boolean = false
    ): Response<CreateRoomResponse>

    @GET
    suspend fun checkRoom(
        @Url url: String
    ): Response<CheckRoomResponse>

    @DELETE
    suspend fun deleteRoom(
        @Url url: String,
        @Query("device_id") deviceId: String
    ): Response<GenericSuccessResponse>

    @FormUrlEncoded
    @POST
    suspend fun removeSavedRoom(
        @Url url: String,
        @Field("device_id") deviceId: String,
        @Field("room_id") roomId: String
    ): Response<GenericSuccessResponse>

    companion object {
        const val SERVER_STARTING_MSG =
            "Server is starting up, please try again in a few seconds."

        fun looksLikeHtml(contentType: String?, bodyText: String): Boolean {
            if (contentType != null && contentType.contains("text/html", ignoreCase = true)) {
                return true
            }
            val sample = bodyText.trimStart().take(300).lowercase()
            return sample.startsWith("<!doctype") ||
                sample.startsWith("<html") ||
                sample.contains("<html") ||
                sample.contains("<head") ||
                sample.contains("<body") ||
                sample.contains("<title>")
        }

        fun createOkHttpClient(): OkHttpClient {
            val authHeaderInterceptor = Interceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("v", AppConfig.APP_VERSION)
                    .header("token", AppConfig.API_TOKEN)
                    .build()
                chain.proceed(request)
            }

            val safeHtmlInterceptor = Interceptor { chain ->
                val response = chain.proceed(chain.request())
                val contentType = response.header("Content-Type")
                val body = response.body
                if (body != null && (!response.isSuccessful || contentType?.contains("text/html", true) == true)) {
                    val peek = runCatching { response.peekBody(4096).string() }.getOrDefault("")
                    if (looksLikeHtml(contentType, peek)) {
                        val safeJson = JSONObject()
                            .put("detail", SERVER_STARTING_MSG)
                            .toString()
                        val safeCode = if (response.isSuccessful) 503 else response.code
                        return@Interceptor response.newBuilder()
                            .code(safeCode)
                            .header("Content-Type", "application/json; charset=utf-8")
                            .body(safeJson.toResponseBody("application/json; charset=utf-8".toMediaType()))
                            .build()
                    }
                }
                response
            }

            return OkHttpClient.Builder()
                .addInterceptor(authHeaderInterceptor)
                .addInterceptor(safeHtmlInterceptor)
                .pingInterval(10, TimeUnit.SECONDS)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .writeTimeout(25, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }

        fun createMoshi(): Moshi = Moshi.Builder().build()

        fun createApi(okHttpClient: OkHttpClient, moshi: Moshi): DuckBukApi {
            return Retrofit.Builder()
                .baseUrl("${AppConfig.BASE_URL}/")
                .client(okHttpClient)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(DuckBukApi::class.java)
        }
    }
}
