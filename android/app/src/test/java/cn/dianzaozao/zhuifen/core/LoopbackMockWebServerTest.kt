package cn.dianzaozao.zhuifen.core

import java.util.concurrent.TimeUnit
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Test

class LoopbackMockWebServerTest {
    /** 反向 DNS 会把 127.0.0.1 解析成 localhost；记录到的主机名仍是 127.0.0.1，说明没有走系统解析。 */
    @Test
    fun recordedRequestKeepsLoopbackNameWithoutReverseDns() {
        val server = startLoopbackMockWebServer()
        try {
            server.enqueue(MockResponse().setBody("ok"))
            val request = Request.Builder().url(server.loopbackUrl("/ping?a=1")).build()

            StubHttpServer.testOkHttpClient().newCall(request).execute().use { response ->
                assertEquals(200, response.code)
            }

            val recorded = checkNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertEquals(server.loopbackUrl("/ping?a=1"), recorded.requestUrl)
        } finally {
            server.shutdown()
        }
    }
}
