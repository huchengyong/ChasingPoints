package cn.dianzaozao.zhuifen.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CdnAssetTest {
    @Test
    fun cdnPathsMapToTheCdn() {
        val paths = listOf(
            "/static/images/ranks/rank_gold.png",
            "/static/images/achievements/wins_1.png",
            "/static/images/avatar-frames/frame_king.png",
            "/static/images/default-event-cover.png",
            "/static/images/wst-default-event-cover.png",
            "/static/images/gear/gear-cue-pool-default.png",
        )

        for (path in paths) {
            assertEquals(path, "https://cdn.zhuifen.cn$path", CdnAsset.urlFor(path))
            assertTrue(path, CdnAsset.isCdnPath(path))
        }
    }

    @Test
    fun otherPathsHaveNoCdnUrl() {
        val paths = listOf(
            "/static/logo.png",
            "/static/images/default-avatars/ball-01.png",
            "/static/images/ranks/../logo.png",
            "/static/images/gear/../logo.png",
            "/static/images/gear/sub/a.png",
            "",
        )

        for (path in paths) {
            assertNull(path, CdnAsset.urlFor(path))
            assertFalse(path, CdnAsset.isCdnPath(path))
        }
    }

    @Test
    fun absoluteUrlsPassThroughAndAreIdempotent() {
        val absolute = "https://cdn.zhuifen.cn/avatar/1.png"
        assertEquals(absolute, CdnAsset.urlFor(absolute))
        assertEquals("http://example.test/a.png", CdnAsset.urlFor("http://example.test/a.png"))

        val resolved = CdnAsset.urlFor("/static/images/ranks/rank_gold.png")
        assertEquals(resolved, resolved?.let { CdnAsset.urlFor(it) })
    }
}
