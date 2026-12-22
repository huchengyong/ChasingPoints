package cn.dianzaozao.zhuifen.features.spectate

import cn.dianzaozao.zhuifen.app.AppRoute
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 观赛大厅纯规则单测，1:1 对齐 iOS `SpectatorLobbyRulesTests.swift`。 */
class SpectatorLobbyRulesTest {
    @Test
    fun listParamsKeepHallStatusAndGameTypeFiltersExplicit() {
        assertEquals(
            mapOf(
                "scope" to "hall",
                "status" to "2",
                "game_type" to "2",
                "page" to "3",
                "page_size" to "20",
            ),
            SpectatorLobbyRules.listParams(
                scope = "hall",
                status = 2,
                gameType = 2,
                page = 3,
                pageSize = 20,
            ),
        )
    }

    @Test
    fun listParamsOmitStatusForFriendScopeAndKeepGameTypeFilter() {
        assertEquals(
            mapOf(
                "scope" to "friends",
                "game_type" to "3",
                "page" to "1",
                "page_size" to "20",
            ),
            SpectatorLobbyRules.listParams(
                scope = "friends",
                status = 1,
                gameType = 3,
                page = 1,
                pageSize = 20,
            ),
        )
    }

    @Test
    fun emptyStateSeparatesHallFinishedFriendAndGameTypeCopy() {
        assertEquals(
            SpectatorLobbyEmptyState(title = "暂无正在进行的对局", subtitle = ""),
            SpectatorLobbyRules.emptyState(scope = "hall", status = 1, gameType = 0),
        )
        assertEquals(
            SpectatorLobbyEmptyState(title = "暂无已结束对局", subtitle = ""),
            SpectatorLobbyRules.emptyState(scope = "hall", status = 2, gameType = 0),
        )
        assertEquals(
            SpectatorLobbyEmptyState(title = "暂无九球追分好友对局", subtitle = ""),
            SpectatorLobbyRules.emptyState(scope = "friends", status = 1, gameType = 2),
        )
        assertEquals(
            SpectatorLobbyEmptyState(title = "暂无九球追分对局", subtitle = ""),
            SpectatorLobbyRules.emptyState(scope = "hall", status = 1, gameType = 2),
        )
        assertEquals(
            SpectatorLobbyEmptyState(title = "暂无好友对局", subtitle = ""),
            SpectatorLobbyRules.emptyState(scope = "friends", status = 1, gameType = 0),
        )
    }

    @Test
    fun statusTextFormatsOngoingDurationAndFinishedCopy() {
        assertEquals("进行中 1分", SpectatorLobbyRules.statusText(status = 1, durationSeconds = 65L))
        assertEquals("已结束", SpectatorLobbyRules.statusText(status = 2, durationSeconds = 3600L))
        assertEquals("0分", SpectatorLobbyRules.formatDuration(0L))
        assertEquals("45秒", SpectatorLobbyRules.formatDuration(45L))
        assertEquals("1小时1分", SpectatorLobbyRules.formatDuration(3660L))
        assertEquals("1天1小时", SpectatorLobbyRules.formatDuration(90_000L))
    }

    @Test
    fun finishedMatchUsesRelativeEndTimeBeforeStatusCopy() {
        val now = Instant.ofEpochSecond(1_800_000_000L)
        val endedAt = now.minusSeconds(7200L).toString()

        val card = SpectatorLobbyRules.normalize(
            match = sampleMatch(id = 9L, status = 2, endTime = endedAt),
            now = now,
        )

        assertEquals("2小时前结束", card.statusText)
    }

    @Test
    fun shouldOpenPlayingOnlyTreatsMyOngoingMatchAsEditable() {
        val live = SpectatorLobbyRules.normalize(
            match = sampleMatch(id = 1L, status = 1, player1Id = 18L, player2Id = 20L),
            userId = 18L,
        )
        assertTrue(SpectatorLobbyRules.shouldOpenPlaying(live, userId = 18L, isLoggedIn = true))
        assertFalse(SpectatorLobbyRules.shouldOpenPlaying(live, userId = 18L, isLoggedIn = false))
        assertFalse(SpectatorLobbyRules.shouldOpenPlaying(live, userId = 0L, isLoggedIn = true))

        val finished = SpectatorLobbyRules.normalize(
            match = sampleMatch(id = 2L, status = 2, player1Id = 18L, player2Id = 20L),
            userId = 18L,
        )
        assertFalse(SpectatorLobbyRules.shouldOpenPlaying(finished, userId = 18L, isLoggedIn = true))
    }

