package cn.dianzaozao.zhuifen.features.ranking

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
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
import org.junit.Before
import org.junit.Test

/** 排行榜领奖台、接口与状态机单测，1:1 对齐 iOS `RankingTests.swift`。 */
class RankingModelTest {
    private val path = "/api/public/rank/leaderboard"
    private lateinit var server: StubHttpServer

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    // region 领奖台

    @Test
    fun podiumKeepsThreeFixedSlotsWhenFewerThanThreePlayersExist() {
        val slots = PodiumSlot.build(
            topThree = listOf(
                item(rank = 1, userId = 101L, nickname = "冠军"),
                item(rank = 2, userId = 102L, nickname = "亚军"),
            ),
        )

        assertEquals(listOf("second", "first", "third"), slots.map { it.placement })
        assertEquals(listOf(2, 1, 3), slots.map { it.rank })
        assertEquals("亚军", slots[0].user?.nickname)
        assertEquals("冠军", slots[1].user?.nickname)
        assertNull(slots[2].user)
    }

    @Test
    fun podiumPadsMissingEntriesWhenOnlyChampionExists() {
        val slots = PodiumSlot.build(
            topThree = listOf(item(rank = 1, userId = 201L, nickname = "第一名")),
        )

        assertEquals(3, slots.size)
        assertNull(slots[0].user)
        assertEquals("第一名", slots[1].user?.nickname)
        assertNull(slots[2].user)
    }

    // endregion

    // region 读取与分页

    @Test
    fun guestFirstLoadRequestsFirstPageWithoutAuthorization() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub(
            "GET",
            path,
            leaderboardStub(
                topThree = listItemsJson(1..3),
                list = listItemsJson(4..10),
                total = 10,
            ),
        )
        val model = RankingModel(session = session)

        model.loadIfNeeded()

