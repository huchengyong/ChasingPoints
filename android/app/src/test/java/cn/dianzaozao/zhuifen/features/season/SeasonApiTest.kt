package cn.dianzaozao.zhuifen.features.season

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** 赛季 API 门面单测，1:1 对齐 iOS `SeasonAPITests.swift`。 */
class SeasonApiTest {
    private val currentPath = "/api/season/current"
    private val leaderboardPath = "/api/season/leaderboard"
    private val overviewPath = "/api/season/overview"
    private val reportPath = "/api/season/report"
    private val historyPath = "/api/season/history"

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
    fun guestReadsCurrentSeasonAndLeaderboardWithoutAuthorization() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeGuestSession(server)
        server.stub("GET", currentPath, StubHttpServer.json(SeasonFixtures.currentJson()))
        server.stub("GET", leaderboardPath, StubHttpServer.json(SeasonFixtures.leaderboardJson()))
        val api = SeasonApi(session)

        val current = api.current()
        val leaderboard = api.leaderboard(seasonId = 2L, gameType = 2, page = 2)

        assertEquals("active", current.seasonState)
        assertEquals("S3", current.season?.name)
        assertEquals(listOf(7L), leaderboard.list.map { it.userId })
        assertNull(server.requests(currentPath).first().bearerToken)
        val request = server.requests(leaderboardPath).first()
        assertNull(request.bearerToken)
        assertEquals("2", request.query["season_id"])
        assertEquals("2", request.query["game_type"])
        assertEquals("2", request.query["page"])
        assertEquals("20", request.query["page_size"])
    }

    @Test
    fun loggedInReadsUseBearerAndExpectedQuery() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("GET", overviewPath, StubHttpServer.json(SeasonFixtures.overviewJson()))
        server.stub("GET", reportPath, StubHttpServer.json(SeasonFixtures.reportJson()))
        server.stub("GET", historyPath, StubHttpServer.json(SeasonFixtures.historyJson()))
        val api = SeasonApi(session)

        api.overview(gameType = 2)
        api.report(seasonId = 2L, gameType = 1)
        api.history(gameType = 3, page = 2)

        assertEquals("2", server.requests(overviewPath).first().query["game_type"])
        assertEquals("2", server.requests(reportPath).first().query["season_id"])
        assertEquals("1", server.requests(reportPath).first().query["game_type"])
        assertEquals("3", server.requests(historyPath).first().query["game_type"])
        assertEquals("2", server.requests(historyPath).first().query["page"])
        assertEquals("10", server.requests(historyPath).first().query["page_size"])
        for (path in listOf(overviewPath, reportPath, historyPath)) {
            assertEquals(AuthFixtures.OLD_ACCESS, server.requests(path).first().bearerToken)
        }
    }

    @Test
    fun responsesDecodeOptionalBlocksAndQualifiedFlag() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            overviewPath,
            StubHttpServer.json(
                SeasonFixtures.overviewJson(
                    record = null,
                    leaderboard = listOf(SeasonFixtures.leaderboardItemObj(rank = 0, userId = 8L, qualified = false)),
                    availability = mapOf("record" to false),
                ),
            ),
        )
        server.stub("GET", reportPath, StubHttpServer.json(SeasonFixtures.emptyReportJson))
        server.stub(
            "GET",
            historyPath,
            StubHttpServer.json(
                SeasonFixtures.historyJson(
                    list = listOf(SeasonFixtures.historyItemObj(record = null)),
                ),
            ),
        )
        val api = SeasonApi(session)

        val overview = api.overview(gameType = 3)
        val report = api.report(seasonId = 2L, gameType = 3)
        val history = api.history(gameType = 3, page = 1)

        assertNull(overview.record)
        assertEquals(false, overview.availability?.get("record"))
        assertEquals(false, overview.leaderboard.first().qualified)
        assertNull(report.report)
        assertNull(history.list.first().record)
        assertEquals(2L, history.list.first().season?.id)
    }
}
