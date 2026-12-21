// 真实后端只读验收：本文件只允许 GET。
//
// - 不调用任何写接口（保存 / 删除 / 发送 / 接受 / 拒绝 / 上传 / 注销 / 标记已读 / 签到 / 兑换）。
// - 不连接 WebSocket：对局详情只调 `load()`，不调 `start()`；也不触发 `AppRealtime` / `MatchRealtime`。
// - 不请求相机、定位、相册权限：定位一律使用固定上海坐标替身。
// - 不在代码、断言消息或日志里输出 token 或手机号；使用 `InMemoryCredentialStore` 隔离凭据。
//
// 仅在显式提供 `LIVE_API_BASE_URL`、`LIVE_ACCESS_TOKEN_A`、`LIVE_REFRESH_TOKEN_A`、
// `LIVE_ACCESS_TOKEN_B`、`LIVE_REFRESH_TOKEN_B` 时运行；日常单测全部经 `Assume.assumeTrue` 跳过且零网络请求。
// 唯一例外：`SessionStore.restore()` 在 access token 失效时会自动走 `/api/auth/refresh-token` 续期，
// 那是会话机制而非业务写入，本文件不主动触发。
package cn.dianzaozao.zhuifen

import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.ChallengeTab
import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.domain.FriendHomepageTarget
import cn.dianzaozao.zhuifen.core.domain.InMemoryGameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.session.Credentials
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.core.state.PagedHistoryList
import cn.dianzaozao.zhuifen.core.state.ResourceLoader
import cn.dianzaozao.zhuifen.features.achievement.AchievementApi
import cn.dianzaozao.zhuifen.features.achievement.AchievementDetailModel
import cn.dianzaozao.zhuifen.features.achievement.HonorWallModel
import cn.dianzaozao.zhuifen.features.challenge.ChallengesModel
import cn.dianzaozao.zhuifen.features.friends.BlacklistModel
import cn.dianzaozao.zhuifen.features.friends.FriendHomepageModel
import cn.dianzaozao.zhuifen.features.friends.FriendListModel
import cn.dianzaozao.zhuifen.features.friends.FriendRequestsModel
import cn.dianzaozao.zhuifen.features.gear.GearAddModel
import cn.dianzaozao.zhuifen.features.gear.GearFriendModel
import cn.dianzaozao.zhuifen.features.gear.GearIndexModel
import cn.dianzaozao.zhuifen.features.gear.GearItemModel
import cn.dianzaozao.zhuifen.features.gear.GearStore
import cn.dianzaozao.zhuifen.features.h2h.H2HRecordModel
import cn.dianzaozao.zhuifen.features.home.HomeModel
import cn.dianzaozao.zhuifen.features.home.HomeSectionPhase
import cn.dianzaozao.zhuifen.features.match.detail.MatchDetailModel
import cn.dianzaozao.zhuifen.features.match.gear.MatchGearCardModel
import cn.dianzaozao.zhuifen.features.match.history.MatchHistoryApi
import cn.dianzaozao.zhuifen.features.match.history.MatchListItem
import cn.dianzaozao.zhuifen.features.match.history.RefereeHistoryItem
import cn.dianzaozao.zhuifen.features.match.replay.MatchReplayModel
import cn.dianzaozao.zhuifen.features.match.report.MatchReportModel
import cn.dianzaozao.zhuifen.features.match.share.ShareResultApi
import cn.dianzaozao.zhuifen.features.match.share.ShareResultModel
import cn.dianzaozao.zhuifen.features.match.share.ShareResultRules
import cn.dianzaozao.zhuifen.features.member.MemberCenterModel
import cn.dianzaozao.zhuifen.features.messages.MessageCenterModel
import cn.dianzaozao.zhuifen.features.news.SaiXunDetailModel
import cn.dianzaozao.zhuifen.features.news.SaiXunListModel
import cn.dianzaozao.zhuifen.features.opponents.OpponentRecordModel
import cn.dianzaozao.zhuifen.features.performance.PerformanceModel
import cn.dianzaozao.zhuifen.features.pkreport.PKReportModel
import cn.dianzaozao.zhuifen.features.profile.MyPageModel
import cn.dianzaozao.zhuifen.features.rank.RankExplainModel
import cn.dianzaozao.zhuifen.features.reputation.ReputationModel
import cn.dianzaozao.zhuifen.features.rules.GlossaryModel
import cn.dianzaozao.zhuifen.features.rules.RuleContentType
import cn.dianzaozao.zhuifen.features.rules.RuleDetailModel
import cn.dianzaozao.zhuifen.features.rules.RulesApi
import cn.dianzaozao.zhuifen.features.rules.RulesSearchModel
import cn.dianzaozao.zhuifen.features.season.SeasonHistoryModel
import cn.dianzaozao.zhuifen.features.season.SeasonModel
import cn.dianzaozao.zhuifen.features.season.SeasonReportModel
import cn.dianzaozao.zhuifen.features.settings.NotificationPreferencesModel
import cn.dianzaozao.zhuifen.features.settings.PrivacySettingsModel
import cn.dianzaozao.zhuifen.features.stats.StatsDetailModel
import cn.dianzaozao.zhuifen.features.venue.VenueDetailModel
import cn.dianzaozao.zhuifen.features.venue.VenueListModel
import cn.dianzaozao.zhuifen.features.vitalitychase.ChasePointsModel
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityCenterModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume
import org.junit.Test

