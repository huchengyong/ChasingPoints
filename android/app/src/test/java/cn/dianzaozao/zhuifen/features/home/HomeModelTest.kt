package cn.dianzaozao.zhuifen.features.home

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.platform.LocationError
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 首页区块读取测试：各区块独立、按身份与令牌采纳结果、新鲜度与附近节流、冷启动恢复与取消重拉。
 * 1:1 复刻 iOS `HomeModelTests.swift`，全部走 StubHttpServer 与内存替身，不访问真实后端。
 */
class HomeModelTest {

    private val coordinate = Coordinate(latitude = 22.5431, longitude = 114.0579)
    private var now: Instant = Instant.ofEpochSecond(1_700_000_000L)

    private class StubLocationProvider(
        var result: Result<Coordinate>,
    ) : LocationProviding {
        private val calls = AtomicInteger(0)
        val callCount: Int get() = calls.get()

        override suspend fun currentLocation(): Coordinate {
            calls.incrementAndGet()
            return result.getOrThrow()
        }
    }

    private data class HomeEnv(
        val model: HomeModel,
        val session: SessionStore,
        val location: StubLocationProvider,
    )

    private suspend fun makeHome(
        server: StubHttpServer,
        signedIn: Boolean = false,
        locationResult: Result<Coordinate> = Result.success(coordinate),
    ): HomeEnv {
        val session = if (signedIn) {
            server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
            val s = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
            s.restore()
            s
        } else {
            server.makeSession(InMemoryCredentialStore(null))
        }
        val provider = StubLocationProvider(locationResult)
        val model = HomeModel(session = session, location = provider, now = { now })
        return HomeEnv(model = model, session = session, location = provider)
    }

    private fun leaderboardItemJson(
        rank: Int,
        userId: Long,
        nickname: String,
        rankLevel: Int = 3,
        rankName: String = "黄金",
        rankScore: Int = 1400,
    ): JSONObject = JSONObject().apply {
        put("rank", rank)
        put("user_id", userId)
        put("nickname", nickname)
        put("avatar", "")
        put("rank_level", rankLevel)
        put("rank_name", rankName)
        put("rank_score", rankScore)
        put("win_rate", 62)
        put("vip_level", 0)
    }

    private fun leaderboardSummaryJson(
        topThree: List<JSONObject> = emptyList(),
        myRanking: JSONObject? = null,
    ): String = JSONObject().apply {
        put("success", true)
        put("total", topThree.size)
        put("top_three", JSONArray(topThree))
        if (myRanking != null) put("my_ranking", myRanking)
    }.toString()

    private fun eventNewsListJson(count: Int = 1): String {
        val items = JSONArray()
        repeat(count) { idx ->
            items.put(
                JSONObject().apply {
                    put("id", (idx + 1).toLong())
                    put("title", "世界斯诺克公开赛")
                    put("tournament_name", "世界斯诺克公开赛")
                    put("source_type", "official")
                    put("game_type", 1)
                    put("status", 1)
                    put("start_date", "2026-04-01")
                    put("end_date", "2026-04-07")
                    put("current_round_text", "1/4 决赛")
                },
            )
        }
        return JSONObject().apply {
            put("success", true)
            put("total", count)
            put("list", items)
        }.toString()
    }

    private fun liveMatchesJson(count: Int = 1): String {
        val items = JSONArray()
        repeat(count) { idx ->
            items.put(
                JSONObject().apply {
                    put("id", (idx + 1).toLong())
                    put("game_type", 3)
                    put("game_type_name", "中式八球")
                    put("match_mode", "ranked")
                    put("status", 1)
                    put("player1_id", 101L)
                    put("player1_name", "甲")
                    put("player1_avatar", "")
                    put("player2_id", 102L)
                    put("player2_name", "乙")
                    put("player2_avatar", "")
                    put("player1_score", 3)
                    put("player2_score", 2)
                    put("duration_seconds", 600L)
                },
            )
        }
        return JSONObject().apply {
            put("success", true)
            put("total", count)
            put("list", items)
        }.toString()
    }

