package cn.dianzaozao.zhuifen.features.h2h

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class H2HRecordModelTest {

    private lateinit var server: StubHttpServer
    private val shanghai: ZoneId = ZoneId.of("Asia/Shanghai")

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

    private fun makeModel(
        session: SessionStore,
        targetUserId: Long = 0L,
        targetName: String = "",
        opponentId: Long = 18L,
        opponentName: String = "阿杰",
        monthKey: String = "2026-10",
    ): H2HRecordModel = H2HRecordModel(
        session = session,
        targetUserId = targetUserId,
        targetName = targetName,
        opponentId = opponentId,
        opponentName = opponentName,
        monthKey = monthKey,
        zoneId = shanghai,
    )

    @Test
    fun overviewLoadsStatsAndMonthHistory() = runTest {
        val session = restoredSession()
        server.stub(
            "GET",
            "/api/match/h2h/overview",
            StubHttpServer.json(
                h2hOverviewJson(
                    items = listOf(
                        matchItemJson(id = 1L, result = 1, myScore = 7, opponentScore = 5),
                        matchItemJson(id = 2L, result = 2, myScore = 3, opponentScore = 6),
                    ),
                    total = 25L,
                    hasMore = true,
                ),
            ),
        )
        val model = makeModel(session)

        model.reload()

        assertEquals(H2HPageStatus.READY, model.pageStatus)
        assertTrue(model.showSummaryCard)
        assertEquals(8, model.stats?.totalMatches)
        assertEquals(listOf(1L, 2L), model.history.map { it.id })
        assertTrue(model.hasMore)
        assertEquals("你对阿杰略占上风", model.hero.title)
        assertEquals("交锋记录 - 阿杰", model.viewModel.navigationTitle)
        val octRange = H2HRules.monthDateRange("2026-10", zoneId = shanghai)!!
        assertEquals(
            mapOf(
                "opponent_id" to "18",
                "page" to "1",
                "page_size" to "20",
                "start_at" to octRange.startAt,
                "end_at" to octRange.endAt,
            ),
            server.requests("/api/match/h2h/overview").first().query,
        )
    }

    @Test
    fun hiddenOverviewShowsHiddenStateWithoutFakeStats() = runTest {
        val session = restoredSession()
        server.stub("GET", "/api/match/h2h/overview", StubHttpServer.json(h2hOverviewJson(hidden = true)))
        val model = makeModel(session)

        model.reload()

        assertTrue(model.isHidden)
        assertNull(model.stats)
        assertTrue(model.history.isEmpty())
        assertFalse(model.hasMore)
        assertFalse(model.showSummaryCard)
        assertNull(model.failure)
    }

    @Test
    fun partialAvailabilityKeepsHistoryAndHidesSummary() = runTest {
        val session = restoredSession()
        server.stub(
            "GET",
            "/api/match/h2h/overview",
            StubHttpServer.json(
                h2hOverviewJson(
                    items = listOf(matchItemJson(id = 1L)),
                    availabilityJson = """{"opponent":true,"stats":false,"history":true}""",
                ),
            ),
        )
        val model = makeModel(session)

        model.reload()

        assertEquals(H2HPageStatus.PARTIAL, model.pageStatus)
        assertFalse(model.showSummaryCard)
        assertEquals("部分交锋数据加载失败", model.partialMessage)
        assertEquals(listOf(1L), model.history.map { it.id })
    }

    @Test
    fun loadMoreAppendsNextPageUntilTotal() = runTest {
        val session = restoredSession()
        server.stub(
            "GET",
            "/api/match/h2h/overview",
            StubHttpServer.json(
                h2hOverviewJson(
                    items = (1L..20L).map { matchItemJson(id = it) },
                    total = 25L,
                    hasMore = true,
                ),
            ),
        )
        server.stub(
            "GET",
            "/api/match/h2h/history",
            StubHttpServer.json(
                h2hHistoryJson(
                    items = (21L..25L).map { matchItemJson(id = it) },
                    total = 25L,
                ),
            ),
        )
        val model = makeModel(session)
        model.reload()

        model.loadMore()

        assertEquals(25, model.history.size)
        assertFalse(model.hasMore)
        assertEquals("2", server.requests("/api/match/h2h/history").first().query["page"])
        assertEquals("18", server.requests("/api/match/h2h/history").first().query["opponent_id"])

        model.loadMore()
        assertEquals("没有更多时不应再请求", 1, server.requestCount("/api/match/h2h/history"))
    }

    @Test
    fun shiftMonthRequestsNewRange() = runTest {
        val session = restoredSession()
        val novRange = H2HRules.monthDateRange("2026-11", zoneId = shanghai)!!
        server.stub("GET", "/api/match/h2h/overview") { request ->
            if (request.query["start_at"] == novRange.startAt) {
                StubHttpServer.json(h2hOverviewJson(items = listOf(matchItemJson(id = 11L)), total = 1L))
            } else {
                StubHttpServer.json(h2hOverviewJson(items = listOf(matchItemJson(id = 1L)), total = 1L))
            }
        }
        val model = makeModel(session)
        model.reload()
        assertEquals(listOf(1L), model.history.map { it.id })

        model.shiftMonth(offset = 1)

        assertEquals("2026-11", model.selectedMonthKey)
        assertEquals("2026年11月", model.calendar.title)
        assertEquals(listOf(11L), model.history.map { it.id })
        assertEquals(novRange.startAt, server.requests("/api/match/h2h/overview").last().query["start_at"])
        assertEquals(novRange.endAt, server.requests("/api/match/h2h/overview").last().query["end_at"])
    }

    @Test
    fun latestOverviewResponseWinsAcrossMonthShift() = runBlocking {
        val session = restoredSession()
        val firstGate = CountDownLatch(1)
        val secondGate = CountDownLatch(1)
        val calls = AtomicInteger(0)
        server.stub("GET", "/api/match/h2h/overview") {
            val call = calls.incrementAndGet()
            val gate = if (call == 1) firstGate else secondGate
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(h2hOverviewJson(items = listOf(matchItemJson(id = call.toLong())), total = 1L))
        }
        val model = makeModel(session)

        val first = launch(Dispatchers.IO) { model.reload() }
        waitUntil { server.requestCount("/api/match/h2h/overview") == 1 }
        val second = launch(Dispatchers.IO) { model.shiftMonth(offset = 1) }
        waitUntil { server.requestCount("/api/match/h2h/overview") == 2 }

        secondGate.countDown()
        second.join()
        firstGate.countDown()
        first.join()

        assertEquals(2, server.requestCount("/api/match/h2h/overview"))
        assertEquals("旧月份迟到的结果不得覆盖新月份", listOf(2L), model.history.map { it.id })
        assertEquals("2026-11", model.selectedMonthKey)
    }

    @Test
    fun emptyMonthShowsEmptyStatus() = runTest {
        val session = restoredSession()
        server.stub(
            "GET",
            "/api/match/h2h/overview",
            StubHttpServer.json(
                h2hOverviewJson(
                    statsJson = """{"total_matches":0,"my_wins":0,"opponent_wins":0,"win_rate":0.0,"avg_score_diff":0.0,"max_win_streak":0}""",
                    items = emptyList(),
                    total = 0L,
                ),
            ),
        )
        val model = makeModel(session)

        model.reload()

        assertEquals(H2HPageStatus.EMPTY, model.pageStatus)
        assertTrue(model.showSummaryCard)
        assertTrue(model.matchCards.isEmpty())
    }

    @Test
    fun failureCanBeRetriedIntoReadyState() = runTest {
        val session = restoredSession()
        val attempts = AtomicInteger(0)
        server.stub("GET", "/api/match/h2h/overview") {
            if (attempts.incrementAndGet() == 1) {
                StubHttpServer.json("""{"success":false,"message":"竞技读模型不可用"}""")
            } else {
                StubHttpServer.json(h2hOverviewJson(items = listOf(matchItemJson(id = 1L)), total = 1L))
            }
        }
        val model = makeModel(session)

        model.reload()
        assertEquals(H2HPageStatus.ERROR, model.pageStatus)
        assertEquals("交锋数据加载失败", model.failureFeedback?.title)
        assertEquals("竞技读模型不可用", model.failureFeedback?.description)

        model.retry()
        assertEquals(H2HPageStatus.READY, model.pageStatus)
        assertEquals(listOf(1L), model.history.map { it.id })
    }

    @Test
    fun targetAccessFailureExposesToastAndDismissAction() = runTest {
        val session = restoredSession()
        server.stub(
            "GET",
            "/api/match/h2h/overview",
            StubHttpServer.json("""{"success":false,"message":"仅可查看好友的对方战绩"}"""),
        )
        val model = makeModel(session, targetUserId = 52L, targetName = "球友 B")

        model.reload()

        assertEquals("仅可查看好友的对方战绩", model.loadFailureAction?.toastMessage)
        assertEquals("仅可查看好友的对方战绩", model.failureFeedback?.description)
    }

    @Test
    fun identityChangeDropsLateOverview() = runBlocking {
        val session = restoredSession()
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/match/h2h/overview") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(h2hOverviewJson(items = listOf(matchItemJson(id = 1L)), total = 1L))
        }
        val model = makeModel(session)

        val load = launch(Dispatchers.IO) { model.reload() }
        waitUntil { server.requestCount("/api/match/h2h/overview") == 1 }
        session.logout()
        model.onIdentityChanged()
        gate.countDown()
        load.join()

        assertNull("退出后迟到的统计不得写入", model.stats)
        assertTrue("退出后迟到的历史不得写入", model.history.isEmpty())
        assertNotEquals(H2HPageStatus.READY, model.pageStatus)
    }

    private fun matchItemJson(
        id: Long,
        result: Int = 1,
        myScore: Int = 7,
        opponentScore: Int = 5,
        matchTime: String = "2026-10-09T20:30:00+08:00",
    ): String = """{"id":$id,"opponent_id":18,"game_type":3,"game_type_name":"中式八球","opponent_name":"阿杰","opponent_avatar":"","my_score":$myScore,"opponent_score":$opponentScore,"result":$result,"match_time":"$matchTime"}"""

    private fun h2hOverviewJson(
        items: List<String> = emptyList(),
        total: Long = items.size.toLong(),
        hasMore: Boolean = false,
        hidden: Boolean = false,
        statsJson: String = """{"total_matches":8,"my_wins":5,"opponent_wins":3,"win_rate":62.5,"avg_score_diff":1.8,"max_win_streak":3}""",
        availabilityJson: String = """{"opponent":true,"stats":true,"history":true}""",
    ): String = """{"success":true,"hidden":$hidden,"opponent":{"id":18,"name":"阿杰","avatar":""},"stats":$statsJson,"total":$total,"list":[${items.joinToString(",")}],"has_more":$hasMore,"availability":$availabilityJson}"""

    private fun h2hHistoryJson(
        items: List<String>,
        total: Long,
        hidden: Boolean = false,
    ): String = """{"success":true,"hidden":$hidden,"total":$total,"list":[${items.joinToString(",")}]}"""
}
