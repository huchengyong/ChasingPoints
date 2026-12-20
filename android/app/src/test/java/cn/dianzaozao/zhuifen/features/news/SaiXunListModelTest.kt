package cn.dianzaozao.zhuifen.features.news

import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 赛讯 Tab 页面模型测试，对齐 iOS `SaiXunListModelTests.swift`。 */
class SaiXunListModelTest {
    private val listPath = "/api/event-news/list"

    private fun makeModel(
        server: StubHttpServer,
        now: () -> Instant = { EventNewsTestFixtures.time("2026-04-01T12:00:00+08:00") },
    ): SaiXunListModel = SaiXunListModel(
        session = EventNewsTestFixtures.makeGuestSession(server),
        now = now,
        zoneId = { SaiXunCalendar.shanghaiZoneId },
    )

    @Test
    fun firstLoadRequestsCurrentYearAndBuildsSections() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub(
                "GET",
                listPath,
                StubHttpServer.json(
                    EventNewsTestFixtures.listResponseJson(
                        total = 3,
                        list = listOf(
                            EventNewsTestFixtures.eventNewsJson(id = 1L, tournamentName = "进行中的赛事", status = 1, startDate = "2026-04-01"),
                            EventNewsTestFixtures.eventNewsJson(id = 2L, tournamentName = "即将开始的赛事", status = 0, startDate = "2026-04-20"),
                            EventNewsTestFixtures.eventNewsJson(id = 3L, tournamentName = "已结束的赛事", status = 2, startDate = "2026-02-10"),
                        ),
                    ),
                ),
            )
            val model = makeModel(server)

            model.loadIfNeeded()

            assertEquals(SaiXunListModel.Phase.Loaded, model.phase)
            assertEquals(listOf(1L, 2L, 3L), model.items.map { it.id })
            assertEquals(3, model.total)
            assertFalse(model.hasMore)
            assertEquals(listOf("进行中", "即将开始", "2月"), model.sections.map { it.title })
            assertEquals(
                mapOf("page" to "1", "page_size" to "10", "from" to "2026-01-01", "to" to "2026-12-31"),
                server.requests(listPath).first().query,
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun yearSwitchReloadsFirstPageAndDiscardsStaleResponse() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val firstStarted = CountDownLatch(1)
            val gate = CountDownLatch(1)
            server.stub("GET", listPath) { request ->
                if (request.query["from"] == "2026-01-01") {
                    firstStarted.countDown()
                    gate.await(5, TimeUnit.SECONDS)
                    StubHttpServer.json(
                        EventNewsTestFixtures.listResponseJson(
                            total = 8,
                            list = listOf(EventNewsTestFixtures.eventNewsJson(id = 1L, status = 2, startDate = "2026-02-01")),
                        ),
                    )
                } else {
                    StubHttpServer.json(
                        EventNewsTestFixtures.listResponseJson(
                            total = 1,
                            list = listOf(EventNewsTestFixtures.eventNewsJson(id = 9L, status = 2, startDate = "2025-03-01")),
                        ),
                    )
                }
            }
            val model = makeModel(server)

            val first = async { model.loadIfNeeded() }
            assertTrue(firstStarted.await(5, TimeUnit.SECONDS))
            model.selectYear(2025)
            assertEquals(listOf(9L), model.items.map { it.id })
            assertEquals(1, model.total)

            gate.countDown()
            first.await()

            assertEquals("旧年份的迟到结果必须丢弃", listOf(9L), model.items.map { it.id })
            assertEquals(1, model.total)
            assertEquals(
                mapOf("page" to "1", "page_size" to "10", "from" to "2025-01-01", "to" to "2025-12-31"),
                server.requests(listPath).last().query,
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun loadMoreAppendsNextPage() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", listPath) { request ->
                val page = request.query["page"] ?: "1"
                val ids = if (page == "1") (1..10).toList() else listOf(11, 12)
                StubHttpServer.json(
                    EventNewsTestFixtures.listResponseJson(
                        total = 12,
                        list = ids.map { EventNewsTestFixtures.eventNewsJson(id = it.toLong(), status = 2, startDate = "2026-02-01") },
                    ),
                )
            }
            val model = makeModel(server)

            model.loadIfNeeded()
            assertEquals(10, model.items.size)
            assertTrue(model.hasMore)

            model.loadMore()

            assertEquals((1L..12L).toList(), model.items.map { it.id })
            assertFalse(model.hasMore)
            assertEquals(listOf("1", "2"), server.requests(listPath).map { it.query["page"] })
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun loadMoreFailureKeepsPageAndItems() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", listPath) { request ->
                if (request.query["page"] == "2") {
                    StubHttpServer.raw("boom", status = 503)
                } else {
                    StubHttpServer.json(
                        EventNewsTestFixtures.listResponseJson(
                            total = 12,
                            list = (1..10).map { EventNewsTestFixtures.eventNewsJson(id = it.toLong(), status = 2, startDate = "2026-02-01") },
                        ),
                    )
                }
            }
            val model = makeModel(server)