/** 真实后端只读验收配置；`toString()` 强制脱敏，绝不输出任何 token 原文。 */
internal class LiveAcceptanceConfig(
    val baseUrl: String,
    val accessA: String,
    val refreshA: String,
    val accessB: String,
    val refreshB: String,
) {
    override fun toString(): String =
        "LiveAcceptanceConfig(baseUrl=$baseUrl, accessA=<REDACTED>, refreshA=<REDACTED>, accessB=<REDACTED>, refreshB=<REDACTED>)"
}

/** 环境变量门控解析结果：缺参跳过、非法/生产域名强拒绝、白名单测试环境放行。 */
internal sealed interface LiveAcceptanceEnvResult {
    data class Skip(val reason: String) : LiveAcceptanceEnvResult
    data class Rejected(val reason: String) : LiveAcceptanceEnvResult
    data class Ready(val config: LiveAcceptanceConfig) : LiveAcceptanceEnvResult
}

/** 环境变量硬锁守卫：只允许预发验收域名，严禁命中生产环境。 */
internal object LiveBackendAcceptanceGuard {
    /** 验收环境只允许这套预发域名，绝不能指向生产 `https://api.zhuifen.cn`。 */
    const val ALLOWED_BASE_URL: String = "https://api-zhuifen.kekemate.cn"

    const val ENV_BASE_URL: String = "LIVE_API_BASE_URL"
    const val ENV_ACCESS_A: String = "LIVE_ACCESS_TOKEN_A"
    const val ENV_REFRESH_A: String = "LIVE_REFRESH_TOKEN_A"
    const val ENV_ACCESS_B: String = "LIVE_ACCESS_TOKEN_B"
    const val ENV_REFRESH_B: String = "LIVE_REFRESH_TOKEN_B"

    fun resolve(environment: Map<String, String?>): LiveAcceptanceEnvResult {
        val rawBaseUrl = environment[ENV_BASE_URL].orEmpty().trim()
        if (rawBaseUrl.isEmpty()) {
            return LiveAcceptanceEnvResult.Skip("未提供真实后端验收参数")
        }
        if (rawBaseUrl != ALLOWED_BASE_URL) {
            return LiveAcceptanceEnvResult.Rejected(
                "$ENV_BASE_URL 必须是验收环境 $ALLOWED_BASE_URL，当前值被拒绝",
            )
        }
        val accessA = environment[ENV_ACCESS_A].orEmpty().trim()
        val refreshA = environment[ENV_REFRESH_A].orEmpty().trim()
        val accessB = environment[ENV_ACCESS_B].orEmpty().trim()
        val refreshB = environment[ENV_REFRESH_B].orEmpty().trim()
        if (accessA.isEmpty() || refreshA.isEmpty() || accessB.isEmpty() || refreshB.isEmpty()) {
            return LiveAcceptanceEnvResult.Skip("未提供真实后端验收参数")
        }
        return LiveAcceptanceEnvResult.Ready(
            LiveAcceptanceConfig(
                baseUrl = rawBaseUrl,
                accessA = accessA,
                refreshA = refreshA,
                accessB = accessB,
                refreshB = refreshB,
            ),
        )
    }
}

class LiveBackendAcceptanceTest {

    private class LiveEnv(
        val session: SessionStore,
        val activity: ActivityStore,
        val gear: GearStore,
    )

    private class FixedLocationProvider(
        private val coordinate: Coordinate,
    ) : LocationProviding {
        override suspend fun currentLocation(): Coordinate = coordinate
    }

