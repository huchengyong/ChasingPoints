package cn.dianzaozao.zhuifen.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.core.domain.ChallengeComposeTarget
import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.domain.FriendHomepageTarget
import cn.dianzaozao.zhuifen.core.domain.GameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.domain.OpponentRecordTarget
import cn.dianzaozao.zhuifen.core.network.QiniuUploading
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.achievement.AchievementDetailScreen
import cn.dianzaozao.zhuifen.features.achievement.HonorWallScreen
import cn.dianzaozao.zhuifen.features.agreement.AgreementContent
import cn.dianzaozao.zhuifen.features.agreement.AgreementScreen
import cn.dianzaozao.zhuifen.features.auth.LoginScreen
import cn.dianzaozao.zhuifen.features.challenge.ChallengeComposeScreen
import cn.dianzaozao.zhuifen.features.challenge.ChallengeWaitingScreen
import cn.dianzaozao.zhuifen.features.challenge.ChallengesScreen
import cn.dianzaozao.zhuifen.features.entry.EntryFunnelAgreementStore
import cn.dianzaozao.zhuifen.features.friends.AddFriendScreen
import cn.dianzaozao.zhuifen.features.friends.BlacklistScreen
import cn.dianzaozao.zhuifen.features.friends.FriendHomepageScreen
import cn.dianzaozao.zhuifen.features.friends.FriendListScreen
import cn.dianzaozao.zhuifen.features.friends.FriendRequestsScreen
import cn.dianzaozao.zhuifen.features.gear.GearAddScreen
import cn.dianzaozao.zhuifen.features.gear.GearFriendScreen
import cn.dianzaozao.zhuifen.features.gear.GearIndexScreen
import cn.dianzaozao.zhuifen.features.gear.GearItemScreen
import cn.dianzaozao.zhuifen.features.gear.GearStore
import cn.dianzaozao.zhuifen.features.h2h.H2HRecordScreen
import cn.dianzaozao.zhuifen.features.help.FeedbackScreen
import cn.dianzaozao.zhuifen.features.match.history.MatchHistoryScreen
import cn.dianzaozao.zhuifen.features.member.MemberCenterScreen
import cn.dianzaozao.zhuifen.features.news.NewsDetailScreen
import cn.dianzaozao.zhuifen.features.opponents.OpponentRecordScreen
import cn.dianzaozao.zhuifen.features.performance.PerformanceScreen
import cn.dianzaozao.zhuifen.features.pkreport.PKReportScreen
import cn.dianzaozao.zhuifen.features.profile.NicknameEditScreen
import cn.dianzaozao.zhuifen.features.profile.ProfileEditScreen
import cn.dianzaozao.zhuifen.features.rank.RankExplainScreen
import cn.dianzaozao.zhuifen.features.ranking.RankingScreen
import cn.dianzaozao.zhuifen.features.reputation.ReputationScreen
import cn.dianzaozao.zhuifen.features.rules.GlossaryScreen
import cn.dianzaozao.zhuifen.features.rules.RuleDetailScreen
import cn.dianzaozao.zhuifen.features.rules.RulesIndexScreen
import cn.dianzaozao.zhuifen.features.season.SeasonHistoryScreen
import cn.dianzaozao.zhuifen.features.season.SeasonReportScreen
import cn.dianzaozao.zhuifen.features.season.SeasonScreen
import cn.dianzaozao.zhuifen.features.settings.NotificationSettingsScreen
import cn.dianzaozao.zhuifen.features.settings.SettingsScreen
import cn.dianzaozao.zhuifen.features.spectate.SpectatorLobbyScreen
import cn.dianzaozao.zhuifen.features.stats.StatsDetailScreen
import cn.dianzaozao.zhuifen.features.venue.VenueDetailScreen
import cn.dianzaozao.zhuifen.features.venue.VenueListScreen
import cn.dianzaozao.zhuifen.features.venue.VenueSubmitScreen
import cn.dianzaozao.zhuifen.features.vitalitychase.ChasePointsScreen
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityCenterScreen
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityChaseRulesScreen
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import cn.dianzaozao.zhuifen.ui.theme.ThemeMode

