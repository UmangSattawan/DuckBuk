package com.duckbuk.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.duckbuk.app.DuckBukApplication
import com.duckbuk.app.MainActivity
import com.duckbuk.app.R

/**
 * MediaProjection foreground service that calls startForeground(FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
 * BEFORE VoiceCallManager consumes the in-memory MediaProjection result Intent, avoiding Android 14/15
 * Binder-parceling stripping issues and SecurityExceptions.
 */
class ScreenShareService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val callManager = (application as DuckBukApplication).container.voiceCallManager
        if (intent?.action == ACTION_STOP_SHARE) {
            callManager.stopLocalVideo()
            stopSelf()
            return START_NOT_STICKY
        }

        val roomName = intent?.getStringExtra(EXTRA_ROOM_NAME).orEmpty().ifBlank { "Voice Room" }

        createChannelIfNeeded()
        val notification = buildNotification(roomName)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        // Notify VoiceCallManager now that FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION is active!
        callManager.onScreenShareServiceStarted()

        return START_NOT_STICKY
    }

    private fun buildNotification(roomName: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            200,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, ScreenShareService::class.java).apply {
            action = ACTION_STOP_SHARE
        }
        val stopPending = PendingIntent.getService(
            this,
            201,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Sharing Screen • $roomName")
            .setContentText("Your screen is live in DuckBuk")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(0, "Stop Sharing", stopPending)
            .build()
    }

    private fun createChannelIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Screen Sharing",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active MediaProjection screen share notification"
                setShowBadge(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "duckbuk_screen_share"
        private const val NOTIFICATION_ID = 4102
        private const val ACTION_START_SHARE = "com.duckbuk.app.action.START_SCREEN_SHARE"
        private const val ACTION_STOP_SHARE = "com.duckbuk.app.action.STOP_SCREEN_SHARE"
        private const val EXTRA_ROOM_NAME = "extra_room_name"

        fun start(context: Context, roomName: String) {
            val intent = Intent(context, ScreenShareService::class.java).apply {
                action = ACTION_START_SHARE
                putExtra(EXTRA_ROOM_NAME, roomName)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, ScreenShareService::class.java)) }
        }
    }
}
