package cn.dianzaozao.zhuifen.features.opponents

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.PagedHistoryList
import cn.dianzaozao.zhuifen.core.waitUntil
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

class OpponentRecordModelTest {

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
    fun loadsFirstPageAndStats() = runTest {
        val session = restoredSession()
        server.stub(
            "GET",
            "/api/opponent/list",
            StubHttpServer.json(opponentListJson(items = listOf(opponentItemJson(id = 18L)), totalOpponents = 4, totalWins = 14)),
        )
        val model = OpponentRecordModel(session = session)
        assertNull(model.totalOpponents)
        assertNull(model.totalWins)
        assertEquals("—", model.totalOpponentsText)
        assertEquals("—", model.totalWinsText)

        model.onAppear()

        assertEquals(listOf(18L), model.list.state.value.items.map { it.id })
        assertEquals(4, model.totalOpponents)
        assertEquals(14, model.totalWins)
        assertEquals("58%", model.cards.first().winRateText)
        assertEquals(
            mapOf("page" to "1", "page_size" to "20", "keyword" to ""),
            server.requests("/api/opponent/list").first().query,
        )
    }

    @Test
    fun searchKeepsKeywordAndUpdatesStats() = runTest {
        val session = restoredSession()
        server.stub("GET", "/api/opponent/list") { request ->
            if (request.query["keyword"] == "阿杰") {
                StubHttpServer.json(opponentListJson(items = listOf(opponentItemJson(id = 18L)), totalOpponents = 1, totalWins = 7))
            } else {
                StubHttpServer.json(opponentListJson(items = emptyList(), totalOpponents = 4, totalWins = 14))
            }
        }
        val model = OpponentRecordModel(session = session)
        model.onAppear()

        model.updateKeyword("阿杰")
        model.search()

        assertEquals("阿杰", model.keyword)
        assertEquals(listOf(18L), model.list.state.value.items.map { it.id })
        assertEquals(1, model.totalOpponents)
        assertEquals(7, model.totalWins)
        assertEquals("阿杰", server.requests("/api/opponent/list").last().query["keyword"])
    }

    @Test
    fun loadMoreAppendsNextPage() = runTest {
        val session = restoredSession()
        server.stub("GET", "/api/opponent/list") { request ->
            val page = request.query["page"]?.toIntOrNull() ?: 1
            val ids = if (page == 1) (1L..20L).toList() else (21L..25L).toList()
            StubHttpServer.json(
                opponentListJson(
                    items = ids.map { opponentItemJson(id = it) },
                    total = 25L,
                ),
            )
        }
        val model = OpponentRecordModel(session = session)

        model.onAppear()
        assertEquals(20, model.list.state.value.items.size)
        assertTrue(model.list.hasMore)

        model.list.loadMore()
        assertEquals(25, model.list.state.value.items.size)
        assertFalse(model.list.hasMore)
        assertEquals(listOf("1", "2"), server.requests("/api/opponent/list").map { it.query["page"] })
    }

    @Test
    fun emptyListShowsEmptyPhase() = runTest {
        val session = restoredSession()
        server.stub(
            "GET",
            "/api/opponent/list",
            StubHttpServer.json(opponentListJson(items = emptyList(), totalOpponents = 0, totalWins = 0)),
        )
        val model = OpponentRecordModel(session = session)

        model.onAppear()

        assertEquals(PagedHistoryList.Phase.Empty, model.list.state.value.phase)
    }

    @Test
    fun failureCanBeRetried() = runTest {
        val session = restoredSession()
        val attempts = AtomicInteger(0)
        server.stub("GET", "/api/opponent/list") {
            if (attempts.incrementAndGet() == 1) {
                StubHttpServer.raw("down", status = 503)
            } else {
                StubHttpServer.json(opponentListJson(items = listOf(opponentItemJson(id = 3L))))
            }
        }
        val model = OpponentRecordModel(session = session)

        model.onAppear()
        assertTrue(model.list.state.value.phase is PagedHistoryList.Phase.Failed)
        assertEquals("—", model.totalOpponentsText)
        assertEquals("—", model.totalWinsText)

        model.retry()
        assertEquals(listOf(3L), model.list.state.value.items.map { it.id })
        assertEquals(PagedHistoryList.Phase.Loaded, model.list.state.value.phase)
    }

    @Test
    fun identityChangeDropsLateListAndResetsStats() = runBlocking {
        val session = restoredSession()
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/opponent/list") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(
                opponentListJson(
                    items = listOf(opponentItemJson(id = 7L)),
                    totalOpponents = 1,
                    totalWins = 7,
                ),
            )
        }
        val model = OpponentRecordModel(session = session)

        val job = launch(Dispatchers.IO) { model.onAppear() }
        waitUntil { server.requestCount("/api/opponent/list") == 1 }
        session.logout()
        model.onIdentityChanged()
        gate.countDown()
        job.join()

        assertTrue("退出后迟到的列表不得写入", model.list.state.value.items.isEmpty())
        assertNull(model.totalOpponents)
        assertNull(model.totalWins)
        assertEquals("—", model.totalOpponentsText)
        assertEquals("—", model.totalWinsText)
        assertNotEquals(PagedHistoryList.Phase.Loaded, model.list.state.value.phase)
    }

    private fun opponentItemJson(
        id: Long,
        name: String = "阿杰",
        totalMatches: Int = 12,
        wins: Int = 7,
        losses: Int = 5,
        winRate: Double = 58.33,
        lastMatchAt: String = "2026-10-09T20:30:00+08:00",
    ): String = """{"id":$id,"name":"$name","avatar":"","total_matches":$totalMatches,"wins":$wins,"losses":$losses,"win_rate":$winRate,"last_match_at":"$lastMatchAt"}"""

    private fun opponentListJson(
        items: List<String>,
        totalOpponents: Int = items.size,
        totalMatches: Int = 20,
        totalWins: Int = 10,
        total: Long = items.size.toLong(),
    ): String = """{"success":true,"hidden":false,"total_opponents":$totalOpponents,"total_matches":$totalMatches,"total_wins":$totalWins,"total":$total,"list":[${items.joinToString(",")}]}"""
}