            model.loadIfNeeded()
            model.loadMore()

            assertEquals(10, model.items.size)
            assertTrue(model.hasMore)
            assertEquals(SaiXunListModel.Phase.Loaded, model.phase)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun refreshFailureKeepsExistingItems() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub(
                "GET",
                listPath,
                StubHttpServer.json(
                    EventNewsTestFixtures.listResponseJson(
                        total = 1,
                        list = listOf(EventNewsTestFixtures.eventNewsJson(id = 5L, status = 1, startDate = "2026-04-01")),
                    ),
                ),
            )
            val model = makeModel(server)
            model.loadIfNeeded()

            server.stub("GET", listPath, StubHttpServer.raw("boom", status = 503))
            model.refresh()

            assertEquals(listOf(5L), model.items.map { it.id })
            assertEquals(SaiXunListModel.Phase.Loaded, model.phase)
            assertNotNull(model.refreshError)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun emptyResponseShowsStatusSpecificEmptyCopy() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub(
                "GET",
                listPath,
                StubHttpServer.json(EventNewsTestFixtures.listResponseJson(total = 0, list = emptyList())),
            )
            val model = makeModel(server)

            model.loadIfNeeded()

            assertEquals(SaiXunListModel.Phase.Empty, model.phase)
            assertEquals("这一年还没有赛讯", model.emptyTitle)
            assertEquals("换个年份看看，或稍后下拉刷新。", model.emptyDescription)

            model.selectStatus(1)
            assertEquals("当前没有进行中的赛事", model.emptyTitle)
            assertNull(model.emptyDescription)
            assertTrue(model.hasNarrowFilter)

            model.selectStatus(0)
            assertEquals("暂无即将开始的赛事", model.emptyTitle)
            assertNull(model.emptyDescription)

            model.selectStatus(2)
            assertEquals("换个年份或球种看看。", model.emptyDescription)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun initialFailureShowsFeedbackAndRetryReloads() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", listPath, StubHttpServer.raw("down", status = 503))
            val model = makeModel(server)

            model.loadIfNeeded()

            val failed = model.phase as SaiXunListModel.Phase.Failed
            assertEquals(LoadFailure.Category.SERVER, failed.failure.category)
            assertEquals("服务暂不可用", failed.failure.feedback(resource = "赛讯").title)

            server.stub("GET", listPath, StubHttpServer.json(EventNewsTestFixtures.listResponseJson(total = 1)))
            model.retry()

            assertEquals(SaiXunListModel.Phase.Loaded, model.phase)
            assertEquals(1, model.items.size)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun appearReloadsOnlyAfterSixtySecondFreshness() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", listPath, StubHttpServer.json(EventNewsTestFixtures.listResponseJson(total = 1)))
            var clock = EventNewsTestFixtures.time("2026-04-01T12:00:00+08:00")
            val model = makeModel(server, now = { clock })

            model.loadIfNeeded()
            assertEquals(1, server.requestCount(listPath))