    private var cachedA: SessionStore? = null
    private var cachedB: SessionStore? = null

    private fun requireLiveConfig(): LiveAcceptanceConfig {
        return when (val resolved = LiveBackendAcceptanceGuard.resolve(System.getenv())) {
            is LiveAcceptanceEnvResult.Skip -> {
                Assume.assumeTrue(resolved.reason, false)
                error("unreachable")
            }
            is LiveAcceptanceEnvResult.Rejected -> {
                fail(resolved.reason)
                error("unreachable")
            }
            is LiveAcceptanceEnvResult.Ready -> resolved.config
        }
    }

    private fun runLiveTest(block: suspend () -> Unit) {
        // 先于协程执行环境变量守卫，缺参立即 Skip 且不创建网络客户端。
        requireLiveConfig()
        runBlocking(Dispatchers.Default) {
            block()
        }
    }

    private suspend fun sessionA(): SessionStore {
        cachedA?.let { return it }
        val config = requireLiveConfig()
        val session = makeSession(label = "账号 A", baseUrl = config.baseUrl, access = config.accessA, refresh = config.refreshA)
        cachedA = session
        return session
    }

    private suspend fun sessionB(): SessionStore {
        cachedB?.let { return it }
        val config = requireLiveConfig()
        val session = makeSession(label = "账号 B", baseUrl = config.baseUrl, access = config.accessB, refresh = config.refreshB)
        cachedB = session
        return session
    }

    private suspend fun makeSession(
        label: String,
        baseUrl: String,
        access: String,
        refresh: String,
    ): SessionStore {
        val api = ApiClient(baseUrl = baseUrl)
        val store = InMemoryCredentialStore(Credentials(accessToken = access, refreshToken = refresh))
        val session = SessionStore(api = api, credentialStore = store)
        session.restore()
        assertNotNull("${label}会话恢复失败", session.currentIdentity)
        return session
    }

    private fun makeEnv(session: SessionStore): LiveEnv = LiveEnv(
        session = session,
        activity = ActivityStore(session = session),
        gear = GearStore(session = session),
    )

    // 断言辅助

    private fun <T> assertLoaded(loader: ResourceLoader<T>, resource: String) {
        if (loader.value != null) return
        val failure = loader.state.value.failure
        if (failure != null) {
            fail("${resource}未加载：${describe(failure, resource)}")
        } else {
            fail("${resource}未加载：${phaseName(loader.state.value.phase)}")
        }
    }

    private fun <Item> assertFirstPage(list: PagedHistoryList<Item>, resource: String) {
        when (val phase = list.state.value.phase) {
            PagedHistoryList.Phase.Loaded,
            PagedHistoryList.Phase.Empty -> Unit
            is PagedHistoryList.Phase.Failed -> fail("${resource}加载失败：${phase.message}")
            PagedHistoryList.Phase.Idle,
            PagedHistoryList.Phase.Loading -> fail("${resource}未完成加载：$phase")
        }
    }

    private fun assertHomeSection(phase: HomeSectionPhase, resource: String) {
        when (phase) {
            HomeSectionPhase.Loaded -> Unit
            is HomeSectionPhase.Failed -> fail("${resource}加载失败：${describe(phase.failure, resource)}")
            HomeSectionPhase.Idle,
            HomeSectionPhase.Loading -> fail("${resource}未完成加载")
        }
    }

    /** 非好友目标：允许正常数据或服务端业务/权限提示；不允许网络异常与解码失败。 */
    private fun assertNonFriendOutcome(failure: LoadFailure?, hasData: Boolean, resource: String) {
        if (failure == null) {
            assertTrue("${resource}既没有数据也没有失败", hasData)
            return
        }
        assertTrue(
            "${resource}返回意外的失败：${describe(failure, resource)}",
            failure.category == LoadFailure.Category.BUSINESS || failure.category == LoadFailure.Category.PERMISSION,
        )
        assertNotEquals(
            "${resource}是解码失败，不是可展示的业务提示",
            "服务器响应格式错误",
            failure.message,
        )
    }

    private fun describe(failure: LoadFailure, resource: String): String {
        val feedback = failure.feedback(resource = resource)
        return "分类 ${failure.category.rawValue}，原文「${failure.message}」，界面提示「${feedback.title}：${feedback.description}」"
    }

