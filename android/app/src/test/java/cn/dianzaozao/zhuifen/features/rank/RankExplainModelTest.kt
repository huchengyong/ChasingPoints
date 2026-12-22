package cn.dianzaozao.zhuifen.features.rank

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import cn.dianzaozao.zhuifen.features.profile.RankInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RankExplainModelTest {
    private lateinit var server: StubHttpServer

    private val infosPath = "/api/rank/infos"
    private val configsPath = "/api/public/rank/configs"

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private suspend fun makeSignedInSession(): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return session
    }

    private fun configsJson(rulesVersion: Int = 1, rulesEffectiveAt: String = ""): String = """
        {
          "success": true,
          "rules_version": $rulesVersion,
          "rules_effective_at": "$rulesEffectiveAt",
          "list": [
            {"level":1,"name":"青铜新手","icon":"/static/images/ranks/rank_bronze.png","min_score":0},
            {"level":2,"name":"白银球手","icon":"/static/images/ranks/rank_silver.png","min_score":500},
            {"level":3,"name":"黄金球手","icon":"/static/images/ranks/rank_gold.png","min_score":1000},
            {"level":4,"name":"铂金大师","icon":"/static/images/ranks/rank_platinum.png","min_score":1500},
            {"level":5,"name":"钻石宗师","icon":"/static/images/ranks/rank_diamond.png","min_score":2000},
            {"level":6,"name":"台球王者","icon":"/static/images/ranks/rank_king.png","min_score":2500}
          ]
        }
    """.trimIndent()

    private val infosJson = """
        {
          "success": true,
          "rank_infos": [
            {
              "game_type": 3,
              "rank_info": {
                "level": 3,
                "name": "黄金球手",
                "icon": "/static/images/ranks/rank_gold.png",
                "rank_score": 1280,
                "next_level": 4,
                "next_name": "铂金大师",
                "next_score": 1500,
                "progress": 56,
                "placement_remaining": 7
              }
            },
            {
              "game_type": 2,
              "rank_info": {
                "level": 4,
                "name": "九球段位",
                "icon": "/static/images/ranks/rank_platinum.png",
                "rank_score": 1600,
                "next_level": 5,
                "next_name": "钻石宗师",
                "next_score": 2000,
                "progress": 20
              }
            },
            {
              "game_type": 4,
              "rank_info": {
                "level": 2,
                "name": "美式段位",
                "icon": "/static/images/ranks/rank_silver.png",
                "rank_score": 700,
                "next_level": 3,
                "next_name": "黄金球手",
                "next_score": 1000,
                "progress": 40
              }
            }
          ]
        }
    """.trimIndent()

    private fun stubContent(rulesVersion: Int = 1) {
        server.stub("GET", infosPath, StubHttpServer.json(infosJson))
        server.stub("GET", configsPath, StubHttpServer.json(configsJson(rulesVersion = rulesVersion)))
    }

    @Test
    fun firstLoadRequestsRankInfosAndConfigsAndPopulatesState() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        stubContent(rulesVersion = 2)
        val model = RankExplainModel(session = session, gameType = 3)

        model.loadIfNeeded()
        val state = model.state.value

        assertTrue(state.hasLoadedOnce)
        assertFalse(state.isInitialLoading)
        assertEquals(3, state.rankInfo?.level)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), state.rankList.map { it.level })
        assertEquals(3, state.loadedGameType)
        assertEquals("中式八球", state.currentGameTypeLabel)
        assertEquals("黄金球手", state.heroModel?.name)
        assertEquals(7, state.heroModel?.placementRemaining)
        assertEquals(6, state.growthPath.size)
        assertEquals(2, state.rulesMeta.rulesVersion)
        assertEquals(2, model.rankRules.version)
        assertEquals(1, server.requestCount(infosPath))
        assertEquals(1, server.requestCount(configsPath))
        assertEquals(AuthFixtures.OLD_ACCESS, server.requests(infosPath).first().bearerToken)
        assertEquals(AuthFixtures.OLD_ACCESS, server.requests(configsPath).first().bearerToken)
    }

    @Test
    fun switchingGameTypeKeepsOldContentAndDiscardsStaleResponse() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        stubContent()
        val model = RankExplainModel(session = session, gameType = 3)
        model.loadIfNeeded()

        val gate = CountDownLatch(1)
        val calls = AtomicInteger(0)
        server.stub("GET", configsPath) {
            if (calls.incrementAndGet() == 1) {
                gate.await(5, TimeUnit.SECONDS)
            }
            StubHttpServer.json(configsJson(rulesVersion = 1))
        }

        val staleJob = launch { model.selectGameType(2) }
        waitUntil { server.requestCount(configsPath) == 2 }
        assertEquals(2, model.state.value.currentGameType)
        assertEquals(3, model.state.value.loadedGameType)
        assertEquals("中式八球", model.state.value.currentGameTypeLabel)
        assertTrue(model.state.value.isRefreshing)
        assertEquals("黄金球手", model.state.value.heroModel?.name)

        model.selectGameType(4)
        gate.countDown()
        staleJob.join()

        assertEquals(4, model.state.value.currentGameType)
        assertEquals(4, model.state.value.loadedGameType)
        assertEquals("美式九球", model.state.value.currentGameTypeLabel)
        assertEquals("美式段位", model.state.value.heroModel?.name)
        assertFalse(model.state.value.isRefreshing)
    }

    @Test
    fun initialFailureCanRetryAndRefreshFailureRevertsWithNotice() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", infosPath, StubHttpServer.json(infosJson))
        server.stub("GET", configsPath, StubHttpServer.raw("service down", status = 503))
        val model = RankExplainModel(session = session, gameType = 3)

        model.loadIfNeeded()
        assertTrue(model.state.value.isInitialError)
        assertFalse(model.state.value.hasLoadedOnce)
        assertNull(model.state.value.heroModel)

        stubContent()
        model.retry()
        assertFalse(model.state.value.isInitialError)
        assertTrue(model.state.value.hasLoadedOnce)
        assertEquals("黄金球手", model.state.value.heroModel?.name)

        server.stub("GET", configsPath, StubHttpServer.raw("service down", status = 503))
        model.selectGameType(2)

        assertEquals(3, model.state.value.currentGameType)
        assertEquals(3, model.state.value.loadedGameType)
        assertEquals("黄金球手", model.state.value.heroModel?.name)
        assertNotNull(model.state.value.notice)
        assertFalse(model.state.value.isInitialError)

        model.clearNotice()
        assertNull(model.state.value.notice)
    }

    @Test
    fun unsupportedGameTypeGuestLogoutAndPreloadedFactoryWork() = runBlocking(Dispatchers.Default) {
        val guestSession = server.makeSession(credentialStore = InMemoryCredentialStore(null))
        val guestModel = RankExplainModel(session = guestSession, gameType = 9)
        assertEquals(3, guestModel.state.value.currentGameType)
        guestModel.loadIfNeeded()
        assertTrue(server.requests.isEmpty())

        val session = makeSignedInSession()
        stubContent()
        val model = RankExplainModel(session = session, gameType = 9)
        model.loadIfNeeded()
        assertEquals(3, model.state.value.loadedGameType)
        val beforeLogout = server.requests.size

        session.logout()
        model.reloadForIdentityChange()
        assertNull(model.state.value.rankInfo)
        assertTrue(model.state.value.rankList.isEmpty())
        assertFalse(model.state.value.hasLoadedOnce)
        assertEquals(RankRulesMeta.LEGACY, model.state.value.rulesMeta)
        assertEquals(beforeLogout, server.requests.size)

        val preloaded = RankExplainModel.preloaded(
            session = guestSession,
            gameType = 3,
            rankInfo = RankInfo(level = 3, name = "黄金球手", rankScore = 1280, nextScore = 1500),
            rankList = listOf(RankItem(3, "黄金球手", "/static/images/ranks/rank_gold.png", 1000)),
            rulesMeta = RankRulesMeta(rulesVersion = 2, rulesEffectiveAt = ""),
        )
        assertTrue(preloaded.state.value.hasLoadedOnce)
        assertEquals("黄金球手", preloaded.state.value.heroModel?.name)
        assertEquals(2, preloaded.rankRules.version)
    }
}
