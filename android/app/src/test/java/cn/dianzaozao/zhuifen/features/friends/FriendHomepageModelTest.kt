package cn.dianzaozao.zhuifen.features.friends

import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.FriendHomepageTarget
import cn.dianzaozao.zhuifen.features.opponents.OpponentRecord
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 好友主页模型单测。 */
class FriendHomepageModelTest {
    private val now: Instant = AppFormat.parseDateTime("2026-10-11 12:00:00")!!
    private val target = FriendHomepageTarget(
        userId = 52L,
        name = "球友 B",
        avatar = "",
        rankName = "星耀",
        vipLevel = 2,
        rankLevel = 3,
    )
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
    fun firstAppearLoadsHomepageSummaryAndCards() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            "/api/opponent/list",
            StubHttpServer.json(
                FriendFixtures.opponentListJson(
                    items = listOf(
                        FriendFixtures.opponentObj(
                            id = 1L,
                            name = "测试用户",
                            totalMatches = 5,
                            wins = 3,
                            losses = 2,
                            winRate = 60.0,
                            lastMatchAt = "2026-10-08 12:00:00",
                        ),
                    ),
                    totalOpponents = 1,
                    totalMatches = 12,
                    totalWins = 7,
                    total = 1L,
                ),
            ),
        )
        val model = FriendHomepageModel(session = session, target = target, now = { now })

        model.onAppear()

        assertFalse(model.hidden)
        assertEquals("真实对局 12 场", model.summary.totalMatchesText)
        assertEquals("累计胜场 7 场", model.summary.recordText)
        assertEquals("最近更新 3天前", model.summary.recentMatchText)
        assertEquals(1, model.cards.size)
        assertTrue("当前登录用户应标记为我", model.cards[0].isMeOpponent)
        assertEquals("60% 胜率", model.cards[0].winRateText)
    }

    @Test
    fun hiddenHomepageHidesSummaryAndCards() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            "/api/opponent/list",
            StubHttpServer.json(
                FriendFixtures.opponentListJson(
                    items = listOf(FriendFixtures.opponentObj(id = 18L)),
                    total = 1L,
                    hidden = true,
                    message = "对方已隐藏战绩",
                ),
            ),
        )
        val model = FriendHomepageModel(session = session, target = target, now = { now })

        model.onAppear()

        assertTrue(model.hidden)
        assertEquals("对方已隐藏战绩", model.summary.hiddenTitle)
        assertTrue(model.cards.isEmpty())
    }

    @Test
    fun preloadedModelDoesNotRequestNetwork() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeSignedInSession(server)
        val data = FriendHomepageData(
            totalMatches = 10,
            totalWins = 6,
            lastMatchAt = "2026-10-09 12:00:00",
            hidden = false,
            opponents = listOf(
                OpponentRecord(id = 88L, name = "林峰", totalMatches = 4, wins = 3, losses = 1, winRate = 75.0),
            ),
        )
        val model = FriendHomepageModel.preloaded(
            session = session,
            target = target,
            data = data,
            now = { now },
        )

        model.onAppear()

        assertEquals(0, server.requestCount("/api/opponent/list"))
        assertEquals("真实对局 10 场", model.summary.totalMatchesText)
        assertEquals(1, model.cards.size)
    }

    @Test
    fun addToBlacklistHandlesSuccessAndFailure() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeSignedInSession(server)
        val model = FriendHomepageModel(session = session, target = target, now = { now })

        server.stub("POST", "/api/friend/blacklist", StubHttpServer.json("""{"success":true,"message":"ok"}"""))
        assertEquals(null, model.addToBlacklist())

        server.stub("POST", "/api/friend/blacklist", StubHttpServer.json("""{"success":false,"message":"操作失败"}"""))
        assertEquals("操作失败", model.addToBlacklist())
    }
}