    private fun <T> phaseName(phase: ResourceLoader.Phase<T>): String = when (phase) {
        ResourceLoader.Phase.Idle -> "idle"
        ResourceLoader.Phase.Loading -> "loading"
        is ResourceLoader.Phase.Loaded -> "loaded"
        is ResourceLoader.Phase.Failed -> "failed(${phase.message})"
    }

    // 1. 我的与个人中心衍生页

    @Test
    fun testMyPageAndSubPages() = runLiveTest {
        val session = sessionA()
        val gamePref = InMemoryGameTypePreferenceStore()

        val myPage = MyPageModel(session = session, preference = gamePref)
        myPage.onAppear()
        assertLoaded(myPage.overview, "我的-个人概览")
        assertLoaded(myPage.ranks, "我的-段位")

        // 只读预检换季通知列表（GET，不触发标记已读）。
        AchievementApi(session = session).latestSeasonRolloverNotifications()

        val member = MemberCenterModel(session = session, gameTypePreference = gamePref)
        member.onAppear()
        assertLoaded(member.overview, "会员中心-概览")
        assertLoaded(member.ranks, "会员中心-段位")

        val reputation = ReputationModel(session = session)
        reputation.onAppear()
        assertLoaded(reputation.status, "信誉-状态")
        assertFirstPage(reputation.logs, "信誉-变更记录")

        val opponents = OpponentRecordModel(session = session)
        opponents.onAppear()
        assertFirstPage(opponents.list, "过往对手")

        val stats = StatsDetailModel(session = session, gameType = 3)
        stats.loadIfNeeded()
        val statsFailure = stats.failure
        if (statsFailure != null) {
            fail("数据统计加载失败：${describe(statsFailure, "数据统计")}")
        } else {
            assertNotNull("数据统计未加载到数据", stats.overview)
        }

        val performance = PerformanceModel(session = session, gameType = 3)
        performance.loadIfNeeded()
        val perfFailure = performance.failure
        if (perfFailure != null) {
            fail("表现分析加载失败：${describe(perfFailure, "表现分析")}")
        } else {
            assertTrue(
                "表现分析未加载到数据也未标记未解锁",
                performance.data != null || performance.state.value.isLocked,
            )
        }

        val rankExplain = RankExplainModel(session = session, gameType = 3)
        rankExplain.loadIfNeeded()
        assertTrue("段位说明未完成加载", rankExplain.state.value.hasLoadedOnce)
        assertFalse("段位说明加载失败", rankExplain.state.value.hasLoadError)

        val notifications = NotificationPreferencesModel(session = session)
        notifications.load()
        assertEquals(
            "通知设置未加载：${notifications.state.value.errorMessage ?: "无错误文案"}",
            NotificationPreferencesModel.Phase.READY,
            notifications.phase,
        )

        val privacy = PrivacySettingsModel(session = session)
        privacy.load()
        assertEquals("隐私设置未加载", PrivacySettingsModel.Phase.READY, privacy.phase)
    }

    // 2. 对局记录与战报、详情、复盘、海报、本场用杆

