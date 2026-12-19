package cn.dianzaozao.zhuifen.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemberIdentityTest {
    @Test
    fun growthLevelsMapOntoThreeTiers() {
        val identities = (1..5).map { MemberIdentity.resolve(vipLevel = it, rankLevel = 0) }

        assertEquals(listOf("standard", "standard", "advanced", "advanced", "premium"), identities.map { it.tier })
        assertEquals(listOf("标准", "标准", "进阶", "进阶", "尊享"), identities.map { it.tierLabel })
        assertEquals(listOf("VIP1", "VIP2", "VIP3", "VIP4", "VIP5"), identities.map { it.badgeText })
        assertTrue(identities.all { it.showBadge })
    }

    @Test
    fun missingOrInvalidVipLevelHasNoMemberIdentity() {
        for (vipLevel in listOf(0, -1)) {
            val identity = MemberIdentity.resolve(vipLevel = vipLevel, rankLevel = 6)
            assertFalse("vipLevel=$vipLevel", identity.showBadge)
            assertEquals(0, identity.vipLevel)
            assertEquals("", identity.badgeText)
            assertEquals("", identity.tier)
            assertNull("非会员即使有段位也没有头像框", identity.frameUrl)
        }
    }

    @Test
    fun levelsAboveMaximumBecomeTopTier() {
        val identity = MemberIdentity.resolve(vipLevel = 9, rankLevel = 0)
        assertEquals(5, identity.vipLevel)
        assertEquals("VIP5", identity.badgeText)
        assertEquals("premium", identity.tier)
    }

    @Test
    fun frameFollowsRankLevelAndIsNullWhenUnknown() {
        assertEquals(
            "https://cdn.zhuifen.cn/static/images/avatar-frames/frame_platinum.png",
            MemberIdentity.resolve(vipLevel = 3, rankLevel = 4).frameUrl,
        )

        for (rankLevel in listOf(0, 7)) {
            val identity = MemberIdentity.resolve(vipLevel = 3, rankLevel = rankLevel)
            assertNull("rankLevel=$rankLevel", identity.frameUrl)
            assertTrue("没有段位的会员仍显示标识", identity.showBadge)
        }
    }

    @Test
    fun allSixRankFramesAreDistinctCdnAssets() {
        val urls = (1..6).mapNotNull { MemberIdentity.resolve(vipLevel = 3, rankLevel = it).frameUrl }

        assertEquals(6, urls.size)
        assertEquals(6, urls.toSet().size)
        assertTrue(urls.all { it.startsWith("https://cdn.zhuifen.cn/static/images/avatar-frames/") })
    }

    @Test
    fun avatarMetricsScaleFrameAndBadgeWithAvatar() {
        val metrics = MemberAvatarMetrics.resolve(size = 96f)

        assertEquals(96f, metrics.avatarSize)
        assertEquals(96f, metrics.boxSize)
        assertEquals(156f, metrics.frameSize)
        assertEquals(13f, metrics.badgeFontSize)
        assertEquals(20f, metrics.badgeHeight)
        assertEquals(6f, metrics.badgePaddingX)
    }

    @Test
    fun reserveFrameKeepsAvatarAndReservesBox() {
        val metrics = MemberAvatarMetrics.resolve(size = 96f, reserveFrame = true)

        assertEquals(96f, metrics.avatarSize)
        assertEquals(124f, metrics.boxSize)
    }

    @Test
    fun fitFrameShrinksAvatarIntoRequestedFootprint() {
        val fitted = MemberAvatarMetrics.resolve(size = 224f, fitFrame = true, hasFrame = true)

        assertEquals(138f, fitted.avatarSize)
        assertEquals(224f, fitted.boxSize)
        assertEquals(224f, fitted.frameSize)
        assertTrue("头像框不得溢出给定占位", fitted.avatarSize * 1.625f <= fitted.frameSize + 1f)

        val unframed = MemberAvatarMetrics.resolve(size = 224f, fitFrame = true, hasFrame = false)
        assertEquals(224f, unframed.avatarSize)
        assertEquals(224f, unframed.boxSize)
        assertEquals(364f, unframed.frameSize)
    }

    @Test
    fun badgeFontSizeIsClamped() {
        assertEquals(9f, MemberAvatarMetrics.resolve(size = 40f).badgeFontSize)
        assertEquals(13f, MemberAvatarMetrics.resolve(size = 240f).badgeFontSize)
        assertEquals(0f, MemberAvatarMetrics.resolve(size = 0f).avatarSize)
        assertEquals(0f, MemberAvatarMetrics.resolve(size = -12f).avatarSize)
    }

    @Test
    fun defaultAvatarBallNumberAndResourceNameFollowUserId() {
        assertEquals(1, DefaultAvatar.ballNumber(1))
        assertEquals("default_avatar_01", DefaultAvatar.resourceName(1))
        assertEquals(7, DefaultAvatar.ballNumber(7))
        assertEquals("default_avatar_07", DefaultAvatar.resourceName(7))
        assertEquals(15, DefaultAvatar.ballNumber(15))
        assertEquals("default_avatar_15", DefaultAvatar.resourceName(15))
        assertEquals(1, DefaultAvatar.ballNumber(16))
        assertEquals("default_avatar_01", DefaultAvatar.resourceName(16))
        assertEquals(1, DefaultAvatar.ballNumber(0))
        assertEquals("default_avatar_01", DefaultAvatar.resourceName(0))
        assertEquals(1, DefaultAvatar.ballNumber(-3))
        assertEquals("default_avatar_01", DefaultAvatar.resourceName(-3))
    }
}
