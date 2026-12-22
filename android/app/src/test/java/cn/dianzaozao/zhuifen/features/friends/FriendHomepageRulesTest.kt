package cn.dianzaozao.zhuifen.features.friends

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 好友主页规则测试，1:1 对齐 iOS `FriendHomepageRulesTests.swift`。 */
class FriendHomepageRulesTest {
    private val now: Instant = AppFormat.parseDateTime("2026-10-11 12:00:00")!!

    @Test
    fun summaryForFriendWithMatches() {
        val summary = FriendHomepageRules.summary(
            totalMatches = 12,
            totalWins = 7,
            lastMatchAt = "2026-10-08 12:00:00",
            now = now,
        )

        assertTrue(summary.hasMatches)
        assertEquals("", summary.heroTitle)
        assertEquals("", summary.heroDesc)
        assertEquals("真实对局 12 场", summary.totalMatchesText)
        assertEquals("累计胜场 7 场", summary.recordText)
        assertEquals("最近更新 3天前", summary.recentMatchText)
        assertEquals("", summary.emptyTitle)
        assertEquals("", summary.emptyDesc)
        assertEquals("对方战绩", summary.battleSectionTitle)
    }

    @Test
    fun summaryFallsBackToCalmEmptyState() {
        val summary = FriendHomepageRules.summary(
            totalMatches = 0,
            totalWins = 0,
            lastMatchAt = "",
            now = now,
        )

        assertFalse(summary.hasMatches)
        assertEquals("", summary.heroTitle)
        assertEquals("", summary.heroDesc)
        assertEquals("真实对局 0 场", summary.totalMatchesText)
        assertEquals("累计胜场 0 场", summary.recordText)
        assertEquals("最近更新 暂无记录", summary.recentMatchText)
        assertEquals("暂无战绩", summary.emptyTitle)
        assertEquals("", summary.emptyDesc)
    }

    @Test
    fun summaryKeepsCopyFreeFromMySideComparison() {
        val summary = FriendHomepageRules.summary(
            totalMatches = 9,
            totalWins = 4,
            lastMatchAt = "2026-10-09 12:00:00",
            now = now,
        )
        val banned = listOf("你", "我们", "交手", "领先", "落后", "追回", "胶着")

        for (word in banned) {
            assertFalse("摘要标题不应出现「$word」", summary.heroTitle.contains(word))
            assertFalse("摘要描述不应出现「$word」", summary.heroDesc.contains(word))
        }
        assertEquals("累计胜场 4 场", summary.recordText)
        assertEquals("最近更新 2天前", summary.recentMatchText)
    }

    @Test
    fun hiddenCopyStaysDedicated() {
        val summary = FriendHomepageRules.summary(totalMatches = 9, totalWins = 4, lastMatchAt = "", now = now)
        assertEquals("对方已隐藏战绩", summary.hiddenTitle)
    }

    @Test
    fun negativeTotalsClampToZero() {
        val summary = FriendHomepageRules.summary(totalMatches = -2, totalWins = -5, lastMatchAt = "", now = now)

        assertFalse(summary.hasMatches)
        assertEquals("真实对局 0 场", summary.totalMatchesText)
        assertEquals("累计胜场 0 场", summary.recordText)
    }

    @Test
    fun summaryHidesInsightAndFactChipsWhenHiddenIsTrue() {
        val summary = FriendHomepageRules.summary(
            totalMatches = 9,
            totalWins = 4,
            lastMatchAt = "2026-10-09 12:00:00",
            hidden = true,
            now = now,
        )

        assertFalse(summary.hasMatches)
        assertEquals("", summary.heroTitle)
        assertEquals("", summary.heroDesc)
        assertEquals("", summary.totalMatchesText)
        assertEquals("", summary.recordText)
        assertEquals("", summary.recentMatchText)
        assertEquals("对方已隐藏战绩", summary.hiddenTitle)
    }
}
