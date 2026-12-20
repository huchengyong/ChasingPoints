package cn.dianzaozao.zhuifen.features.match.share

import cn.dianzaozao.zhuifen.features.match.rules.EntryLink
import cn.dianzaozao.zhuifen.features.match.rules.EntryLinkTarget
import cn.dianzaozao.zhuifen.features.match.rules.MatchSummaryItem
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 战绩海报纯规则与主题配色单元测试，1:1 复刻 iOS `ShareResultTests.swift` 规则部分。
 */
class ShareResultRulesTest {

    @Test
    fun rankChangeLabelFollowsModeAndSign() {
        assertEquals("练习赛", ShareResultRules.rankChangeLabel(matchMode = "practice", rankChange = 3))
        assertEquals("排位 +3", ShareResultRules.rankChangeLabel(matchMode = "ranked", rankChange = 3))
        assertEquals("排位 -2", ShareResultRules.rankChangeLabel(matchMode = "ranked", rankChange = -2))
        assertEquals("排位 ±0", ShareResultRules.rankChangeLabel(matchMode = null, rankChange = 0))
    }

    @Test
    fun displayNameTruncatesAfterSevenCharactersWithoutGap() {
        assertEquals("我", ShareResultRules.displayName("", fallback = "我"))
        assertEquals("一二三四五六七", ShareResultRules.displayName("一二三四五六七", fallback = "我"))
        assertEquals("一二三四五六…", ShareResultRules.displayName("一二三四五六七八", fallback = "我"))
    }

    @Test
    fun posterQrTargetUsesMatchLinkOnlyForPublicMatches() {
        val matchId = 42L
        val publicTarget = ShareResultRules.resolvePosterQrTarget(visibility = "public", matchId = matchId)
        assertEquals(EntryLink.buildLink(EntryLinkTarget.Match(matchId = matchId)), publicTarget.url)
        assertEquals("微信扫码查看这场比赛", publicTarget.caption)

        for (visibility in listOf("private", null)) {
            val target = ShareResultRules.resolvePosterQrTarget(visibility = visibility, matchId = matchId)
            assertEquals(EntryLink.buildLink(EntryLinkTarget.Home), target.url)
            assertEquals("微信扫码打开追分", target.caption)
        }
        assertEquals(
            EntryLink.BASE,
            ShareResultRules.resolvePosterQrTarget(visibility = "public", matchId = 0L).url,
        )
    }

    @Test
    fun payloadMapsFallbacksCapsAndOpponentBadge() {
        val data = makeShareData(
            gameType = 2,
            gameTypeName = "",
            myName = "一二三四五六七八",
            opponentName = "",
            opponentVipLevel = 3,
            opponentRankLevel = 4,
            result = "",
            rankChange = 2,
            highlights = (1..5).map { item("亮点$it") },
            stats = (1..7).map { item("数据$it") },
        )

        val payload = ShareResultRules.payload(from = data)

        assertEquals("九球追分", payload.gameTypeName)
        assertEquals("已完赛", payload.resultText)
        assertEquals("排位 +2", payload.rankChangeLabel)
        assertEquals("一二三四五六…", payload.myName)
        assertEquals("对手", payload.opponentName)
        assertEquals(listOf("亮点1", "亮点2", "亮点3", "亮点4"), payload.highlights.map { it.label })
        assertEquals(listOf("数据1", "数据2", "数据3", "数据4", "数据5", "数据6"), payload.stats.map { it.label })
        assertEquals(SharePosterBadge(text = "VIP3", tier = "advanced"), payload.opponentBadge)
        assertFalse(payload.isMember)
        assertEquals(0f, payload.headerExtra, 0.001f)
        assertEquals(7, payload.myScore)
        assertEquals(5, payload.opponentScore)
    }

    @Test
    fun payloadSwitchesToMemberTemplateWhenSharerIsMember() {
        val data = makeShareData(
            myVipLevel = 3,
            opponentVipLevel = 1,
            myRankLevel = 4,
            highlights = listOf(item("清台")),
            stats = listOf(item("进球")),
        )

        val payload = ShareResultRules.payload(from = data)

        assertTrue(payload.isMember)
        assertEquals("VIP3", payload.myIdentity.badgeText)
        assertEquals("advanced", payload.myIdentity.tier)
        assertTrue(payload.myIdentity.frameUrl?.endsWith("frame_platinum.png") == true)
        assertEquals(ShareResultRules.MEMBER_HEADER_EXTRA, payload.headerExtra, 0.001f)
        assertEquals(SharePosterBadge(text = "VIP1", tier = "standard"), payload.opponentBadge)
        assertEquals(
            ShareResultRules.posterHeight(highlightCount = 1, statCount = 1) + 124f,
            payload.height,
            0.001f,
        )
    }

