package cn.dianzaozao.zhuifen.features.member

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.InMemoryGameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.profile.FavoriteVenueRewardStatus
import cn.dianzaozao.zhuifen.features.profile.MemberStatus
import cn.dianzaozao.zhuifen.features.profile.RankInfo
import cn.dianzaozao.zhuifen.features.profile.UserOverview
import java.time.Instant
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MemberCenterRulesTest {
    private val now: Instant = AppFormat.parseDateTime("2026-11-05T10:00:00+08:00")!!
    private lateinit var server: StubHttpServer

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun status(
        isActive: Boolean = false,
        memberExpiresAt: String? = null,
        growthLevel: Int? = null,
        growthPoints: Int? = null,
        todayGrowthCount: Int? = null,
        growthFrozen: Boolean? = null,
    ) = MemberStatus(
        success = true,
        isActive = isActive,
        memberExpiresAt = memberExpiresAt,
        growthLevel = growthLevel,
        growthPoints = growthPoints,
        todayGrowthCount = todayGrowthCount,
        growthFrozen = growthFrozen,
    )

    @Test
    fun complianceSummaryStaysNeutralAndAvoidsPaymentWording() {
        val active = MemberCenterRules.resolveSummary(
            status(isActive = true, memberExpiresAt = "2026-12-31 10:00:00"),
            now = now,
            complianceMode = true,
        )
        val ended = MemberCenterRules.resolveSummary(
            status(isActive = false, memberExpiresAt = "2026-10-01 10:00:00"),
            now = now,
            complianceMode = true,
        )
        val none = MemberCenterRules.resolveSummary(
            status(isActive = false, memberExpiresAt = null),
            now = now,
            complianceMode = true,
        )

        for (summary in listOf(active, ended, none)) {
            assertFalse(summary.description.contains("这里"))
            assertFalse(summary.description.contains("无需订阅或支付"))
            assertEquals("查看权益", summary.primaryActionText)
            for (word in listOf("月卡", "开通", "续费")) {
                assertFalse(summary.title.contains(word))
            }
        }
        assertEquals("VIP权益中", active.statusText)
        assertTrue(active.description.startsWith("当前有效期至 "))
        assertTrue(ended.description.startsWith("上次获赠VIP有效期到 "))
        assertEquals("暂无权益", none.statusText)
        assertEquals("", none.description)
    }

    @Test
    fun nonComplianceSummaryIncludesGrowthProgressAndNeverAdvertisesMultipliers() {
        val active = MemberCenterRules.resolveSummary(
            status(isActive = true, memberExpiresAt = "2026-12-31 00:30:00", growthLevel = 2),
            now = now,
            complianceMode = false,
        )
        assertEquals("VIP中", active.statusText)
        assertTrue(active.description.contains("展示「标准」外观"))

        val expired = MemberCenterRules.resolveSummary(
            status(isActive = false, memberExpiresAt = "2026-11-02 10:00:00", growthLevel = 3),
            now = now,
            complianceMode = false,
        )
        assertEquals("已到期", expired.statusText)
        assertEquals("VIP已到期", expired.title)
        assertTrue(expired.description.contains("2026-11-02 10:00:00"))
        assertTrue(expired.description.contains("「进阶」外观"))

        val withGrowth = MemberCenterRules.resolveSummary(
            status(isActive = true, memberExpiresAt = "2026-05-30 10:00:00", growthPoints = 78, todayGrowthCount = 3),
            now = AppFormat.parseDateTime("2026-04-11T10:00:00+08:00")!!,
            complianceMode = false,
        )
        assertTrue(withGrowth.description.contains("Lv3"))
        assertTrue(withGrowth.description.contains("今日已计入 3/8"))

        val percentRegex = Regex("\\d+%")
        val allStates = listOf(
            active,
            expired,
            MemberCenterRules.resolveSummary(status(isActive = true, memberExpiresAt = "2026-12-31 00:30:00", growthLevel = 5), now, false),
            MemberCenterRules.resolveSummary(status(isActive = false, memberExpiresAt = null), now, false),
        )
        for (summary in allStates) {
            val text = "${summary.title} ${summary.description}"
            for (word in listOf("高光", "倍率", "计入排位")) {
                assertFalse(text, text.contains(word))
            }
            assertFalse(text, percentRegex.containsMatchIn(text))
        }
    }

    @Test
    fun entryCardRespectsComplianceAndMembershipStates() {
        val hidden = MemberCenterRules.resolveEntryCard(status(false, null), now = now, complianceMode = true)
        assertFalse(hidden.visible)
        assertEquals("", hidden.priceText)

        val compActive = MemberCenterRules.resolveEntryCard(status(true, "2026-12-31 10:00:00"), now = now, complianceMode = true)
        assertTrue(compActive.visible)
        assertEquals("VIP权益中", compActive.statusText)
        assertEquals("查看权益", compActive.actionText)
        assertEquals("", compActive.priceText)

        val compEnded = MemberCenterRules.resolveEntryCard(status(false, "2026-11-02 10:00:00"), now = now, complianceMode = true)
        assertTrue(compEnded.visible)
        assertEquals("已结束", compEnded.statusText)
        assertEquals("获赠VIP已结束", compEnded.title)
        assertEquals("VIP权益", compEnded.eyebrow)

        val unopened = MemberCenterRules.resolveEntryCard(status(false, null), now = now, complianceMode = false)
        assertEquals("未开通", unopened.statusText)
        assertEquals("月卡VIP", unopened.title)
        assertEquals("立即开通", unopened.actionText)

        val nonCompActive = MemberCenterRules.resolveEntryCard(status(true, "2026-12-31 10:00:00"), now = now, complianceMode = false)
        assertEquals("VIP中", nonCompActive.statusText)
        assertEquals("VIP有效期至 2026-12-31 10:00:00", nonCompActive.title)
        assertEquals("立即续费", nonCompActive.actionText)
    }

    @Test
    fun identityPreviewPlansAndPriceFormattingMatchContract() {
        val active = MemberCenterRules.resolveIdentityPreview(
            status(isActive = true, memberExpiresAt = "2026-12-31 00:30:00", growthLevel = 4),
            now = now,
            rankLevel = 5,
            complianceMode = false,
        )
        assertTrue(active.active)
        assertEquals(4, active.level)
        assertEquals("进阶", active.identity.tierLabel)
        assertEquals("VIP4", active.identity.badgeText)
        assertTrue(active.identity.frameUrl?.endsWith("frame_diamond.png") == true)
        assertEquals(listOf("VIP1", "VIP3", "VIP5"), active.tiers.map { it.badgeText })
        assertEquals(listOf(false, true, false), active.tiers.map { it.current })
        assertEquals(listOf(true, true, false), active.tiers.map { it.reached })

        val expired = MemberCenterRules.resolveIdentityPreview(
            status(isActive = false, memberExpiresAt = "2026-11-02 10:00:00", growthLevel = 3),
            now = now,
            rankLevel = 4,
            complianceMode = false,
        )
        assertFalse(expired.active)
        assertTrue(expired.frozen)
        assertFalse(expired.identity.showBadge)
        assertNull(expired.identity.frameUrl)
        assertTrue(expired.hint.contains("续开"))

        val complianceHints = listOf(
            MemberCenterRules.resolveIdentityPreview(status(false, null), now, 0, true).hint,
            MemberCenterRules.resolveIdentityPreview(status(false, "2026-11-02 10:00:00", 2), now, 0, true).hint,
        )
        for (hint in complianceHints) {
            for (word in listOf("开通", "订阅", "续开", "续费", "支付")) {
                assertFalse(hint, hint.contains(word))
            }
        }
        assertTrue(complianceHints[0].contains("获得VIP权益后"))

        val plans = MemberCenterRules.resolvePlanCards(
            listOf(MemberPlan("member_monthly", "月卡VIP"), MemberPlan("member_yearly", "年卡VIP")),
            selectedPlanCode = "member_monthly",
        )
        assertTrue(plans[0].selected)
        assertFalse(plans[1].selected)
        assertEquals("¥19.00", MemberCenterRules.formatPrice(1900))
    }

    @Test
    fun memberCenterModelLoadsOverviewRanksAndFollowsPreferredGameType() = runBlocking(Dispatchers.Default) {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        server.stub(
            "GET",
            "/api/user/overview",
            StubHttpServer.json(
                """
                {
                  "success": true,
                  "member_status": {
                    "success": true,
                    "is_active": true,
                    "member_expires_at": "2026-12-31 10:00:00",
                    "growth_level": 3,
                    "growth_points": 60,
                    "today_growth_count": 2,
                    "growth_daily_cap": 8
                  },
                  "favorite_venue_reward": {
                    "success": true,
                    "enabled": true,
                    "reward_days": 30,
                    "status": "not_started"
                  }
                }
                """.trimIndent(),
            ),
        )
        server.stub(
            "GET",
            "/api/rank/infos",
            StubHttpServer.json(
                """
                {
                  "success": true,
                  "rank_infos": [
                    {"game_type": 3, "rank_info": {"level": 3, "name": "黄金球手", "rank_score": 1200}},
                    {"game_type": 1, "rank_info": {"level": 5, "name": "钻石宗师", "rank_score": 2100}}
                  ]
                }
                """.trimIndent(),
            ),
        )
        val session: SessionStore = server.makeSession(credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()

        val prefs = InMemoryGameTypePreferenceStore()
        prefs.save(userId = 1L, gameType = 1)
        val clock = AtomicLong(now.toEpochMilli())
        val model = MemberCenterModel(session = session, gameTypePreference = prefs, nowMs = clock::get)

        model.onAppear()
        assertEquals(1, model.currentGameType)
        assertEquals(5, model.rankLevel)
        assertTrue(model.identityPreview.active)
        assertTrue(model.identityPreview.identity.frameUrl?.endsWith("frame_diamond.png") == true)
        assertTrue(model.venueRewardClaimable)
        assertEquals("1 个月VIP", model.venueRewardText)

        // 60s 内再次出现不重复请求。
        clock.addAndGet(30_000L)
        model.onAppear()
        assertEquals(1, server.requestCount("/api/user/overview"))

        // 退出后清理状态。
        session.logout()
        model.onIdentityChanged()
        assertNull(model.memberStatus)
        assertEquals(0, model.rankLevel)

        // preloaded 工厂可无网络构造且不触发额外请求。
        val preloadedSession = server.makeSession(credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()))
        preloadedSession.restore()
        val requestsBeforePreload = server.requests.size
        val preloadedPrefs = InMemoryGameTypePreferenceStore()
        val preloaded = MemberCenterModel.preloaded(
            session = preloadedSession,
            gameTypePreference = preloadedPrefs,
            overview = UserOverview(
                memberStatus = status(isActive = true, memberExpiresAt = "2026-12-31 10:00:00", growthLevel = 4),
                favoriteVenueReward = FavoriteVenueRewardStatus(success = true, enabled = true, rewardDays = 15, status = "not_started"),
            ),
            ranks = mapOf(3 to RankInfo(level = 4, name = "铂金大师")),
            nowMs = clock::get,
        )
        assertEquals(3, preloaded.currentGameType)
        assertEquals(4, preloaded.rankLevel)
        assertEquals("VIP4", preloaded.identityPreview.identity.badgeText)
        assertEquals("15 天VIP", preloaded.venueRewardText)
        preloaded.onAppear()
        assertEquals(requestsBeforePreload, server.requests.size)
    }
}