    private fun nearbyVenuesJson(
        count: Int = 1,
        idOffset: Long = 0L,
        namePrefix: String = "球房",
        distance: Double = 860.0,
    ): String {
        val items = JSONArray()
        repeat(count) { idx ->
            items.put(
                JSONObject().apply {
                    put("id", idOffset + idx + 1L)
                    put("name", "$namePrefix${idx + 1}")
                    put("address", "科苑路 8 号")
                    put("city", "深圳市")
                    put("district", "南山区")
                    put("latitude", 22.5431)
                    put("longitude", 114.0579)
                    put("table_count", 16)
                    put("price_range", "38-58元/时")
                    put("distance", distance)
                    put("checkin_count", 12)
                    put("status", 1)
                },
            )
        }
        return JSONObject().apply {
            put("success", true)
            put("total", count)
            put("list", items)
        }.toString()
    }

    private fun overviewJson(claimableReward: Boolean = true): String = JSONObject().apply {
        put(
            "favorite_venue_reward",
            JSONObject().apply {
                put("success", true)
                put("enabled", claimableReward)
                put("popup_enabled", true)
                put("reward_days", 30)
                put("new_user_window_days", 7)
                put("status", if (claimableReward) "not_started" else "reward_granted")
            },
        )
    }.toString()

    private fun stubAll(server: StubHttpServer, liveCount: Int = 1, venueCount: Int = 1) {
        server.stub(
            "GET",
            "/api/public/rank/leaderboard-summary",
            StubHttpServer.json(
                leaderboardSummaryJson(
                    topThree = listOf(
                        leaderboardItemJson(rank = 1, userId = 11L, nickname = "球手甲"),
                        leaderboardItemJson(rank = 2, userId = 12L, nickname = "球手乙"),
                    ),
                    myRanking = leaderboardItemJson(rank = 88, userId = 1L, nickname = "测试用户"),
                ),
            ),
        )
        server.stub("GET", "/api/event-news/list", StubHttpServer.json(eventNewsListJson(1)))
        server.stub("GET", "/api/public/matches", StubHttpServer.json(liveMatchesJson(liveCount)))
        server.stub("GET", "/api/venue/nearby", StubHttpServer.json(nearbyVenuesJson(venueCount)))
    }