    @Test
    fun finishedMatchRoutesParticipantsToReportAndOthersToPublicDetail() {
        val mine = SpectatorLobbyRules.normalize(
            match = sampleMatch(id = 88L, status = 2, player1Id = 18L, player2Id = 52L),
            userId = 18L,
        )
        assertEquals(
            SpectatorMatchDestination.REPORT,
            SpectatorLobbyRules.destination(mine, userId = 18L, isLoggedIn = true),
        )

        val mineAsSecond = SpectatorLobbyRules.normalize(
            match = sampleMatch(id = 88L, status = 2, player1Id = 52L, player2Id = 18L),
            userId = 18L,
        )
        assertEquals(
            SpectatorMatchDestination.REPORT,
            SpectatorLobbyRules.destination(mineAsSecond, userId = 18L, isLoggedIn = true),
        )

        val others = SpectatorLobbyRules.normalize(
            match = sampleMatch(id = 88L, status = 2, player1Id = 52L, player2Id = 77L),
            userId = 18L,
        )
        assertEquals(
            SpectatorMatchDestination.PUBLIC_DETAIL,
            SpectatorLobbyRules.destination(others, userId = 18L, isLoggedIn = true),
        )

        val guest = SpectatorLobbyRules.normalize(
            match = sampleMatch(id = 88L, status = 2, player1Id = 18L, player2Id = 52L),
            userId = 0L,
        )
        assertEquals(
            SpectatorMatchDestination.PUBLIC_DETAIL,
            SpectatorLobbyRules.destination(guest, userId = 0L, isLoggedIn = false),
        )

        val invalidFinished = SpectatorLobbyRules.normalize(
            match = sampleMatch(id = 0L, status = 2, player1Id = 18L, player2Id = 52L),
            userId = 18L,
        )
        assertNull(SpectatorLobbyRules.destination(invalidFinished, userId = 18L, isLoggedIn = true))

        val live = SpectatorLobbyRules.normalize(
            match = sampleMatch(id = 89L, status = 1, player1Id = 18L, player2Id = 52L),
            userId = 18L,
        )
        assertEquals(
            SpectatorMatchDestination.LIVE,
            SpectatorLobbyRules.destination(live, userId = 18L, isLoggedIn = true),
        )
    }

    @Test
    fun lobbyTabsHideFriendsForGuestsAndMapToScopeAndStatusQueries() {
        assertEquals(listOf("进行中", "已结束"), SpectatorLobbyRules.tabs(isLoggedIn = false).map { it.label })
        assertEquals(listOf("好友", "进行中", "已结束"), SpectatorLobbyRules.tabs(isLoggedIn = true).map { it.label })
        assertEquals(SpectatorLobbyQuery(scope = "friends", status = 0), SpectatorLobbyRules.query("friends"))
        assertEquals(SpectatorLobbyQuery(scope = "hall", status = 1), SpectatorLobbyRules.query("live"))
        assertEquals(SpectatorLobbyQuery(scope = "hall", status = 2), SpectatorLobbyRules.query("finished"))
        assertEquals(SpectatorLobbyQuery(scope = "hall", status = 1), SpectatorLobbyRules.query("unknown"))
    }

    @Test
    fun normalizeMarksTheViewerAndOnlyFinishedWinners() {
        val live = SpectatorLobbyRules.normalize(
            match = sampleMatch(
                id = 1L,
                status = 1,
                gameType = 3,
                gameTypeName = "中式八球",
                matchMode = "ranked",
                player1Id = 18L,
                player1Name = "我",
                player1Score = 4,
                player2Id = 20L,
                player2Name = "阿杰",
                player2Score = 2,
                durationSeconds = 65L,
            ),
            userId = 18L,
        )

        assertTrue(live.isLive)
        assertTrue(live.isMine)
        assertEquals("中式八球 · 排位", live.metaText)
        assertEquals("进行中 1分", live.statusText)
        assertEquals(
            listOf(
                listOf("我", "4", "true", ""),
                listOf("阿杰", "2", "false", ""),
            ),
            live.players.map { listOf(it.name, it.score.toString(), it.isMe.toString(), it.outcome?.rawValue.orEmpty()) },
        )

        val finished = SpectatorLobbyRules.normalize(
            match = sampleMatch(
                id = 2L,
                status = 2,
                gameType = 1,
                gameTypeName = "",
                matchMode = "practice",
                player1Id = 30L,
                player1Name = "",
                player1Score = 3,
                player2Id = 31L,
                player2Name = "球友 B",
                player2Score = 5,
            ),
            userId = 18L,
        )

        assertFalse(finished.isLive)
        assertFalse(finished.isMine)
        assertEquals("斯诺克 · 练习", finished.metaText)
        assertEquals("已结束", finished.statusText)
        assertEquals(
            listOf(
                listOf("选手1", "loser"),
                listOf("球友 B", "winner"),
            ),
            finished.players.map { listOf(it.name, it.outcome?.rawValue.orEmpty()) },
        )

        val draw = SpectatorLobbyRules.normalize(
            match = sampleMatch(id = 3L, status = 2, player1Score = 2, player2Score = 2),
        )
        assertEquals(listOf(null, null), draw.players.map { it.outcome })
    }

