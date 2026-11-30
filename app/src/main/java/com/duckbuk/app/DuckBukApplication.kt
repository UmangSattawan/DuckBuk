package com.duckbuk.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.duckbuk.app.data.DuckBukRepository
import com.duckbuk.app.data.SessionPreferences
import com.duckbuk.app.network.DuckBukApi
import com.duckbuk.app.network.PresenceWebSocketClient
import com.duckbuk.app.network.RoomWebSocketClient
import com.duckbuk.app.service.DuckBukNotificationHelper
import com.duckbuk.app.service.VoiceCallManager
import com.duckbuk.app.webrtc.AudioRoutingController
import com.duckbuk.app.webrtc.WebRtcManager
import okhttp3.OkHttpClient

class AppContainer(application: Application) {
    val preferences = SessionPreferences(application)
    val okHttpClient: OkHttpClient = DuckBukApi.createOkHttpClient()
    val moshi = DuckBukApi.createMoshi()
    val api: DuckBukApi = DuckBukApi.createApi(okHttpClient, moshi)
    val repository = DuckBukRepository(api, preferences)
    val presenceWs = PresenceWebSocketClient(okHttpClient)
    val roomWs = RoomWebSocketClient(okHttpClient)

    // Lazy WebRTC/Audio initialization so cold launch & Lobby stay instant with zero main-thread EGL stall
    val webRtcManager: WebRtcManager by lazy { WebRtcManager(application) }
    val audioRoutingController: AudioRoutingController by lazy { AudioRoutingController(application) }
    val voiceCallManager: VoiceCallManager by lazy {
        VoiceCallManager(
            appContext = application,
            roomWs = roomWs,
            webRtcManager = webRtcManager,
            audioRoutingController = audioRoutingController
        )
    }
}

class DuckBukApplication : Application(), ImageLoaderFactory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        DuckBukNotificationHelper.clearLegacyBackgroundServiceNotification(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient(container.okHttpClient)
            .allowHardware(true)
            .allowRgb565(true)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_avatar_cache"))
                    .maxSizeBytes(24L * 1024L * 1024L)
                    .build()
            }
            .crossfade(120)
            .build()
    }
}
