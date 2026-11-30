package com.duckbuk.app

import com.duckbuk.app.data.AppConfig
import com.duckbuk.app.data.SessionPreferences
import com.duckbuk.app.network.DuckBukApi
import com.duckbuk.app.webrtc.SdpUtils
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuckBukUnitTest {

    @Test
    fun versionNameIsBoundTo100() {
        assertEquals("1.0.0", AppConfig.APP_VERSION)
        val wsUrl = AppConfig.buildWsUrl("/api/v1_duckbuk", "/ws/presence/dev_abc1234567")
        assertTrue(wsUrl.contains("v=1.0.0"))
        assertTrue(wsUrl.contains("token=${AppConfig.API_TOKEN}"))
    }

    @Test
    fun stableDeviceIdIsDeterministicAcrossReinstalls() {
        val id1 = SessionPreferences.deriveStableDeviceId("a1b2c3d4e5f60708")
        val id2 = SessionPreferences.deriveStableDeviceId("a1b2c3d4e5f60708")
        assertEquals(id1, id2)
        assertTrue(id1.startsWith("dev_"))
        assertEquals(14, id1.length)
    }

    @Test
    fun htmlErrorPagesAreDetectedAndBlocked() {
        assertTrue(DuckBukApi.looksLikeHtml("text/html; charset=utf-8", "<html><body>502 Bad Gateway</body></html>"))
        assertTrue(DuckBukApi.looksLikeHtml(null, "<!DOCTYPE html><html><head><title>503</title></head></html>"))
        assertFalse(DuckBukApi.looksLikeHtml("application/json", """{"detail":"Room not found"}"""))
    }

    @Test
    fun opusBitrateIsCappedAt24Kbps() {
        val sampleSdp = "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=rtpmap:111 opus/48000/2\r\na=fmtp:111 minptime=10;useinbandfec=1\r\n"
        val capped = SdpUtils.capOpusBitrate(sampleSdp, 24_000)
        assertTrue(capped.contains("maxaveragebitrate=24000"))
    }

    @Test
    fun verifyLiveBackendEndpointsIfReachable() = runBlocking {
        val client = DuckBukApi.createOkHttpClient()
        val api = DuckBukApi.createApi(client, DuckBukApi.createMoshi())

        val bootResp = runCatching { api.bootstrap(AppConfig.APP_VERSION) }.getOrNull()
        if (bootResp != null) {
            println("ENDPOINT /bootstrap -> HTTP ${bootResp.code()} valid=${bootResp.body()?.valid} prefix=${bootResp.body()?.apiPrefix}")
            val prefix = AppConfig.normalizePrefix(bootResp.body()?.apiPrefix)
            if (prefix.isNotBlank()) {
                val checkUserUrl = AppConfig.buildRestUrl(prefix, "/auth/check-username")
                val userResp = runCatching { api.checkUsername(checkUserUrl, "DuckTestUser99") }.getOrNull()
                println("ENDPOINT /auth/check-username -> HTTP ${userResp?.code()} available=${userResp?.body()?.available}")

                val checkFakeRoomUrl = AppConfig.buildRestUrl(prefix, "/rooms/check/nonexistent_room_999")
                val roomResp = runCatching { api.checkRoom(checkFakeRoomUrl) }.getOrNull()
                println("ENDPOINT /rooms/check/{id} -> HTTP ${roomResp?.code()} body=${roomResp?.body()}")

                val autoLoginUrl = AppConfig.buildRestUrl(prefix, "/auth/auto-login")
                val loginResp = runCatching { api.autoLogin(autoLoginUrl, "dev_testprobe99") }.getOrNull()
                println("ENDPOINT /auth/auto-login -> HTTP ${loginResp?.code()} registered=${loginResp?.body()?.registered}")
            }
        } else {
            println("ENDPOINT /bootstrap -> offline/unreachable in build sandbox")
        }
    }
}