    @Test
    fun testMatchHistoryAndDerivedPages() = runLiveTest {
        val session = sessionA()
        val api = MatchHistoryApi(session = session)

        val participant = PagedHistoryList<MatchListItem>(session = session) { page ->
            api.participantPage(page = page)
        }
        val referee = PagedHistoryList<RefereeHistoryItem>(session = session) { page ->
            api.refereePage(page = page)
        }
        participant.loadIfNeeded()
        referee.loadIfNeeded()
        assertFirstPage(participant, "对局记录-参赛第一页")
        assertFirstPage(referee, "对局记录-执裁第一页")

        val match = participant.state.value.items.firstOrNull()
        Assume.assumeTrue("参赛记录为空，缺少对局 id，无法验证衍生页面", match != null)
        val matchId = match!!.id

        // 对局详情只调用 load()，绝不调用 start()，确保零 WebSocket 连接。
        val detail = MatchDetailModel(session = session, matchId = matchId)
        detail.load()
        when (val phase = detail.phase.value) {
            is MatchDetailModel.Phase.Loaded -> Unit
            is MatchDetailModel.Phase.Failed -> fail("对局详情加载失败：${describe(phase.failure, "对局详情")}")
            MatchDetailModel.Phase.Loading -> fail("对局详情未完成加载")
        }

        val report = MatchReportModel(session = session, matchId = matchId)
        report.load()
        when (val phase = report.phase) {
            is MatchReportModel.Phase.Loaded -> Unit
            is MatchReportModel.Phase.Failed -> fail("战报加载失败：${describe(phase.failure, "战报")}")
            MatchReportModel.Phase.Loading -> fail("战报未完成加载")
        }

        val replay = MatchReplayModel(session = session, matchId = matchId)
        replay.load()
        when (val phase = replay.phase) {
            is MatchReplayModel.Phase.Loaded -> Unit
            is MatchReplayModel.Phase.Failed -> fail("复盘加载失败：${describe(phase.failure, "复盘")}")
            MatchReplayModel.Phase.Loading -> fail("复盘未完成加载")
        }

        // 先直接校验 GET /api/share/match 真接口解码，再通过模型构建海报 payload（JVM 无 Bitmap 时绕过绘制）。
        val rawShare = ShareResultApi(session = session).matchShareData(matchId = matchId)
        assertTrue("分享海报数据缺少球种名", ShareResultRules.payload(from = rawShare).gameTypeName.isNotEmpty())
        val shareModel = ShareResultModel(
            session = session,
            matchId = matchId,
            render = { _, _ -> null },
        )
        shareModel.load()
        assertNotNull("分享海报 payload 未生成", shareModel.state.value.payload)

        val gearCard = MatchGearCardModel(session = session, matchId = matchId, enabled = true)
        gearCard.load()
        when (val phase = gearCard.phase) {
            is MatchGearCardModel.Phase.Ready,
            MatchGearCardModel.Phase.Hidden -> Unit
            is MatchGearCardModel.Phase.Failed -> fail("对局装备加载失败：${phase.message}")
            MatchGearCardModel.Phase.Loading -> fail("对局装备未完成加载")
        }
    }

    // 3. 首页与赛讯

    @Test
    fun testHomeAndNews() = runLiveTest {
        val session = sessionA()
        val location = FixedLocationProvider(SHANGHAI)

        val home = HomeModel(session = session, location = location)
        home.onAppear()
        val homeState = home.state.value
        assertHomeSection(homeState.leaderboardPhase, "首页-排行榜")
        assertHomeSection(homeState.eventPhase, "首页-赛事新闻")
        assertHomeSection(homeState.livePhase, "首页-进行中对局")
        assertHomeSection(homeState.nearbyPhase, "首页-附近球房")

        val news = SaiXunListModel(session = session)
        news.loadIfNeeded()
        when (val phase = news.phase) {
            SaiXunListModel.Phase.Loaded,
            SaiXunListModel.Phase.Empty -> Unit
            is SaiXunListModel.Phase.Failed -> fail("赛讯列表加载失败：${describe(phase.failure, "赛讯列表")}")
            SaiXunListModel.Phase.Idle,
            SaiXunListModel.Phase.Loading -> fail("赛讯列表未完成加载")
        }

        val event = news.items.firstOrNull()
        Assume.assumeTrue("赛讯列表为空，缺少资讯 id，无法验证资讯详情页", event != null)
        val detail = SaiXunDetailModel(
            session = session,
            eventId = event!!.id,
            sleep = { delay(3_600_000L) },
            skipAutoRefresh = true,
        )
        detail.loadIfNeeded()
        when (val phase = detail.phase) {
            SaiXunDetailModel.Phase.Loaded -> Unit
            is SaiXunDetailModel.Phase.Failed -> fail("资讯详情加载失败：${describe(phase.failure, "资讯详情")}")
            SaiXunDetailModel.Phase.Idle,
            SaiXunDetailModel.Phase.Loading -> fail("资讯详情未完成加载")
        }
    }

    // 4. 规则与术语词典

    @Test
    fun testRulesSearchIndexDetailAndGlossary() = runLiveTest {
        val session = sessionA()

        val search = RulesSearchModel(api = RulesApi(session = session))
        search.updateKeyword("斯诺克")
        search.search()
        when (val phase = search.phase) {
            is RulesSearchModel.Phase.Loaded,
            RulesSearchModel.Phase.Empty -> Unit
            is RulesSearchModel.Phase.Failed -> fail("规则搜索失败：${describe(phase.failure, "规则搜索")}")
            RulesSearchModel.Phase.Idle,
            RulesSearchModel.Phase.Loading -> fail("规则搜索未完成")
        }

        val detail = RuleDetailModel(session = session, category = "snooker")
        detail.select(RuleContentType.RULE)
        when (val phase = detail.phaseFor(RuleContentType.RULE)) {
            is RuleDetailModel.TabPhase.Loaded -> Unit
            is RuleDetailModel.TabPhase.Failed -> fail("规则详情-规则加载失败：${describe(phase.failure, "规则详情")}")
            RuleDetailModel.TabPhase.Idle,
            RuleDetailModel.TabPhase.Loading -> fail("规则详情-规则未完成加载")
        }

        val glossary = GlossaryModel(session = session)
        glossary.loadIfNeeded()
        when (val phase = glossary.phase) {
            is GlossaryModel.Phase.Loaded -> Unit
            is GlossaryModel.Phase.Failed -> fail("术语词典加载失败：${describe(phase.failure, "术语词典")}")
            GlossaryModel.Phase.Idle,
            GlossaryModel.Phase.Loading -> fail("术语词典未完成加载")
        }
    }