            clock = clock.plusSeconds(30)
            model.loadIfNeeded()
            assertEquals("未超过 60 秒时不得重复读取", 1, server.requestCount(listPath))

            clock = clock.plusSeconds(31)
            model.loadIfNeeded()
            assertEquals(2, server.requestCount(listPath))
            assertEquals(SaiXunListModel.Phase.Loaded, model.phase)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun filterChangeResetsPaginationToFirstPage() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub(
                "GET",
                listPath,
                StubHttpServer.json(
                    EventNewsTestFixtures.listResponseJson(
                        total = 12,
                        list = listOf(EventNewsTestFixtures.eventNewsJson(id = 1L, status = 1, startDate = "2026-04-01")),
                    ),
                ),
            )
            val model = makeModel(server)
            model.loadIfNeeded()
            model.loadMore()

            model.selectStatus(1)

            assertEquals(listOf(1L), model.items.map { it.id })
            assertEquals(12, model.total)
            assertEquals(
                mapOf("page" to "1", "page_size" to "10", "from" to "2026-01-01", "to" to "2026-12-31", "status" to "1"),
                server.requests(listPath).last().query,
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun logoutClearsListState() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = EventNewsTestFixtures.makeSignedInSession(server)
            server.stub("GET", listPath, StubHttpServer.json(EventNewsTestFixtures.listResponseJson(total = 1)))
            val model = SaiXunListModel(session = session)

            model.loadIfNeeded()
            assertEquals(1, model.items.size)

            session.logout()
            model.syncIdentity()

            assertTrue(model.items.isEmpty())
            assertEquals(0, model.total)
            assertEquals(SaiXunListModel.Phase.Idle, model.phase)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun customYearMarksNarrowFilterAndResetRestoresDefaultYear() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub(
                "GET",
                listPath,
                StubHttpServer.json(EventNewsTestFixtures.listResponseJson(total = 0, list = emptyList())),
            )
            val model = makeModel(server)

            model.loadIfNeeded()
            assertFalse(model.isCustomYear)
            assertFalse(model.hasNarrowFilter)

            model.selectYear(2025)
            assertTrue(model.isCustomYear)
            assertTrue(model.hasNarrowFilter)

            model.resetNarrowFilter()
            assertFalse(model.isCustomYear)
            assertFalse(model.hasNarrowFilter)
            assertEquals(2026, model.filter.year)
            assertEquals(-1, model.filter.status)
            assertEquals(0, model.filter.gameType)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun preloadedFactorySkipsNetworkLoads() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = EventNewsTestFixtures.makeGuestSession(server)
            val model = SaiXunListModel.preloaded(
                session = session,
                items = listOf(EventNewsTestFixtures.eventNewsModel(id = 7L, status = 1, tournamentName = "Tour Championship 2026")),
                now = EventNewsTestFixtures.time("2026-04-01T12:00:00+08:00"),
                zoneId = SaiXunCalendar.shanghaiZoneId,
            )

            model.loadIfNeeded()

            assertEquals(SaiXunListModel.Phase.Loaded, model.phase)
            assertEquals(1, model.items.size)
            assertEquals(0, server.requestCount(listPath))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun nullStatusFilterMatchesAllTabAndDoesNotMarkNarrowFilter() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = EventNewsTestFixtures.makeGuestSession(server)
            val model = SaiXunListModel.preloaded(
                session = session,
                items = emptyList(),
                filter = EventNewsFilter(year = 2026, from = "2026-01-01", to = "2026-12-31", status = null),
                now = EventNewsTestFixtures.time("2026-04-01T12:00:00+08:00"),
                zoneId = SaiXunCalendar.shanghaiZoneId,
            )

            assertFalse(model.hasNarrowFilter)
            assertEquals("这一年还没有赛讯", model.emptyTitle)
            // status == null 等同于全部（-1），点击全部不重复请求。
            model.selectStatus(-1)
            assertEquals(0, server.requestCount(listPath))
        } finally {
            server.shutdown()
        }
    }
}
