package cn.dianzaozao.zhuifen.features.match.history

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.PagedHistoryList
import cn.dianzaozao.zhuifen.core.waitUntil
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MatchHistoryModelTest {

    private lateinit var server: StubHttpServer

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun restoredSession(): SessionStore {
        server.stub(
            "GET",
            "/api/user/info",
            StubHttpServer.json(AuthFixtures.userInfoResponseJson()),
        )
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        runBlocking { session.restore() }
        assertNotNull(session.currentIdentity)
        return session
    }

    @Test
    fun outcomeMapsServerResultAndFinalScores() {
        assertNull(MatchOutcome.fromResult(0))
        assertNull(MatchOutcome.fromResult(9))
        assertEquals(MatchOutcome.WIN, MatchOutcome.fromResult(1))
        assertEquals(MatchOutcome.LOSS, MatchOutcome.fromResult(2))
        assertEquals(MatchOutcome.DRAW, MatchOutcome.fromResult(3))

        assertEquals(MatchOutcome.WIN, MatchOutcome.fromScores(3, 1))
        assertEquals(MatchOutcome.LOSS, MatchOutcome.fromScores(1, 3))
        assertEquals(MatchOutcome.DRAW, MatchOutcome.fromScores(2, 2))
        assertEquals("平局", MatchOutcome.DRAW.title)
    }

    @Test
    fun formattingHandlesGameTypesUnitsCompletionSourcesAndDurations() {
        assertEquals("斯诺克", MatchFormatting.gameTypeName(1))
        assertEquals("九球追分", MatchFormatting.gameTypeName(2))
        assertEquals("中式八球", MatchFormatting.gameTypeName(3))
        assertEquals("美式九球", MatchFormatting.gameTypeName(4))
        assertEquals("台球", MatchFormatting.gameTypeName(99))

        assertEquals("分", MatchFormatting.scoreUnit(2))
        assertEquals("局", MatchFormatting.scoreUnit(1))
        assertEquals("局", MatchFormatting.scoreUnit(4))

        assertEquals("裁判结算", MatchFormatting.completionSourceLabel("referee"))
        assertEquals("选手直接完成", MatchFormatting.completionSourceLabel("player_direct"))
        assertEquals("双方确认完成", MatchFormatting.completionSourceLabel("player_confirmed"))
        assertEquals("确认超时自动完成", MatchFormatting.completionSourceLabel("finish_timeout"))
        assertEquals("未知", MatchFormatting.completionSourceLabel("unknown"))
        assertTrue(MatchFormatting.hasReliableCompletionSource("referee"))
        assertFalse(MatchFormatting.hasReliableCompletionSource("unknown"))
        assertFalse(MatchFormatting.hasReliableCompletionSource(""))
        assertFalse(MatchFormatting.hasReliableCompletionSource(null))

        assertNull(MatchFormatting.duration(null))
        assertNull(MatchFormatting.duration(0L))
        assertEquals("42秒", MatchFormatting.duration(42L))
        assertEquals("1分钟", MatchFormatting.duration(60L))
        assertEquals("21分钟", MatchFormatting.duration(1260L))
        assertEquals("21分15秒", MatchFormatting.duration(1275L))
        assertEquals("1小时", MatchFormatting.duration(3600L))
        assertEquals("1小时5分", MatchFormatting.duration(3900L))
    }

    @Test
    fun timeFormattingHandlesRelativeBoundariesAndCrossTimeZones() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val la = ZoneId.of("America/Los_Angeles")
        val base = MatchTimeFormatting.parse("2026-10-09T20:30:00+08:00")!!

        fun relativeAfter(secondsAgo: Long): String = MatchTimeFormatting.relative(
            text = "2026-10-09T20:30:00+08:00",
            now = base.plusSeconds(secondsAgo),
            zoneId = shanghai,
        )

        assertEquals("刚刚", relativeAfter(0L))
        assertEquals("刚刚", relativeAfter(59L))
        assertEquals("1分钟前", relativeAfter(60L))
        assertEquals("1小时前", relativeAfter(3600L))
        assertEquals("1天前", relativeAfter(86_400L))
        assertEquals("29天前", relativeAfter(29L * 86_400L))
        assertEquals("2026-10-09 20:30", relativeAfter(30L * 86_400L))

        assertEquals("16:10", MatchTimeFormatting.clock("2026-08-25T08:10:00Z", zoneId = shanghai))
        assertEquals("01:10", MatchTimeFormatting.clock("2026-08-25T08:10:00Z", zoneId = la))
        assertNull(MatchTimeFormatting.clock(null))
        assertNull(MatchTimeFormatting.clock("不是时间"))

        assertEquals("2026-10-09 20:30", MatchTimeFormatting.absolute("2026-10-09T12:30:00Z", zoneId = shanghai))
        assertEquals("2026-10-09 05:30", MatchTimeFormatting.absolute("2026-10-09T12:30:00Z", zoneId = la))
        assertEquals("时间待同步", MatchTimeFormatting.absolute(null))
        assertEquals("时间待同步", MatchTimeFormatting.absolute(""))
        assertEquals("时间待同步", MatchTimeFormatting.absolute("not-a-date"))
        assertEquals("时间待同步", MatchTimeFormatting.relative("not-a-date"))
    }

    @Test
    fun ongoingRefereeMatchAcceptsOnlyRefereeViewerRole() {
        val refereeOngoing = RefereeOngoingMatch(
            id = 301L,
            viewerRole = "referee",
            gameType = 3,
            player1Id = 11L,
            player1Name = "选手甲",
            player1Avatar = "",
            player2Id = 12L,
            player2Name = "选手乙",
            player2Avatar = "",
            myScore = 2,
            opponentScore = 1,
        )
        val ongoing = OngoingRefereeMatch.from(refereeOngoing)
        assertNotNull(ongoing)
        assertEquals(301L, ongoing!!.matchId)
        assertEquals("选手甲", ongoing.player1Name)
        assertEquals(2, ongoing.player1Score)
        assertEquals(1, ongoing.player2Score)

        val playerOngoing = refereeOngoing.copy(id = 302L, viewerRole = "player1")
        assertNull(OngoingRefereeMatch.from(playerOngoing))
        assertNull(OngoingRefereeMatch.from(null))
    }

    @Test
    fun modelLoadsParticipantRefereeAndOngoingMatchIndependently() = runTest {
        val session = restoredSession()
        server.stub(
            "GET",
            "/api/match/list",
            StubHttpServer.json(
                """
                {
                  "success": true,
                  "total": 1,
                  "list": [
                    {
                      "id": 7,
                      "opponent_id": 18,
                      "game_type": 3,
                      "game_type_name": "中式八球",
                      "opponent_name": "阿杰",
                      "opponent_avatar": "",
                      "my_score": 5,
                      "opponent_score": 3,
                      "result": 1,
                      "match_time": "2026-10-09T20:30:00+08:00"
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )
        server.stub(
            "GET",
            "/api/match/referee/history",
            StubHttpServer.json(
                """
                {
                  "success": true,
                  "total": 1,
                  "list": [
                    {
                      "id": 88,
                      "player1_id": 11,
                      "player1_name": "选手甲",
                      "player1_avatar": "",
                      "player2_id": 12,
                      "player2_name": "选手乙",
                      "player2_avatar": "",
                      "player1_score": 4,
                      "player2_score": 2,
                      "game_type": 3,
                      "game_type_name": "中式八球",
                      "status": 2,
                      "status_text": "已完成",
                      "referee_duration_seconds": 1260
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )
        server.stub(
            "GET",
            "/api/match/current",
            StubHttpServer.json(
                """
                {
                  "success": true,
                  "match": {
                    "id": 301,
                    "viewer_role": "referee",
                    "game_type": 3,
                    "player1_id": 11,
                    "player1_name": "选手甲",
                    "player1_avatar": "",
                    "player2_id": 12,
                    "player2_name": "选手乙",
                    "player2_avatar": "",
                    "my_score": 2,
                    "opponent_score": 1
                  }
                }
                """.trimIndent(),
            ),
        )

        val model = MatchHistoryModel(session = session)
        model.onAppear()

        assertEquals(listOf(7L), model.participant.state.value.items.map { it.id })
        assertEquals(PagedHistoryList.Phase.Loaded, model.participant.state.value.phase)
        assertEquals(301L, model.ongoingMatch.value?.matchId)
        assertEquals(0, server.requestCount("/api/match/referee/history"))

        model.selectSection(HistorySection.REFEREE)
        model.loadCurrentSectionIfNeeded()

        assertEquals(listOf(88L), model.referee.state.value.items.map { it.id })
        assertEquals(1, server.requestCount("/api/match/referee/history"))
        assertEquals(mapOf("page" to "1", "page_size" to "20"), server.requests("/api/match/list").first().query)
        assertEquals(mapOf("page" to "1", "page_size" to "20"), server.requests("/api/match/referee/history").first().query)
    }

    @Test
    fun identityChangeClearsHistoryAndDropsLateOngoingMatch() = runBlocking {
        val session = restoredSession()
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/match/list", StubHttpServer.json("""{"success":true,"total":0,"list":[]}"""))
        server.stub("GET", "/api/match/current") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(
                """
                {
                  "success": true,
                  "match": {
                    "id": 301,
                    "viewer_role": "referee",
                    "game_type": 3,
                    "player1_id": 11,
                    "player1_name": "选手甲",
                    "player1_avatar": "",
                    "player2_id": 12,
                    "player2_name": "选手乙",
                    "player2_avatar": "",
                    "my_score": 2,
                    "opponent_score": 1
                  }
                }
                """.trimIndent(),
            )
        }

        val model = MatchHistoryModel(session = session)
        val job = launch(Dispatchers.IO) { model.loadOngoingMatch() }
        waitUntil { server.requestCount("/api/match/current") == 1 }

        session.logout()
        model.onIdentityChanged()
        gate.countDown()
        job.join()

        assertNull("退出后迟到的进行中执裁卡片不得写入", model.ongoingMatch.value)
        assertTrue(model.participant.state.value.items.isEmpty())
        assertTrue(model.referee.state.value.items.isEmpty())
    }
}