        assertEquals(RankingModel.Phase.Loaded, model.phase)
        assertEquals(listOf(1, 2, 3), model.topThree.map { it.rank })
        assertEquals((4..10).toList(), model.list.map { it.rank })
        assertNull(model.myRanking)
        val request = server.requests(path).first()
        assertEquals("3", request.query["game_type"])
        assertEquals("1", request.query["page"])
        assertEquals("20", request.query["page_size"])
        assertNull(request.bearerToken)
    }

    @Test
    fun signedInLoadSendsBearerToken() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub(
            "GET",
            path,
            leaderboardStub(
                topThree = listItemsJson(1..3),
                total = 3,
            ),
        )
        val model = RankingModel(session = session)

        model.loadIfNeeded()

        assertEquals(AuthFixtures.OLD_ACCESS, server.requests(path).first().bearerToken)
    }

    @Test
    fun returningToLoadedRankingDoesNotRequestAgain() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub(
            "GET",
            path,
            leaderboardStub(topThree = listItemsJson(1..3), total = 3),
        )
        val model = RankingModel(session = session)

        model.loadIfNeeded()
        model.loadIfNeeded()
        model.loadIfNeeded()

        assertEquals(1, server.requestCount(path))
    }

    @Test
    fun emptyLeaderboardIsEmptyPhaseNotFailure() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub("GET", path, leaderboardStub(total = 0))
        val model = RankingModel(session = session)

        model.loadIfNeeded()

        assertEquals(RankingModel.Phase.Empty, model.phase)
        assertTrue(model.topThree.isEmpty())
        assertTrue(model.list.isEmpty())
        assertFalse(model.hasMore)
    }

    @Test
    fun nullListsFromServerDegradeToEmptySafely() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub(
            "GET",
            path,
            StubHttpServer.json("""{"success":true,"total":0,"top_three":null,"my_ranking":null,"list":null}"""),
        )
        val model = RankingModel(session = session)

        model.loadIfNeeded()

        assertEquals(RankingModel.Phase.Empty, model.phase)
        assertTrue(model.topThree.isEmpty())
        assertTrue(model.list.isEmpty())
        assertNull(model.myRanking)
    }

    @Test
    fun firstLoadFailureCanRetryIntoLoadedState() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub("GET", path, StubHttpServer.raw("service down", status = 503))
        val model = RankingModel(session = session)

        model.loadIfNeeded()
        assertTrue("首页失败应进入错误态", model.phase is RankingModel.Phase.Failed)

        server.stub("GET", path, leaderboardStub(topThree = listItemsJson(1..3), total = 3))
        model.retry()

        assertEquals(RankingModel.Phase.Loaded, model.phase)
        assertEquals(3, model.topThree.size)
    }

    @Test
    fun loadMoreAppendsNextPageWithoutTouchingPodium() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub("GET", path) { request ->
            val page = request.query["page"]?.toIntOrNull() ?: 1
            if (page == 1) {
                leaderboardStub(
                    topThree = listItemsJson(1..3),
                    list = listItemsJson(4..23),
                    total = 25,
                )
            } else {
                leaderboardStub(
                    topThree = listItemsJson(1..3),
                    list = listItemsJson(24..25),
                    total = 25,
                )
            }
        }
        val model = RankingModel(session = session)

        model.loadIfNeeded()
        assertEquals(20, model.list.size)
        assertTrue(model.hasMore)

        model.loadMore()

        assertEquals(listOf(1, 2, 3), model.topThree.map { it.rank })
        assertEquals((4..25).toList(), model.list.map { it.rank })
        assertEquals(2, model.page)
        assertFalse(model.hasMore)
        assertEquals("2", server.requests(path).last().query["page"])

        model.loadMore()
        assertEquals("没有更多时不应再请求", 2, server.requestCount(path))
    }

    @Test
    fun loadMoreFailureKeepsPageAndAllowsRetry() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub(
            "GET",
            path,
            leaderboardStub(
                topThree = listItemsJson(1..3),
                list = listItemsJson(4..23),
                total = 25,
            ),
        )
        val model = RankingModel(session = session)
        model.loadIfNeeded()

        server.stub("GET", path, StubHttpServer.raw("service down", status = 503))
        model.loadMore()

        assertEquals("失败不得推进页码", 1, model.page)
        assertEquals(20, model.list.size)
        assertEquals(RankingModel.Phase.Loaded, model.phase)
        assertNotNull(model.refreshFailure)

        server.stub(
            "GET",
            path,
            leaderboardStub(list = listItemsJson(24..25), total = 25),
        )
        model.loadMore()

        assertEquals(22, model.list.size)
        assertNull(model.refreshFailure)
        assertEquals(2, model.page)
    }

    @Test
    fun refreshFailureKeepsExistingRankingWithBanner() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub(
            "GET",
            path,
            leaderboardStub(topThree = listItemsJson(1..3), total = 3),
        )
        val model = RankingModel(session = session)
        model.loadIfNeeded()

        server.stub("GET", path, StubHttpServer.raw("service down", status = 503))
        model.refresh()

        assertEquals(RankingModel.Phase.Loaded, model.phase)
        assertEquals(listOf(1, 2, 3), model.topThree.map { it.rank })
        assertFalse(model.isRefreshing)
        assertNotNull(model.refreshFailure)
    }

    // endregion

    // region 球种与身份

    @Test
    fun switchingGameTypeDiscardsStaleResponse() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        val gate = CountDownLatch(1)
        server.stub("GET", path) { request ->
            if (request.query["game_type"] == "2") {
                gate.await(5, TimeUnit.SECONDS)
                leaderboardStub(
                    topThree = listOf(itemJson(rank = 1, userId = 21L, nickname = "九球榜")),
                    total = 1,
                )
            } else {
                leaderboardStub(
                    topThree = listOf(itemJson(rank = 1, userId = 41L, nickname = "美式榜")),
                    total = 1,
                )
            }
        }
        val model = RankingModel(session = session)

        val stale = async { model.selectGameType(2) }
        waitUntil { server.requestCount(path) == 1 }
        model.selectGameType(4)
        gate.countDown()
        stale.await()

        assertEquals(4, model.currentGameType)
        assertEquals("旧球种的迟到结果不得覆盖新球种", "美式榜", model.topThree.firstOrNull()?.nickname)
        assertEquals(RankingModel.Phase.Loaded, model.phase)
    }

    @Test
    fun loginAfterGuestLoadRereadsWithMyRanking() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub(
            "GET",
            path,
            leaderboardStub(topThree = listItemsJson(1..3), total = 10),
        )
        val model = RankingModel(session = session)
        model.loadIfNeeded()
        assertNull(model.myRanking)

        server.stub("GET", path) { request ->
            leaderboardStub(
                topThree = listItemsJson(1..3),
                total = 10,
                myRanking = if (request.bearerToken == null) {
                    null
                } else {
                    itemJson(rank = 8, userId = 1L, nickname = "测试用户")
                },
            )
        }
        server.stub("POST", "/api/auth/login", StubHttpServer.json(AuthFixtures.loginResponseJson()))
        session.login(phone = AuthFixtures.PHONE, code = "123456")

        model.syncIdentity()
        assertTrue("换身份后不得沿用访客结果", model.topThree.isEmpty())
        model.loadIfNeeded()

        assertEquals(8, model.myRanking?.rank)
        assertEquals("login-access-token", server.requests(path).last().bearerToken)
    }

    @Test
    fun logoutClearsMyRankingAndRereadsAsGuest() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", path) { request ->
            leaderboardStub(
                topThree = listItemsJson(1..3),
                total = 10,
                myRanking = if (request.bearerToken == null) {
                    null
                } else {
                    itemJson(rank = 8, userId = 1L, nickname = "测试用户")
                },
            )
        }
        val model = RankingModel(session = session)
        model.loadIfNeeded()
        assertEquals(8, model.myRanking?.rank)

        session.logout()
        model.syncIdentity()

        assertNull(model.myRanking)
        assertEquals(RankingModel.Phase.Idle, model.phase)

        model.loadIfNeeded()

        assertNull(model.myRanking)
        assertNull(server.requests(path).last().bearerToken)
    }

    @Test
    fun preloadedModelSkipsAutoLoadWithoutNetworkRequest() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        val model = RankingModel.preloaded(
            session = session,
            topThree = listOf(item(rank = 1, userId = 201L, nickname = "第一名")),
            list = listOf(item(rank = 4, userId = 204L, nickname = "第四名")),
            myRanking = item(rank = 8, userId = 1L, nickname = "测试用户"),
            total = 10,
        )

        model.loadIfNeeded()

        assertEquals(0, server.requestCount(path))
        assertEquals(RankingModel.Phase.Loaded, model.phase)
        assertEquals("第一名", model.topThree.first().nickname)
        assertEquals(8, model.myRanking?.rank)
    }

    // endregion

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

    private fun item(rank: Int, userId: Long, nickname: String = "球手"): LeaderboardItem =
        LeaderboardItem(
            rank = rank,
            userId = userId,
            nickname = nickname,
            avatar = "",
            rankLevel = 3,
            rankName = "黄金球手",
            rankScore = 1280,
            winRate = 56,
            vipLevel = 0,
        )

    private fun itemJson(
        rank: Int,
        userId: Long,
        nickname: String = "球手",
        avatar: String = "",
        rankLevel: Int = 3,
        rankName: String = "黄金球手",
        rankScore: Int = 1280,
        winRate: Int = 56,
        vipLevel: Int? = 0,
    ): String {
        val vipPart = if (vipLevel != null) ""","vip_level":$vipLevel""" else ""
        return """{"rank":$rank,"user_id":$userId,"nickname":"$nickname","avatar":"$avatar","rank_level":$rankLevel,"rank_name":"$rankName","rank_score":$rankScore,"win_rate":$winRate$vipPart}"""
    }

    private fun listItemsJson(ranks: IntRange): List<String> =
        ranks.map { rank -> itemJson(rank = rank, userId = 1000L + rank, nickname = "球手$rank") }

    private fun leaderboardStub(
        topThree: List<String> = emptyList(),
        list: List<String> = emptyList(),
        total: Int,
        myRanking: String? = null,
    ) = StubHttpServer.json(
        buildString {
            append("""{"success":true,"total":$total,"top_three":[${topThree.joinToString(",")}],"list":[${list.joinToString(",")}]""")
            if (myRanking != null) {
                append(""","my_ranking":$myRanking""")
            }
            append('}')
        },
    )

    // endregion
}
