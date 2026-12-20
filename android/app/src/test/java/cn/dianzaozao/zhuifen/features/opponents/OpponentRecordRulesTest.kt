package cn.dianzaozao.zhuifen.features.opponents

import cn.dianzaozao.zhuifen.app.AppRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpponentRecordRulesTest {

    @Test
    fun requestParamsCarryTargetUserIdInFriendMode() {
        val friendParams = OpponentRecordRules.requestParams(
            page = 2,
            pageSize = 20,
            keyword = "阿杰",
            targetUserId = 52L,
        ).mapValues { it.value.toString() }

        assertEquals(
            mapOf(
                "page" to "2",
                "page_size" to "20",
                "keyword" to "阿杰",
                "target_user_id" to "52",
            ),
            friendParams,
        )

        val selfParams = OpponentRecordRules.requestParams(
            page = 1,
            pageSize = 20,
            keyword = "",
            targetUserId = 0L,
        ).mapValues { it.value.toString() }

        assertEquals(
            mapOf(
                "page" to "1",
                "page_size" to "20",
                "keyword" to "",
            ),
            selfParams,
        )
    }

    @Test
    fun viewModelKeepsSelfAndFriendCopy() {
        assertEquals(
            OpponentRecordViewModel(
                isTargetMode = false,
                subjectName = "你",
                navigationTitle = "过往对手",
                loginHint = "请登录后查看过往对手",
                searchPlaceholder = "搜索对手",
                emptyText = "暂无过往对手",
                emptyHint = "快去发起一场 PK 吧",
            ),
            OpponentRecordRules.viewModel(targetName = "", targetUserId = 0L),
        )
        assertEquals(
            OpponentRecordViewModel(
                isTargetMode = true,
                subjectName = "球友 B",
                navigationTitle = "对方战绩",
                loginHint = "请登录后查看对方战绩",
                searchPlaceholder = "搜索 TA 的对手",
                emptyText = "暂无过往对手",
                emptyHint = "",
            ),
            OpponentRecordRules.viewModel(targetName = "球友 B", targetUserId = 52L),
        )
    }

    @Test
    fun h2hRouteKeepsTargetUserContext() {
        assertEquals(
            AppRoute.H2hRecord(
                opponentId = 18L,
                targetUserId = 52L,
                targetName = "球友 B",
                targetAvatar = "https://img.example/b.png",
                opponentName = "阿杰",
            ),
            OpponentRecordRules.h2hRoute(
                opponent = record(id = 18L, name = "阿杰"),
                targetUserId = 52L,
                targetName = "球友 B",
                targetAvatar = "https://img.example/b.png",
            ),
        )
        assertEquals(
            AppRoute.H2hRecord(
                opponentId = 18L,
                targetUserId = 0L,
                targetName = "",
                targetAvatar = "",
                opponentName = "阿杰",
            ),
            OpponentRecordRules.h2hRoute(
                opponent = record(id = 18L, name = "阿杰"),
                targetUserId = 0L,
                targetName = "",
                targetAvatar = "",
            ),
        )
    }

    @Test
    fun statDisplayTextShowsEmDashWhenNullOrFailed() {
        assertEquals("—", OpponentRecordRules.statDisplayText(null))
        assertEquals("—", OpponentRecordRules.statDisplayText(4, isFailed = true))
        assertEquals("0", OpponentRecordRules.statDisplayText(0))
        assertEquals("14", OpponentRecordRules.statDisplayText(14))
    }

    @Test
    fun cardConvertsRecordIntoReplayFriendlyCopy() {
        val card = OpponentRecordRules.card(
            opponent = record(id = 18L, name = "阿杰", wins = 7, losses = 5, winRate = 58.33),
            subjectName = "你",
        )

        assertEquals("你略占上风", card.relationshipText)
        assertEquals("领先", card.relationshipBadge)
        assertEquals("7 胜 5 负", card.recordText)
        assertEquals("58%", card.winRateText)
        assertEquals("12 场交锋", card.sampleText)
        assertEquals(OpponentTone.LEAD, card.tone)
    }

    @Test
    fun cardMapsClearTrailToSuppressedBadge() {
        val card = OpponentRecordRules.card(
            opponent = record(id = 19L, name = "小李", totalMatches = 8, wins = 2, losses = 6, winRate = 25.0),
            subjectName = "你",
        )

        assertEquals("被压制", card.relationshipBadge)
        assertEquals(OpponentTone.TRAIL, card.tone)
    }

    @Test
    fun cardMarksCurrentUserAndLabelsWinRateInFriendLists() {
        val card = OpponentRecordRules.card(
            opponent = record(id = 18L, name = "我自己", wins = 3, losses = 2, winRate = 60.0),
            subjectName = "球友 B",
            currentUserId = 18L,
            showWinRateLabel = true,
        )

        assertTrue(card.isMeOpponent)
        assertEquals("60% 胜率", card.winRateText)
    }

    @Test
    fun cardUsesBackendTotalMatchesAsSampleSource() {
        val card = OpponentRecordRules.card(
            opponent = record(id = 20L, name = "阿峰", totalMatches = 6, wins = 4, losses = 0, winRate = 100.0),
            subjectName = "你",
        )

        assertEquals("6 场交锋", card.sampleText)
        assertEquals("你明显占优", card.relationshipText)
        assertEquals("压制", card.relationshipBadge)
    }

    @Test
    fun cardShowsEmDashWinRateWhenNoMatchesPlayed() {
        val defaultCard = OpponentRecordRules.card(
            opponent = record(id = 21L, name = "新球友", totalMatches = 0, wins = 0, losses = 0, winRate = 0.0, lastMatchAt = ""),
            subjectName = "你",
        )
        val labeledCard = OpponentRecordRules.card(
            opponent = record(id = 21L, name = "新球友", totalMatches = 0, wins = 0, losses = 0, winRate = 0.0, lastMatchAt = ""),
            subjectName = "球友 B",
            showWinRateLabel = true,
        )

        assertEquals("—", defaultCard.winRateText)
        assertEquals("—", labeledCard.winRateText)
        assertEquals("还没交过手", defaultCard.lastMatchText)
        assertEquals(OpponentTone.WAITING, defaultCard.tone)
    }

    private fun record(
        id: Long,
        name: String = "阿杰",
        totalMatches: Int = 0,
        wins: Int = 7,
        losses: Int = 5,
        winRate: Double = 58.33,
        lastMatchAt: String = "2026-03-27 18:30:00",
    ): OpponentRecord = OpponentRecord(
        id = id,
        name = name,
        avatar = "",
        totalMatches = totalMatches,
        wins = wins,
        losses = losses,
        winRate = winRate,
        lastMatchAt = lastMatchAt,
    )
}
