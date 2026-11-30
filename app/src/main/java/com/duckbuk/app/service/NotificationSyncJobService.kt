package com.duckbuk.app.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import com.duckbuk.app.DuckBukApplication
import com.duckbuk.app.data.ApiResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Zero-foreground-service OS-managed JobService for background notifications.
 * - Shows ZERO persistent "Running service" notification in the status bar.
 * - NEVER opens /ws/presence, so friends ALWAYS see your true Offline status when the app is closed.
 * - Runs a brief HTTP check for new room invites, private calls, and friend requests, then exits immediately.
 */
class NotificationSyncJobService : JobService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        if (AppForegroundTracker.isAppInForeground) {
            jobFinished(params, false)
            return false
        }

        val container = (application as? DuckBukApplication)?.container
        if (container == null) {
            jobFinished(params, false)
            return false
        }

        activeJob = scope.launch {
            try {
                if (!container.preferences.hasRegisteredUser()) return@launch
                val deviceId = container.preferences.getOrCreateDeviceId()
                if (deviceId.isBlank()) return@launch

                var prefix = container.repository.loadSavedApiPrefix()
                if (prefix.isBlank()) {
                    val boot = container.repository.bootstrap()
                    if (boot is ApiResult.Success && boot.data.valid) {
                        prefix = container.repository.loadSavedApiPrefix()
                    }
                }
                if (prefix.isBlank()) return@launch

                when (val invRes = container.repository.listInvites(deviceId)) {
                    is ApiResult.Success -> {
                        invRes.data.forEach { invite ->
                            if (!invite.isExpired) {
                                DuckBukNotificationHelper.showInviteNotification(applicationContext, invite)
                            }
                        }
                    }
                    is ApiResult.Error -> Unit
                }

                when (val frRes = container.repository.listFriends(deviceId)) {
                    is ApiResult.Success -> {
                        frRes.data.incomingRequests.forEach { req ->
                            DuckBukNotificationHelper.showFriendRequestNotification(applicationContext, req)
                        }
                    }
                    is ApiResult.Error -> Unit
                }
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        activeJob?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val JOB_ID_PERIODIC = 7401

        fun schedule(context: Context) {
            runCatching {
                val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
                if (scheduler.getPendingJob(JOB_ID_PERIODIC) != null) return

                val component = ComponentName(context, NotificationSyncJobService::class.java)
                val builder = JobInfo.Builder(JOB_ID_PERIODIC, component)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(15L * 60L * 1000L)
                    .setPersisted(false)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    builder.setRequiresBatteryNotLow(false)
                }

                scheduler.schedule(builder.build())
            }
        }

        fun cancel(context: Context) {
            runCatching {
                val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
                scheduler.cancel(JOB_ID_PERIODIC)
            }
        }
    }
}
