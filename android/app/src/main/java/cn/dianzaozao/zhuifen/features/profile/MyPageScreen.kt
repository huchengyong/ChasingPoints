package cn.dianzaozao.zhuifen.features.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.domain.GameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.season.SeasonRolloverAlertHost
import cn.dianzaozao.zhuifen.features.season.SeasonRolloverPresenter
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 「我的」主页，1:1 复刻 iOS `MyPage.swift` 与小程序 `pages/user/index`。
 * 支持传入预加载好的 [model] 供快照测试直接渲染而不重复请求。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyPageScreen(
    session: SessionStore,
    activity: ActivityStore,
    navigator: AppNavigator,
    toast: ToastCenter,
    gameTypePreference: GameTypePreferenceStore,
    model: MyPageModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, gameTypePreference, model) {
        model ?: MyPageModel(
            session = session,
            preference = gameTypePreference,
            snoozeStore = SharedPreferencesFloatRewardSnoozeStore(context),
        )
    }
    val rolloverPresenter = remember(session) {
        SeasonRolloverPresenter(session = session)
    }

    val identity by session.identity.collectAsState()
    val user by session.user.collectAsState()
    val isRestoring by session.isRestoring.collectAsState()
    val restoreError by session.restoreError.collectAsState()
    val activityState by activity.state.collectAsState()

    val overviewState by activeModel.overview.state.collectAsState()
    val ranksState by activeModel.ranks.state.collectAsState()
    val selectedRankGameType by activeModel.selectedRankGameTypeFlow.collectAsState()
    val preferredGameType by activeModel.preferredGameTypeFlow.collectAsState()
    val floatRewardVisible by activeModel.floatRewardVisibleFlow.collectAsState()

    var isQRCodePresented by remember { mutableStateOf(false) }
    var isPullRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(activeModel, rolloverPresenter) {
        activeModel.onAppear(userDataRevision = activityState.userDataRevision)
        rolloverPresenter.present(
            notification = activity.state.value.latestSeasonRollover,
            onRead = {
                activity.clearLatestSeasonRollover()
                activity.decrementUnread()
            },
            onNavigate = { route -> navigator.open(route) },
        )
    }

    var previousIdentity by remember(activeModel) { mutableStateOf(identity) }
    LaunchedEffect(activeModel, rolloverPresenter, identity) {
        if (identity != previousIdentity) {
            previousIdentity = identity
            activeModel.onIdentityChanged()
            rolloverPresenter.present(
                notification = activity.state.value.latestSeasonRollover,
                onRead = {
                    activity.clearLatestSeasonRollover()
                    activity.decrementUnread()
                },
                onNavigate = { route -> navigator.open(route) },
            )
        }
    }

    DisposableEffect(rolloverPresenter) {
        onDispose {
            rolloverPresenter.respond(confirmed = false)
        }
    }

    var previousRevision by remember(activeModel) { mutableStateOf(activityState.userDataRevision) }
    LaunchedEffect(activeModel, activityState.userDataRevision) {
        if (activityState.userDataRevision != previousRevision) {
            previousRevision = activityState.userDataRevision
            activeModel.handleUserDataRevisionChanged(
                revision = activityState.userDataRevision,
                isVisible = true,
            )
        }
    }

    val rankGameView = activeModel.computeRankGameView(
        preferredGameType = preferredGameType,
        ranksMap = ranksState.value.orEmpty(),
    )
    val currentRankGameType = activeModel.computeCurrentRankGameType(
        rankGameView = rankGameView,
        selectedRankGameType = selectedRankGameType,
    )
    val showRankGamePicker = ranksState.value != null && rankGameView.needsPick
    val rankCard = UserHomepageRules.rankCard(ranksState.value?.get(currentRankGameType))
    val isRankSkeleton = ranksState.value == null && ranksState.isLoading
    val memberIdentity = activeModel.computeMemberIdentity(
        isLoggedIn = identity != null,
        overviewState = overviewState,
        ranksState = ranksState,
        currentRankGameType = currentRankGameType,
    )
    val profileLevelText = activeModel.computeProfileLevelText(
        overviewState = overviewState,
        identity = memberIdentity,
    )
    val reputationChip = activeModel.computeReputationChip(overviewState)
    val careerState = activeModel.computeCareerState(overviewState)
    val coreMetrics = activeModel.computeCoreMetrics(overviewState)
    val memberEntry = activeModel.computeMemberEntry(overviewState)
    val compactRewardEntry = UserHomepageRules.compactRewardEntry(
        overviewState.value?.availableFavoriteVenueReward,
    )
    val vitalitySummaryText = activeModel.computeVitalitySummaryText(overviewState)
    val vitalitySummarySub = activeModel.computeVitalitySummarySub(overviewState)
    val chaseSummaryText = activeModel.computeChaseSummaryText(overviewState)
    val chaseSummarySub = activeModel.computeChaseSummarySub(overviewState)
    val showFloatReward = identity != null && floatRewardVisible

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .statusBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text(
                    text = "我的",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                )
            }

            PullToRefreshBox(
                isRefreshing = isPullRefreshing,
                onRefresh = {
                    scope.launch {
                        isPullRefreshing = true
                        try {
                            activeModel.refresh()
                        } finally {
                            isPullRefreshing = false
                        }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = 12.dp,
                            end = 12.dp,
                            top = 4.dp,
                            bottom = if (showFloatReward) 96.dp else 24.dp,
                        ),
                ) {
                    when {
                        isRestoring -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = AppTheme.primary,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(28.dp),
                                )
                                Text(
                                    text = "正在恢复登录状态",
                                    fontSize = 14.sp,
                                    color = palette.textSecondary,
                                )
                            }
                        }

                        identity != null -> {
                            MyProfileHeaderSection(
                                user = user,
                                memberIdentity = memberIdentity,
                                rankLevel = ranksState.value?.get(currentRankGameType)?.level ?: 0,
                                profileLevelText = profileLevelText,
                                reputationChip = reputationChip,
                                navigator = navigator,
                                onShowQRCode = { isQRCodePresented = true },
                            )

                            MyRankCardSection(
                                rankGameView = rankGameView,
                                hasRanksValue = ranksState.value != null,
                                currentRankGameType = currentRankGameType,
                                rankCard = rankCard,
                                isRankSkeleton = isRankSkeleton,
                                showRankGamePicker = showRankGamePicker,
                                onSelectRankGameType = { activeModel.selectedRankGameType = it },
                                onPickPreferredGameType = { gameType ->
                                    activeModel.pickPreferredGameType(gameType)
                                    toast.show("已设为常用球种")
                                },
                                onOpenRankExplain = {
                                    navigator.open(AppRoute.RankExplain(gameType = currentRankGameType))
                                },
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            MyVitalityChaseSection(
                                vitalitySummaryText = vitalitySummaryText,
                                vitalitySummarySub = vitalitySummarySub,
                                chaseSummaryText = chaseSummaryText,
                                chaseSummarySub = chaseSummarySub,
                                onOpenVitality = { navigator.open(AppRoute.VitalityCenter) },
                                onOpenChasePoints = { navigator.open(AppRoute.ChasePoints) },
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            MyCareerSection(
                                careerState = careerState,
                                coreMetrics = coreMetrics,
                                onOpenStatsDetail = {
                                    navigator.open(AppRoute.StatsDetail(gameType = currentRankGameType))
                                },
                                onRetry = {
                                    scope.launch { activeModel.refresh() }
                                },
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            MyShortcutSection(
                                currentRankGameType = currentRankGameType,
                                navigator = navigator,
                            )

                            if (compactRewardEntry.inline) {
                                Spacer(modifier = Modifier.height(12.dp))
                                MyRewardEntryCard(entry = compactRewardEntry)
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            MyServiceListSection(
                                memberEntry = memberEntry,
                                onOpenRoute = { navigator.open(it) },
                            )
                        }

                        else -> {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                MyGuestCard(onOpenLogin = { navigator.open(AppRoute.Login) })
                                MyGuestLinksCard(onOpenRoute = { navigator.open(it) })
                                MyGuestSettingsCard(onOpenRoute = { navigator.open(it) })
                            }
                        }
                    }

                    if (!restoreError.isNullOrEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = restoreError.orEmpty(),
                                fontSize = 14.sp,
                                color = palette.textSecondary,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "重试",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.brandStrong,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(role = Role.Button) {
                                        scope.launch { session.retryRestore() }
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        if (showFloatReward) {
            MyFloatRewardBar(
                entry = compactRewardEntry,
                onOpen = { navigator.open(AppRoute.VenueSubmit) },
                onSnooze = { activeModel.snoozeFloatReward() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            )
        }
    }

    if (isQRCodePresented) {
        MatchQRCodeSheet(
            session = session,
            inviteStates = activity.matchInviteStates,
            onDismiss = { isQRCodePresented = false },
            currentMatchId = activityState.currentMatch?.id,
            onMatchStarted = { matchId ->
                isQRCodePresented = false
                navigator.open(AppRoute.LiveMatch(matchId = matchId))
            },
        )
    }

    SeasonRolloverAlertHost(presenter = rolloverPresenter)
}
