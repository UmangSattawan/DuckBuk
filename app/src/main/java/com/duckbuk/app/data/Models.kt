package com.duckbuk.app.data

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import org.webrtc.VideoTrack

object UsernameSanitizer {
    private val ALLOWED_REGEX = Regex("[^a-z0-9._]")

    /**
     * Instagram-style username sanitizer:
     * lowercase only, no spaces, only letters, numbers, dots, and underscores.
     */
    fun sanitize(raw: String): String {
        return raw.lowercase()
            .replace(" ", "")
            .replace(ALLOWED_REGEX, "")
            .take(24)
    }

    fun isValid(username: String): Boolean {
        if (username.length < 3 || username.length > 24) return false
        if (username.startsWith(".") || username.endsWith(".")) return false
        if (username.contains("..")) return false
        return username.all { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' }
    }
}

@JsonClass(generateAdapter = true)
data class BootstrapResponse(
    @Json(name = "valid") val valid: Boolean = false,
    @Json(name = "message") val message: String? = null,
    @Json(name = "api_prefix") val apiPrefix: String? = null
)

@JsonClass(generateAdapter = true)
data class UserProfile(
    @Json(name = "device_id") val deviceId: String = "",
    @Json(name = "username") val username: String = "",
    @Json(name = "display_name") val displayName: String? = null,
    @Json(name = "avatar_url") val avatarUrl: String? = null
) {
    val effectiveDisplayName: String
        get() = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: username
}

@JsonClass(generateAdapter = true)
data class SavedRoom(
    @Json(name = "room_id") val roomId: String = "",
    @Json(name = "room_name") val roomName: String = "",
    @Json(name = "owner_id") val ownerId: String? = null,
    @Json(name = "is_private") val isPrivate: Boolean = false,
    @Json(name = "is_closed") val isClosed: Boolean = false
) {
    fun isOwnedBy(myDeviceId: String): Boolean {
        if (myDeviceId.isBlank()) return true
        return ownerId.isNullOrBlank() || ownerId == myDeviceId
    }
}

@JsonClass(generateAdapter = true)
data class AutoLoginResponse(
    @Json(name = "registered") val registered: Boolean = false,
    @Json(name = "user") val user: UserProfile? = null,
    @Json(name = "saved_rooms") val savedRooms: List<SavedRoom> = emptyList()
)

@JsonClass(generateAdapter = true)
data class CheckUsernameResponse(
    @Json(name = "available") val available: Boolean = false,
    @Json(name = "reason") val reason: String? = null
)

@JsonClass(generateAdapter = true)
data class CheckRoomResponse(
    @Json(name = "exists") val exists: Boolean? = null,
    @Json(name = "valid") val valid: Boolean? = null,
    @Json(name = "room_id") val roomId: String? = null,
    @Json(name = "room_name") val roomName: String? = null,
    @Json(name = "owner_id") val ownerId: String? = null,
    @Json(name = "is_private") val isPrivate: Boolean? = null,
    @Json(name = "is_active") val isActive: Boolean? = null,
    @Json(name = "active_count") val activeCount: Int? = null
)

@JsonClass(generateAdapter = true)
data class ProfileResponse(
    @Json(name = "success") val success: Boolean = false,
    @Json(name = "user") val user: UserProfile? = null,
    @Json(name = "detail") val detail: String? = null
)

@JsonClass(generateAdapter = true)
data class SearchUser(
    @Json(name = "device_id") val deviceId: String = "",
    @Json(name = "username") val username: String = "",
    @Json(name = "display_name") val displayName: String? = null,
    @Json(name = "is_online") val isOnline: Boolean = false,
    @Json(name = "avatar_url") val avatarUrl: String? = null
) {
    val effectiveDisplayName: String
        get() = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: username
}

@JsonClass(generateAdapter = true)
data class SearchUsersResponse(
    @Json(name = "users") val users: List<SearchUser> = emptyList()
)

@JsonClass(generateAdapter = true)
data class FriendUser(
    @Json(name = "device_id") val deviceId: String = "",
    @Json(name = "username") val username: String = "",
    @Json(name = "display_name") val displayName: String? = null,
    @Json(name = "avatar_url") val avatarUrl: String? = null,
    @Json(name = "is_online") val isOnline: Boolean = false
) {
    val effectiveDisplayName: String
        get() = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: username
}

@JsonClass(generateAdapter = true)
data class FriendRequest(
    @Json(name = "request_id") val requestId: String = "",
    @Json(name = "from_id") val fromId: String = "",
    @Json(name = "from_username") val fromUsername: String = "",
    @Json(name = "from_display_name") val fromDisplayName: String? = null,
    @Json(name = "from_avatar_url") val fromAvatarUrl: String? = null
) {
    val effectiveFromDisplayName: String
        get() = fromDisplayName?.trim()?.takeIf { it.isNotEmpty() } ?: fromUsername
}

@JsonClass(generateAdapter = true)
data class FriendsListResponse(
    @Json(name = "friends") val friends: List<FriendUser> = emptyList(),
    @Json(name = "incoming_requests") val incomingRequests: List<FriendRequest> = emptyList(),
    @Json(name = "outgoing_requests") val outgoingRequests: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class RoomInvite(
    @Json(name = "invite_id") val inviteId: String = "",
    @Json(name = "from_id") val fromId: String = "",
    @Json(name = "from_username") val fromUsername: String = "",
    @Json(name = "from_display_name") val fromDisplayName: String? = null,
    @Json(name = "from_avatar_url") val fromAvatarUrl: String? = null,
    @Json(name = "room_id") val roomId: String = "",
    @Json(name = "room_name") val roomName: String = "",
    @Json(name = "invite_type") val inviteType: String = "room",
    @Json(name = "is_expired") val isExpired: Boolean = false
) {
    val isPrivateCall: Boolean
        get() = inviteType.equals("private_call", ignoreCase = true) ||
            inviteType.equals("private", ignoreCase = true) ||
            roomName.startsWith("Private Call", ignoreCase = true) ||
            roomName.startsWith("Private Chat", ignoreCase = true)

    val effectiveFromDisplayName: String
        get() = fromDisplayName?.trim()?.takeIf { it.isNotEmpty() } ?: fromUsername
}

@JsonClass(generateAdapter = true)
data class InvitesListResponse(
    @Json(name = "invites") val invites: List<RoomInvite> = emptyList()
)

@JsonClass(generateAdapter = true)
data class InviteRespondResponse(
    @Json(name = "success") val success: Boolean = false,
    @Json(name = "room_id") val roomId: String? = null,
    @Json(name = "room_name") val roomName: String? = null,
    @Json(name = "is_private") val isPrivate: Boolean? = null
)

@JsonClass(generateAdapter = true)
data class CreateRoomResponse(
    @Json(name = "room_id") val roomId: String = "",
    @Json(name = "room_name") val roomName: String = "",
    @Json(name = "owner_id") val ownerId: String = "",
    @Json(name = "is_private") val isPrivate: Boolean = false
)

@JsonClass(generateAdapter = true)
data class GenericSuccessResponse(
    @Json(name = "success") val success: Boolean = true,
    @Json(name = "detail") val detail: String? = null,
    @Json(name = "message") val message: String? = null
)

data class RoomPeer(
    val deviceId: String,
    val username: String,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val muted: Boolean = false,
    val screen: Boolean = false,
    val isSpeaking: Boolean = false
) {
    val effectiveDisplayName: String
        get() = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: username
}

enum class LocalVideoMode {
    NONE,
    SCREEN,
    CAMERA
}

data class ActiveVideoStream(
    val peerId: String,
    val username: String,
    val displayName: String? = null,
    val avatarUrl: String?,
    val videoTrack: VideoTrack?,
    val isLocal: Boolean,
    val isCamera: Boolean = false
) {
    val effectiveDisplayName: String
        get() = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: username
}

enum class PresenceStatus {
    ONLINE,
    RECONNECTING,
    OFFLINE
}

sealed interface UsernameCheckState {
    data object Idle : UsernameCheckState
    data object Checking : UsernameCheckState
    data object Available : UsernameCheckState
    data class Unavailable(val reason: String) : UsernameCheckState
    data class ServerError(val detail: String) : UsernameCheckState
}

enum class ScreenShareQuality(val shortSide: Int, val fps: Int, val label: String) {
    SD_480P(shortSide = 480, fps = 24, label = "480p")
}
