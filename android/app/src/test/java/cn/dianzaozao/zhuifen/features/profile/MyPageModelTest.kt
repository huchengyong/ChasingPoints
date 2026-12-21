package cn.dianzaozao.zhuifen.features.profile

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.domain.InMemoryGameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MyPageModelTest {
    private val userId = 8801L
    private lateinit var server: StubHttpServer
    private lateinit var preference: InMemoryGameTypePreferenceStore
    private lateinit var snoozeStore: InMemoryFloatRewardSnoozeStore

    @Before
    fun setUp() {
        server = StubHttpServer()
        preference = InMemoryGameTypePreferenceStore()
        snoozeStore = InMemoryFloatRewardSnoozeStore()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    // 页面出现

    @Test
    fun guestOnAppearMakesNoRequestsAndStaysInGuestState() = runBlocking(Dispatchers.Default) {
        val session = server.makeSession(credentialStore = InMemoryCredentialStore(null))
        val model = makeModel(session, nowMs = { 1_700_000_000_000L })

        model.onAppear()

        assertEquals(0, server.requestCount("/api/user/overview"))
        assertEquals(0, server.requestCount("/api/rank/infos"))
        assertNull(model.overview.value)
        assertNull(model.ranks.value)
        assertEquals(0, model.preferredGameType)
        assertEquals(0, model.selectedRankGameType)
        assertEquals(3, model.currentRankGameType)
        assertFalse(model.showRankGamePicker)
        assertFalse(model.isRankSkeleton)
        assertEquals("未定级", model.rankCard.name)
        assertFalse(model.memberIdentity.showBadge)
        assertEquals(MyPageModel.CareerState.LOADING, model.careerState)
        assertEquals(listOf("—", "—", "—", "—"), model.coreMetrics.map { it.value })
        assertEquals("Lv1", model.profileLevelText)
        assertFalse(model.floatRewardVisible)
        assertFalse(model.compactRewardEntry.visible)
    }

    @Test
    fun signedInOnAppearLoadsOnceThenReloadsAfterFreshness() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        stubHomepage()
        var now = ProfileFixtures.time("2026-07-20T12:00:00+08:00").toEpochMilli()
        val model = makeModel(session, nowMs = { now })

        model.onAppear()
        assertEquals(1, server.requestCount("/api/user/overview"))
        assertEquals(1, server.requestCount("/api/rank/infos"))
        assertEquals(MyPageModel.CareerState.READY, model.careerState)

        now += 30_000L
        model.onAppear()
        assertEquals("未超过 60 秒时不得重复读取", 1, server.requestCount("/api/user/overview"))
        assertEquals(1, server.requestCount("/api/rank/infos"))

        now += 31_000L
        model.onAppear()
        assertEquals(2, server.requestCount("/api/user/overview"))
        assertEquals(2, server.requestCount("/api/rank/infos"))
    }

    @Test
    fun userDataRevisionAdvanceInvalidatesFreshnessCacheForOnAppearAndLiveUpdate() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        stubHomepage()
        var now = ProfileFixtures.time("2026-07-20T12:00:00+08:00").toEpochMilli()
        val model = makeModel(session, nowMs = { now })

        model.onAppear(userDataRevision = 0)
        assertEquals(1, server.requestCount("/api/user/overview"))
        assertEquals(1, server.requestCount("/api/rank/infos"))

        // 10 秒内版本未变，不重复请求。
        now += 10_000L
        model.onAppear(userDataRevision = 0)
        assertEquals(1, server.requestCount("/api/user/overview"))
        assertEquals(1, server.requestCount("/api/rank/infos"))

        // 离屏时版本前进：仅作废缓存不立即发请求，下次出现即使仍在 60 秒内也立即重读。
        model.handleUserDataRevisionChanged(revision = 1, isVisible = false)
        assertEquals(1, server.requestCount("/api/user/overview"))
        assertEquals(1, server.requestCount("/api/rank/infos"))

        now += 5_000L
        model.onAppear(userDataRevision = 1)
        assertEquals(2, server.requestCount("/api/user/overview"))
        assertEquals(2, server.requestCount("/api/rank/infos"))

        // 在屏时收到实时更新推进版本：立即重读，不等待 60 秒。
        model.handleUserDataRevisionChanged(revision = 2, isVisible = true)
        assertEquals(3, server.requestCount("/api/user/overview"))
        assertEquals(3, server.requestCount("/api/rank/infos"))
    }

    // 生涯数据状态

    @Test
    fun careerStateIsLoadingWhileOverviewIsInFlight() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", "/api/rank/infos", StubHttpServer.json(ProfileFixtures.rankInfosJson(emptyList())))
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/user/overview") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(ProfileFixtures.overviewJson(stats = ProfileFixtures.userStatsJson()))
        }
        val model = makeModel(session, nowMs = { 1_700_000_000_000L })

        val load = async { model.onAppear() }
        waitUntil { server.requestCount("/api/user/overview") == 1 }

        assertEquals(MyPageModel.CareerState.LOADING, model.careerState)
        assertEquals(listOf("—", "—", "—", "—"), model.coreMetrics.map { it.value })

        gate.countDown()
        load.await()
        assertEquals(MyPageModel.CareerState.READY, model.careerState)
    }

    @Test
    fun careerStateIsReadyWithMatchesAndEmptyWithoutThem() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        stubHomepage()
        val model = makeModel(session, nowMs = { 1_700_000_000_000L })

        model.onAppear()
        assertEquals(MyPageModel.CareerState.READY, model.careerState)
        assertEquals(listOf("86", "51", "59.3%", "7"), model.coreMetrics.map { it.value })

        server.stub(
            "GET",
            "/api/user/overview",
            StubHttpServer.json(
                ProfileFixtures.overviewJson(
                    stats = ProfileFixtures.userStatsJson(
                        totalMatches = 0,
                        wins = 0,
                        losses = 0,
                        winRate = 0.0,
                        maxWinStreak = 0,
                    ),
                ),
            ),
        )
        model.refresh()

        assertEquals(MyPageModel.CareerState.EMPTY, model.careerState)
        assertEquals(listOf("0", "0", "0%", "0"), model.coreMetrics.map { it.value })
    }

    @Test
    fun careerStateIsErrorWhenOverviewFails() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", "/api/user/overview", StubHttpServer.raw("service down", 503))
        server.stub("GET", "/api/rank/infos", StubHttpServer.json(ProfileFixtures.rankInfosJson(emptyList())))
        val model = makeModel(session, nowMs = { 1_700_000_000_000L })

        model.onAppear()

        assertEquals(MyPageModel.CareerState.ERROR, model.careerState)
        assertEquals(listOf("—", "—", "—", "—"), model.coreMetrics.map { it.value })
    }

    @Test
    fun careerStateIsErrorWhenStatsSectionIsUnavailableAndVitalityChaseFallback() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub(
            "GET",
            "/api/user/overview",
            StubHttpServer.json(
                ProfileFixtures.overviewJson(
                    stats = ProfileFixtures.userStatsJson(success = false),
                ),
            ),
        )
        server.stub("GET", "/api/rank/infos", StubHttpServer.json(ProfileFixtures.rankInfosJson(emptyList())))
        val model = makeModel(session, nowMs = { 1_700_000_000_000L })

        model.onAppear()

        assertEquals(MyPageModel.CareerState.ERROR, model.careerState)
        assertEquals("--", model.vitalitySummaryText)
        assertEquals("", model.vitalitySummarySub)
        assertEquals("--", model.chaseSummaryText)
        assertEquals("", model.chaseSummarySub)
    }

    @Test
    fun vitalityAndChaseSummariesRenderWithoutThousandsSeparator() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub(
            "GET",
            "/api/user/overview",
            StubHttpServer.json(
                ProfileFixtures.overviewJson(
                    stats = ProfileFixtures.userStatsJson(totalMatches = 1234, wins = 1000),
                    vitality = ProfileFixtures.vitalityJson(
                        currentVitality = 8,
                        maxVitality = 10,
                        availableReviveCards = 2,
                    ),
                    chasePoints = ProfileFixtures.chasePointsJson(
                        availablePoints = 12500,
                        pendingPoints = 1500,
                        frozen = false,
                    ),
                ),
            ),
        )
        server.stub("GET", "/api/rank/infos", StubHttpServer.json(ProfileFixtures.rankInfosJson(emptyList())))
        val model = makeModel(session, nowMs = { 1_700_000_000_000L })

        model.onAppear()

        assertEquals("1234", model.coreMetrics[0].value)
        assertEquals("1000", model.coreMetrics[1].value)
        assertEquals("8 / 10", model.vitalitySummaryText)
        assertEquals("可用复活卡 2 张", model.vitalitySummarySub)
        assertEquals("12500", model.chaseSummaryText)
        assertEquals("待核验 +1500", model.chaseSummarySub)
    }

    // 段位卡球种

    @Test
    fun selectedRankGameTypeOnlyAppliesInsideTabs() = runBlocking(Dispatchers.Default) {
        preference.save(userId = userId, gameType = 3)
        val session = makeSignedInSession()
        stubHomepage(
            ranks = listOf(
                ProfileFixtures.rankInfoItemJson(
                    gameType = 3,
                    rankInfo = ProfileFixtures.rankInfoJson(level = 3, name = "黄金", totalWins = 10, totalLosses = 2),
                ),
                ProfileFixtures.rankInfoItemJson(
                    gameType = 2,
                    rankInfo = ProfileFixtures.rankInfoJson(level = 2, name = "白银", totalWins = 5, totalLosses = 1),
                ),
            ),
        )
        val model = makeModel(session, nowMs = { 1_700_000_000_000L })

        model.onAppear()

        assertEquals(3, model.preferredGameType)
        assertEquals(listOf(3, 2), model.rankGameView.tabs.map { it.value })
        assertEquals(3, model.currentRankGameType)
        assertEquals("黄金", model.rankCard.name)

        model.selectedRankGameType = 2
        assertEquals(2, model.currentRankGameType)
        assertEquals("白银", model.rankCard.name)

        model.selectedRankGameType = 1
        assertEquals("不在 tabs 里的球种回落到 primaryGameType", 3, model.currentRankGameType)
    }

    @Test
    fun pickPreferredGameTypeSavesPreferenceAndHidesPicker() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        stubHomepage(
            ranks = GameTypeCatalog.ordered.map {
                ProfileFixtures.rankInfoItemJson(
                    gameType = it.value,
                    rankInfo = ProfileFixtures.rankInfoJson(level = 1, name = "青铜"),
                )
            },
        )
        val model = makeModel(session, nowMs = { 1_700_000_000_000L })

        model.onAppear()
        assertTrue(model.showRankGamePicker)

        model.pickPreferredGameType(4)

        assertEquals(4, model.preferredGameType)
        assertEquals(4, preference.read(userId = userId))
        assertFalse(model.showRankGamePicker)
        assertEquals(4, model.currentRankGameType)
        assertEquals(0, model.selectedRankGameType)
    }

    // 分区独立

    @Test
    fun overviewFailureKeepsRankCard() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", "/api/user/overview", StubHttpServer.raw("service down", 503))
        server.stub(
            "GET",
            "/api/rank/infos",
            StubHttpServer.json(
                ProfileFixtures.rankInfosJson(
                    listOf(
                        ProfileFixtures.rankInfoItemJson(
                            gameType = 3,
                            rankInfo = ProfileFixtures.rankInfoJson(
                                level = 3,
                                name = "黄金",
                                totalWins = 4,
                                totalLosses = 1,
                            ),
                        ),
                    ),
                ),
            ),
        )
        val model = makeModel(session, nowMs = { 1_700_000_000_000L })

        model.onAppear()

        assertEquals(MyPageModel.CareerState.ERROR, model.careerState)
        assertTrue(model.rankCard.ranked)
        assertEquals("黄金", model.rankCard.name)
    }

    @Test
    fun rankFailureKeepsCareerMetrics() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub(
            "GET",
            "/api/user/overview",
            StubHttpServer.json(ProfileFixtures.overviewJson(stats = ProfileFixtures.userStatsJson())),
        )
        server.stub("GET", "/api/rank/infos", StubHttpServer.raw("service down", 503))
        val model = makeModel(session, nowMs = { 1_700_000_000_000L })

        model.onAppear()

        assertEquals(MyPageModel.CareerState.READY, model.careerState)
        assertEquals(listOf("86", "51", "59.3%", "7"), model.coreMetrics.map { it.value })
        assertFalse(model.rankCard.ranked)
        assertFalse(model.isRankSkeleton)
        assertFalse(model.showRankGamePicker)
    }

    // 悬浮奖励

    @Test
    fun floatRewardHidesForThreeDaysAfterSnoozeThenReturns() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub(
            "GET",
            "/api/user/overview",
            StubHttpServer.json(
                ProfileFixtures.overviewJson(
                    favoriteVenueReward = ProfileFixtures.favoriteVenueRewardJson(status = "not_started"),
                ),
            ),
        )
        server.stub("GET", "/api/rank/infos", StubHttpServer.json(ProfileFixtures.rankInfosJson(emptyList())))
        var now = ProfileFixtures.time("2026-07-20T12:00:00+08:00").toEpochMilli()
        val model = makeModel(session, nowMs = { now })

        model.onAppear()
        assertTrue(model.floatRewardVisible)

        model.snoozeFloatReward()
        assertFalse(model.floatRewardVisible)

        val key = FavoriteVenueReward.floatSnoozeKey(userId = userId, status = "not_started")
        assertTrue(snoozeStore.containsKey(key))

        now += 2L * 24L * 60L * 60L * 1000L
        model.onAppear()
        assertFalse("3 天内保持隐藏", model.floatRewardVisible)

        now += 2L * 24L * 60L * 60L * 1000L
        model.onAppear()
        assertTrue(model.floatRewardVisible)
        assertFalse("过期的稍后提醒记录应被删除", snoozeStore.containsKey(key))
    }

    @Test
    fun pendingReviewShowsInlineEntryWithoutFloat() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub(
            "GET",
            "/api/user/overview",
            StubHttpServer.json(
                ProfileFixtures.overviewJson(
                    favoriteVenueReward = ProfileFixtures.favoriteVenueRewardJson(
                        status = "pending_review",
                        submittedVenueName = "测试球馆",
                    ),
                ),
            ),
        )
        server.stub("GET", "/api/rank/infos", StubHttpServer.json(ProfileFixtures.rankInfosJson(emptyList())))
        val model = makeModel(session, nowMs = { 1_700_000_000_000L })

        model.onAppear()

        assertFalse(model.floatRewardVisible)
        assertTrue(model.compactRewardEntry.inline)
        assertEquals("审核中", model.compactRewardEntry.statusText)
    }

    // 身份变化与迟到响应

    @Test
    fun identityChangeResetsDerivedStateAndDropsLateOverview() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub(
            "GET",
            "/api/rank/infos",
            StubHttpServer.json(
                ProfileFixtures.rankInfosJson(
                    listOf(
                        ProfileFixtures.rankInfoItemJson(
                            gameType = 3,
                            rankInfo = ProfileFixtures.rankInfoJson(
                                level = 3,
                                name = "黄金",
                                totalWins = 6,
                                totalLosses = 2,
                            ),
                        ),
                    ),
                ),
            ),
        )
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/user/overview") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(
                ProfileFixtures.overviewJson(
                    stats = ProfileFixtures.userStatsJson(),
                    favoriteVenueReward = ProfileFixtures.favoriteVenueRewardJson(status = "not_started"),
                ),
            )
        }
        val model = makeModel(session, nowMs = { 1_700_000_000_000L })

        val load = async { model.onAppear() }
        waitUntil { server.requestCount("/api/user/overview") == 1 }

        session.logout()
        model.onIdentityChanged()
        gate.countDown()
        load.await()

        assertNull("退出后迟到的概览结果不得写入", model.overview.value)
        assertNull(model.ranks.value)
        assertEquals(0, model.preferredGameType)
        assertEquals(MyPageModel.CareerState.LOADING, model.careerState)
        assertFalse(model.memberIdentity.showBadge)
        assertFalse(model.floatRewardVisible)
        assertEquals(3, model.currentRankGameType)
    }

    @Test
    fun accountSwitchSyncsNewUserPreferredGameType() = runBlocking(Dispatchers.Default) {
        val userB = 9902L
        preference.save(userId = userId, gameType = 1)
        preference.save(userId = userB, gameType = 4)

        val session = makeSignedInSession()
        stubHomepage()
        val model = makeModel(session, nowMs = { 1_700_000_000_000L })

        model.onAppear()
        assertEquals(1, model.preferredGameType)

        session.logout()
        model.onIdentityChanged()
        assertEquals(0, model.preferredGameType)

        server.stub(
            "POST",
            "/api/auth/login",
            StubHttpServer.json(AuthFixtures.loginResponseJson(userJson = AuthFixtures.userInfoJson(id = userB))),
        )
        session.login(phone = AuthFixtures.PHONE, code = "123456")
        model.onIdentityChanged()

        assertEquals(4, model.preferredGameType)
        assertEquals(4, model.rankGameView.primaryGameType)
    }

    // 辅助

    private fun makeModel(session: SessionStore, nowMs: () -> Long): MyPageModel =
        MyPageModel(
            session = session,
            preference = preference,
            snoozeStore = snoozeStore,
            nowMs = nowMs,
        )

    private suspend fun makeSignedInSession(): SessionStore {
        server.stub(
            "GET",
            "/api/user/info",
            StubHttpServer.json(AuthFixtures.userInfoResponseJson(AuthFixtures.userInfoJson(id = userId))),
        )
        val store = InMemoryCredentialStore(AuthFixtures.credentials())
        val session = server.makeSession(credentialStore = store)
        session.restore()
        return session
    }

    private fun stubHomepage(
        stats: JSONObject = ProfileFixtures.userStatsJson(),
        ranks: List<JSONObject> = listOf(
            ProfileFixtures.rankInfoItemJson(
                gameType = 3,
                rankInfo = ProfileFixtures.rankInfoJson(
                    level = 3,
                    name = "黄金",
                    totalWins = 4,
                    totalLosses = 1,
                ),
            ),
        ),
    ) {
        server.stub("GET", "/api/user/overview", StubHttpServer.json(ProfileFixtures.overviewJson(stats = stats)))
        server.stub("GET", "/api/rank/infos", StubHttpServer.json(ProfileFixtures.rankInfosJson(ranks)))
    }
}
