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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** 历届赛季状态单测，1:1 对齐 iOS `SeasonHistoryModelTests.swift`。 */
class SeasonHistoryModelTest {
    private val path = "/api/season/history"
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
    fun firstLoadReadsFirstPageForTheGameType() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            path,
            StubHttpServer.json(
                SeasonFixtures.historyJson(
                    total = 12L,
                    list = (1..10).map {
                        SeasonFixtures.historyItemObj(season = SeasonFixtures.seasonObj(id = it.toLong(), status = 2))
                    },
                ),
            ),
        )
        val model = SeasonHistoryModel(session = session, gameType = 2)

        model.loadIfNeeded()

        assertEquals(SeasonHistoryModel.Phase.Ready, model.phase)
        assertEquals(10, model.items.size)
        assertTrue(model.hasMore)

        val request = server.requests(path).first()
        assertEquals("2", request.query["game_type"])
        assertEquals("1", request.query["page"])
        assertEquals("10", request.query["page_size"])
        assertEquals(AuthFixtures.OLD_ACCESS, request.bearerToken)
    }

    @Test
    fun secondAppearanceDoesNotRequestAgain() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("GET", path, StubHttpServer.json(SeasonFixtures.historyJson()))
        val model = SeasonHistoryModel(session = session, gameType = 3)

        model.loadIfNeeded()
        model.loadIfNeeded()

        assertEquals(1, server.requestCount(path))
    }

    @Test
    fun emptyHistoryShowsEmptyPhase() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("GET", path, StubHttpServer.json(SeasonFixtures.historyJson(total = 0L, list = emptyList())))
        val model = SeasonHistoryModel(session = session, gameType = 3)

        model.loadIfNeeded()

        assertEquals(SeasonHistoryModel.Phase.Empty, model.phase)
        assertFalse(model.hasMore)
        assertTrue(model.items.isEmpty())
    }

    @Test
    fun switchingGameTypeResetsPaginationAndReadsNewType() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("GET", path) { request ->
            val gameType = request.query["game_type"]?.toIntOrNull() ?: 3
            StubHttpServer.json(
                SeasonFixtures.historyJson(
                    total = 1L,
                    list = listOf(
                        SeasonFixtures.historyItemObj(season = SeasonFixtures.seasonObj(id = gameType.toLong(), status = 2)),
                    ),
                ),
            )
        }
        val model = SeasonHistoryModel(session = session, gameType = 3)
        model.loadIfNeeded()

        model.selectGameType(2)

        assertEquals(2, model.currentGameType)
        assertEquals(listOf(2L), model.items.map { it.id })
        assertFalse(model.isSwitchingGameType)
        assertEquals("2", server.requests(path).last().query["game_type"])
        assertEquals("1", server.requests(path).last().query["page"])
    }

    @Test
    fun loadMoreAppendsAndStopsAtTotal() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("GET", path) { request ->
            if (request.query["page"] == "2") {
                StubHttpServer.json(
                    SeasonFixtures.historyJson(
                        total = 12L,
                        list = listOf(
                            SeasonFixtures.historyItemObj(season = SeasonFixtures.seasonObj(id = 11L, status = 2)),
                            SeasonFixtures.historyItemObj(season = SeasonFixtures.seasonObj(id = 12L, status = 2)),
                        ),
                    ),
                )
            } else {
                StubHttpServer.json(
                    SeasonFixtures.historyJson(
                        total = 12L,
                        list = (1..10).map {
                            SeasonFixtures.historyItemObj(season = SeasonFixtures.seasonObj(id = it.toLong(), status = 2))
                        },
                    ),
                )
            }
        }
        val model = SeasonHistoryModel(session = session, gameType = 3)
        model.loadIfNeeded()

        model.loadMore()

        assertEquals(12, model.items.size)
        assertFalse(model.hasMore)
        assertFalse(model.isLoadingMore)
        assertEquals("2", server.requests(path).last().query["page"])
    }

    @Test
    fun emptyPageStopsPaginationWithoutLooping() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("GET", path) { request ->
            val page = request.query["page"]?.toIntOrNull() ?: 1
            if (page == 2) {
                StubHttpServer.json(SeasonFixtures.historyJson(total = 25L, list = emptyList()))
            } else {
                StubHttpServer.json(
                    SeasonFixtures.historyJson(
                        total = 25L,
                        list = (1..10).map {
                            SeasonFixtures.historyItemObj(season = SeasonFixtures.seasonObj(id = it.toLong(), status = 2))
                        },
                    ),
                )
            }
        }
        val model = SeasonHistoryModel(session = session, gameType = 3)
        model.loadIfNeeded()

        model.loadMore()

        assertEquals(10, model.items.size)
        assertFalse("空页必须立即停止分页", model.hasMore)
    }

    @Test
    fun loadMoreFailureKeepsItemsAndRetriesTheSamePage() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("GET", path) { request ->
            val page = request.query["page"]?.toIntOrNull() ?: 1
            if (page == 2) {
                StubHttpServer.raw("service down", status = 503)
            } else {
                StubHttpServer.json(
                    SeasonFixtures.historyJson(
                        total = 15L,
                        list = (1..10).map {
                            SeasonFixtures.historyItemObj(season = SeasonFixtures.seasonObj(id = it.toLong(), status = 2))
                        },
                    ),
                )
            }
        }
        val model = SeasonHistoryModel(session = session, gameType = 3)
        model.loadIfNeeded()

        model.loadMore()

        assertEquals("加载更多失败必须保留已读条目", 10, model.items.size)
        assertNotNull(model.refreshFailure)
        assertFalse(model.isLoadingMore)

        server.stub("GET", path) { request ->
            val page = request.query["page"]?.toIntOrNull() ?: 1
            if (page == 2) {
                StubHttpServer.json(
                    SeasonFixtures.historyJson(
                        total = 15L,
                        list = (11..15).map {
                            SeasonFixtures.historyItemObj(season = SeasonFixtures.seasonObj(id = it.toLong(), status = 2))
                        },
                    ),
                )
            } else {
                StubHttpServer.json(SeasonFixtures.historyJson(total = 15L, list = emptyList()))
            }
        }
        model.retryFailedRefresh()

        assertEquals(15, model.items.size)
        assertEquals("加载更多失败重试必须仍请求失败的那一页", "2", server.requests(path).last().query["page"])
        assertNull(model.refreshFailure)
    }

    @Test
    fun refreshFailureKeepsItemsAndRetriesPageOneViaRetryFailedRefresh() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            path,
            StubHttpServer.json(
                SeasonFixtures.historyJson(
                    total = 15L,
                    list = (1..10).map {
                        SeasonFixtures.historyItemObj(season = SeasonFixtures.seasonObj(id = it.toLong(), status = 2))
                    },
                ),
            ),
        )
        val model = SeasonHistoryModel(session = session, gameType = 3)
        model.loadIfNeeded()
        assertEquals(10, model.items.size)

        server.stub("GET", path, StubHttpServer.raw("service down", status = 503))
        model.refresh()

        assertEquals(SeasonHistoryModel.Phase.Ready, model.phase)
        assertEquals("刷新失败必须保留已读条目", 10, model.items.size)
        assertNotNull(model.refreshFailure)

        server.stub(
            "GET",
            path,
            StubHttpServer.json(
                SeasonFixtures.historyJson(
                    total = 15L,
                    list = (11..20).map {
                        SeasonFixtures.historyItemObj(season = SeasonFixtures.seasonObj(id = it.toLong(), status = 2))
                    },
                ),
            ),
        )
        model.retryFailedRefresh()

        assertEquals("刷新失败重试必须重新请求第 1 页而非 loadMore", "1", server.requests(path).last().query["page"])
        assertNull(model.refreshFailure)
        assertEquals(11L, model.items.first().id)
    }

    @Test
    fun initialFailureThenRetry() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        server.stub("GET", path, StubHttpServer.raw("service down", status = 503))
        val model = SeasonHistoryModel(session = session, gameType = 3)

        model.loadIfNeeded()
        val failed = model.phase as? SeasonHistoryModel.Phase.Failed
            ?: return@runBlocking fail("首次加载失败应进入失败态，实际为 ${model.phase}")
        assertEquals(LoadFailure.Category.SERVER, failed.failure.category)

        server.stub("GET", path, StubHttpServer.json(SeasonFixtures.historyJson()))
        model.retry()

        assertEquals(SeasonHistoryModel.Phase.Ready, model.phase)
        assertEquals(1, model.items.size)
    }

    @Test
    fun guestDoesNotRequest() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeGuestSession(server)
        val model = SeasonHistoryModel(session = session, gameType = 3)

        model.loadIfNeeded()

        assertEquals(SeasonHistoryModel.Phase.Idle, model.phase)
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun lateResultAfterLogoutIsDiscarded() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        val gate = CountDownLatch(1)
        server.stub("GET", path) {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(SeasonFixtures.historyJson())
        }
        val model = SeasonHistoryModel(session = session, gameType = 3)

        val load = async { model.loadIfNeeded() }
        waitUntil { server.requestCount(path) == 1 }
        session.logout()
        model.syncIdentity()
        gate.countDown()
        load.await()

        assertEquals(SeasonHistoryModel.Phase.Idle, model.phase)
        assertTrue(model.items.isEmpty())
    }

    @Test
    fun preloadedModelDoesNotRequestOnLoadIfNeeded() = runBlocking(Dispatchers.Default) {
        val session = SeasonFixtures.makeSignedInSession(server)
        val row = SeasonHistoryRow(
            id = 2L,
            name = "S2",
            dateRange = "2026-04-01 ~ 2026-06-30",
            hasRecord = true,
            rankText = "第 3 名",
            matches = 12,
            wins = 9,
            winRate = 75,
            reportUrl = "/subPages/season/report?id=2&game_type=3",
        )
        val model = SeasonHistoryModel.preloaded(
            session = session,
            gameType = 3,
            items = listOf(row),
            hasMore = false,
        )

        model.loadIfNeeded()

        assertEquals(SeasonHistoryModel.Phase.Ready, model.phase)
        assertEquals(0, server.requestCount(path))
        assertEquals(listOf(row), model.items)
    }
}