    // 5. 赛季与荣誉墙

    @Test
    fun testSeasonAndHonorWall() = runLiveTest {
        val session = sessionA()

        val season = SeasonModel(session = session, gameType = 3)
        season.loadIfNeeded()
        when (val phase = season.phase) {
            SeasonModel.Phase.Ready -> Unit
            is SeasonModel.Phase.Failed -> fail("赛季主页加载失败：${describe(phase.failure, "赛季主页")}")
            SeasonModel.Phase.Idle,
            SeasonModel.Phase.Loading -> fail("赛季主页未完成加载")
        }

        val history = SeasonHistoryModel(session = session, gameType = 3)
        history.loadIfNeeded()
        when (val phase = history.phase) {
            SeasonHistoryModel.Phase.Ready,
            SeasonHistoryModel.Phase.Empty -> Unit
            is SeasonHistoryModel.Phase.Failed -> fail("赛季历史加载失败：${describe(phase.failure, "赛季历史")}")
            SeasonHistoryModel.Phase.Idle,
            SeasonHistoryModel.Phase.Loading -> fail("赛季历史未完成加载")
        }

        val seasonId = season.state.value.season?.id ?: history.items.firstOrNull { it.hasRecord }?.id
        if (seasonId != null) {
            val report = SeasonReportModel(session = session, seasonId = seasonId, gameType = 3)
            report.loadIfNeeded()
            when (val phase = report.phase) {
                SeasonReportModel.Phase.Ready,
                SeasonReportModel.Phase.Empty -> Unit
                is SeasonReportModel.Phase.Failed -> fail("赛季报告加载失败：${describe(phase.failure, "赛季报告")}")
                SeasonReportModel.Phase.Idle,
                SeasonReportModel.Phase.Loading -> fail("赛季报告未完成加载")
            }
        }

        val honor = HonorWallModel(session = session, gameType = 3, skipAutoRolloverCheck = true)
        honor.loadIfNeeded()
        val honorFailure = honor.failure
        if (honorFailure != null) {
            fail("荣誉墙加载失败：${describe(honorFailure, "荣誉墙")}")
        } else {
            assertTrue("荣誉墙未加载到数据", honor.state.value.hasLoaded)
        }

        val achievement = honor.wall?.careerAchievements?.firstOrNull()
        Assume.assumeTrue("荣誉墙没有成就条目，缺少 achievementId", achievement != null)
        val achievementModel = AchievementDetailModel(session = session, achievementId = achievement!!.id)
        achievementModel.loadIfNeeded()
        val achFailure = achievementModel.failure
        if (achFailure != null) {
            fail("成就详情加载失败：${describe(achFailure, "成就详情")}")
        } else {
            assertTrue("成就详情未加载到数据", achievementModel.hasLoaded)
        }
    }

    // 6. 社交与 PK / 交锋 / 好友装备 / 好友荣誉墙