    private suspend fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate()) {
            if (System.currentTimeMillis() > deadline) {
                throw AssertionError("waitUntil 超时")
            }
            delay(10L)
        }
    }

    // MARK: - 区块独立

    @Test
    fun failedSectionDoesNotBlockOtherSections() = runBlocking {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/public/rank/leaderboard-summary", StubHttpServer.raw("down", status = 500))
            server.stub("GET", "/api/event-news/list", StubHttpServer.json(eventNewsListJson(1)))
            server.stub("GET", "/api/public/matches", StubHttpServer.json(liveMatchesJson(1)))
            server.stub("GET", "/api/venue/nearby", StubHttpServer.json(nearbyVenuesJson(1, distance = 1260.0)))
            val home = makeHome(server)

            home.model.onAppear()
            home.model.activateNearby()

            assertTrue(home.model.leaderboardPhase is HomeSectionPhase.Failed)
            assertEquals(HomeSectionPhase.Loaded, home.model.eventPhase)
            assertEquals(HomeSectionPhase.Loaded, home.model.livePhase)
            assertEquals(HomeSectionPhase.Loaded, home.model.nearbyPhase)
            assertTrue(home.model.hasPublicContent)
            assertNull(home.model.pageFailure)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun pageFailureNeedsBothLeaderboardAndEventWithoutContent() = runBlocking {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/public/rank/leaderboard-summary", StubHttpServer.raw("down", status = 500))
            server.stub("GET", "/api/event-news/list", StubHttpServer.raw("down", status = 500))
            server.stub("GET", "/api/public/matches", StubHttpServer.json(liveMatchesJson(0)))
            server.stub("GET", "/api/venue/nearby", StubHttpServer.json(nearbyVenuesJson(0)))
            val home = makeHome(server)

            home.model.onAppear()

            assertNotNull(home.model.pageFailure)
            assertFalse(home.model.hasPublicContent)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun pageFailureStillReportedWhenLiveMatchesProvideContent() = runBlocking {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/public/rank/leaderboard-summary", StubHttpServer.raw("down", status = 500))
            server.stub("GET", "/api/event-news/list", StubHttpServer.raw("down", status = 500))
            server.stub("GET", "/api/public/matches", StubHttpServer.json(liveMatchesJson(1)))
            server.stub("GET", "/api/venue/nearby", StubHttpServer.json(nearbyVenuesJson(0)))
            val home = makeHome(server)

            home.model.onAppear()

            assertNotNull(home.model.pageFailure)
            assertTrue(home.model.hasPublicContent)
        } finally {
            server.shutdown()
        }
    }

    // MARK: - 新鲜度与刷新

    @Test
    fun publicSectionsReuseSixtySecondFreshness() = runBlocking {
        val server = StubHttpServer()
        try {
            stubAll(server)
            val home = makeHome(server)

            home.model.onAppear()
            assertEquals(1, server.requestCount("/api/public/rank/leaderboard-summary"))
            assertEquals(1, server.requestCount("/api/event-news/list"))
            assertEquals(1, server.requestCount("/api/public/matches"))

            now = now.plusSeconds(30L)
            home.model.onAppear()
            assertEquals(1, server.requestCount("/api/public/rank/leaderboard-summary"))
            assertEquals(1, server.requestCount("/api/event-news/list"))

            now = now.plusSeconds(31L)
            home.model.onAppear()
            assertEquals(2, server.requestCount("/api/public/rank/leaderboard-summary"))
            assertEquals(2, server.requestCount("/api/event-news/list"))
            assertEquals(2, server.requestCount("/api/public/matches"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun userDataRevisionAdvanceRefreshesLeaderboardAndLiveMatchesWithinFreshness() = runBlocking {
        val server = StubHttpServer()
        try {
            stubAll(server)
            server.stub("GET", "/api/user/overview", StubHttpServer.json(overviewJson()))
            val home = makeHome(server, signedIn = true)

            home.model.onAppear(userDataRevision = 0)
            assertEquals(1, server.requestCount("/api/public/rank/leaderboard-summary"))
            assertEquals(1, server.requestCount("/api/public/matches"))

            now = now.plusSeconds(15L)
            home.model.onAppear(userDataRevision = 0)
            assertEquals(1, server.requestCount("/api/public/rank/leaderboard-summary"))
            assertEquals(1, server.requestCount("/api/public/matches"))

            home.model.handleUserDataRevisionChanged(revision = 1, isVisible = false)
            assertEquals(1, server.requestCount("/api/public/rank/leaderboard-summary"))
            assertEquals(1, server.requestCount("/api/public/matches"))

            now = now.plusSeconds(5L)
            home.model.onAppear(userDataRevision = 1)
            assertEquals(2, server.requestCount("/api/public/rank/leaderboard-summary"))
            assertEquals(2, server.requestCount("/api/public/matches"))

            home.model.handleUserDataRevisionChanged(revision = 2, isVisible = true)
            assertEquals(3, server.requestCount("/api/public/rank/leaderboard-summary"))
            assertEquals(3, server.requestCount("/api/public/matches"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun pullRefreshForcesEverySection() = runBlocking {
        val server = StubHttpServer()
        try {
            stubAll(server)
            val home = makeHome(server)

            home.model.onAppear()
            home.model.activateNearby()
            home.model.refresh()

            assertEquals(2, server.requestCount("/api/public/rank/leaderboard-summary"))
            assertEquals(2, server.requestCount("/api/event-news/list"))
            assertEquals(2, server.requestCount("/api/public/matches"))
            assertEquals(2, server.requestCount("/api/venue/nearby"))
            assertEquals(2, home.location.callCount)
            assertFalse(home.model.isRefreshing)
        } finally {
            server.shutdown()
        }
    }

    // MARK: - 附近球馆与常玩球馆奖励

    @Test
    fun nearbyWaitsForActivationBeforeLocating() = runBlocking {
        val server = StubHttpServer()
        try {
            stubAll(server)
            val home = makeHome(server)

            home.model.onAppear()
            assertEquals(0, home.location.callCount)
            assertEquals(0, server.requestCount("/api/venue/nearby"))
            assertEquals(HomeSectionPhase.Idle, home.model.nearbyPhase)

            home.model.refresh()
            assertEquals(0, home.location.callCount)
            assertEquals(0, server.requestCount("/api/venue/nearby"))

            home.model.activateNearby()
            assertEquals(1, home.location.callCount)
            assertEquals(1, server.requestCount("/api/venue/nearby"))
            assertEquals(HomeSectionPhase.Loaded, home.model.nearbyPhase)

            home.model.activateNearby()
            assertEquals(1, home.location.callCount)
            assertEquals(1, server.requestCount("/api/venue/nearby"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun venueEmptyActionUsesFavoriteVenueRewardWhenSignedInAndClearsOnLogout() = runBlocking {
        val server = StubHttpServer()
        try {
            stubAll(server)
            server.stub("GET", "/api/user/overview", StubHttpServer.json(overviewJson(claimableReward = true)))
            val home = makeHome(server, signedIn = true)

            home.model.onAppear()
            assertEquals("添加球馆领取VIP", home.model.venueEmptyAction.text)
            assertEquals("审核通过后 VIP 自动到账", home.model.venueEmptyAction.desc)

            home.session.logout()
            home.model.onIdentityChanged()
            assertEquals("添加球馆", home.model.venueEmptyAction.text)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun venueEmptyActionFallsBackWhenRewardReadFailsOrSignedOut() = runBlocking {
        val server = StubHttpServer()
        try {
            stubAll(server)
            server.stub("GET", "/api/user/overview", StubHttpServer.raw("down", status = 500))
            val signedIn = makeHome(server, signedIn = true)
            signedIn.model.onAppear()
            assertEquals("添加球馆", signedIn.model.venueEmptyAction.text)

            val guestServer = StubHttpServer()
            try {
                stubAll(guestServer)
                val guest = makeHome(guestServer, signedIn = false)
                guest.model.onAppear()
                assertEquals("添加球馆", guest.model.venueEmptyAction.text)
                assertEquals(0, guestServer.requestCount("/api/user/overview"))
            } finally {
                guestServer.shutdown()
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun nearbyRelocatesOnlyAfterThreeMinutes() = runBlocking {
        val server = StubHttpServer()
        try {
            stubAll(server)
            val home = makeHome(server)

            home.model.onAppear()
            home.model.activateNearby()
            assertEquals(1, home.location.callCount)
            assertEquals(1, server.requestCount("/api/venue/nearby"))

            now = now.plusSeconds(179L)
            home.model.onAppear()
            assertEquals(1, home.location.callCount)

            now = now.plusSeconds(2L)
            home.model.onAppear()
            assertEquals(2, home.location.callCount)
            assertEquals(2, server.requestCount("/api/venue/nearby"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun locationDeniedAndZeroCoordinateSkipVenueRequest() = runBlocking {
        val server = StubHttpServer()
        try {
            stubAll(server)
            val home = makeHome(server, locationResult = Result.failure(LocationError.Denied))

            home.model.onAppear()
            home.model.activateNearby()

            assertEquals(HomeLocationIssue.DENIED, home.model.nearbyLocationIssue)
            assertEquals(HomeSectionPhase.Loaded, home.model.nearbyPhase)
            assertEquals("未开启定位权限", home.model.nearbyFeedback?.title)
            assertEquals("去开启", home.model.nearbyFeedback?.actionText)
            assertEquals(0, server.requestCount("/api/venue/nearby"))

            home.location.result = Result.success(Coordinate(0.0, 0.0))
            home.model.retryNearby()
            assertEquals(HomeLocationIssue.UNAVAILABLE, home.model.nearbyLocationIssue)
            assertEquals("暂时无法获取位置", home.model.nearbyFeedback?.title)
            assertEquals(0, server.requestCount("/api/venue/nearby"))

            home.location.result = Result.success(coordinate)
            home.model.retryNearby()
            assertNull(home.model.nearbyFeedback)
            assertEquals(1, server.requestCount("/api/venue/nearby"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun failedNearbyKeepsSectionErrorAndRetryBypassesThrottle() = runBlocking {
        val server = StubHttpServer()
        try {
            stubAll(server)
            server.stub("GET", "/api/venue/nearby", StubHttpServer.raw("down", status = 500))
            val home = makeHome(server)

            home.model.onAppear()
            home.model.activateNearby()
            assertTrue(home.model.nearbyPhase is HomeSectionPhase.Failed)
            assertEquals("服务暂不可用", home.model.nearbyFeedback?.title)

            server.stub("GET", "/api/venue/nearby", StubHttpServer.json(nearbyVenuesJson(1)))
            home.model.retryNearby()
            assertNull(home.model.nearbyFeedback)
            assertEquals(1, home.model.nearbyVenues.size)
        } finally {
            server.shutdown()
        }
    }

    // MARK: - 失败重试与保留数据

    @Test
    fun failedSectionRetriesOnNextAppearAndRefreshFailureKeepsPreviousData() = runBlocking {
        val server = StubHttpServer()
        try {
            stubAll(server, liveCount = 2)
            server.stub("GET", "/api/public/rank/leaderboard-summary", StubHttpServer.raw("down", status = 500))
            val home = makeHome(server)

            home.model.onAppear()
            assertTrue(home.model.leaderboardPhase is HomeSectionPhase.Failed)
            assertEquals(2, home.model.liveMatches.size)

            stubAll(server, liveCount = 2)
            home.model.onAppear()
            assertEquals(HomeSectionPhase.Loaded, home.model.leaderboardPhase)
            assertEquals(2, home.model.leaderboardTopThree.size)

            server.stub("GET", "/api/public/matches", StubHttpServer.raw("down", status = 500))
            server.stub("GET", "/api/public/rank/leaderboard-summary", StubHttpServer.raw("down", status = 500))
            home.model.refresh()

            assertTrue(home.model.livePhase is HomeSectionPhase.Failed)
            assertEquals(2, home.model.liveMatches.size)
            assertTrue(home.model.leaderboardPhase is HomeSectionPhase.Failed)
            assertEquals(2, home.model.leaderboardTopThree.size)
            assertNotNull(home.model.myRanking)
        } finally {
            server.shutdown()
        }
    }

    // MARK: - 身份与并发

    @Test
    fun identityChangeClearsRankingAndDropsLateResponse() = runBlocking {
        val server = StubHttpServer()
        val gate = CountDownLatch(1)
        try {
            stubAll(server)
            server.stub("GET", "/api/user/overview", StubHttpServer.json(overviewJson()))
            val counter = AtomicInteger(0)
            server.stub("GET", "/api/public/rank/leaderboard-summary") { _ ->
                val attempt = counter.incrementAndGet()
                if (attempt == 1) {
                    gate.await(5, TimeUnit.SECONDS)
                }
                val rank = if (attempt == 1) 1 else 2
                StubHttpServer.json(
                    leaderboardSummaryJson(
                        topThree = listOf(leaderboardItemJson(rank = rank, userId = 11L, nickname = "球手$rank")),
                        myRanking = if (attempt == 1) {
                            leaderboardItemJson(rank = 88, userId = 1L, nickname = "旧身份")
                        } else {
                            null
                        },
                    ),
                )
            }
            val home = makeHome(server, signedIn = true)

            val appear = async(Dispatchers.IO) { home.model.onAppear() }
            waitUntil { server.requestCount("/api/public/rank/leaderboard-summary") == 1 }

            home.session.logout()
            home.model.onIdentityChanged()
            gate.countDown()
            appear.await()

            assertEquals(listOf(2), home.model.leaderboardTopThree.map { it.rank })
            assertNull(home.model.myRanking)
        } finally {
            gate.countDown()
            server.shutdown()
        }
    }

    @Test
    fun coldLaunchRestoreReloadsInFlightPublicSections() = runBlocking {
        val server = StubHttpServer()
        val eventGate = CountDownLatch(1)
        val liveGate = CountDownLatch(1)
        val nearbyGate = CountDownLatch(1)
        try {
            stubAll(server)
            server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
            server.stub("GET", "/api/user/overview", StubHttpServer.json(overviewJson()))
            val eventCount = AtomicInteger(0)
            val liveCount = AtomicInteger(0)
            val nearbyCount = AtomicInteger(0)
            server.stub("GET", "/api/event-news/list") { _ ->
                if (eventCount.incrementAndGet() == 1) eventGate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json(eventNewsListJson(1))
            }
            server.stub("GET", "/api/public/matches") { _ ->
                if (liveCount.incrementAndGet() == 1) liveGate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json(liveMatchesJson(1))
            }
            server.stub("GET", "/api/venue/nearby") { _ ->
                if (nearbyCount.incrementAndGet() == 1) nearbyGate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json(nearbyVenuesJson(1, namePrefix = "星轨球房"))
            }

            val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
            assertNull(session.currentIdentity)
            val model = HomeModel(
                session = session,
                location = StubLocationProvider(Result.success(coordinate)),
                now = { now },
            )

            val appear = launch(Dispatchers.IO) { model.onAppear() }
            val activate = launch(Dispatchers.IO) { model.activateNearby() }
            waitUntil {
                server.requestCount("/api/event-news/list") == 1 &&
                    server.requestCount("/api/public/matches") == 1 &&
                    server.requestCount("/api/venue/nearby") == 1 &&
                    model.eventPhase == HomeSectionPhase.Loading &&
                    model.livePhase == HomeSectionPhase.Loading &&
                    model.nearbyPhase == HomeSectionPhase.Loading
            }

            session.restore()
            assertNotNull(session.currentIdentity)
            model.onIdentityChanged()

            eventGate.countDown()
            liveGate.countDown()
            nearbyGate.countDown()
            appear.join()
            activate.join()

            assertEquals(HomeSectionPhase.Loaded, model.leaderboardPhase)
            assertEquals(HomeSectionPhase.Loaded, model.eventPhase)
            assertEquals(HomeSectionPhase.Loaded, model.livePhase)
            assertEquals(HomeSectionPhase.Loaded, model.nearbyPhase)
            assertTrue(model.leaderboardTopThree.isNotEmpty())
            assertNotNull(model.topEventNews)
            assertTrue(model.liveMatches.isNotEmpty())
            assertTrue(model.nearbyVenues.isNotEmpty())
            assertFalse(model.isPageLoading)
        } finally {
            eventGate.countDown()
            liveGate.countDown()
            nearbyGate.countDown()
            server.shutdown()
        }
    }

    @Test
    fun retryNearbyBypassesStuckLoadingPhase() = runBlocking {
        val server = StubHttpServer()
        val nearbyGate = CountDownLatch(1)
        try {
            stubAll(server, venueCount = 0)
            val counter = AtomicInteger(0)
            server.stub("GET", "/api/venue/nearby") { _ ->
                if (counter.incrementAndGet() == 1) {
                    nearbyGate.await(5, TimeUnit.SECONDS)
                    StubHttpServer.json(nearbyVenuesJson(1, idOffset = 98L, namePrefix = "旧球房"))
                } else {
                    StubHttpServer.json(nearbyVenuesJson(1, idOffset = 0L, namePrefix = "重试球房", distance = 500.0))
                }
            }
            val home = makeHome(server)

            val appear = launch(Dispatchers.IO) { home.model.onAppear() }
            val activate = launch(Dispatchers.IO) { home.model.activateNearby() }
            waitUntil {
                server.requestCount("/api/venue/nearby") == 1 &&
                    home.model.nearbyPhase == HomeSectionPhase.Loading
            }

            home.model.retryNearby()
            assertEquals(HomeSectionPhase.Loaded, home.model.nearbyPhase)
            assertEquals(listOf(1L), home.model.nearbyVenues.map { it.id })

            nearbyGate.countDown()
            appear.join()
            activate.join()

            assertEquals(HomeSectionPhase.Loaded, home.model.nearbyPhase)
            assertEquals(listOf(1L), home.model.nearbyVenues.map { it.id })
        } finally {
            nearbyGate.countDown()
            server.shutdown()
        }
    }
}