/**
 * 约球页的三个分栏，对应 `challenges?tab=received|sent|history`。
 */
enum class ChallengeTab {
    RECEIVED,
    SENT,
    HISTORY,
}

/**
 * 应用内全部 56 个页面路由，与 `iOS/iOS/App/AppRoute.swift` 与小程序 `pages.json` 一一对应。
 */
sealed interface AppRoute {
    data object Login : AppRoute
    data object Settings : AppRoute
    data object EditProfile : AppRoute
    data object EditNickname : AppRoute
    data object MatchHistory : AppRoute
    data class MatchReport(val matchId: Long) : AppRoute
    data class ShareResult(val matchId: Long) : AppRoute
    data class LinkEntry(val url: String) : AppRoute
    data class MatchDetail(
        val matchId: Long,
        val source: String? = null,
        val perspectiveUserId: Long? = null,
    ) : AppRoute
    data object Ranking : AppRoute
    data object SpectatorLobby : AppRoute
    data class LiveMatch(val matchId: Long) : AppRoute
    data class PublicMatchDetail(val matchId: Long) : AppRoute
    data class RankExplain(val gameType: Int) : AppRoute
    data object NotificationSettings : AppRoute
    data class OpponentRecord(val target: OpponentRecordTarget? = null) : AppRoute
    data class H2hRecord(
        val opponentId: Long,
        val targetUserId: Long,
        val targetName: String,
        val targetAvatar: String,
        val opponentName: String,
    ) : AppRoute
    data object MemberCenter : AppRoute
    data object Reputation : AppRoute
    data class StatsDetail(val gameType: Int) : AppRoute
    data class Performance(val gameType: Int) : AppRoute
    data class MatchReplay(val matchId: Long) : AppRoute
    data class ChallengeCompose(val target: ChallengeComposeTarget? = null) : AppRoute
    data class ChallengeWaiting(val challengeId: Long) : AppRoute
    data class Challenges(val tab: ChallengeTab) : AppRoute
    data class Feedback(val prefill: String? = null) : AppRoute
    data object UserAgreement : AppRoute
    data object PrivacyPolicy : AppRoute
    data class AchievementWall(val gameType: Int) : AppRoute
    data class AchievementDetail(val achievementId: Long) : AppRoute
    data object FriendList : AppRoute
    data class FriendHomepage(val target: FriendHomepageTarget) : AppRoute
    data object AddFriend : AppRoute
    data object FriendRequests : AppRoute
    data object Blacklist : AppRoute
    data class FriendHonorWall(val userId: Long) : AppRoute
    data class FriendPkReport(val target: FriendHomepageTarget) : AppRoute
    data class TournamentDetail(val id: Long) : AppRoute
    data object VenueList : AppRoute
    data class VenueDetail(val id: Long, val coordinate: Coordinate? = null) : AppRoute
    data object VenueSubmit : AppRoute
    data object RulesIndex : AppRoute
    data class RuleDetail(val category: String) : AppRoute
    data object Glossary : AppRoute
    data object SeasonIndex : AppRoute
    data class SeasonHistory(val gameType: Int) : AppRoute
    data class SeasonReport(val seasonId: Long, val gameType: Int) : AppRoute
    data object GearIndex : AppRoute
    data class GearAdd(val category: String, val pickToken: String? = null) : AppRoute
    data class GearItem(val id: Long) : AppRoute
    data class GearFriend(val userId: Long, val name: String) : AppRoute
    data object ScanConfirm : AppRoute
    data object OpponentSelector : AppRoute
    data object VitalityCenter : AppRoute
    data object ChasePoints : AppRoute
    data object VitalityChaseRules : AppRoute