    @Test
    fun testSocialPages() = runLiveTest {
        val session = sessionA()
        val env = makeEnv(session)

        val friends = FriendListModel(session = session, activity = env.activity)
        friends.onAppear()
        assertFirstPage(friends.list, "好友列表")

        val requests = FriendRequestsModel(session = session, activity = env.activity)
        requests.onAppear()
        assertFirstPage(requests.list, "好友申请")

        val blacklist = BlacklistModel(session = session)
        blacklist.onAppear()
        assertFirstPage(blacklist.list, "黑名单")

        val challenges = ChallengesModel(session = session, activity = env.activity, initialTab = ChallengeTab.RECEIVED)
        challenges.onAppear()
        val activeFailure = challenges.state.value.activeFailure
        if (activeFailure != null) {
            fail("约球列表加载失败：${describe(activeFailure, "约球")}")
        }
        assertFalse("约球列表未完成加载", challenges.state.value.activeLoading)

        val viewerB = sessionB()
        val bUserId = viewerB.currentIdentity?.userId
        assertNotNull("账号 B 缺少用户 id", bUserId)
        val bName = viewerB.user.value?.nickname.orEmpty().ifEmpty { "TA" }
        val target = FriendHomepageTarget(
            userId = bUserId!!,
            name = bName,
            avatar = viewerB.user.value?.avatar.orEmpty(),
            rankName = "",
            vipLevel = 0,
            rankLevel = 0,
        )

        val homepage = FriendHomepageModel(session = session, target = target)
        homepage.onAppear()
        assertNonFriendOutcome(
            failure = homepage.loader.state.value.failure,
            hasData = homepage.data != null,
            resource = "好友主页",
        )

        val pk = PKReportModel(session = session, target = target)
        pk.onAppear()
        when (val phase = pk.phase) {
            PKReportModel.Phase.Ready,
            PKReportModel.Phase.Empty -> Unit
            is PKReportModel.Phase.Failed -> assertNonFriendOutcome(
                failure = phase.failure,
                hasData = false,
                resource = "PK 战绩",
            )
            PKReportModel.Phase.Loading -> fail("PK 战绩未完成加载")
        }

        val h2h = H2HRecordModel(
            session = session,
            targetUserId = bUserId,
            targetName = bName,
            opponentId = bUserId,
            opponentName = bName,
        )
        h2h.onAppear()
        assertNonFriendOutcome(
            failure = h2h.failure,
            hasData = h2h.statsLoaded || h2h.historyLoaded || h2h.isHidden || h2h.partialMessage != null,
            resource = "交手记录",
        )

        val gearFriend = GearFriendModel(session = session, userId = bUserId, ownerName = bName)
        gearFriend.load()
        assertFalse("好友装备仍在加载", gearFriend.state.value.loading)
        gearFriend.failure?.let { failure ->
            assertEquals("好友装备失败文案异常：${failure.title}：${failure.description}", "仅好友可以查看", failure.title)
        }

        val friendHonor = HonorWallModel(session = session, gameType = 3, userId = bUserId, skipAutoRolloverCheck = true)
        friendHonor.loadIfNeeded()
        assertNonFriendOutcome(
            failure = friendHonor.failure,
            hasData = friendHonor.state.value.hasLoaded,
            resource = "好友荣誉墙",
        )
    }

    // 7. 约球三分栏

    @Test
    fun testChallengeTabs() = runLiveTest {
        val session = sessionA()
        val env = makeEnv(session)

        val received = ChallengesModel(session = session, activity = env.activity, initialTab = ChallengeTab.RECEIVED)
        received.onAppear()
        assertFalse("约球「收到」栏未完成加载", received.state.value.activeLoading)
        received.state.value.activeFailure?.let { fail("约球「收到」栏加载失败：${describe(it, "约球")}") }

        val sent = ChallengesModel(session = session, activity = env.activity, initialTab = ChallengeTab.SENT)
        sent.onAppear()
        assertFalse("约球「发出」栏未完成加载", sent.state.value.activeLoading)
        sent.state.value.activeFailure?.let { fail("约球「发出」栏加载失败：${describe(it, "约球")}") }

        val history = ChallengesModel(session = session, activity = env.activity, initialTab = ChallengeTab.HISTORY)
        history.onAppear()
        assertFalse("约球「记录」栏未完成加载", history.state.value.historyLoading)
        history.state.value.historyFailure?.let { fail("约球记录加载失败：${describe(it, "约球记录")}") }
    }

    // 8. 消息中心（严格只读，不标记已读或删除）

    @Test
    fun testMessageCenterLoadsWithoutMarkingRead() = runLiveTest {
        val session = sessionA()
        val env = makeEnv(session)
        val model = MessageCenterModel(session = session, activity = env.activity)
        model.onAppear()
        assertFirstPage(model.list, "消息中心")

        assertTrue("加载过程写入了本地已读标记", model.readIds.isEmpty())
        assertTrue("加载过程写入了本地删除标记", model.deletedIds.isEmpty())
        for (item in model.items) {
            assertEquals("消息 ${item.id} 的已读状态在加载后被改动", item.isRead, model.isRead(item))
        }
    }

    // 9. 我的装备

