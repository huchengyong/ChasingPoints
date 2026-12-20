package cn.dianzaozao.zhuifen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 校验真实后端只读验收的环境硬锁守卫，日常 JVM 单测必须始终执行。 */
class LiveBackendAcceptanceGuardTest {

    @Test
    fun missingEnvironmentReturnsSkip() {
        val empty = LiveBackendAcceptanceGuard.resolve(emptyMap())
        assertTrue(empty is LiveAcceptanceEnvResult.Skip)

        val missingTokens = LiveBackendAcceptanceGuard.resolve(
            mapOf(
                LiveBackendAcceptanceGuard.ENV_BASE_URL to LiveBackendAcceptanceGuard.ALLOWED_BASE_URL,
                LiveBackendAcceptanceGuard.ENV_ACCESS_A to "token-a",
                LiveBackendAcceptanceGuard.ENV_REFRESH_A to "refresh-a",
                LiveBackendAcceptanceGuard.ENV_ACCESS_B to "token-b",
                // 缺少 LIVE_REFRESH_TOKEN_B
            ),
        )
        assertTrue(missingTokens is LiveAcceptanceEnvResult.Skip)

        val blankToken = LiveBackendAcceptanceGuard.resolve(
            mapOf(
                LiveBackendAcceptanceGuard.ENV_BASE_URL to LiveBackendAcceptanceGuard.ALLOWED_BASE_URL,
                LiveBackendAcceptanceGuard.ENV_ACCESS_A to "   ",
                LiveBackendAcceptanceGuard.ENV_REFRESH_A to "refresh-a",
                LiveBackendAcceptanceGuard.ENV_ACCESS_B to "token-b",
                LiveBackendAcceptanceGuard.ENV_REFRESH_B to "refresh-b",
            ),
        )
        assertTrue(blankToken is LiveAcceptanceEnvResult.Skip)
    }

    @Test
    fun productionAndNonWhitelistBaseUrlsAreRejected() {
        val prodWithTokens = LiveBackendAcceptanceGuard.resolve(
            mapOf(
                LiveBackendAcceptanceGuard.ENV_BASE_URL to "https://api.zhuifen.cn",
                LiveBackendAcceptanceGuard.ENV_ACCESS_A to "token-a",
                LiveBackendAcceptanceGuard.ENV_REFRESH_A to "refresh-a",
                LiveBackendAcceptanceGuard.ENV_ACCESS_B to "token-b",
                LiveBackendAcceptanceGuard.ENV_REFRESH_B to "refresh-b",
            ),
        )
        assertTrue("生产域名必须被强拒绝", prodWithTokens is LiveAcceptanceEnvResult.Rejected)

        val prodWithoutTokens = LiveBackendAcceptanceGuard.resolve(
            mapOf(LiveBackendAcceptanceGuard.ENV_BASE_URL to "https://api.zhuifen.cn"),
        )
        assertTrue("仅传入生产域名也必须被拒绝", prodWithoutTokens is LiveAcceptanceEnvResult.Rejected)

        val trailingSlash = LiveBackendAcceptanceGuard.resolve(
            mapOf(
                LiveBackendAcceptanceGuard.ENV_BASE_URL to "${LiveBackendAcceptanceGuard.ALLOWED_BASE_URL}/",
                LiveBackendAcceptanceGuard.ENV_ACCESS_A to "token-a",
                LiveBackendAcceptanceGuard.ENV_REFRESH_A to "refresh-a",
                LiveBackendAcceptanceGuard.ENV_ACCESS_B to "token-b",
                LiveBackendAcceptanceGuard.ENV_REFRESH_B to "refresh-b",
            ),
        )
        assertTrue(trailingSlash is LiveAcceptanceEnvResult.Rejected)

        val spoofedPrefix = LiveBackendAcceptanceGuard.resolve(
            mapOf(
                LiveBackendAcceptanceGuard.ENV_BASE_URL to "${LiveBackendAcceptanceGuard.ALLOWED_BASE_URL}.evil.test",
                LiveBackendAcceptanceGuard.ENV_ACCESS_A to "token-a",
                LiveBackendAcceptanceGuard.ENV_REFRESH_A to "refresh-a",
                LiveBackendAcceptanceGuard.ENV_ACCESS_B to "token-b",
                LiveBackendAcceptanceGuard.ENV_REFRESH_B to "refresh-b",
            ),
        )
        assertTrue(spoofedPrefix is LiveAcceptanceEnvResult.Rejected)
    }

    @Test
    fun validStagingEnvironmentReturnsReadyAndRedactsTokensInToString() {
        val resolved = LiveBackendAcceptanceGuard.resolve(
            mapOf(
                LiveBackendAcceptanceGuard.ENV_BASE_URL to LiveBackendAcceptanceGuard.ALLOWED_BASE_URL,
                LiveBackendAcceptanceGuard.ENV_ACCESS_A to "secret-access-a",
                LiveBackendAcceptanceGuard.ENV_REFRESH_A to "secret-refresh-a",
                LiveBackendAcceptanceGuard.ENV_ACCESS_B to "secret-access-b",
                LiveBackendAcceptanceGuard.ENV_REFRESH_B to "secret-refresh-b",
            ),
        )
        assertTrue(resolved is LiveAcceptanceEnvResult.Ready)
        val config = (resolved as LiveAcceptanceEnvResult.Ready).config
        assertEquals(LiveBackendAcceptanceGuard.ALLOWED_BASE_URL, config.baseUrl)
        assertEquals("secret-access-a", config.accessA)
        assertEquals("secret-refresh-a", config.refreshA)
        assertEquals("secret-access-b", config.accessB)
        assertEquals("secret-refresh-b", config.refreshB)

        val text = config.toString()
        assertFalse(text.contains("secret-access-a"))
        assertFalse(text.contains("secret-refresh-a"))
        assertFalse(text.contains("secret-access-b"))
        assertFalse(text.contains("secret-refresh-b"))
        assertTrue(text.contains("<REDACTED>"))
    }
}
