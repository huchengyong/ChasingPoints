package cn.dianzaozao.zhuifen.ui

import cn.dianzaozao.zhuifen.core.config.AppConfiguration
import cn.dianzaozao.zhuifen.core.loopbackUrl
import cn.dianzaozao.zhuifen.core.startLoopbackMockWebServer
import cn.dianzaozao.zhuifen.ui.components.createImageOkHttpClient
import cn.dianzaozao.zhuifen.ui.components.normalizeRemoteImageUrl
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteImageTest {

    @Test
    fun imageUserAgentUsesDedicatedAndroidPrefix() {
        val ua = AppConfiguration.imageUserAgent
        assertTrue("Expected ChasingPoints-Android/ prefix, got: $ua", ua.startsWith("ChasingPoints-Android/"))
        assertFalse(ua.contains(' '))
        assertTrue(ua.all { it.code in 32..126 })
    }

    @Test
    fun normalizeRemoteImageUrlAllowsOnlyHttpAndHttps() {
        assertEquals(
            "https://cdn.zhuifen.cn/static/a.png",
            normalizeRemoteImageUrl("  https://cdn.zhuifen.cn/static/a.png  "),
        )
        assertEquals(
            "http://cdn.zhuifen.cn/static/a.png",
            normalizeRemoteImageUrl("http://cdn.zhuifen.cn/static/a.png"),
        )
        assertEquals(
            "HTTPS://cdn.zhuifen.cn/static/A.png",
            normalizeRemoteImageUrl("HTTPS://cdn.zhuifen.cn/static/A.png"),
        )
        assertNull(normalizeRemoteImageUrl(null))
        assertNull(normalizeRemoteImageUrl(""))
        assertNull(normalizeRemoteImageUrl("   "))
        assertNull(normalizeRemoteImageUrl("file:///tmp/a.png"))
        assertNull(normalizeRemoteImageUrl("wxfile://tmp/a.png"))
        assertNull(normalizeRemoteImageUrl("/static/images/a.png"))
    }

    @Test
    fun imageOkHttpClientInjectsDedicatedUserAgentHeader() {
        val server = startLoopbackMockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))
        try {
            val client = createImageOkHttpClient(userAgent = AppConfiguration.imageUserAgent)
            val request = Request.Builder()
                .url(server.loopbackUrl("/avatars/4/avatar.png"))
                .build()
            client.newCall(request).execute().use { response ->
                assertEquals(200, response.code)
            }
            val recorded = server.takeRequest()
            assertEquals(AppConfiguration.imageUserAgent, recorded.getHeader("User-Agent"))
        } finally {
            server.shutdown()
        }
    }
}