    @Test
    fun testGearPages() = runLiveTest {
        val session = sessionA()
        val env = makeEnv(session)
        val store = env.gear

        val index = GearIndexModel(session = session, store = store)
        index.onAppear()
        index.failure?.let { fail("装备列表加载失败：${it.title}：${it.description}") }
        assertFalse("装备列表仍在加载", index.state.value.isInitialLoading)
        assertNotNull("装备列表未加载到数据", index.data)

        val item = index.items.firstOrNull()
        if (item != null) {
            val itemModel = GearItemModel(session = session, store = store, itemId = item.id)
            itemModel.onAppear()
            itemModel.failure?.let { fail("装备详情加载失败：${it.title}：${it.description}") }
            assertNotNull("装备详情未加载到条目", itemModel.item)
        }

        // pickToken 传 null，不触发任何写操作。
        val add = GearAddModel(
            session = session,
            store = store,
            requestedCategory = "cue",
            isPick = false,
            pickToken = null,
        )
        add.start()
        assertNull("装备目录加载失败：${add.listError ?: "无错误文案"}", add.listError)
        if (add.brands.isEmpty()) {
            assertTrue("没有品牌时不应出现品牌下的商品", add.products.isEmpty())
        }
    }

    // 10. 附近球馆与详情

    @Test
    fun testVenueListAndDetail() = runLiveTest {
        val session = sessionA()
        val location = FixedLocationProvider(SHANGHAI)
        val list = VenueListModel(session = session, location = location)
        list.loadIfNeeded()
        when (val phase = list.phase) {
            VenueListModel.Phase.Loaded -> Unit
            VenueListModel.Phase.Empty -> assertTrue("空状态下不应有球馆条目", list.items.isEmpty())
            is VenueListModel.Phase.Failed -> fail("球馆列表加载失败：${describe(phase.failure, "球馆列表")}")
            VenueListModel.Phase.Idle,
            VenueListModel.Phase.Loading -> fail("球馆列表未完成加载")
        }

        val venue = list.items.firstOrNull()
        Assume.assumeTrue("附近球房为空，缺少球馆 id，无法验证详情页", venue != null)
        val detail = VenueDetailModel(session = session, venueId = venue!!.id)
        detail.loadIfNeeded()
        assertLoaded(detail.loader, "球馆详情")
    }

    // 11. 活力中心与追分值

    @Test
    fun testVitalityAndChasePoints() = runLiveTest {
        val session = sessionA()

        val vitality = VitalityCenterModel(session = session)
        vitality.syncIdentityAndLoad()
        assertNull("活力中心加载失败：${vitality.errorMessage ?: "无错误文案"}", vitality.errorMessage)
        assertNotNull("活力中心状态未加载", vitality.status)

        val chasePoints = ChasePointsModel(session = session)
        chasePoints.syncIdentityAndLoad()
        assertNull("追分值加载失败：${chasePoints.errorMessage ?: "无错误文案"}", chasePoints.errorMessage)
        assertNotNull("追分值账户未加载", chasePoints.account)
    }

    // 12. 账号 B 核心只读验收

    @Test
    fun testAccountBCorePages() = runLiveTest {
        val session = sessionB()
        val env = makeEnv(session)

        val myPage = MyPageModel(session = session, preference = InMemoryGameTypePreferenceStore())
        myPage.onAppear()
        assertLoaded(myPage.overview, "账号 B-个人概览")
        assertLoaded(myPage.ranks, "账号 B-段位")

        val history = PagedHistoryList<MatchListItem>(session = session) { page ->
            MatchHistoryApi(session = session).participantPage(page = page)
        }
        history.loadIfNeeded()
        assertFirstPage(history, "账号 B-对局记录第一页")

        val friends = FriendListModel(session = session, activity = env.activity)
        friends.onAppear()
        assertFirstPage(friends.list, "账号 B-好友列表")

        val messages = MessageCenterModel(session = session, activity = env.activity)
        messages.onAppear()
        assertFirstPage(messages.list, "账号 B-消息中心")

        val vitality = VitalityCenterModel(session = session)
        vitality.syncIdentityAndLoad()
        assertNull("账号 B-活力中心加载失败：${vitality.errorMessage ?: "无错误文案"}", vitality.errorMessage)
        assertNotNull("账号 B-活力中心状态未加载", vitality.status)
    }

    companion object {
        /** 上海人民广场；用固定坐标替代系统定位，避免真实定位权限。 */
        private val SHANGHAI = Coordinate(latitude = 31.2304, longitude = 121.4737)
    }
}
