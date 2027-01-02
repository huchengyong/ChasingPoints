package cn.dianzaozao.zhuifen.features.news

import cn.dianzaozao.zhuifen.core.loopbackUrl
import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.core.startLoopbackMockWebServer
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WstAvatarPrefetcherTest {
    private fun hash(ch: Char): String = ch.toString().repeat(64)
    private fun urlFor(ch: Char, ext: String = "png"): String =
        "https://cdn.zhuifen.cn/wst/players/${hash(ch)}.$ext"

    @Test
    fun `wstAvatarFileName validates strict https digest paths`() {
        assertEquals("${hash('a')}.png", wstAvatarFileName(urlFor('a')))
        assertEquals("${hash('b')}.JPEG", wstAvatarFileName(urlFor('b', "JPEG")))
        assertNull(wstAvatarFileName("http://cdn.zhuifen.cn/wst/players/${hash('a')}.png"))
        assertNull(wstAvatarFileName("${urlFor('a')}?imageView2/1"))
        assertNull(wstAvatarFileName("${urlFor('a')}#frag"))
        assertNull(wstAvatarFileName("https://cdn.zhuifen.cn/wst/players/trump.png"))
        assertNull(wstAvatarFileName("https://cdn.zhuifen.cn/wst/tournaments/${hash('a')}.png"))
        assertNull(wstAvatarFileName("https://user@cdn.zhuifen.cn/wst/players/${hash('a')}.png"))
        assertNull(wstAvatarFileName(null))
        assertNull(wstAvatarFileName(""))

        val fallback = "https://cdn.zhuifen.cn/static/images/wst-fallback/wst-player-placeholder.png"
        assertEquals("wst-player-placeholder.png", wstAvatarFileName(fallback))
        assertFalse(isContentAddressedAvatarFile("wst-player-placeholder.png"))
        assertTrue(isContentAddressedAvatarFile("${hash('a')}.png"))
        assertNull(wstAvatarFileName("$fallback?v=1"))
        assertNull(wstAvatarFileName("http://cdn.zhuifen.cn/static/images/wst-fallback/wst-player-placeholder.png"))
    }

    @Test
    fun `shouldRunWstAvatarPrefetch enforces version gate and attempt cap`() {
        assertTrue(shouldRunWstAvatarPrefetch(null, "1.0.0(1)"))
        assertTrue(
            shouldRunWstAvatarPrefetch(
                WstAvatarPrefetchState("1.0.0(1)", done = true, attempts = 1),
                "1.1.0(2)",
            ),
        )
        assertFalse(
            shouldRunWstAvatarPrefetch(
                WstAvatarPrefetchState("1.0.0(1)", done = true, attempts = 1),
                "1.0.0(1)",
            ),
        )
        assertTrue(
            shouldRunWstAvatarPrefetch(
                WstAvatarPrefetchState("1.0.0(1)", done = false, attempts = 2),
                "1.0.0(1)",
            ),
        )
        assertFalse(
            shouldRunWstAvatarPrefetch(
                WstAvatarPrefetchState("1.0.0(1)", done = false, attempts = 3),
                "1.0.0(1)",
            ),
        )
    }

    @Test
    fun `isWstAvatarPrefetchDone uses 10 percent failure threshold`() {
        assertTrue(isWstAvatarPrefetchDone(attempted = 0, failed = 0))
        assertTrue(isWstAvatarPrefetchDone(attempted = 10, failed = 1))
        assertFalse(isWstAvatarPrefetchDone(attempted = 10, failed = 2))
        assertFalse(isWstAvatarPrefetchDone(attempted = 1, failed = 1))
    }

    @Test
    fun `fetchWstPlayerAvatarUrls parses public endpoint response`() = runTest {
        val server = startLoopbackMockWebServer()
        try {
            val a = urlFor('a')
            val b = urlFor('b', "jpg")
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"success":true,"urls":["$a","$b"]}"""),
            )
            val client = ApiClient(baseUrl = server.loopbackUrl("/").toString())
            val urls = fetchWstPlayerAvatarUrls(client)
            assertEquals(listOf(a, b), urls)
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/public/wst/player-avatars", request.path)
        } finally {
            server.shutdown()
        }
    }
}
