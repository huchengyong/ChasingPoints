package cn.dianzaozao.zhuifen.core.state

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PagedHistoryListTest {
    private lateinit var server: StubHttpServer

    @Serializable
    private data class MatchItem(
        val id: Long,
    )

    @Serializable
    private data class MatchPageResponse(
        val success: Boolean = true,
        val total: Int = 0,
        val list: List<MatchItem> = emptyList(),
    )

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private suspend fun makeRestoredSession(): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return session
    }

    private fun makeList(session: SessionStore): PagedHistoryList<MatchItem> =
        PagedHistoryList(session = session) { page ->
            val path = ApiQuery.path("/api/match/list", mapOf("page" to page, "page_size" to 20))
            val resp: MatchPageResponse = session.authorizedRequest(path)
            PageResult(items = resp.list, total = resp.total)
        }

    private fun stubPages(total: Int, pageSize: Int = 20) {
        server.stub("GET", "/api/match/list") { req ->
            val page = req.query["page"]?.toIntOrNull() ?: 1
            val first = (page - 1) * pageSize + 1
            val last = minOf(page * pageSize, total)
            val itemsJson = if (first <= last) {
                (first..last).joinToString(",") { """{"id":$it}""" }
            } else {
                ""
            }
            StubHttpServer.json("""{"success":true,"total":$total,"list":[$itemsJson]}""")
        }
    }

    @Test
    fun firstLoadAndSubsequentCallsRequestOnceAndLoadMoreUntilTotal() = runBlocking(Dispatchers.Default) {
        val session = makeRestoredSession()
        stubPages(total = 25)
        val list = makeList(session)

        list.loadIfNeeded()
        list.loadIfNeeded()

        assertEquals(1, server.requestCount("/api/match/list"))
        assertEquals(PagedHistoryList.Phase.Loaded, list.state.value.phase)
        assertEquals(20, list.state.value.items.size)
        assertTrue(list.hasMore)

        list.loadMore()
        assertEquals(25, list.state.value.items.size)
        assertFalse(list.hasMore)
        assertEquals("2", server.requests("/api/match/list").last().query["page"])

        list.loadMore()
        assertEquals(2, server.requestCount("/api/match/list"))
    }

    @Test
    fun emptyListIsEmptyPhaseAndFailureCanRetry() = runBlocking(Dispatchers.Default) {
        val session = makeRestoredSession()
        stubPages(total = 0)
        val emptyList = makeList(session)
        emptyList.loadIfNeeded()
        assertEquals(PagedHistoryList.Phase.Empty, emptyList.state.value.phase)
        assertTrue(emptyList.state.value.items.isEmpty())

        server.stub("GET", "/api/match/list", StubHttpServer.json("""{"success":false,"message":"查询失败"}"""))
        val failingList = makeList(session)
        failingList.loadIfNeeded()
        assertEquals(PagedHistoryList.Phase.Failed("查询失败"), failingList.state.value.phase)

        stubPages(total = 1)
        failingList.retry()
        assertEquals(PagedHistoryList.Phase.Loaded, failingList.state.value.phase)
        assertEquals(listOf(1L), failingList.state.value.items.map { it.id })
    }

    @Test
    fun refreshFailureKeepsItemsAndLoadMoreFailureKeepsPage() = runBlocking(Dispatchers.Default) {
        val session = makeRestoredSession()
        stubPages(total = 25)
        val list = makeList(session)
        list.loadIfNeeded()

        server.stub("GET", "/api/match/list", StubHttpServer.raw("service down", status = 503))
        list.refresh()
        assertEquals(20, list.state.value.items.size)
        assertEquals(PagedHistoryList.Phase.Loaded, list.state.value.phase)
        assertEquals("服务暂时不可用，请稍后重试", list.state.value.refreshError)

        list.loadMore()
        assertEquals(1, list.state.value.loadedPage)
        assertEquals(20, list.state.value.items.size)
        assertNotNull(list.state.value.loadMoreError)

        stubPages(total = 25)
        list.loadMore()
        assertEquals(2, list.state.value.loadedPage)
        assertEquals(25, list.state.value.items.size)
        assertNull(list.state.value.loadMoreError)
    }

    @Test
    fun loadMoreIsIgnoredWhileRefreshing() = runBlocking(Dispatchers.Default) {
        val session = makeRestoredSession()
        stubPages(total = 25)
        val list = makeList(session)
        list.loadIfNeeded()

        val gate = CountDownLatch(1)
        server.stub("GET", "/api/match/list") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json("""{"success":true,"total":25,"list":[{"id":1}]}""")
        }
        val refreshJob = launch { list.refresh() }
        waitUntil { server.requestCount("/api/match/list") == 2 }

        list.loadMore()
        assertEquals(2, server.requestCount("/api/match/list"))

        gate.countDown()
        refreshJob.join()
    }

    @Test
    fun canceledFirstLoadReturnsToIdleAndIdentitySwitchClearsList() = runBlocking(Dispatchers.Default) {
        val session = makeRestoredSession()
        val failCanceled = AtomicBoolean(true)
        val cancelList = PagedHistoryList(session = session) {
            if (failCanceled.getAndSet(false)) {
                throw ApiError(message = "请求已取消", kind = ApiError.Kind.CANCELED)
            }
            PageResult(items = listOf(MatchItem(1)), total = 1)
        }

        cancelList.loadIfNeeded()
        assertEquals(PagedHistoryList.Phase.Idle, cancelList.state.value.phase)
        cancelList.loadIfNeeded()
        assertEquals(PagedHistoryList.Phase.Loaded, cancelList.state.value.phase)

        // 切号与退出丢弃迟到响应并清空数据。
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/match/list") { req ->
            if (req.bearerToken == AuthFixtures.OLD_ACCESS) {
                gate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json("""{"success":true,"total":1,"list":[{"id":100}]}""")
            } else {
                StubHttpServer.json("""{"success":true,"total":1,"list":[{"id":200}]}""")
            }
        }
        server.stub(
            "POST",
            "/api/auth/login",
            StubHttpServer.json(
                AuthFixtures.loginResponseJson(
                    access = "b-access",
                    refresh = "b-refresh",
                    userJson = AuthFixtures.userInfoJson(id = 2, nickname = "用户B"),
                ),
            ),
        )

        val switchList = makeList(session)
        val oldLoad = launch { switchList.loadIfNeeded() }
        waitUntil { server.requestCount("/api/match/list") == 1 }
        session.logout()
        gate.countDown()
        oldLoad.join()

        assertTrue(switchList.state.value.items.isEmpty())
        switchList.syncIdentity()
        assertEquals(PagedHistoryList.Phase.Idle, switchList.state.value.phase)

        session.login(AuthFixtures.PHONE, "123456")
        switchList.loadIfNeeded()
        assertEquals(listOf(200L), switchList.state.value.items.map { it.id })
        assertEquals("b-access", server.requests("/api/match/list").last().bearerToken)
    }
}
