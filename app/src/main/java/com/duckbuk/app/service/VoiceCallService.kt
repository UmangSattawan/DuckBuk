package com.duckbuk.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.duckbuk.app.DuckBukApplication
import com.duckbuk.app.MainActivity
import com.duckbuk.app.R
import kotlinx.coroutines.launch

/**
 * Long-running Gaming Mode foreground service that keeps WebSocket signaling,
 * Presence heartbeat, and WebRTC PeerConnections alive when minimized (e.g. while playing Minecraft).
 * Acquires PARTIAL_WAKE_LOCK + WIFI_MODE_FULL_LOW_LATENCY lock while in a room.
 */
class VoiceCallService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    private var callStartTimeMs: Long = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val callManager = (application as DuckBukApplication).container.voiceCallManager
        when (intent?.action) {
            ACTION_TOGGLE_MUTE -> {
                callManager.toggleMute()
                val state = callManager.state.value
                updateNotification(state.roomName, state.isMuted, isDynamicIslandEnabledCached)
                return START_STICKY
            }
            ACTION_LEAVE_CALL -> {
                callManager.leaveRoom()
                releaseLocks()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE -> {
                val roomName = intent.getStringExtra(EXTRA_ROOM_NAME) ?: callManager.state.value.roomName
                val isMuted = intent.getBooleanExtra(EXTRA_IS_MUTED, callManager.state.value.isMuted)
                val island = intent.getBooleanExtra(EXTRA_DYNAMIC_ISLAND, isDynamicIslandEnabledCached)
                isDynamicIslandEnabledCached = island
                updateNotification(roomName, isMuted, island)
                return START_STICKY
            }
            else -> {
                val roomName = intent?.getStringExtra(EXTRA_ROOM_NAME).orEmpty().ifBlank { "Voice Room" }
                val isMuted = intent?.getBooleanExtra(EXTRA_IS_MUTED, false) ?: false
                val island = intent?.getBooleanExtra(EXTRA_DYNAMIC_ISLAND, isDynamicIslandEnabledCached) ?: false
                isDynamicIslandEnabledCached = island
                callStartTimeMs = System.currentTimeMillis()
                createChannelIfNeeded()
                val notification = buildNotification(roomName, isMuted, island)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceCompat.startForeground(
                        this,
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                acquireGamingLocks()
                callManager.onVoiceForegroundServiceReady()
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val container = (application as DuckBukApplication).container
        val callState = container.voiceCallManager.state.value
        // If user swipes the app away while ringing or inside a Private Call, end the private session immediately
        if (callState.isInRoom && callState.isPrivateCall) {
            val roomId = callState.roomId
            val myId = callState.myDeviceId
            container.voiceCallManager.leaveRoom()
            if (roomId.isNotBlank() && myId.isNotBlank()) {
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    runCatching { container.repository.deleteRoom(roomId, myId) }
                }
            }
            releaseLocks()
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        releaseLocks()
        super.onDestroy()
    }

    private fun acquireGamingLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "DuckBuk::VoiceRoomWakeLock"
                ).apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld != true) {
                wakeLock?.acquire(6 * 60 * 60 * 1000L) // up to 6 hours, released immediately on leave
            }
        }

        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(lockMode, "DuckBuk::VoiceRoomWifiLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld != true) {
                wifiLock?.acquire()
            }
        }
    }

    private fun releaseLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
        wifiLock = null
    }

    private fun updateNotification(roomName: String, isMuted: Boolean, dynamicIsland: Boolean) {
        createChannelIfNeeded()
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(roomName, isMuted, dynamicIsland))
    }

    private fun buildNotification(roomName: String, isMuted: Boolean, dynamicIsland: Boolean): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPending = PendingIntent.getActivity(
            this,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val muteIntent = Intent(this, VoiceCallService::class.java).apply {
            action = ACTION_TOGGLE_MUTE
        }
        val mutePending = PendingIntent.getService(
            this,
            101,
            muteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val leaveIntent = Intent(this, VoiceCallService::class.java).apply {
            action = ACTION_LEAVE_CALL
        }
        val leavePending = PendingIntent.getService(
            this,
            102,
            leaveIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusText = if (isMuted) "Mic muted • Tap to return" else "Voice live • Tap to return"
        val muteLabel = if (isMuted) "Unmute" else "Mute"
        val channelId = if (dynamicIsland) CHANNEL_ID_LIVE_ISLAND else CHANNEL_ID

        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("DuckBuk • $roomName")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(if (dynamicIsland) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppPending)
            .addAction(0, muteLabel, mutePending)
            .addAction(0, "Leave", leavePending)

        if (dynamicIsland) {
            // Enable live call chronometer & Android 16 / OEM Dynamic Island (Fluid Cloud / Live Alerts / Now Bar)
            builder.setWhen(if (callStartTimeMs > 0L) callStartTimeMs else System.currentTimeMillis())
            builder.setShowWhen(true)
            builder.setUsesChronometer(true)
            builder.setRequestPromotedOngoing(true)
            builder.setShortCriticalText(if (isMuted) "Muted" else "Live")
            val extras = android.os.Bundle().apply {
                putBoolean("android.requestPromotedOngoing", true)
                putString("android.shortCriticalText", if (isMuted) "Muted" else "Live")
                putBoolean("live_activity", true)
            }
            builder.addExtras(extras)
        } else {
            builder.setSilent(true)
            builder.setRequestPromotedOngoing(false)
        }

        return builder.build()
    }

    private fun createChannelIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val quietChannel = NotificationChannel(
                CHANNEL_ID,
                "Active Voice Room",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps DuckBuk voice active in the background"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }

            val islandChannel = NotificationChannel(
                CHANNEL_ID_LIVE_ISLAND,
                "Live Call Status (Dynamic Island)",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Shows live call timer in Dynamic Island / Live Alerts pill"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            manager.createNotificationChannel(quietChannel)
            manager.createNotificationChannel(islandChannel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "duckbuk_voice_call"
        private const val CHANNEL_ID_LIVE_ISLAND = "duckbuk_voice_live_island"
        private const val NOTIFICATION_ID = 4101
        private const val ACTION_START = "com.duckbuk.app.action.START_VOICE"
        private const val ACTION_UPDATE = "com.duckbuk.app.action.UPDATE_VOICE"
        private const val ACTION_TOGGLE_MUTE = "com.duckbuk.app.action.TOGGLE_MUTE"
        private const val ACTION_LEAVE_CALL = "com.duckbuk.app.action.LEAVE_CALL"
        private const val EXTRA_ROOM_NAME = "extra_room_name"
        private const val EXTRA_IS_MUTED = "extra_is_muted"
        private const val EXTRA_DYNAMIC_ISLAND = "extra_dynamic_island"

        @Volatile
        var isDynamicIslandEnabledCached: Boolean = false

        fun start(context: Context, roomName: String, isMuted: Boolean) {
            val intent = Intent(context, VoiceCallService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_ROOM_NAME, roomName)
                putExtra(EXTRA_IS_MUTED, isMuted)
                putExtra(EXTRA_DYNAMIC_ISLAND, isDynamicIslandEnabledCached)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun update(context: Context, roomName: String, isMuted: Boolean, dynamicIsland: Boolean = isDynamicIslandEnabledCached) {
            isDynamicIslandEnabledCached = dynamicIsland
            val intent = Intent(context, VoiceCallService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_ROOM_NAME, roomName)
                putExtra(EXTRA_IS_MUTED, isMuted)
                putExtra(EXTRA_DYNAMIC_ISLAND, dynamicIsland)
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, VoiceCallService::class.java)) }
        }
    }
}