    /** 导航栏标题，取自 iOS `AppRoute.title` 与小程序 `pages.json`。 */
    val title: String
        get() = when (this) {
            Login -> "登录"
            Settings -> "设置"
            EditProfile -> "编辑资料"
            EditNickname -> "编辑昵称"
            MatchHistory -> "对局记录"
            is MatchReport -> "对局详情"
            is ShareResult -> "战绩海报"
            is LinkEntry -> "追分邀请"
            is MatchDetail -> "对局详情"
            Ranking -> "排行榜"
            SpectatorLobby -> "观赛大厅"
            is LiveMatch -> "对局"
            is PublicMatchDetail -> "对局详情"
            is RankExplain -> "段位说明"
            NotificationSettings -> "通知管理"
            is OpponentRecord -> "过往对手"
            is H2hRecord -> "交锋记录"
            MemberCenter -> "VIP中心"
            Reputation -> "信誉明细"
            is StatsDetail -> "竞技分析"
            is Performance -> "表现分析"
            is MatchReplay -> "单场复盘"
            is ChallengeCompose -> "发起约球"
            is ChallengeWaiting -> "等待对手"
            is Challenges -> "约球"
            is Feedback -> "帮助、投诉与举报"
            UserAgreement -> "用户协议"
            PrivacyPolicy -> "隐私政策"
            is AchievementWall -> "荣誉墙"
            is AchievementDetail -> "成就详情"
            FriendList -> "好友列表"
            is FriendHomepage -> "好友主页"
            AddFriend -> "添加好友"
            FriendRequests -> "好友申请"
            Blacklist -> "黑名单"
            is FriendHonorWall -> "荣誉墙"
            is FriendPkReport -> "PK 报表"
            is TournamentDetail -> "赛事详情"
            VenueList -> "球馆"
            is VenueDetail -> "球馆详情"
            VenueSubmit -> "添加球馆"
            RulesIndex -> "规则百科"
            is RuleDetail -> "规则详情"
            Glossary -> "术语词典"
            SeasonIndex -> "赛季"
            is SeasonHistory -> "历届赛季"
            is SeasonReport -> "赛季报告"
            GearIndex -> "我的装备"
            is GearAdd -> "添加装备"
            is GearItem -> "装备详情"
            is GearFriend -> "TA 的装备"
            ScanConfirm -> "确认对局"
            OpponentSelector -> "选择球友"
            VitalityCenter -> "活力中心"
            ChasePoints -> "追分值"
            VitalityChaseRules -> "活力与追分说明"
        }
}

/**
 * 路由 → 页面注册表。`when (route)` 严格穷举全部 56 个路由（不写 `else` 分支），
 * 新增或迁移路由时由编译器强制要求在此登记。
 * 当前已接入 47 个真实页面（Phase 1 的 8 个 + Phase 2A 的 11 个 + Phase 2B 的 10 个 + Phase 3 的 9 个 + Phase 4 的 9 个），
 * 仅剩 9 个 Phase 5 路由保持占位页。
 */
