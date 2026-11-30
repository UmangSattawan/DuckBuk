package com.duckbuk.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

private val Context.duckBukDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "duckbuk_prefs"
)

class SessionPreferences(private val context: Context) {

    private object Keys {
        val DEVICE_ID = stringPreferencesKey("device_id")
        val API_PREFIX = stringPreferencesKey("api_prefix")
        val USERNAME = stringPreferencesKey("username")
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val AVATAR_URL = stringPreferencesKey("avatar_url")
        val BATTERY_BANNER_DISMISSED = booleanPreferencesKey("battery_banner_dismissed")
        val JOINED_ROOMS_JSON = stringPreferencesKey("joined_rooms_json")
        val DISMISSED_ROOM_IDS = stringSetPreferencesKey("dismissed_room_ids")
        val DYNAMIC_ISLAND_ENABLED = booleanPreferencesKey("dynamic_island_enabled")
        val FCM_TOKEN = stringPreferencesKey("fcm_token")
    }

    suspend fun saveFcmToken(token: String) {
        val clean = token.trim()
        if (clean.isEmpty()) return
        context.duckBukDataStore.edit { prefs ->
            prefs[Keys.FCM_TOKEN] = clean
        }
    }

    suspend fun getFcmToken(): String {
        return context.duckBukDataStore.data.first()[Keys.FCM_TOKEN].orEmpty()
    }

    @SuppressLint("HardwareIds")
    suspend fun getOrCreateDeviceId(): String {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()?.trim().orEmpty()

        val hardwareBasedId = if (androidId.length >= 8 && androidId != "9774d56d682e549c") {
            deriveStableDeviceId(androidId)
        } else {
            null
        }

        val stored = context.duckBukDataStore.data.first()[Keys.DEVICE_ID]
        if (!hardwareBasedId.isNullOrBlank()) {
            if (stored != hardwareBasedId) {
                context.duckBukDataStore.edit { prefs ->
                    prefs[Keys.DEVICE_ID] = hardwareBasedId
                }
            }
            return hardwareBasedId
        }

        if (!stored.isNullOrBlank()) return stored

        val fallback = generateRandomDeviceId()
        context.duckBukDataStore.edit { prefs ->
            if (prefs[Keys.DEVICE_ID].isNullOrBlank()) {
                prefs[Keys.DEVICE_ID] = fallback
            }
        }
        return context.duckBukDataStore.data.first()[Keys.DEVICE_ID] ?: fallback
    }

    suspend fun saveApiPrefix(prefix: String) {
        val normalized = AppConfig.normalizePrefix(prefix)
        context.duckBukDataStore.edit { prefs ->
            prefs[Keys.API_PREFIX] = normalized
        }
    }

    suspend fun getApiPrefix(): String {
        return context.duckBukDataStore.data.first()[Keys.API_PREFIX].orEmpty()
    }

    suspend fun saveUserProfile(user: UserProfile) {
        context.duckBukDataStore.edit { prefs ->
            prefs[Keys.USERNAME] = user.username
            val dn = user.displayName?.trim()
            if (!dn.isNullOrEmpty()) {
                prefs[Keys.DISPLAY_NAME] = dn
            }
            if (user.avatarUrl.isNullOrBlank()) {
                prefs.remove(Keys.AVATAR_URL)
            } else {
                prefs[Keys.AVATAR_URL] = user.avatarUrl
            }
        }
    }

    suspend fun saveLocalDisplayName(displayName: String) {
        val trimmed = displayName.trim()
        context.duckBukDataStore.edit { prefs ->
            if (trimmed.isEmpty()) {
                prefs.remove(Keys.DISPLAY_NAME)
            } else {
                prefs[Keys.DISPLAY_NAME] = trimmed
            }
        }
    }

    suspend fun getLocalDisplayName(): String? {
        return context.duckBukDataStore.data.first()[Keys.DISPLAY_NAME]?.takeIf { it.isNotBlank() }
    }

    suspend fun hasRegisteredUser(): Boolean {
        return !context.duckBukDataStore.data.first()[Keys.USERNAME].isNullOrBlank()
    }

    suspend fun clearUserProfile() {
        context.duckBukDataStore.edit { prefs ->
            prefs.remove(Keys.USERNAME)
            prefs.remove(Keys.DISPLAY_NAME)
            prefs.remove(Keys.AVATAR_URL)
            prefs.remove(Keys.JOINED_ROOMS_JSON)
            prefs.remove(Keys.DISMISSED_ROOM_IDS)
        }
    }

