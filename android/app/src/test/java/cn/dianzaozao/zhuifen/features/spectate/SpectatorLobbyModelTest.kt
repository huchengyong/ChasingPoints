package cn.dianzaozao.zhuifen.features.spectate

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 观赛大厅状态机与接口单测，1:1 对齐 iOS `SpectatorLobbyModelTests.swift`。 */
class SpectatorLobbyModelTest {
    private val path = "/api/public/matches"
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
    fun guestFirstLoadRequestsHallLivePageWithoutAuthorization() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub(
            "GET",
            path,
            listResponse(
                listOf(
                    itemJson(id = 1L, player1Name = "甲1", player2Name = "乙1"),
                    itemJson(id = 2L, player1Name = "甲2", player2Name = "乙2"),
                ),
            ),
        )
        val model = SpectatorLobbyModel(session = session)

        model.loadIfNeeded()

        assertEquals(SpectatorLobbyTab.LIVE, model.tab)
        assertEquals(listOf(1L, 2L), model.cards.map { it.id })
        assertEquals(SpectatorLobbyModel.Phase.Loaded, model.phase)
        assertEquals(2, model.total)
        assertFalse(model.hasMore)
        val request = server.requests(path).first()
        assertEquals(
            mapOf(
                "scope" to "hall",
                "status" to "1",
                "page" to "1",
                "page_size" to "20",
            ),
            request.query,
        )
        assertNull("访客请求不带 Authorization", request.bearerToken)
    }

    @Test
    fun switchingGameTypeReloadsAndDiscardsInflightResult() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        val gate = CountDownLatch(1)
        server.stub("GET", path) { request ->
            if (request.query["game_type"] == "2") {
                listResponse(listOf(itemJson(id = 200L, gameType = 2, gameTypeName = "九球追分")))
            } else {
                gate.await(5, TimeUnit.SECONDS)
                listResponse(listOf(itemJson(id = 100L, gameType = 3, gameTypeName = "中式八球")))
            }
        }
        val model = SpectatorLobbyModel(session = session)

        val firstLoad = async { model.loadIfNeeded() }
        waitUntil { server.requestCount(path) == 1 }
        model.selectGameType(2)

        assertEquals(2, model.gameType)
        assertEquals(listOf(200L), model.cards.map { it.id })
        assertEquals("2", server.requests(path).last().query["game_type"])

        gate.countDown()
        firstLoad.await()
        assertEquals("旧筛选条件的迟到结果不得覆盖新列表", listOf(200L), model.cards.map { it.id })
        assertEquals(SpectatorLobbyModel.Phase.Loaded, model.phase)
    }

    @Test
    fun switchingTabReloadsAndDiscardsInflightResult() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        val gate = CountDownLatch(1)
        server.stub("GET", path) { request ->
            if (request.query["status"] == "2") {
                listResponse(listOf(itemJson(id = 2L, status = 2)))
            } else {
                gate.await(5, TimeUnit.SECONDS)
                listResponse(listOf(itemJson(id = 1L, status = 1)))
            }
        }
        val model = SpectatorLobbyModel(session = session)

        val firstLoad = async { model.loadIfNeeded() }
        waitUntil { server.requestCount(path) == 1 }
        model.selectTab(SpectatorLobbyTab.FINISHED)

        assertEquals(SpectatorLobbyTab.FINISHED, model.tab)
        assertEquals(listOf(2L), model.cards.map { it.id })

        gate.countDown()
        firstLoad.await()
        assertEquals(listOf(2L), model.cards.map { it.id })
        assertEquals("2", server.requests(path).last().query["status"])
    }

    @Test
    fun paginationAppendsNextPageAndDeduplicatesById() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        val firstPage = (1..20).map { itemJson(id = it.toLong()) }
        val secondPage = (20..25).map { itemJson(id = it.toLong()) }
        server.stub("GET", path) { request ->
            if (request.query["page"] == "2") {
                listResponse(secondPage, total = 25)
            } else {
                listResponse(firstPage, total = 25)
            }
        }
        val model = SpectatorLobbyModel(session = session)

        model.loadIfNeeded()
        assertEquals(20, model.cards.size)
        assertTrue(model.hasMore)

        model.loadMore()
        assertEquals((1..25).map { it.toLong() }, model.cards.map { it.id })
        assertFalse(model.hasMore)
        assertEquals("2", server.requests(path).last().query["page"])
    }

    @Test
    fun loadMoreFailureSetsNoticeAndKeepsPage() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        val firstPage = (1..20).map { itemJson(id = it.toLong()) }
        server.stub("GET", path, listResponse(firstPage, total = 25))
        val model = SpectatorLobbyModel(session = session)
        model.loadIfNeeded()

        server.stub("GET", path, StubHttpServer.raw("service down", status = 503))
        model.loadMore()

        assertEquals(1, model.page)
        assertEquals(20, model.cards.size)
        assertEquals(SpectatorLobbyModel.Phase.Loaded, model.phase)
        assertEquals("加载失败，请上拉重试", model.notice)
        model.clearNotice()
        assertNull(model.notice)
    }

    @Test
    fun refreshFailureKeepsExistingListWithBanner() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub("GET", path, listResponse(listOf(itemJson(id = 1L))))
        val model = SpectatorLobbyModel(session = session)
        model.loadIfNeeded()

        server.stub("GET", path, StubHttpServer.raw("service down", status = 503))
        model.refresh()

        assertEquals(listOf(1L), model.cards.map { it.id })
        assertEquals(SpectatorLobbyModel.Phase.Loaded, model.phase)
        assertEquals(LoadFailure.Category.SERVER, model.refreshFailure?.category)
    }

    @Test
    fun emptyListShowsEmptyState() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub("GET", path, listResponse(emptyList()))
        val model = SpectatorLobbyModel(session = session)

        model.loadIfNeeded()

        assertEquals(SpectatorLobbyModel.Phase.Empty, model.phase)
        assertTrue(model.cards.isEmpty())
        assertEquals("暂无正在进行的对局", model.emptyState.title)
    }

    @Test
    fun failureCanRetryIntoLoadedState() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub("GET", path, StubHttpServer.raw("service down", status = 503))
        val model = SpectatorLobbyModel(session = session)

        model.loadIfNeeded()
        val failed = model.phase as? SpectatorLobbyModel.Phase.Failed
            ?: throw AssertionError("应进入失败态")
        assertEquals(LoadFailure.Category.SERVER, failed.failure.category)

        server.stub("GET", path, listResponse(listOf(itemJson(id = 7L))))
        model.retry()

        assertEquals(listOf(7L), model.cards.map { it.id })
        assertEquals(SpectatorLobbyModel.Phase.Loaded, model.phase)
        assertNull(model.refreshFailure)
    }

    @Test
    fun loginAndLogoutReloadAndUpdateTheMeMark() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub("GET", path, listResponse(listOf(itemJson(id = 1L, player1Id = 1L, player2Id = 2L))))
        val model = SpectatorLobbyModel(session = session)

        model.loadIfNeeded()
        assertFalse("访客无法识别「我」", model.cards[0].players[0].isMe)
        assertEquals(SpectatorLobbyTab.LIVE, model.tab)

        server.stub(
            "POST",
            "/api/auth/login",
            StubHttpServer.json(
                AuthFixtures.loginResponseJson(userJson = AuthFixtures.userInfoJson(id = 1L, nickname = "用户A")),
            ),
        )
        session.login(phone = AuthFixtures.PHONE, code = "123456")

        model.syncIdentity()
        assertTrue(model.isLoggedIn)
        assertEquals(listOf("好友", "进行中", "已结束"), model.tabs.map { it.label })
        model.loadIfNeeded()
        assertTrue(model.cards[0].players[0].isMe)
        assertTrue(model.cards[0].isMine)
        assertEquals("login-access-token", server.requests(path).last().bearerToken)

        model.selectTab(SpectatorLobbyTab.FRIENDS)
        assertEquals(SpectatorLobbyTab.FRIENDS, model.tab)
        assertEquals("friends", server.requests(path).last().query["scope"])
        assertNull(server.requests(path).last().query["status"])

        session.logout()
        model.syncIdentity()
        assertFalse(model.isLoggedIn)
        assertEquals("退出后「好友」标签不再可用", SpectatorLobbyTab.LIVE, model.tab)
        assertEquals(listOf("进行中", "已结束"), model.tabs.map { it.label })
        model.loadIfNeeded()
        assertFalse(model.cards[0].players[0].isMe)
        val guestRequest = server.requests(path).last()
        assertEquals("hall", guestRequest.query["scope"])
        assertNull(guestRequest.bearerToken)
    }

    @Test
    fun friendsTabForSignedInUsersHidesStatusFilter() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub(
            "GET",
            path,
            listResponse(
                listOf(
                    itemJson(id = 1L, status = 1),
                    itemJson(id = 2L, status = 2),
                ),
            ),
        )
        val model = SpectatorLobbyModel(session = session)

        model.loadIfNeeded()

        assertEquals(SpectatorLobbyTab.FRIENDS, model.tab)
        assertEquals(listOf("进行中", "已结束"), model.sections.map { it.title })
        val query = server.requests(path).first().query
        assertEquals("friends", query["scope"])
        assertNull(query["status"])
        assertEquals("1", query["page"])
        assertEquals("20", query["page_size"])
    }

    @Test
    fun preloadedModelSkipsAutoLoadWithoutNetworkRequest() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        val model = SpectatorLobbyModel.preloaded(
            session = session,
            tab = SpectatorLobbyTab.LIVE,
            matches = listOf(
                SpectatorMatch(
                    id = 1L,
                    gameType = 3,
                    gameTypeName = "中式八球",
                    matchMode = "ranked",
                    status = 1,
                    player1Id = 11L,
                    player1Name = "甲",
                    player2Id = 22L,
                    player2Name = "乙",
                    player1Score = 4,
                    player2Score = 2,
                    durationSeconds = 600L,
                ),
            ),
        )

        model.loadIfNeeded()

        assertEquals(0, server.requestCount(path))
        assertEquals(SpectatorLobbyModel.Phase.Loaded, model.phase)
        assertEquals(listOf(1L), model.cards.map { it.id })
    }

    // region 夹具辅助

    private fun makeGuestSession(): SessionStore =
        server.makeSession(credentialStore = InMemoryCredentialStore())

    private suspend fun makeSignedInSession(): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(
            credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()),
        )
        session.restore()
        return session
    }

    private fun itemJson(
        id: Long,
        status: Int = 1,
        gameType: Int = 3,
        gameTypeName: String = "中式八球",
        matchMode: String? = "practice",
        player1Id: Long = 11L,
        player1Name: String = "甲",
        player1Avatar: String = "",
        player1Score: Int = 1,
        player2Id: Long = 22L,
        player2Name: String = "乙",
        player2Avatar: String = "",
        player2Score: Int = 0,
        durationSeconds: Long = 600L,
        endTime: String? = null,
    ): String {
        val modePart = if (matchMode != null) ""","match_mode":"$matchMode"""" else ""
        val endPart = if (endTime != null) ""","end_time":"$endTime"""" else ""
        return """{"id":$id,"game_type":$gameType,"game_type_name":"$gameTypeName","status":$status,"player1_id":$player1Id,"player1_name":"$player1Name","player1_avatar":"$player1Avatar","player1_score":$player1Score,"player2_id":$player2Id,"player2_name":"$player2Name","player2_avatar":"$player2Avatar","player2_score":$player2Score,"duration_seconds":$durationSeconds$modePart$endPart}"""
    }

    private fun listResponse(items: List<String>, total: Int? = null) = StubHttpServer.json(
        """{"success":true,"total":${total ?: items.size},"list":[${items.joinToString(",")}]}""",
    )

    // endregion
}