@Composable
fun AppRouteDestination(
    route: AppRoute,
    session: SessionStore,
    activity: ActivityStore,
    gearStore: GearStore,
    locationProvider: LocationProviding,
    navigator: AppNavigator,
    toastCenter: ToastCenter,
    themeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
    qiniuUploader: QiniuUploading,
    gameTypePreference: GameTypePreferenceStore,
    entryAgreementStore: EntryFunnelAgreementStore,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (route) {
        // Phase 1（8 路由）
        AppRoute.Login -> LoginScreen(
            session = session,
            agreementStore = entryAgreementStore,
            toast = toastCenter,
            onLoginSuccess = { navigator.pop() },
            onOpenUserAgreement = { navigator.open(AppRoute.UserAgreement) },
            onOpenPrivacyPolicy = { navigator.open(AppRoute.PrivacyPolicy) },
            onBack = onBack,
        )
        AppRoute.Settings -> SettingsScreen(
            session = session,
            themeMode = themeMode,
            onThemeModeChange = onSelectThemeMode,
            gameTypePreference = gameTypePreference,
            toast = toastCenter,
            onOpenNotificationSettings = { navigator.open(AppRoute.NotificationSettings) },
            onOpenBlacklist = { navigator.open(AppRoute.Blacklist) },
            onOpenFeedback = { navigator.open(AppRoute.Feedback(prefill = null)) },
            onOpenUserAgreement = { navigator.open(AppRoute.UserAgreement) },
            onOpenPrivacyPolicy = { navigator.open(AppRoute.PrivacyPolicy) },
            onOpenLogin = { navigator.openLogin() },
            onBack = onBack,
        )
        AppRoute.EditProfile -> ProfileEditScreen(
            session = session,
            uploader = qiniuUploader,
            toast = toastCenter,
            onOpenEditNickname = { navigator.open(AppRoute.EditNickname) },
            onBack = onBack,
        )
        AppRoute.EditNickname -> NicknameEditScreen(
            session = session,
            toast = toastCenter,
            onBack = onBack,
        )
        AppRoute.NotificationSettings -> NotificationSettingsScreen(
            session = session,
            toast = toastCenter,
            onBack = onBack,
        )
        AppRoute.UserAgreement -> AgreementScreen(
            document = AgreementContent.userAgreement,
            onBack = onBack,
        )
        AppRoute.PrivacyPolicy -> AgreementScreen(
            document = AgreementContent.privacyPolicy,
            onBack = onBack,
        )
        is AppRoute.Feedback -> FeedbackScreen(
            session = session,
            toast = toastCenter,
            initialContent = route.prefill,
            onBack = onBack,
            onOpenLogin = { navigator.openLogin() },
        )

        // Phase 2A（11 路由）
        AppRoute.MatchHistory -> MatchHistoryScreen(
            session = session,
            navigator = navigator,
            onBack = onBack,
            modifier = modifier,
        )
        is AppRoute.RankExplain -> RankExplainScreen(
            session = session,
            gameType = route.gameType,
            onBack = onBack,
            modifier = modifier,
            onOpenLogin = { navigator.openLogin() },
            onOpenVitalityChaseRules = { navigator.open(AppRoute.VitalityChaseRules) },
            toast = toastCenter,
        )
        is AppRoute.OpponentRecord -> OpponentRecordScreen(
            session = session,
            target = route.target,
            navigator = navigator,
            onBack = onBack,
            modifier = modifier,
        )
        is AppRoute.H2hRecord -> H2HRecordScreen(
            session = session,
            targetUserId = route.targetUserId,
            targetName = route.targetName,
            targetAvatar = route.targetAvatar,
            opponentId = route.opponentId,
            opponentName = route.opponentName,
            navigator = navigator,
            onBack = onBack,
            modifier = modifier,
            toast = toastCenter,
        )
        is AppRoute.StatsDetail -> StatsDetailScreen(
            session = session,
            gameType = route.gameType,
            navigator = navigator,
            onBack = onBack,
            modifier = modifier,
        )
        is AppRoute.Performance -> PerformanceScreen(
            session = session,
            gameType = route.gameType,
            navigator = navigator,
            onBack = onBack,
            modifier = modifier,
        )
        AppRoute.MemberCenter -> MemberCenterScreen(
            session = session,
            gameTypePreference = gameTypePreference,
            navigator = navigator,
            toast = toastCenter,
            onBack = onBack,
            modifier = modifier,
        )
        AppRoute.Reputation -> ReputationScreen(
            session = session,
            onOpenLogin = { navigator.openLogin() },
            onBack = onBack,
            modifier = modifier,
        )
        AppRoute.VitalityCenter -> VitalityCenterScreen(
            session = session,
            navigator = navigator,
            toast = toastCenter,
            onBack = onBack,
            modifier = modifier,
        )
        AppRoute.ChasePoints -> ChasePointsScreen(
            session = session,
            navigator = navigator,
            toast = toastCenter,
            onBack = onBack,
            modifier = modifier,
            onRedeemed = { activity.markDirty() },
        )
        AppRoute.VitalityChaseRules -> VitalityChaseRulesScreen(
            onBack = onBack,
            modifier = modifier,
        )

        // Phase 2B（10 路由：荣誉墙 / 成就详情 / 赛季 / 装备）
        is AppRoute.AchievementWall -> HonorWallScreen(
            session = session,
            gameType = route.gameType,
            userId = null,
            activity = activity,
            navigator = navigator,
            onBack = onBack,
            modifier = modifier,
            toast = toastCenter,
        )
        is AppRoute.FriendHonorWall -> HonorWallScreen(
            session = session,
            gameType = 3,
            userId = route.userId,
            activity = activity,
            navigator = navigator,
            onBack = onBack,
            modifier = modifier,
            toast = toastCenter,
        )
        is AppRoute.AchievementDetail -> AchievementDetailScreen(
            session = session,
            achievementId = route.achievementId,
            navigator = navigator,
            onBack = onBack,
            modifier = modifier,
        )
        AppRoute.SeasonIndex -> SeasonScreen(
            session = session,
            navigator = navigator,
            onBack = onBack,
            modifier = modifier,
        )
        is AppRoute.SeasonHistory -> SeasonHistoryScreen(
            session = session,
            gameType = route.gameType,
            navigator = navigator,
            onBack = onBack,
            modifier = modifier,
        )
        is AppRoute.SeasonReport -> SeasonReportScreen(
            session = session,
            seasonId = route.seasonId,
            gameType = route.gameType,
            navigator = navigator,
            onBack = onBack,
            modifier = modifier,
        )
        AppRoute.GearIndex -> GearIndexScreen(
            session = session,
            store = gearStore,
            navigator = navigator,
            toast = toastCenter,
            onBack = onBack,
            modifier = modifier,
        )
        is AppRoute.GearAdd -> GearAddScreen(
            session = session,
            store = gearStore,
            category = route.category,
            pickToken = route.pickToken,
            navigator = navigator,
            toast = toastCenter,
            onBack = onBack,
            modifier = modifier,
        )
        is AppRoute.GearItem -> GearItemScreen(
            session = session,
            store = gearStore,
            itemId = route.id,
            navigator = navigator,
            toast = toastCenter,
            onBack = onBack,
            modifier = modifier,
        )
        is AppRoute.GearFriend -> GearFriendScreen(
            session = session,
            userId = route.userId,
            name = route.name,
            onBack = onBack,
            modifier = modifier,
        )

        // Phase 3（9 路由：排行榜 / 观赛大厅 / 球馆 / 规则百科 / 赛事详情）
        AppRoute.Ranking -> RankingScreen(
            session = session,
            navigator = navigator,
            onBack = onBack,
            modifier = modifier,
            toast = toastCenter,
        )
        AppRoute.SpectatorLobby -> SpectatorLobbyScreen(
            session = session,
            navigator = navigator,
            onBack = onBack,
            modifier = modifier,
            toast = toastCenter,
        )
        AppRoute.VenueList -> VenueListScreen(
            session = session,
            location = locationProvider,
            navigator = navigator,
            onBack = onBack,
            modifier = modifier,
        )
        is AppRoute.VenueDetail -> VenueDetailScreen(
            session = session,
            venueId = route.id,
            coordinate = route.coordinate,
            toast = toastCenter,
            navigator = navigator,
            onBack = onBack,
            modifier = modifier,
        )
        AppRoute.VenueSubmit -> VenueSubmitScreen(
            session = session,
            location = locationProvider,
            toast = toastCenter,
            navigator = navigator,
            onBack = onBack,
            modifier = modifier,
        )
        AppRoute.RulesIndex -> RulesIndexScreen(
            session = session,
            navigator = navigator,
            onBack = onBack,
            modifier = modifier,
        )
        is AppRoute.RuleDetail -> RuleDetailScreen(
            session = session,
            category = route.category,
            onBack = onBack,
            modifier = modifier,
        )
        AppRoute.Glossary -> GlossaryScreen(
            session = session,
            onBack = onBack,
            modifier = modifier,
        )
        is AppRoute.TournamentDetail -> NewsDetailScreen(
            session = session,
            eventId = route.id,
            onBack = onBack,
            modifier = modifier,
        )

        // Phase 4（9 路由：好友 5 页 / PK 报表 / 约球 3 页）
        AppRoute.FriendList -> FriendListScreen(
            session = session,
            activity = activity,
            navigator = navigator,
            toast = toastCenter,
            onBack = onBack,
            modifier = modifier,
        )
        is AppRoute.FriendHomepage -> FriendHomepageScreen(
            session = session,
            target = route.target,
            navigator = navigator,
            toast = toastCenter,
            onBack = onBack,
            modifier = modifier,
        )
        AppRoute.AddFriend -> AddFriendScreen(
            session = session,
            navigator = navigator,
            toast = toastCenter,
            onBack = onBack,
            modifier = modifier,
        )
        AppRoute.FriendRequests -> FriendRequestsScreen(
            session = session,
            activity = activity,
            navigator = navigator,
            toast = toastCenter,
            onBack = onBack,
            modifier = modifier,
        )
        AppRoute.Blacklist -> BlacklistScreen(
            session = session,
            toast = toastCenter,
            onBack = onBack,
            modifier = modifier,
        )
        is AppRoute.FriendPkReport -> PKReportScreen(
            session = session,
            target = route.target,
            navigator = navigator,
            toast = toastCenter,
            onBack = onBack,
            modifier = modifier,
        )
        is AppRoute.ChallengeCompose -> ChallengeComposeScreen(
            session = session,
            activity = activity,
            target = route.target,
            navigator = navigator,
            toast = toastCenter,
            onBack = onBack,
            modifier = modifier,
        )
        is AppRoute.ChallengeWaiting -> ChallengeWaitingScreen(
            session = session,
            activity = activity,
            challengeId = route.challengeId,
            navigator = navigator,
            toast = toastCenter,
            onBack = onBack,
            modifier = modifier,
        )
        is AppRoute.Challenges -> ChallengesScreen(
            session = session,
            activity = activity,
            initialTab = route.tab,
            navigator = navigator,
            toast = toastCenter,
            onBack = onBack,
            modifier = modifier,
        )

        // 其余 9 路由（Phase 5 占位：对局、扫码、外链入口）
        is AppRoute.MatchReport -> RoutePlaceholderScreen(route.title, "Phase 5 · 对局与复盘", onBack, modifier)
        is AppRoute.ShareResult -> RoutePlaceholderScreen(route.title, "Phase 5 · 对局与复盘", onBack, modifier)
        is AppRoute.MatchDetail -> RoutePlaceholderScreen(route.title, "Phase 5 · 对局与复盘", onBack, modifier)
        is AppRoute.PublicMatchDetail -> RoutePlaceholderScreen(route.title, "Phase 5 · 对局与复盘", onBack, modifier)
        is AppRoute.MatchReplay -> RoutePlaceholderScreen(route.title, "Phase 5 · 对局与复盘", onBack, modifier)
        is AppRoute.LiveMatch -> RoutePlaceholderScreen(route.title, "Phase 5 · 实时对局", onBack, modifier)
        AppRoute.ScanConfirm -> RoutePlaceholderScreen(route.title, "Phase 5 · 扫码开局", onBack, modifier)
        AppRoute.OpponentSelector -> RoutePlaceholderScreen(route.title, "Phase 5 · 扫码开局", onBack, modifier)
        is AppRoute.LinkEntry -> RoutePlaceholderScreen(route.title, "Phase 5 · 外链与扫码入口", onBack, modifier)
    }
}

@Composable
private fun RoutePlaceholderScreen(
    title: String,
    phaseLabel: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .background(palette.card)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = palette.textPrimary,
                )
            }
            Text(
                text = title,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        HorizontalDivider(thickness = 1.dp, color = palette.border)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = phaseLabel,
                    fontSize = 14.sp,
                    color = palette.textSecondary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "路由已接入原生 Android 导航骨架，将在对应阶段替换为完整页面。",
                    fontSize = 13.sp,
                    color = palette.textMuted,
                )
            }
        }
    }
}
