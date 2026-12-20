package cn.dianzaozao.zhuifen.features.stats

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.core.waitUntil
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class StatsDetailModelTest {
    private val path = "/api/stats/overview"
    private val april: Instant = AppFormat.parseDateTime("2026-04-15 12:00:00")!!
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
    fun firstLoadRequestsOneOverviewWithGameTypeAndTrendLimit() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", path, StubHttpServer.json(StatsFixtures.overviewJson()))
        val model = makeModel(session)

        model.loadIfNeeded()

        assertTrue(model.hasLoadedOnce)
        assertFalse(model.isInitialLoading)
        assertNull(model.failure)
        assertEquals(26, model.currentStats?.wins)
        assertEquals(61.9, model.currentStats?.winRate ?: 0.0, 0.0001)
        assertEquals(StatsDurationValues(average = 125, fastest = 40, longest = 3720, total = 42), model.duration)
        assertEquals(StatsHighScoreSummary(personalBest = 87, monthBest = 87), model.highScore)
        assertEquals(3, model.opponentRows.size)
        assertEquals(4, model.trendCalendar.summary.matchCount)
        assertEquals(50, model.trendCalendar.summary.winRate)
        assertEquals(1040, model.rankTrend.currentScore)
        assertEquals(1055, model.rankTrend.peakScore)
        assertEquals(2, model.rankDeltaChart.summary.upDays)
        assertEquals(1, server.requestCount(path))
        assertEquals(mapOf("game_type" to "3", "trend_limit" to "100"), server.requests(path).first().query)
        assertEquals(AuthFixtures.OLD_ACCESS, server.requests(path).first().bearerToken)
    }

    @Test
    fun secondAppearanceUsesPageCacheWithoutRequesting() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", path, StubHttpServer.json(StatsFixtures.overviewJson()))
        val model = makeModel(session)

        model.loadIfNeeded()
        model.loadIfNeeded()

        assertEquals(1, server.requestCount(path))
    }

    @Test
    fun switchingToUnreadGameKeepsOldContentAndShowsPending() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        val gate = CountDownLatch(1)
        stubByGame(gatedCall = 2, gate = gate)
        val model = makeModel(session)
        model.loadIfNeeded()
        assertEquals(87, model.highScore.personalBest)

        val switching = async { model.selectGameType(2) }
        waitUntil { server.requestCount(path) == 2 }

        assertEquals(2, model.currentGameType)
        assertTrue(model.isRefreshing)
        assertFalse(model.isInitialLoading)
        assertEquals("新数据到达前保留旧内容", 87, model.highScore.personalBest)

        gate.countDown()
        switching.await()

        assertEquals(2, model.currentGameType)
        assertEquals(55, model.highScore.personalBest)
        assertFalse(model.isRefreshing)
    }

    @Test
    fun switchingBackToReadGameUsesCacheWithoutRequesting() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        stubByGame(gatedCall = null, gate = null)
        val model = makeModel(session)
        model.loadIfNeeded()

        model.selectGameType(2)
        assertEquals(55, model.highScore.personalBest)
        model.selectGameType(3)

        assertEquals(87, model.highScore.personalBest)
        assertEquals(2, server.requestCount(path))
    }

    @Test
    fun staleGameResponseIsDiscarded() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        val gate = CountDownLatch(1)
        stubByGame(gatedCall = 2, gate = gate)
        val model = makeModel(session)
        model.loadIfNeeded()

        val stale = async { model.selectGameType(2) }
        waitUntil { server.requestCount(path) == 2 }
        model.selectGameType(4)
        assertEquals(444, model.highScore.personalBest)

        gate.countDown()
        stale.await()

        assertEquals(4, model.currentGameType)
        assertEquals(444, model.highScore.personalBest)
        assertFalse(model.isRefreshing)
    }

    @Test
    fun emptyOverviewStillRendersEmptySections() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub(
            "GET",
            path,
            StubHttpServer.json(
                StatsFixtures.overviewJson(
                    byGameType = emptyList(),
                    recentTrend = emptyList(),
                    rankScoreTrend = emptyList(),
                    singleHighScores = emptyList(),
                    duration = JSONObject()
                        .put("average_seconds", 0)
                        .put("fastest_seconds", 0)
                        .put("longest_seconds", 0)
                        .put("total_matches", 0),
                    opponentStrength = emptyList(),
                ),
            ),
        )
        val model = makeModel(session)

        model.loadIfNeeded()

        assertTrue(model.hasLoadedOnce)
        assertNull(model.failure)
        assertNull(model.currentStats)
        assertEquals(emptyList<StatsOpponentStrengthRow>(), model.opponentRows)
        assertEquals(StatsHighScoreSummary(personalBest = null, monthBest = null), model.highScore)
        assertNull(model.rankTrend.currentScore)
        assertNull(model.rankTrend.peakScore)
        assertEquals(0, model.rankDeltaChart.summary.upDays + model.rankDeltaChart.summary.downDays)
        assertEquals(0, model.trendCalendar.summary.matchCount)
    }

    @Test
    fun initialFailureShowsErrorAndRetryLoadsContent() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", path, StubHttpServer.raw("service down", 503))
        val model = makeModel(session)

        model.loadIfNeeded()

        assertTrue(model.isInitialError)
        assertEquals(LoadFailure.Category.SERVER, model.failure?.category)
        assertFalse(model.hasLoadedOnce)
        assertNull(model.overview)

        server.stub("GET", path, StubHttpServer.json(StatsFixtures.overviewJson()))
        model.retry()

        assertFalse(model.isInitialError)
        assertTrue(model.hasLoadedOnce)
        assertEquals(26, model.currentStats?.wins)
    }

    @Test
    fun refreshFailureKeepsContentAndShowsBanner() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", path, StubHttpServer.json(StatsFixtures.overviewJson()))
        val model = makeModel(session)
        model.loadIfNeeded()

        server.stub("GET", path, StubHttpServer.raw("service down", 503))
        model.selectGameType(2)

        assertNotNull(model.overview)
        assertEquals(LoadFailure.Category.SERVER, model.refreshFailure?.category)
        assertEquals("请稍后重试", model.refreshMessage)
        assertNull(model.failure)
        assertFalse(model.isInitialError)
        assertFalse(model.isRefreshing)
    }

    @Test
    fun partialAvailabilityPreservesPreviousSectionDataOnRetry() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", path, StubHttpServer.json(StatsFixtures.overviewJson()))
        val model = makeModel(session)
        model.loadIfNeeded()
        assertEquals(87, model.highScore.personalBest)
        assertEquals(3, model.opponentRows.size)

        // 模拟重试时 single_high_scores 分区不可用（availability=false 且 null）
        server.stub(
            "GET",
            path,
            StubHttpServer.json(
                StatsFixtures.overviewJson(
                    singleHighScores = null,
                    opponentStrength = listOf(
                        JSONObject().put("rank_range", "初级(0-1000)").put("matches", 10).put("wins", 7).put("win_rate", 70),
                    ),
                    availability = mapOf(
                        "by_game_type" to true,
                        "recent_trend" to true,
                        "rank_score_trend" to true,
                        "single_high_scores" to false,
                        "duration" to true,
                        "opponent_strength" to true,
                    ),
                ),
            ),
        )
        model.retry()

        assertEquals("不可用分区沿用旧值", 87, model.highScore.personalBest)
        assertEquals("可用分区更新为新值", 1, model.opponentRows.size)
    }

    @Test
    fun monthSwitchFiltersLocallyWithoutRequesting() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", path, StubHttpServer.json(StatsFixtures.overviewJson()))
        val model = makeModel(session)
        model.loadIfNeeded()

        model.shiftMonth(1)

        assertEquals("2026-05", model.selectedMonthKey)
        assertEquals("2026年5月", model.trendCalendar.title)
        assertEquals("2026年5月", model.rankDeltaChart.title)
        assertEquals(1, server.requestCount(path))

        model.shiftMonth(-1)
        assertEquals("2026-04", model.selectedMonthKey)
    }

    @Test
    fun unsupportedGameTypeFallsBackToDefault() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", path, StubHttpServer.json(StatsFixtures.overviewJson()))
        val model = makeModel(session, gameType = 9)

        model.loadIfNeeded()

        assertEquals(3, model.currentGameType)
        assertEquals("3", server.requests(path).first().query["game_type"])
    }

    @Test
    fun guestDoesNotRequest() = runBlocking(Dispatchers.Default) {
        val session = server.makeSession(credentialStore = InMemoryCredentialStore(null))
        val model = makeModel(session)

        model.loadIfNeeded()

        assertTrue(server.requests.isEmpty())
        assertFalse(model.hasLoadedOnce)
        assertFalse(model.isInitialError)
        assertNull(model.overview)
    }

    @Test
    fun logoutClearsContentWithoutRequesting() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", path, StubHttpServer.json(StatsFixtures.overviewJson()))
        val model = makeModel(session)
        model.loadIfNeeded()
        val totalRequests = server.requests.count()

        session.logout()
        model.reloadForIdentityChange()

        assertNull(model.overview)
        assertFalse(model.hasLoadedOnce)
        assertNull(model.failure)
        assertEquals("退出后不得继续请求", totalRequests, server.requests.count())
    }

    @Test
    fun prefilledOverviewServesImmediatelyWithoutNetworkRequest() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        val initial = StatsOverviewResponse(
            success = true,
            byGameType = listOf(
                StatsGameTypeStats(
                    gameType = 3,
                    gameTypeName = "中式八球",
                    totalMatches = 20,
                    wins = 15,
                    losses = 5,
                    winRate = 75.0,
                    highestScore = 92,
                ),
            ),
        )
        val model = StatsDetailModel(
            session = session,
            gameType = 3,
            now = { april },
            initialOverview = initial,
            initialMonthKey = "2026-04",
        )

        model.loadIfNeeded()

        assertTrue(model.hasLoadedOnce)
        assertEquals(15, model.currentStats?.wins)
        assertEquals(0, server.requestCount(path))
    }

    private fun makeModel(session: SessionStore, gameType: Int = 3): StatsDetailModel =
        StatsDetailModel(session = session, gameType = gameType, now = { april })

    private suspend fun makeSignedInSession(): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return session
    }

    private fun stubByGame(gatedCall: Int?, gate: CountDownLatch?) {
        val calls = AtomicInteger(0)
        server.stub("GET", path) { request ->
            val call = calls.incrementAndGet()
            if (call == gatedCall && gate != null) {
                gate.await(5, TimeUnit.SECONDS)
            }
            val gameType = request.query["game_type"]?.toIntOrNull() ?: 3
            val score = when (gameType) {
                2 -> 55
                4 -> 444
                else -> 87
            }
            StubHttpServer.json(
                StatsFixtures.overviewJson(
                    singleHighScores = listOf(
                        StatsFixtures.highScoreJson(matchId = 1L, score = score, date = "2026-04-08"),
                    ),
                ),
            )
        }
    }
}