    @Test
    fun memberPosterThemesCopyEveryTierPalette() {
        val standard = SharePosterTheme.resolve("standard")
        assertEquals(0x1E180D, standard.backgroundTop)
        assertEquals(0x141109, standard.backgroundBottom)
        assertEquals(0x1E180D, standard.card)
        assertEquals(0.78, standard.cardOpacity, 0.0001)
        assertEquals(0xE0AE12, standard.glowPrimary)
        assertEquals(0.14, standard.glowPrimaryOpacity, 0.0001)
        assertEquals(0.08, standard.glowSecondaryOpacity, 0.0001)
        assertEquals(0xF0C542, standard.title)
        assertEquals(0xD7C89B, standard.subtitle)
        assertEquals(0.16, standard.chipBackgroundOpacity, 0.0001)
        assertEquals(0xF0C542, standard.brand)
        assertEquals(0x9F926E, standard.footnote)

        val advanced = SharePosterTheme.resolve("advanced")
        assertEquals(0x2E2209, advanced.backgroundTop)
        assertEquals(0x241A08, advanced.card)
        assertEquals(0xF0C542, advanced.glowPrimary)
        assertEquals(0.20, advanced.glowPrimaryOpacity, 0.0001)
        assertEquals(0xE0AE12, advanced.glowSecondary)
        assertEquals(0.10, advanced.glowSecondaryOpacity, 0.0001)
        assertEquals(0xF5CF5A, advanced.title)
        assertEquals(0xE2D3A5, advanced.subtitle)
        assertEquals(0xA89A74, advanced.footnote)

        val premium = SharePosterTheme.resolve("premium")
        assertEquals(0x3C2B08, premium.backgroundTop)
        assertEquals(0x8F6507, premium.backgroundBottom)
        assertEquals(0x140E04, premium.card)
        assertEquals(0.72, premium.cardOpacity, 0.0001)
        assertEquals(0xFDE9A6, premium.glowPrimary)
        assertEquals(0.18, premium.glowPrimaryOpacity, 0.0001)
        assertEquals(0xFDE9A6, premium.title)
        assertEquals(0xF0DEB0, premium.subtitle)
        assertEquals(0xD9C48A, premium.footnote)

        // 非会员回落到标准配色。
        assertEquals(SharePosterTheme.resolve("standard"), SharePosterTheme.resolve(""))
        assertEquals(SharePosterTheme.resolve("standard"), SharePosterTheme.resolve(null))
    }

    @Test
    fun payloadNormalizesEmptyCardFieldsAndKeepsTone() {
        val data = makeShareData(
            highlights = listOf(MatchSummaryItem(label = "", value = "", desc = "", tone = "gold")),
        )

        val payload = ShareResultRules.payload(from = data)

        assertEquals(
            listOf(SharePosterCard(label = "--", value = "--", desc = null, tone = "gold")),
            payload.highlights,
        )
        assertNull(payload.opponentBadge)
    }

    @Test
    fun fallbackPayloadKeepsPosterUsableWithoutData() {
        val zone = ZoneId.of("Asia/Shanghai")
        val instant = LocalDate.of(2026, 11, 15).atStartOfDay(zone).toInstant()
        val payload = ShareResultRules.fallbackPayload(now = instant, zoneId = zone)

        assertEquals("中式八球", payload.gameTypeName)
        assertEquals("已完赛", payload.resultText)
        assertEquals("排位 ±0", payload.rankChangeLabel)
        assertEquals("我", payload.myName)
        assertEquals("对手", payload.opponentName)
        assertEquals(0, payload.myScore)
        assertEquals(0, payload.opponentScore)
        assertEquals("2026/11/15", payload.matchTime)
        assertTrue(payload.highlights.isEmpty())
        assertTrue(payload.stats.isEmpty())
        assertNull(payload.opponentBadge)
        assertEquals(EntryLink.BASE, payload.qrURL)
        assertEquals("微信扫码打开追分", payload.qrCaption)
    }

    @Test
    fun posterHeightGrowsWithRowsAndNeverBelowMinimum() {
        assertEquals(818f, ShareResultRules.statsTop(highlightCount = 0), 0.001f)
        assertEquals(988f, ShareResultRules.statsTop(highlightCount = 4), 0.001f)
        assertEquals(1320f, ShareResultRules.posterHeight(highlightCount = 0, statCount = 0), 0.001f)
        assertEquals(1794f, ShareResultRules.posterHeight(highlightCount = 4, statCount = 6), 0.001f)
    }

    @Test
    fun scoreTextNeverAddsThousandsSeparator() {
        assertEquals("1000", ShareResultRules.scoreText(1000))
    }

    @Test
    fun matchTimeTextFormatsIsoOrFallsBackToRaw() {
        val zone = ZoneId.of("Asia/Shanghai")
        assertEquals("对局时间 --", ShareResultRules.matchTimeText("", zoneId = zone))
        assertEquals(
            "对局时间 2026-11-10 20:00",
            ShareResultRules.matchTimeText("2026-11-10T20:00:00+08:00", zoneId = zone),
        )
        assertEquals(
            "对局时间 2026/11/10 20:00",
            ShareResultRules.matchTimeText("2026/11/10 20:00", zoneId = zone),
        )
    }

    private fun item(label: String): MatchSummaryItem =
        MatchSummaryItem(label = label, value = "1", desc = null, tone = null)

    private fun makeShareData(
        matchId: Long = 42L,
        gameType: Int = 3,
        gameTypeName: String = "中式八球",
        myName: String = "我",
        myAvatar: String = "",
        opponentName: String = "对手",
        myScore: Int = 7,
        opponentScore: Int = 5,
        myVipLevel: Int? = null,
        opponentVipLevel: Int? = null,
        myRankLevel: Int? = null,
        opponentRankLevel: Int? = null,
        result: String = "胜利",
        matchTime: String = "2026/11/10 20:00",
        rankChange: Int = 0,
        visibility: String? = "public",
        matchMode: String? = "ranked",
        highlights: List<MatchSummaryItem>? = null,
        stats: List<MatchSummaryItem>? = null,
    ): ShareResultData = ShareResultData(
        matchId = matchId,
        gameType = gameType,
        gameTypeName = gameTypeName,
        myName = myName,
        myAvatar = myAvatar,
        myScore = myScore,
        opponentName = opponentName,
        opponentAvatar = "",
        opponentScore = opponentScore,
        myVipLevel = myVipLevel,
        opponentVipLevel = opponentVipLevel,
        myRankLevel = myRankLevel,
        opponentRankLevel = opponentRankLevel,
        result = result,
        matchTime = matchTime,
        rankChange = rankChange,
        visibility = visibility,
        matchMode = matchMode,
        summaryHighlights = highlights,
        summaryStats = stats,
    )
}