    @Test
    fun sectionsGroupOnlyTheMixedFriendsTab() {
        val live = SpectatorLobbyRules.normalize(sampleMatch(id = 1L, status = 1))
        val ended = SpectatorLobbyRules.normalize(sampleMatch(id = 2L, status = 2))

        val friendSections = SpectatorLobbyRules.sections(listOf(ended, live), tabValue = "friends")
        assertEquals(listOf("进行中", "已结束"), friendSections.map { it.title })
        assertEquals(listOf(listOf(1L), listOf(2L)), friendSections.map { s -> s.items.map { it.id } })
        assertEquals(
            listOf("finished"),
            SpectatorLobbyRules.sections(listOf(ended), tabValue = "friends").map { it.key },
        )
        assertEquals(
            listOf("live"),
            SpectatorLobbyRules.sections(listOf(live), tabValue = "live").map { it.key },
        )
        assertTrue(SpectatorLobbyRules.sections(listOf(live), tabValue = "live").first().title.isEmpty())
        assertEquals(emptyList<SpectatorLobbySection>(), SpectatorLobbyRules.sections(emptyList(), tabValue = "live"))
    }

    @Test
    fun gameTypeOptionsIncludeAllOptionFirst() {
        assertEquals(
            listOf("全部球种", "中式八球", "九球追分", "斯诺克", "美式九球"),
            SpectatorLobbyRules.gameTypeOptions.map { it.label },
        )
        assertEquals(
            listOf(0, 3, 2, 1, 4),
            SpectatorLobbyRules.gameTypeOptions.map { it.value },
        )
    }

    @Test
    fun homeLivePreviewShowsAtMostThreeMatchesAndSkipsTheViewerCurrentMatch() {
        assertEquals(3, SpectatorLobbyRules.HOME_LIVE_MATCH_LIMIT)

        val four = (1..4).map { sampleMatch(id = it.toLong()) }
        assertEquals(listOf(1L, 2L, 3L), SpectatorLobbyRules.buildHomeLiveMatches(four).map { it.id })
        assertEquals(
            listOf(1L, 3L, 4L),
            SpectatorLobbyRules.buildHomeLiveMatches(four, currentMatchId = 2L).map { it.id },
        )
        assertEquals(
            emptyList<SpectatorMatchCard>(),
            SpectatorLobbyRules.buildHomeLiveMatches(listOf(sampleMatch(id = 2L)), currentMatchId = 2L),
        )
    }

    @Test
    fun homeLivePreviewReusesTheLobbyCardShapeAndMarksTheViewer() {
        val card = SpectatorLobbyRules.buildHomeLiveMatches(
            list = listOf(sampleMatch(id = 1L, player1Id = 7L, player1Name = "甲1")),
            userId = 7L,
        ).first()

        assertTrue(card.isLive)
        assertTrue(card.isMine)
        assertEquals("中式八球 · 练习", card.metaText)
        assertTrue(card.statusText.startsWith("进行中"))
        assertEquals(
            listOf(
                listOf("甲1", "1", "true"),
                listOf("乙", "0", "false"),
            ),
            card.players.map { listOf(it.name, it.score.toString(), it.isMe.toString()) },
        )
    }

    @Test
    fun homeLivePreviewToleratesAMissingList() {
        assertEquals(emptyList<SpectatorMatchCard>(), SpectatorLobbyRules.buildHomeLiveMatches(null))
    }

    @Test
    fun routesCarryExpectedTitles() {
        assertEquals("观赛大厅", AppRoute.SpectatorLobby.title)
        assertEquals("对局", AppRoute.LiveMatch(matchId = 1L).title)
        assertEquals("对局详情", AppRoute.PublicMatchDetail(matchId = 1L).title)
        assertNotEquals(AppRoute.LiveMatch(matchId = 1L), AppRoute.LiveMatch(matchId = 2L))
        assertNotEquals(AppRoute.PublicMatchDetail(matchId = 1L), AppRoute.PublicMatchDetail(matchId = 2L))
    }

    private fun sampleMatch(
        id: Long,
        status: Int = 1,
        gameType: Int = 3,
        gameTypeName: String = "中式八球",
        matchMode: String? = "practice",
        player1Id: Long = 11L,
        player1Name: String = "甲",
        player1Avatar: String = "",
        player1Score: Int = 1,
        player2Id: Long = 22L,
        player2Name: String = "乙",
        player2Avatar: String = "",
        player2Score: Int = 0,
        durationSeconds: Long = 600L,
        endTime: String? = null,
    ): SpectatorMatch = SpectatorMatch(
        id = id,
        gameType = gameType,
        gameTypeName = gameTypeName,
        matchMode = matchMode,
        status = status,
        player1Id = player1Id,
        player1Name = player1Name,
        player1Avatar = player1Avatar,
        player2Id = player2Id,
        player2Name = player2Name,
        player2Avatar = player2Avatar,
        player1Score = player1Score,
        player2Score = player2Score,
        durationSeconds = durationSeconds,
        endTime = endTime,
    )
}
