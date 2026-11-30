package com.duckbuk.app.data

import com.duckbuk.app.network.DuckBukApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import retrofit2.Response

sealed interface ApiResult<out T> {
    data class Success<T>(val data: T) : ApiResult<T>
    data class Error(
        val message: String,
        val httpCode: Int? = null,
        val isUserNotFound: Boolean = false
    ) : ApiResult<Nothing>
}

class DuckBukRepository(
    private val api: DuckBukApi,
    val preferences: SessionPreferences
) {
    @Volatile
    private var cachedApiPrefix: String = ""

    private val _userWipedEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val userWipedEvents: SharedFlow<String> = _userWipedEvents.asSharedFlow()

    suspend fun loadSavedApiPrefix(): String {
        if (cachedApiPrefix.isBlank()) {
            cachedApiPrefix = preferences.getApiPrefix()
        }
        return cachedApiPrefix
    }

    suspend fun triggerUserWipeRecovery(reason: String = "Session reset by server") {
        preferences.clearUserProfile()
        _userWipedEvents.tryEmit(reason)
    }

    private suspend fun mergeLocalDisplayName(user: UserProfile): UserProfile {
        val serverDisplay = user.displayName?.trim()
        if (!serverDisplay.isNullOrEmpty()) {
            preferences.saveUserProfile(user)
            return user
        }
        val localDisplay = preferences.getLocalDisplayName()
        return if (!localDisplay.isNullOrBlank()) {
            user.copy(displayName = localDisplay)
        } else {
            user
        }
    }

    suspend fun bootstrap(): ApiResult<BootstrapResponse> {
        return try {
            val response = api.bootstrap(AppConfig.APP_VERSION)
            if (response.isSuccessful) {
                val body = response.body()
                    ?: return ApiResult.Error(DuckBukApi.SERVER_STARTING_MSG, response.code())
                if (body.valid) {
                    val normalized = AppConfig.normalizePrefix(body.apiPrefix)
                    cachedApiPrefix = normalized
                    preferences.saveApiPrefix(normalized)
                }
                ApiResult.Success(body)
            } else {
                val detail = extractSafeErrorDetail(response)
                ApiResult.Error(detail, response.code())
            }
        } catch (e: Exception) {
            ApiResult.Error(sanitizeException(e))
        }
    }

    suspend fun autoLogin(deviceId: String): ApiResult<AutoLoginResponse> {
        val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/auth/auto-login")
        val fcmToken = preferences.getFcmToken().takeIf { it.isNotBlank() }
        return when (val result = executeCall { api.autoLogin(url, deviceId, fcmToken) }) {
            is ApiResult.Success -> {
                if (result.data.registered && result.data.user != null) {
                    val mergedUser = mergeLocalDisplayName(result.data.user)
                    preferences.saveUserProfile(mergedUser)
                    if (!fcmToken.isNullOrBlank()) {
                        runCatching { syncFcmToken(deviceId, fcmToken) }
                    }
                    ApiResult.Success(result.data.copy(user = mergedUser))
                } else {
                    preferences.clearUserProfile()
                    result
                }
            }
            is ApiResult.Error -> result
        }
    }

    suspend fun syncFcmToken(deviceId: String, fcmToken: String): ApiResult<GenericSuccessResponse> {
        val cleanToken = fcmToken.trim()
        if (deviceId.isBlank() || cleanToken.isBlank()) {
            return ApiResult.Error("Missing deviceId or FCM token")
        }
        preferences.saveFcmToken(cleanToken)
        val prefix = loadSavedApiPrefix()
        if (prefix.isBlank()) return ApiResult.Error("API prefix not loaded yet")
        val url = AppConfig.buildRestUrl(prefix, "/auth/fcm-token")
        return executeCall { api.saveFcmToken(url, deviceId, cleanToken) }
    }

    suspend fun checkUsername(username: String): UsernameCheckState {
        return try {
            val clean = UsernameSanitizer.sanitize(username)
            if (!UsernameSanitizer.isValid(clean)) {
                return UsernameCheckState.Unavailable("Use 3-24 lowercase letters, numbers, . or _")
            }
            val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/auth/check-username")
            val response = api.checkUsername(url, clean)
            if (response.isSuccessful) {
                val body = response.body()
                if (body == null) {
                    UsernameCheckState.ServerError(DuckBukApi.SERVER_STARTING_MSG)
                } else if (body.available) {
                    UsernameCheckState.Available
                } else {
                    UsernameCheckState.Unavailable(body.reason ?: "Username is already taken")
                }
            } else {
                val detail = extractSafeErrorDetail(response)
                UsernameCheckState.ServerError(detail)
            }
        } catch (e: Exception) {
            UsernameCheckState.ServerError(sanitizeException(e))
        }
    }

    suspend fun register(
        deviceId: String,
        username: String,
        displayName: String,
        photoBytes: ByteArray?
    ): ApiResult<ProfileResponse> {
        val cleanUsername = UsernameSanitizer.sanitize(username)
        val cleanDisplayName = displayName.trim().ifEmpty { cleanUsername }
        val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/auth/register")
        val textPlain = "text/plain".toMediaType()
        val devicePart = deviceId.toRequestBody(textPlain)
        val usernamePart = cleanUsername.toRequestBody(textPlain)
        val displayPart = cleanDisplayName.toRequestBody(textPlain)
        val photoPart = photoBytes?.let {
            MultipartBody.Part.createFormData(
                "photo",
                "avatar.jpg",
                it.toRequestBody("image/jpeg".toMediaType())
            )
        }
        return when (val res = executeCall { api.register(url, devicePart, usernamePart, displayPart, photoPart) }) {
            is ApiResult.Success -> {
                preferences.saveLocalDisplayName(cleanDisplayName)
                val returned = res.data.user ?: UserProfile(deviceId, cleanUsername, cleanDisplayName, null)
                val merged = if (returned.displayName.isNullOrBlank()) {
                    returned.copy(displayName = cleanDisplayName)
                } else {
                    returned
                }
                preferences.saveUserProfile(merged)
                ApiResult.Success(res.data.copy(user = merged))
            }
            is ApiResult.Error -> res
        }
    }

    suspend fun deleteAccount(deviceId: String): ApiResult<GenericSuccessResponse> {
        val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/auth/delete-account")
        return executeCall { api.deleteAccount(url, deviceId) }.also { res ->
            if (res is ApiResult.Success) {
                preferences.clearUserProfile()
            }
        }
    }

    suspend fun updateProfile(
        deviceId: String,
        username: String? = null,
        displayName: String? = null,
        photoBytes: ByteArray? = null
    ): ApiResult<ProfileResponse> {
        val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/profile/update")
        val textPlain = "text/plain".toMediaType()
        val devicePart = deviceId.toRequestBody(textPlain)
        val cleanUsername = username?.let { UsernameSanitizer.sanitize(it) }?.takeIf { it.isNotBlank() }
        val cleanDisplay = displayName?.trim()?.takeIf { it.isNotBlank() }
        val usernamePart = cleanUsername?.toRequestBody(textPlain)
        val displayPart = cleanDisplay?.toRequestBody(textPlain)
        val photoPart = photoBytes?.let {
            MultipartBody.Part.createFormData(
                "photo",
                "avatar.jpg",
                it.toRequestBody("image/jpeg".toMediaType())
            )
        }
        return when (val res = executeCall { api.updateProfile(url, devicePart, usernamePart, displayPart, photoPart) }) {
            is ApiResult.Success -> {
                if (cleanDisplay != null) {
                    preferences.saveLocalDisplayName(cleanDisplay)
                }
                val updated = res.data.user?.let { u ->
                    val withDisplay = if (cleanDisplay != null && u.displayName.isNullOrBlank()) {
                        u.copy(displayName = cleanDisplay)
                    } else {
                        mergeLocalDisplayName(u)
                    }
                    preferences.saveUserProfile(withDisplay)
                    withDisplay
                }
                ApiResult.Success(res.data.copy(user = updated))
            }
            is ApiResult.Error -> res
        }
    }

    suspend fun removePhoto(deviceId: String): ApiResult<ProfileResponse> {
        val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/profile/remove-photo")
        return when (val res = executeCall { api.removePhoto(url, deviceId) }) {
            is ApiResult.Success -> {
                val merged = res.data.user?.let { mergeLocalDisplayName(it) }
                if (merged != null) preferences.saveUserProfile(merged)
                ApiResult.Success(res.data.copy(user = merged))
            }
            is ApiResult.Error -> res
        }
    }

    /**
     * Strict / accurate player search: requires at least 3 chars and prioritizes exact username
     * matches first so short/fuzzy queries don't flood unrelated players.
     */
    suspend fun searchUsersExact(rawQuery: String): ApiResult<List<SearchUser>> {
        val trimmed = rawQuery.trim().removePrefix("@")
        if (trimmed.length < 3) {
            return ApiResult.Success(emptyList())
        }
        val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/users/search")
        return when (val res = executeCall { api.searchUsers(url, trimmed) }) {
            is ApiResult.Success -> {
                val qLower = trimmed.lowercase()
                val exact = res.data.users.filter {
                    it.username.equals(qLower, ignoreCase = true)
                }
                val filtered = if (exact.isNotEmpty()) {
                    exact
                } else {
                    // Only allow tight prefix match on username or exact display name match
                    res.data.users.filter { u ->
                        u.username.lowercase().startsWith(qLower) ||
                            u.effectiveDisplayName.equals(trimmed, ignoreCase = true)
                    }.sortedBy { it.username.length }
                }
                ApiResult.Success(filtered)
            }
            is ApiResult.Error -> res
        }
    }

    // Friends & Friend Requests
    suspend fun listFriends(deviceId: String): ApiResult<FriendsListResponse> {
        val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/friends/list")
        return executeCall { api.listFriends(url, deviceId) }
    }

    suspend fun sendFriendRequest(fromId: String, toId: String): ApiResult<GenericSuccessResponse> {
        val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/friends/request")
        return executeCall { api.sendFriendRequest(url, fromId, toId) }
    }

    suspend fun respondFriendRequest(
        deviceId: String,
        requestId: String,
        action: String
    ): ApiResult<GenericSuccessResponse> {
        val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/friends/respond")
        return executeCall { api.respondFriendRequest(url, deviceId, requestId, action) }
    }

    suspend fun removeFriend(deviceId: String, friendId: String): ApiResult<GenericSuccessResponse> {
        val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/friends/$friendId")
        return executeCall { api.removeFriend(url, deviceId) }
    }

    suspend fun listInvites(deviceId: String): ApiResult<List<RoomInvite>> {
        val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/invites/list")
        return when (val res = executeCall { api.listInvites(url, deviceId) }) {
            is ApiResult.Success -> ApiResult.Success(res.data.invites)
            is ApiResult.Error -> res
        }
    }

    suspend fun sendInvite(
        fromId: String,
        toId: String,
        roomId: String,
        inviteType: String = "room"
    ): ApiResult<GenericSuccessResponse> {
        val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/invites/send")
        return executeCall { api.sendInvite(url, fromId, toId, roomId, inviteType) }
    }

    suspend fun respondInvite(
        deviceId: String,
        inviteId: String,
        action: String
    ): ApiResult<InviteRespondResponse> {
        val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/invites/respond")
        return executeCall { api.respondInvite(url, deviceId, inviteId, action) }
    }

    suspend fun createRoom(
        deviceId: String,
        roomName: String,
        isPrivate: Boolean = false
    ): ApiResult<CreateRoomResponse> {
        val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/rooms/create")
        return executeCall { api.createRoom(url, deviceId, roomName, isPrivate) }
    }

    suspend fun checkRoom(roomId: String): ApiResult<CheckRoomResponse> {
        val cleanId = roomId.trim()
        val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/rooms/check/$cleanId")
        val res = executeCall { api.checkRoom(url) }
        return when (res) {
            is ApiResult.Success -> {
                if (res.data.exists == false || res.data.valid == false) {
                    ApiResult.Error("Room does not exist or was closed", httpCode = 404)
                } else {
                    res
                }
            }
            is ApiResult.Error -> res
        }
    }

    suspend fun deleteRoom(roomId: String, deviceId: String): ApiResult<GenericSuccessResponse> {
        val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/rooms/$roomId")
        return executeCall { api.deleteRoom(url, deviceId) }
    }

    suspend fun removeSavedRoom(deviceId: String, roomId: String): ApiResult<GenericSuccessResponse> {
        val cleanId = roomId.trim()
        if (deviceId.isBlank() || cleanId.isBlank()) {
            return ApiResult.Error("Missing deviceId or roomId")
        }
        val url = AppConfig.buildRestUrl(loadSavedApiPrefix(), "/rooms/remove-saved")
        return executeCall { api.removeSavedRoom(url, deviceId, cleanId) }
    }

    private suspend fun <T> executeCall(call: suspend () -> Response<T>): ApiResult<T> {
        return try {
            val response = call()
            if (response.isSuccessful) {
                val body = response.body()
                if (body != null) {
                    ApiResult.Success(body)
                } else {
                    ApiResult.Error(DuckBukApi.SERVER_STARTING_MSG, response.code())
                }
            } else {
                val detail = extractSafeErrorDetail(response)
                val isWiped = response.code() == 404 &&
                    (detail.contains("User not found", ignoreCase = true) ||
                        detail.contains("not registered", ignoreCase = true))
                if (isWiped) {
                    triggerUserWipeRecovery(detail)
                }
                ApiResult.Error(
                    message = detail,
                    httpCode = response.code(),
                    isUserNotFound = isWiped
                )
            }
        } catch (e: Exception) {
            ApiResult.Error(sanitizeException(e))
        }
    }

    private fun extractSafeErrorDetail(response: Response<*>): String {
        val contentType = response.headers()["Content-Type"]
        val raw = runCatching { response.errorBody()?.string() }.getOrNull().orEmpty().trim()
        if (DuckBukApi.looksLikeHtml(contentType, raw)) {
            return DuckBukApi.SERVER_STARTING_MSG
        }
        if (response.code() == 502 || response.code() == 503 || response.code() == 504) {
            return DuckBukApi.SERVER_STARTING_MSG
        }
        if (raw.isBlank()) {
            return response.message().ifBlank { "Request failed (HTTP ${response.code()})" }
        }
        val parsed = runCatching {
            val json = JSONObject(raw)
            json.optString("detail").ifBlank {
                json.optString("message").ifBlank {
                    json.optString("reason").ifBlank { raw }
                }
            }
        }.getOrElse { raw }

        return if (DuckBukApi.looksLikeHtml(null, parsed)) {
            DuckBukApi.SERVER_STARTING_MSG
        } else {
            parsed.take(220)
        }
    }

    private fun sanitizeException(e: Exception): String {
        val msg = e.localizedMessage.orEmpty()
        return when {
            msg.isBlank() -> "Network error. Please check your connection."
            DuckBukApi.looksLikeHtml(null, msg) -> DuckBukApi.SERVER_STARTING_MSG
            msg.contains("Expected BEGIN_OBJECT", ignoreCase = true) ||
                msg.contains("JsonDataException", ignoreCase = true) ||
                msg.contains("JsonEncodingException", ignoreCase = true) -> DuckBukApi.SERVER_STARTING_MSG
            else -> msg.take(180)
        }
    }
}
