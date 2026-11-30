package com.duckbuk.app.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.duckbuk.app.MainActivity
import com.duckbuk.app.R
import com.duckbuk.app.data.FriendRequest
import com.duckbuk.app.data.RoomInvite
import java.util.Collections

object AppForegroundTracker {
    @Volatile
    var isAppInForeground: Boolean = false
}

object DuckBukNotificationHelper {

    const val EXTRA_OPEN_NOTIFICATIONS = "extra_open_notifications"

    private const val CHANNEL_ALERTS = "duckbuk_alerts_v1"
    private const val CHANNEL_CALLS = "duckbuk_incoming_calls_v1"
    private const val LEGACY_CHANNEL_BG_CONNECTION = "duckbuk_bg_connection_v1"
    private const val LEGACY_BG_SERVICE_NOTIFICATION_ID = 4109

    private val seenEventKeys = Collections.synchronizedSet(LinkedHashSet<String>())

    fun clearLegacyBackgroundServiceNotification(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(LEGACY_BG_SERVICE_NOTIFICATION_ID)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.deleteNotificationChannel(LEGACY_CHANNEL_BG_CONNECTION)
            }
        }
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val alertChannel = NotificationChannel(
            CHANNEL_ALERTS,
            "Invites & Friend Requests",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Instant alerts for friend requests and voice room invites"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 220, 120, 220)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(
                defaultSound,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        }

        val ringtoneSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: defaultSound
        val callChannel = NotificationChannel(
            CHANNEL_CALLS,
            "Incoming Private Calls",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "High-priority alerts when a friend starts a private call"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 350, 200, 350, 200, 350)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(
                ringtoneSound,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        }

        nm.createNotificationChannel(alertChannel)
        nm.createNotificationChannel(callChannel)
    }

    fun showInviteNotification(context: Context, invite: RoomInvite) {
        if (invite.isExpired) return
        val key = "invite_${invite.inviteId.ifBlank { "${invite.fromId}_${invite.roomId}" }}"
        if (!markSeenIfNew(key)) return
        if (!hasNotificationPermission(context)) return

        ensureChannels(context)
        val senderName = invite.effectiveFromDisplayName
        val handle = if (invite.fromUsername.isNotBlank()) " (@${invite.fromUsername})" else ""

        val (channelId, title, body, category) = if (invite.isPrivateCall) {
            Quad(
                CHANNEL_CALLS,
                "Incoming Private Call",
                "$senderName$handle is calling you • Private Call",
                NotificationCompat.CATEGORY_CALL
            )
        } else {
            val roomLabel = invite.roomName.ifBlank { "Voice Room" }
            Quad(
                CHANNEL_ALERTS,
                "Room Invite • $roomLabel",
                "$senderName$handle invited you to join \"$roomLabel\"",
                NotificationCompat.CATEGORY_MESSAGE
            )
        }

        val notifId = 5000 + (key.hashCode() and 0x0FFF)
        if (invite.inviteId.isNotBlank()) activeInviteNotifIds["id:${invite.inviteId}"] = notifId
        if (invite.roomId.isNotBlank()) activeInviteNotifIds["room:${invite.roomId}"] = notifId

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_NOTIFICATIONS, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(category)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        }
    }

    fun cancelInviteNotification(context: Context, inviteId: String, roomId: String) {
        val nm = NotificationManagerCompat.from(context)
        if (inviteId.isNotBlank()) {
            activeInviteNotifIds.remove("id:$inviteId")?.let { runCatching { nm.cancel(it) } }
        }
        if (roomId.isNotBlank()) {
            activeInviteNotifIds.remove("room:$roomId")?.let { runCatching { nm.cancel(it) } }
        }
    }

    private val activeInviteNotifIds = java.util.concurrent.ConcurrentHashMap<String, Int>()

    fun showFriendRequestNotification(context: Context, request: FriendRequest) {
        val key = "freq_${request.requestId.ifBlank { request.fromId }}"
        if (!markSeenIfNew(key)) return
        if (!hasNotificationPermission(context)) return

        ensureChannels(context)
        val senderName = request.effectiveFromDisplayName
        val handle = if (request.fromUsername.isNotBlank()) " (@${request.fromUsername})" else ""
        val title = "New Friend Request"
        val body = "$senderName$handle sent you a friend request"

        val notifId = 6000 + (key.hashCode() and 0x0FFF)
        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_NOTIFICATIONS, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        }
    }

    fun showGenericPushNotification(context: Context, title: String, body: String) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)
        val notifId = 7000 + ((title + body).hashCode() and 0x0FFF)
        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_NOTIFICATIONS, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        }
    }

    fun markInviteSeen(inviteId: String) {
        if (inviteId.isNotBlank()) markSeenIfNew("invite_$inviteId")
    }

    fun markFriendRequestSeen(requestId: String) {
        if (requestId.isNotBlank()) markSeenIfNew("freq_$requestId")
    }

    private fun markSeenIfNew(key: String): Boolean {
        synchronized(seenEventKeys) {
            if (seenEventKeys.contains(key)) return false
            if (seenEventKeys.size > 200) {
                val first = seenEventKeys.firstOrNull()
                if (first != null) seenEventKeys.remove(first)
            }
            seenEventKeys.add(key)
            return true
        }
    }

    private fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private data class Quad(
        val channelId: String,
        val title: String,
        val body: String,
        val category: String
    )
}