    suspend fun getDismissedRoomIds(): Set<String> {
        return context.duckBukDataStore.data.first()[Keys.DISMISSED_ROOM_IDS] ?: emptySet()
    }

    suspend fun addDismissedRoomId(roomId: String) {
        if (roomId.isBlank()) return
        context.duckBukDataStore.edit { prefs ->
            val current = prefs[Keys.DISMISSED_ROOM_IDS] ?: emptySet()
            prefs[Keys.DISMISSED_ROOM_IDS] = current + roomId
        }
    }

    suspend fun removeDismissedRoomId(roomId: String) {
        if (roomId.isBlank()) return
        context.duckBukDataStore.edit { prefs ->
            val current = prefs[Keys.DISMISSED_ROOM_IDS] ?: emptySet()
            if (current.contains(roomId)) {
                prefs[Keys.DISMISSED_ROOM_IDS] = current - roomId
            }
        }
    }

    suspend fun isDynamicIslandEnabled(): Boolean {
        return context.duckBukDataStore.data.first()[Keys.DYNAMIC_ISLAND_ENABLED] == true
    }

    suspend fun setDynamicIslandEnabled(enabled: Boolean) {
        context.duckBukDataStore.edit { prefs ->
            prefs[Keys.DYNAMIC_ISLAND_ENABLED] = enabled
        }
    }

    suspend fun getJoinedRooms(): List<SavedRoom> {
        val raw = context.duckBukDataStore.data.first()[Keys.JOINED_ROOMS_JSON].orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("room_id")
                    if (id.isNotBlank()) {
                        add(
                            SavedRoom(
                                roomId = id,
                                roomName = obj.optString("room_name").ifBlank { "Voice Room" },
                                ownerId = obj.optString("owner_id").ifBlank { null },
                                isPrivate = false,
                                isClosed = obj.optBoolean("is_closed", false)
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun upsertJoinedRoom(room: SavedRoom) {
        if (room.roomId.isBlank() || room.isPrivate) return
        val current = getJoinedRooms().toMutableList()
        val idx = current.indexOfFirst { it.roomId == room.roomId }
        if (idx >= 0) {
            current[idx] = room
        } else {
            current.add(0, room)
        }
        saveJoinedRoomsList(current.take(40))
    }

    suspend fun markJoinedRoomClosed(roomId: String) {
        if (roomId.isBlank()) return
        val current = getJoinedRooms()
        if (current.none { it.roomId == roomId }) return
        val updated = current.map { r ->
            if (r.roomId == roomId) r.copy(isClosed = true) else r
        }
        saveJoinedRoomsList(updated)
    }

    suspend fun removeJoinedRoom(roomId: String) {
        if (roomId.isBlank()) return
        val current = getJoinedRooms()
        val updated = current.filterNot { it.roomId == roomId }
        if (updated.size != current.size) {
            saveJoinedRoomsList(updated)
        }
    }

    private suspend fun saveJoinedRoomsList(list: List<SavedRoom>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("room_id", r.roomId)
                    put("room_name", r.roomName)
                    if (!r.ownerId.isNullOrBlank()) put("owner_id", r.ownerId)
                    put("is_closed", r.isClosed)
                }
            )
        }
        context.duckBukDataStore.edit { prefs ->
            prefs[Keys.JOINED_ROOMS_JSON] = arr.toString()
        }
    }

    suspend fun isBatteryBannerDismissed(): Boolean {
        return context.duckBukDataStore.data.first()[Keys.BATTERY_BANNER_DISMISSED] == true
    }

    suspend fun dismissBatteryBanner() {
        context.duckBukDataStore.edit { prefs ->
            prefs[Keys.BATTERY_BANNER_DISMISSED] = true
        }
    }

    companion object {
        private const val ALPHANUM = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"

        fun deriveStableDeviceId(androidId: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("duckbuk_device:$androidId".toByteArray(Charsets.UTF_8))
            val suffix = buildString(10) {
                for (i in 0 until 10) {
                    val idx = (digest[i].toInt() and 0xFF) % ALPHANUM.length
                    append(ALPHANUM[idx])
                }
            }
            return "dev_$suffix"
        }

        private fun generateRandomDeviceId(): String {
            val random = SecureRandom()
            val suffix = buildString(10) {
                repeat(10) { append(ALPHANUM[random.nextInt(ALPHANUM.length)]) }
            }
            return "dev_$suffix"
        }
    }
}
