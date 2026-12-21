package cn.dianzaozao.zhuifen.features.performance

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.config.AppFlags
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.core.waitUntil
import cn.dianzaozao.zhuifen.features.stats.StatsFixtures
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PerformanceModelTest {
    private val path = "/api/member/performance"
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
    fun firstLoadRequestsPerformanceWithGameTypeAndBearer() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub(
            "GET",
            path,
            StubHttpServer.json(
                StatsFixtures.performanceJson(
                    summary = StatsFixtures.summaryJson(),
                    bestWin = StatsFixtures.matchItemJson(matchId = 9L),
                    worstLoss = StatsFixtures.matchItemJson(
                        matchId = 10L,
                        opponentName = "老李",
                        beforeScore = 1300,
                        winRate = 80.0,
                    ),
                    months = StatsFixtures.defaultMonthsJson(),
                ),
            ),
        )
        val model = PerformanceModel(session = session, gameType = 3)

        model.loadIfNeeded()

        assertFalse(model.isInitialLoading)
        assertNull(model.failure)
        assertFalse(model.isLocked)
        assertEquals(14, model.summaryView.wins)
        assertEquals(listOf(9L, 10L), model.notableViews.map { it.matchId })
        assertTrue(model.chart.hasData)
        assertEquals(6, model.chart.bars.size)
        assertEquals(1, server.requestCount(path))
        assertEquals(mapOf("game_type" to "3"), server.requests(path).first().query)
        assertEquals(AuthFixtures.OLD_ACCESS, server.requests(path).first().bearerToken)
    }

    @Test
    fun secondAppearanceUsesPageCacheWithoutRequesting() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", path, StubHttpServer.json(payload(gameType = 3)))
        val model = PerformanceModel(session = session, gameType = 3)

        model.loadIfNeeded()
        model.loadIfNeeded()

        assertEquals(1, server.requestCount(path))
    }

    @Test
    fun switchingToUnreadGameClearsContentAndShowsLoading() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        val gate = CountDownLatch(1)
        stubByGame(gatedCall = 2, gate = gate)
        val model = PerformanceModel(session = session, gameType = 3)
        model.loadIfNeeded()
        assertEquals(14, model.summaryView.wins)

        val switching = async { model.selectGameType(2) }
        waitUntil { server.requestCount(path) == 2 }

        assertEquals(2, model.currentGameType)
        assertTrue("未读球种不能把旧球种内容挂在新球种下", model.isInitialLoading)
        assertNull(model.data)

        gate.countDown()
        switching.await()

        assertEquals(2, model.currentGameType)
        assertEquals(7, model.summaryView.wins)
        assertFalse(model.isInitialLoading)
        assertEquals(mapOf("game_type" to "2"), server.requests(path).last().query)
    }

    @Test
    fun switchingBackToReadGameUsesCacheWithoutRequesting() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        stubByGame(gatedCall = null, gate = null)
        val model = PerformanceModel(session = session, gameType = 3)
        model.loadIfNeeded()

        model.selectGameType(2)
        assertEquals(7, model.summaryView.wins)
        model.selectGameType(3)

        assertEquals(14, model.summaryView.wins)
        assertEquals(2, server.requestCount(path))
    }

    @Test
    fun staleGameResponseIsDiscarded() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        val gate = CountDownLatch(1)
        stubByGame(gatedCall = 2, gate = gate)
        val model = PerformanceModel(session = session, gameType = 3)
        model.loadIfNeeded()

        val stale = async { model.selectGameType(2) }
        waitUntil { server.requestCount(path) == 2 }
        model.selectGameType(4)
        assertEquals(21, model.summaryView.wins)

        gate.countDown()
        stale.await()

        assertEquals(4, model.currentGameType)
        assertEquals(21, model.summaryView.wins)
        assertFalse(model.isFetching)
    }

    @Test
    fun emptyMonthsRendersEmptyCurveButKeepsSummary() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub(
            "GET",
            path,
            StubHttpServer.json(
                StatsFixtures.performanceJson(
                    summary = StatsFixtures.summaryJson(wins = 0, expectedWins = 0.0, winsDiff = 0.0, rating = null),
                    months = emptyList(),
                ),
            ),
        )
        val model = PerformanceModel(session = session, gameType = 3)

        model.loadIfNeeded()

        assertNull(model.failure)
        assertFalse(model.chart.hasData)
        assertEquals(emptyList<PerformanceMonthBar>(), model.chart.bars)
        assertTrue(model.summaryView.available)
        assertEquals(0, model.summaryView.wins)
        assertFalse(model.summaryView.rating.available)
        assertTrue(model.notableViews.isEmpty())
    }

    @Test
    fun initialFailureShowsErrorAndRetryLoadsContent() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", path, StubHttpServer.raw("service down", 503))
        val model = PerformanceModel(session = session, gameType = 3)

        model.loadIfNeeded()

        assertTrue(model.isInitialError)
        assertEquals(LoadFailure.Category.SERVER, model.failure?.category)
        assertNull(model.data)

        server.stub("GET", path, StubHttpServer.json(payload(gameType = 3)))
        model.retry()

        assertFalse(model.isInitialError)
        assertNull(model.failure)
        assertEquals(14, model.summaryView.wins)
    }

    @Test
    fun refreshFailureKeepsContentAndShowsBanner() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", path, StubHttpServer.json(payload(gameType = 3)))
        val model = PerformanceModel(session = session, gameType = 3)
        model.loadIfNeeded()

        server.stub("GET", path, StubHttpServer.raw("service down", 503))
        model.retry()

        assertEquals("刷新失败保留已有内容", 14, model.summaryView.wins)
        assertEquals(LoadFailure.Category.SERVER, model.refreshFailure?.category)
        assertEquals("请稍后重试", model.refreshMessage)
        assertNull(model.failure)
        assertFalse(model.isInitialError)
        assertFalse(model.isFetching)
    }

    @Test
    fun unsupportedGameTypeFallsBackToDefault() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", path, StubHttpServer.json(payload(gameType = 3)))
        val model = PerformanceModel(session = session, gameType = 9)

        model.loadIfNeeded()

        assertEquals(3, model.currentGameType)
        assertEquals("3", server.requests(path).first().query["game_type"])
    }

    @Test
    fun guestDoesNotRequest() = runBlocking(Dispatchers.Default) {
        val session = server.makeSession(credentialStore = InMemoryCredentialStore(null))
        val model = PerformanceModel(session = session, gameType = 3)

        model.loadIfNeeded()

        assertTrue(server.requests.isEmpty())
        assertNull(model.data)
        assertFalse(model.isInitialLoading)
        assertFalse(model.isInitialError)
    }

    @Test
    fun logoutClearsContentAndDropsLateResponse() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        val gate = CountDownLatch(1)
        server.stub("GET", path) {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(payload(gameType = 3))
        }
        val model = PerformanceModel(session = session, gameType = 3)

        val load = async { model.loadIfNeeded() }
        waitUntil { server.requestCount(path) == 1 }

        session.logout()
        model.reloadForIdentityChange()
        gate.countDown()
        load.await()

        assertNull("退出后迟到响应不得写入", model.data)
        assertNull(model.failure)
        assertEquals(1, server.requestCount(path))
    }

    @Test
    fun lockedViewHasNoPurchaseActionUnderComplianceMode() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub(
            "GET",
            path,
            StubHttpServer.json(
                StatsFixtures.performanceJson(
                    locked = true,
                    sampleCount = 12,
                    monthPreview = StatsFixtures.monthPreviewJson(month = "2026-04", sampleCount = 6),
                ),
            ),
        )
        val model = PerformanceModel(session = session, gameType = 3)

        model.loadIfNeeded()

        assertTrue(model.isLocked)
        val locked = model.lockedView
        assertEquals("12", locked?.sampleText)
        assertEquals("1678", locked?.preview?.ratingText)
        assertFalse("合规模式下不出现开通入口", locked?.showPurchase ?: true)
        assertFalse(AppFlags.canShowPaidMembershipEntry)
    }

    @Test
    fun prefilledDataServesImmediatelyWithoutNetworkRequest() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        val initial = PerformanceResponse(
            success = true,
            gameType = 3,
            locked = false,
            sampleCount = 16,
            summary = PerformanceSummary(
                wins = 11,
                expectedWins = 9.0,
                winsDiff = 2.0,
                rating = PerformanceRating(rating = 1780),
            ),
        )
        val model = PerformanceModel(session = session, gameType = 3, initialData = initial)

        model.loadIfNeeded()

        assertEquals(11, model.summaryView.wins)
        assertEquals("1780", model.summaryView.rating.text)
        assertEquals(0, server.requestCount(path))
    }

    private suspend fun makeSignedInSession(): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return session
    }

    private fun payload(gameType: Int): String = StatsFixtures.performanceJson(
        gameType = gameType,
        sampleCount = if (gameType == 2) 7 else 20,
        summary = StatsFixtures.summaryJson(
            wins = when (gameType) {
                2 -> 7
                4 -> 21
                else -> 14
            },
        ),
        bestWin = StatsFixtures.matchItemJson(matchId = 100L + gameType),
        worstLoss = StatsFixtures.matchItemJson(matchId = 200L + gameType),
        months = StatsFixtures.defaultMonthsJson(),
    )

    private fun stubByGame(gatedCall: Int?, gate: CountDownLatch?) {
        val calls = AtomicInteger(0)
        server.stub("GET", path) { request ->
            val call = calls.incrementAndGet()
            if (call == gatedCall && gate != null) {
                gate.await(5, TimeUnit.SECONDS)
            }
            val gameType = request.query["game_type"]?.toIntOrNull() ?: 3
            StubHttpServer.json(payload(gameType = gameType))
        }
    }
}
