package cn.dianzaozao.zhuifen.features.season

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.core.waitUntil
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** 赛季报告状态单测，1:1 对齐 iOS `SeasonReportModelTests.swift`。 */
class SeasonReportModelTest {
    private val path = "/api/season/report"
    private lateinit var server: StubHttpServer

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun firstLoadReadsReportAndBuildsRows() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            path,
            StubHttpServer.json(
                SeasonFixtures.reportJson(
                    topAchievements = listOf(SeasonFixtures.achievementObj()),
                ),
            ),
        )
        val model = SeasonReportModel(session = session, seasonId = 2L, gameType = 3)

        model.loadIfNeeded()

        assertEquals(SeasonReportModel.Phase.Ready, model.phase)
        assertEquals(75, model.winRate)
        assertEquals(listOf(1, 3), model.typeWinRows.map { it.type })
        assertEquals(listOf("斯诺克", "中式八球"), model.typeWinRows.map { it.label })
        assertEquals(listOf(2, 6), model.typeWinRows.map { it.wins })
        assertEquals("段位趋势 1250 → 1280 → 1310", model.trendText)
        assertEquals("赛季十胜", model.report?.topAchievements?.firstOrNull()?.name)

        val request = server.requests(path).first()
        assertEquals("2", request.query["season_id"])
        assertEquals("3", request.query["game_type"])
        assertEquals(AuthFixtures.OLD_ACCESS, request.bearerToken)
    }

    @Test
    fun missingSeasonShowsNotFoundWithoutRequest() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        val model = SeasonReportModel(session = session, seasonId = 0L, gameType = 3)

        model.loadIfNeeded()

        val failed = model.phase as? SeasonReportModel.Phase.Failed
            ?: return@runBlocking fail("非法赛季应直接给出失败提示，实际为 ${model.phase}")
        assertEquals(LoadFailure.Category.NOT_FOUND, failed.failure.category)
        assertEquals(0, server.requestCount(path))
    }

    @Test
    fun emptyReportShowsEmptyPhase() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("GET", path, StubHttpServer.json(SeasonFixtures.emptyReportJson))
        val model = SeasonReportModel(session = session, seasonId = 2L, gameType = 3)

        model.loadIfNeeded()

        assertEquals(SeasonReportModel.Phase.Empty, model.phase)
        assertNull(model.report)
    }

    @Test
    fun switchingGameTypeReloadsWithNewQuery() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("GET", path) { request ->
            val gameType = request.query["game_type"]?.toIntOrNull() ?: 3
            StubHttpServer.json(
                SeasonFixtures.reportJson(
                    winRateByType = mapOf(gameType.toString() to gameType),
                ),
            )
        }
        val model = SeasonReportModel(session = session, seasonId = 2L, gameType = 3)
        model.loadIfNeeded()

        model.selectGameType(2)

        assertEquals(2, model.currentGameType)
        assertEquals(listOf(2), model.typeWinRows.map { it.type })
        assertEquals(listOf(2), model.typeWinRows.map { it.wins })
        assertEquals("2", server.requests(path).last().query["game_type"])
    }

    @Test
    fun emptyRankTrendHidesTrendText() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("GET", path, StubHttpServer.json(SeasonFixtures.reportJson(rankTrend = emptyList())))
        val model = SeasonReportModel(session = session, seasonId = 2L, gameType = 3)

        model.loadIfNeeded()

        assertNull(model.trendText)
    }

    @Test
    fun failureThenRetry() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("GET", path, StubHttpServer.raw("service down", status = 503))
        val model = SeasonReportModel(session = session, seasonId = 2L, gameType = 3)

        model.loadIfNeeded()
        val failed = model.phase as? SeasonReportModel.Phase.Failed
            ?: return@runBlocking fail("加载失败应进入失败态，实际为 ${model.phase}")
        assertEquals(LoadFailure.Category.SERVER, failed.failure.category)

        server.stub("GET", path, StubHttpServer.json(SeasonFixtures.reportJson()))
        model.retry()

        assertEquals(SeasonReportModel.Phase.Ready, model.phase)
        assertEquals(75, model.winRate)
    }

    @Test
    fun guestDoesNotRequest() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeGuestSession(server)
        val model = SeasonReportModel(session = session, seasonId = 2L, gameType = 3)

        model.loadIfNeeded()

        assertEquals(SeasonReportModel.Phase.Idle, model.phase)
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun logoutClearsReportAndLateResultIsDiscarded() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        val gate = CountDownLatch(1)
        server.stub("GET", path) {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(SeasonFixtures.reportJson())
        }
        val model = SeasonReportModel(session = session, seasonId = 2L, gameType = 3)

        val load = async { model.loadIfNeeded() }
        waitUntil { server.requestCount(path) == 1 }
        session.logout()
        model.syncIdentity()
        gate.countDown()
        load.await()

        assertEquals(SeasonReportModel.Phase.Idle, model.phase)
        assertNull(model.report)
    }

    @Test
    fun typeWinBarRatioNormalizesByMaxWinsAndHandlesZeroMax() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            path,
            StubHttpServer.json(
                SeasonFixtures.reportJson(
                    winRateByType = mapOf("1" to 2, "3" to 6),
                ),
            ),
        )
        val model = SeasonReportModel(session = session, seasonId = 2L, gameType = 3)
        model.loadIfNeeded()

        assertEquals(6, model.maxTypeWins)
        assertEquals(1.0, model.typeWinBarRatio(wins = 6), 0.0001)
        assertEquals(2.0 / 6.0, model.typeWinBarRatio(wins = 2), 0.0001)

        server.stub(
            "GET",
            path,
            StubHttpServer.json(
                SeasonFixtures.reportJson(
                    winRateByType = mapOf("1" to 15, "3" to 20),
                ),
            ),
        )
        model.selectGameType(1)
        assertEquals(20, model.maxTypeWins)
        assertEquals(0.75, model.typeWinBarRatio(wins = 15), 0.0001)
        assertEquals(1.0, model.typeWinBarRatio(wins = 20), 0.0001)

        server.stub(
            "GET",
            path,
            StubHttpServer.json(
                SeasonFixtures.reportJson(
                    winRateByType = mapOf("1" to 0, "3" to 0),
                ),
            ),
        )
        model.selectGameType(2)
        assertEquals(0, model.maxTypeWins)
        assertEquals(0.0, model.typeWinBarRatio(wins = 0), 0.0001)
    }

    @Test
    fun preloadedModelDoesNotRequestOnLoadIfNeeded() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        val report = SeasonReportData(
            record = SeasonRecordInfo(seasonId = 2L, matchesPlayed = 10, wins = 7),
            rankTrend = listOf(1200, 1300),
            winRateByType = mapOf("3" to 7),
        )
        val model = SeasonReportModel.preloaded(
            session = session,
            seasonId = 2L,
            gameType = 3,
            report = report,
        )

        model.loadIfNeeded()

        assertEquals(SeasonReportModel.Phase.Ready, model.phase)
        assertEquals(0, server.requestCount(path))
        assertEquals(70, model.winRate)
        assertEquals("段位趋势 1200 → 1300", model.trendText)
    }
}
