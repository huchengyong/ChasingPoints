package cn.dianzaozao.zhuifen.features.home

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.app.MainTab
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.features.news.SaiXunCard
import cn.dianzaozao.zhuifen.features.news.SaiXunImageSource
import cn.dianzaozao.zhuifen.features.news.SaiXunRules
import cn.dianzaozao.zhuifen.features.news.SaiXunStatusTone
import cn.dianzaozao.zhuifen.features.profile.MatchQRCodeSheet
import cn.dianzaozao.zhuifen.features.ranking.LeaderboardItem
import cn.dianzaozao.zhuifen.features.spectate.SpectatorLobbyRules
import cn.dianzaozao.zhuifen.features.spectate.SpectatorMatchCard
import cn.dianzaozao.zhuifen.features.spectate.SpectatorMatchDestination
import cn.dianzaozao.zhuifen.features.venue.VenueDistance
import cn.dianzaozao.zhuifen.features.venue.VenueInfo
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.MemberAvatarView
import cn.dianzaozao.zhuifen.ui.components.RemoteImage
import cn.dianzaozao.zhuifen.ui.components.SectionHeader
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 首页：开局卡、约球待办、正在进行、赛事、排行榜与附近球馆，
 * 1:1 复刻小程序 `pages/index/index.vue` 与 iOS `HomeView.swift`。
 *
 * 各区块独立读取与报错：整页错误只在排行榜与赛事同时失败且没有任何内容时出现。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    session: SessionStore,
    activity: ActivityStore,
    location: LocationProviding,
    navigator: AppNavigator,
    model: HomeModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, location, model) {
        model ?: HomeModel(session = session, location = location)
    }

    val identity by session.identity.collectAsState()
    val user by session.user.collectAsState()
    val activityState by activity.state.collectAsState()
    val uiState by activeModel.state.collectAsState()

    val isLoggedIn = identity != null
    var greetingHour by remember(activeModel) {
        mutableIntStateOf(activeModel.currentTime().atZone(AppFormat.currentZoneId).hour)
    }
    var isVisible by remember { mutableStateOf(true) }
    var viewportBottomPx by remember { mutableFloatStateOf(0f) }
    var nearbyTopPx by remember { mutableFloatStateOf(Float.POSITIVE_INFINITY) }
    var isStartMenuPresented by remember { mutableStateOf(false) }
    var isQRCodePresented by remember { mutableStateOf(false) }
    var hasTriedPermissionRequest by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            scope.launch { activeModel.retryNearby() }
        } else if (hasTriedPermissionRequest) {
            runCatching {
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                )
                context.startActivity(intent)
            }
        }
        hasTriedPermissionRequest = true
    }

    val ongoingCard = remember(isLoggedIn, activityState.currentMatch, user) {
        HomeRules.ongoingMatchCard(
            match = if (isLoggedIn) activityState.currentMatch else null,
            currentUser = user,
        )
    }

    val challengeCard = remember(
        isLoggedIn,
        activityState.currentChallenge,
        activityState.challengeServerTime,
        activityState.currentMatch,
        identity,
        ongoingCard,
    ) {
        val card = HomeRules.challengeQuickCard(
            challenge = if (isLoggedIn) activityState.currentChallenge else null,
            userId = identity?.userId ?: 0L,
            serverTime = activityState.challengeServerTime,
        ) ?: return@remember null
        if (ongoingCard == null) {
            card
        } else {
            // 约球已开局时由「我的对局」卡承接，不重复展示。
            val sameMatch = card.matchId > 0L && card.matchId == ongoingCard.id
            val sameChallenge = card.challengeId > 0L &&
                card.challengeId == (activityState.currentMatch?.challengeId ?: 0L)
            if (sameMatch || sameChallenge) null else card
        }
    }

    val topEventCard = remember(uiState.topEventNewsInfo) {
        uiState.topEventNewsInfo?.let {
            SaiXunRules.normalizeSaiXunCard(it, now = activeModel.currentTime())
        }
    }

    val liveCards = remember(uiState.liveMatches, identity, ongoingCard) {
        SpectatorLobbyRules.buildHomeLiveMatches(
            list = uiState.liveMatches,
            userId = identity?.userId ?: 0L,
            currentMatchId = ongoingCard?.id ?: 0L,
            now = activeModel.currentTime(),
        )
    }

    val hasContent = uiState.hasPublicContent || ongoingCard != null || challengeCard != null
    val greetingText = remember(isLoggedIn, user, greetingHour) {
        if (!isLoggedIn) {
            null
        } else {
            val name = user?.nickname.orEmpty().trim()
            "${HomeRules.greeting(hour = greetingHour)}，${name.ifEmpty { "球友" }}"
        }
    }

    val nearbyActivationBufferPx = with(density) { 100.dp.toPx() }
    fun maybeActivateNearby() {
        if (!uiState.isNearbyActivated && viewportBottomPx > 0f &&
            nearbyTopPx < viewportBottomPx + nearbyActivationBufferPx
        ) {
            scope.launch { activeModel.activateNearby() }
        }
    }

    // 首次进入读取聚合活动与首页公开区块。
    LaunchedEffect(activeModel) {
        greetingHour = activeModel.currentTime().atZone(AppFormat.currentZoneId).hour
        launch { activity.refreshIfNeeded() }
        launch { activeModel.onAppear(userDataRevision = activity.state.value.userDataRevision) }
    }

    // 监听身份变化：清空/重读个人化区块与仍在加载中的公开区块。
    var previousIdentity by remember(activeModel) { mutableStateOf(identity) }
    LaunchedEffect(activeModel, identity) {
        if (identity != previousIdentity) {
            previousIdentity = identity
            activeModel.onIdentityChanged()
            activity.refreshIfNeeded()
        }
    }

    // 实时通知或对局结算推进数据版本时刷新榜单与进行中列表。
    LaunchedEffect(activeModel, activityState.userDataRevision) {
        activeModel.handleUserDataRevisionChanged(
            revision = activityState.userDataRevision,
            isVisible = isVisible,
        )
    }

    // 监听前台切换：更新问候时段；若此前定位被拒，返前台自动重试。
    DisposableEffect(lifecycleOwner, activeModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isVisible = true
                    greetingHour = activeModel.currentTime().atZone(AppFormat.currentZoneId).hour
                    if (activeModel.nearbyLocationIssue == HomeLocationIssue.DENIED) {
                        scope.launch { activeModel.retryNearby() }
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isVisible = false
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            isVisible = false
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .statusBarsPadding(),
    ) {
        // 顶部大标题 + 问候语
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Text(
                text = "追分",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )
            if (greetingText != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = greetingText,
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = {
                greetingHour = activeModel.currentTime().atZone(AppFormat.currentZoneId).hour
                scope.launch {
                    launch { activeModel.refresh() }
                    launch { activity.refresh() }
                }
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    viewportBottomPx = coords.boundsInWindow().bottom
                    maybeActivateNearby()
                },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
            ) {
                val pageFailure = uiState.pageFailure
                if (pageFailure != null && !hasContent) {
                    HomePageFailureCard(
                        feedback = pageFailure,
                        onRetry = { scope.launch { activeModel.refresh() } },
                    )
                } else {
                    // 1. 开局卡
                    when {
                        isLoggedIn && !activityState.isLoaded && uiState.isPageLoading -> {
                            HomeSkeletonBlock(height = 128.dp)
                        }
                        ongoingCard != null -> {
                            HomeOngoingMatchCard(
                                card = ongoingCard,
                                onOpenMatch = { navigator.open(AppRoute.LiveMatch(matchId = ongoingCard.id)) },
                            )
                        }
                        isLoggedIn -> {
                            HomeStartCard(
                                onStartMatch = { isStartMenuPresented = true },
                                onChallenge = { navigator.open(AppRoute.ChallengeCompose(target = null)) },
                            )
                        }
                        else -> {
                            HomeGuestCard(
                                onOpenLogin = { navigator.openLogin() },
                            )
                        }
                    }

                    // 2. 约球待办 / 失败重试条
                    if (challengeCard != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        HomeChallengeRow(
                            card = challengeCard,
                            onClick = {
                                val route = if (challengeCard.matchId > 0L) {
                                    AppRoute.LiveMatch(matchId = challengeCard.matchId)
                                } else {
                                    AppRoute.ChallengeWaiting(challengeId = challengeCard.challengeId)
                                }
                                navigator.open(route)
                            },
                        )
                    }
                    if (isLoggedIn && !activityState.challengeAvailable) {
                        Spacer(modifier = Modifier.height(10.dp))
                        HomeRetryBanner(
                            text = "约球状态读取失败",
                            onRetry = { scope.launch { activity.refresh() } },
                        )
                    }

                    // 3. 正在进行
                    Spacer(modifier = Modifier.height(20.dp))
                    HomeLiveSection(
                        phase = uiState.livePhase,
                        cards = liveCards,
                        onOpenLobby = { navigator.open(AppRoute.SpectatorLobby) },
                        onRetry = { scope.launch { activeModel.retryLiveMatches() } },
                        onOpenCard = { card ->
                            val destination = SpectatorLobbyRules.destination(
                                card = card,
                                userId = identity?.userId ?: 0L,
                                isLoggedIn = isLoggedIn,
                            )
                            when (destination) {
                                SpectatorMatchDestination.REPORT -> navigator.open(
                                    AppRoute.MatchDetail(matchId = card.id),
                                )
                                SpectatorMatchDestination.PUBLIC_DETAIL -> navigator.open(
                                    AppRoute.PublicMatchDetail(matchId = card.id),
                                )
                                SpectatorMatchDestination.LIVE -> navigator.open(
                                    AppRoute.LiveMatch(matchId = card.id),
                                )
                                null -> Unit
                            }
                        },
                    )

                    // 4. 赛事
                    Spacer(modifier = Modifier.height(20.dp))
                    HomeEventSection(
                        phase = uiState.eventPhase,
                        card = topEventCard,
                        onMoreNews = { navigator.select(MainTab.NEWS, isSignedIn = isLoggedIn) },
                        onRetry = { scope.launch { activeModel.retryEventNews() } },
                        onOpenDetail = { id -> navigator.open(AppRoute.TournamentDetail(id = id)) },
                    )

                    // 5. 排行榜
                    Spacer(modifier = Modifier.height(20.dp))
                    HomeRankingSection(
                        phase = uiState.leaderboardPhase,
                        topThree = uiState.leaderboardTopThree,
                        myRanking = uiState.myRanking,
                        isLoggedIn = isLoggedIn,
                        onOpenRanking = { navigator.open(AppRoute.Ranking) },
                        onRetry = { scope.launch { activeModel.retryLeaderboard() } },
                    )

                    // 6. 附近球馆（进入可视区域懒激活）
                    Spacer(modifier = Modifier.height(20.dp))
                    HomeNearbySection(
                        phase = uiState.nearbyPhase,
                        venues = uiState.nearbyVenues,
                        feedback = uiState.nearbyFeedback,
                        emptyAction = uiState.venueEmptyAction,
                        onOpenVenueList = { navigator.open(AppRoute.VenueList) },
                        onOpenVenueDetail = { venueId ->
                            navigator.open(
                                AppRoute.VenueDetail(
                                    id = venueId,
                                    coordinate = uiState.nearbyCoordinate,
                                ),
                            )
                        },
                        onOpenVenueSubmit = { navigator.open(AppRoute.VenueSubmit) },
                        onRetryOrPermission = {
                            if (uiState.nearbyLocationIssue == HomeLocationIssue.DENIED) {
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                    ),
                                )
                            } else {
                                scope.launch { activeModel.retryNearby() }
                            }
                        },
                        modifier = Modifier.onGloballyPositioned { coords ->
                            nearbyTopPx = coords.boundsInWindow().top
                            maybeActivateNearby()
                        },
                    )

                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    if (isStartMenuPresented) {
        HomeStartMatchSheet(
            onDismiss = { isStartMenuPresented = false },
            onScanQr = {
                isStartMenuPresented = false
                navigator.requestScan(isSignedIn = true)
            },
            onShowMyQr = {
                isStartMenuPresented = false
                isQRCodePresented = true
            },
            onSelectOpponent = {
                isStartMenuPresented = false
                navigator.open(AppRoute.OpponentSelector)
            },
            onManualCode = {
                isStartMenuPresented = false
                navigator.requestScan(isSignedIn = true, manual = true)
            },
        )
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
}

// MARK: - 开局卡

@Composable
private fun HomeOngoingMatchCard(
    card: HomeMatchCard,
    onOpenMatch: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val statusColor = if (card.isPending) AppTheme.warning else palette.success

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.card)
            .border(1.dp, AppTheme.primary.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onOpenMatch),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .height(20.dp)
                        .background(statusColor.copy(alpha = 0.12f), CircleShape)
                        .padding(horizontal = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .background(statusColor, CircleShape),
                    )
                    Text(
                        text = card.statusText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor,
                    )
                }

                Text(
                    text = card.metaText,
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                Text(
                    text = card.durationText,
                    style = TextStyle(
                        fontSize = 11.sp,
                        color = palette.textMuted,
                        fontFeatureSettings = "tnum",
                    ),
                )
            }

            if (card.players.size >= 2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HomeVersusPlayer(
                        player = card.players[0],
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${card.players[0].score} : ${card.players[1].score}",
                        style = TextStyle(
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.brandStrong,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                    )
                    HomeVersusPlayer(
                        player = card.players[1],
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        HomePrimaryActionButton(
            title = card.actionLabel,
            onClick = onOpenMatch,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun HomeVersusPlayer(
    player: HomeMatchPlayer,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AvatarView(
            avatar = player.avatar,
            userId = player.id,
            size = 52.dp,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = player.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (player.isMe) {
                HomeMeTag(palette = palette)
            }
        }
    }
}

@Composable
private fun HomeStartCard(
    onStartMatch: () -> Unit,
    onChallenge: () -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HomePrimaryActionButton(
                title = "发起对局",
                onClick = onStartMatch,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .width(88.dp)
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.subtle)
                    .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClick = onChallenge),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "约球",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.brandStrong,
                )
            }
        }
    }
}

@Composable
private fun HomeGuestCard(
    onOpenLogin: () -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "登录后开始记分",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )
            Text(
                text = "发起对局、约球，排位赛成绩自动计入排行榜",
                fontSize = 12.sp,
                color = palette.textSecondary,
            )
            Spacer(modifier = Modifier.height(2.dp))
            HomePrimaryActionButton(
                title = "登录 / 注册",
                onClick = onOpenLogin,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun HomePrimaryActionButton(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(AppTheme.primary)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppTheme.onPrimary,
        )
    }
}

// MARK: - 约球待办

@Composable
private fun HomeChallengeRow(
    card: HomeChallengeCard,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val bgColor = if (card.needsAction) palette.brandTint else palette.card
    val borderColor = if (card.needsAction) AppTheme.primary.copy(alpha = 0.4f) else palette.border

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = card.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (card.subText.isNotEmpty()) {
                Text(
                    text = card.subText,
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier = Modifier
                .height(28.dp)
                .background(AppTheme.primary, CircleShape)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = card.actionLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppTheme.onPrimary,
            )
        }
    }
}

// MARK: - 正在进行

@Composable
private fun HomeLiveSection(
    phase: HomeSectionPhase,
    cards: List<SpectatorMatchCard>,
    onOpenLobby: () -> Unit,
    onRetry: () -> Unit,
    onOpenCard: (SpectatorMatchCard) -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SectionHeader(
            title = "正在进行",
            moreTitle = "观赛大厅",
            onMoreClick = onOpenLobby,
        )

        when {
            phase is HomeSectionPhase.Failed -> {
                HomeSectionErrorCard(
                    feedback = phase.failure.feedback(resource = "正在进行的对局"),
                    onRetry = onRetry,
                )
            }
            cards.isNotEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.card)
                        .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp),
                ) {
                    cards.forEachIndexed { index, card ->
                        if (index > 0) {
                            HorizontalDivider(thickness = 1.dp, color = palette.border)
                        }
                        HomeLiveRow(
                            card = card,
                            onClick = { onOpenCard(card) },
                        )
                    }
                }
            }
            phase.isInitialLoading -> {
                HomeSkeletonBlock(height = 112.dp)
            }
            else -> {
                HomeInlineEmpty(text = "暂无公开对局")
            }
        }
    }
}

@Composable
private fun HomeLiveRow(
    card: SpectatorMatchCard,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = card.metaText,
                fontSize = 11.sp,
                color = palette.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val badgeBg = if (card.isLive) palette.success.copy(alpha = 0.12f) else palette.subtle
            val badgeFg = if (card.isLive) palette.success else palette.textMuted
            Row(
                modifier = Modifier
                    .height(20.dp)
                    .background(badgeBg, CircleShape)
                    .padding(horizontal = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (card.isLive) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .background(palette.success, CircleShape),
                    )
                }
                Text(
                    text = card.statusText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeFg,
                )
            }
        }

        card.players.forEach { player ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AvatarView(
                    avatar = player.avatar,
                    userId = player.id,
                    size = 26.dp,
                )
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = player.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (player.isMe) {
                        HomeMeTag(palette = palette)
                    }
                }
                Text(
                    text = player.score.toString(),
                    style = TextStyle(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
        }
    }
}

// MARK: - 赛事

@Composable
private fun HomeEventSection(
    phase: HomeSectionPhase,
    card: SaiXunCard?,
    onMoreNews: () -> Unit,
    onRetry: () -> Unit,
    onOpenDetail: (Long) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SectionHeader(
            title = "赛事",
            moreTitle = "全部赛讯",
            onMoreClick = onMoreNews,
        )

        when {
            phase is HomeSectionPhase.Failed -> {
                HomeSectionErrorCard(
                    feedback = phase.failure.feedback(resource = "赛事情报"),
                    onRetry = onRetry,
                )
            }
            card != null -> {
                HomeEventCard(
                    card = card,
                    onClick = { onOpenDetail(card.id) },
                )
            }
            phase.isInitialLoading -> {
                HomeSkeletonBlock(height = 190.dp)
            }
            else -> {
                HomeInlineEmpty(text = "暂时没有赛讯")
            }
        }
    }
}

@Composable
private fun HomeEventCard(
    card: SaiXunCard,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.card)
            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .background(Brush.linearGradient(colors = palette.heroColors)),
        ) {
            val remoteCover = card.coverImage as? SaiXunImageSource.Remote
            if (card.hasCover && remoteCover != null) {
                RemoteImage(
                    url = remoteCover.url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.28f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.8f),
                        ),
                    ),
            )

            // 左上状态胶囊
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .height(22.dp)
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (card.statusTone == SaiXunStatusTone.LIVE) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .background(palette.success, CircleShape),
                    )
                }
                Text(
                    text = card.statusLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }

            // 左下标题与元信息
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 11.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = card.title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (card.metaText.isNotEmpty()) {
                    Text(
                        text = card.metaText,
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        val highlight = card.highlight
        if (highlight != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                if (highlight.label.isNotEmpty()) {
                    Text(
                        text = highlight.label,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.brandStrong,
                        modifier = Modifier
                            .background(palette.brandTint, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = highlight.primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (highlight.secondary.isNotEmpty()) {
                    Text(
                        text = highlight.secondary,
                        fontSize = 11.sp,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// MARK: - 排行榜

@Composable
private fun HomeRankingSection(
    phase: HomeSectionPhase,
    topThree: List<LeaderboardItem>,
    myRanking: LeaderboardItem?,
    isLoggedIn: Boolean,
    onOpenRanking: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SectionHeader(
            title = "排行榜",
            caption = "中式八球",
            moreTitle = "完整榜单",
            onMoreClick = onOpenRanking,
        )

        when {
            phase is HomeSectionPhase.Failed -> {
                HomeSectionErrorCard(
                    feedback = phase.failure.feedback(resource = "排行榜"),
                    onRetry = onRetry,
                )
            }
            topThree.isNotEmpty() -> {
                HomeRankingCard(
                    topThree = topThree,
                    myRanking = myRanking,
                    isLoggedIn = isLoggedIn,
                    onOpenRanking = onOpenRanking,
                )
            }
            phase.isInitialLoading -> {
                HomeSkeletonBlock(height = 170.dp)
            }
            else -> {
                HomeInlineEmpty(text = "暂无排名，打一场排位赛即可上榜")
            }
        }
    }
}

@Composable
private fun HomeRankingCard(
    topThree: List<LeaderboardItem>,
    myRanking: LeaderboardItem?,
    isLoggedIn: Boolean,
    onOpenRanking: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.card)
            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        topThree.take(3).forEachIndexed { index, item ->
            if (index > 0) {
                HorizontalDivider(thickness = 1.dp, color = palette.border)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .background(
                            brush = AppTheme.rankMedalBackground(item.rank, palette),
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = item.rank.toString(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = AppTheme.rankMedalForeground(item.rank, palette),
                    )
                }

                MemberAvatarView(
                    avatar = item.avatar,
                    userId = item.userId,
                    vipLevel = item.vipLevel ?: 0,
                    rankLevel = item.rankLevel,
                    size = 34.dp,
                    reserveFrame = true,
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = item.nickname.ifEmpty { "球手" },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.rankName.isNotEmpty()) {
                        Text(
                            text = item.rankName,
                            fontSize = 11.sp,
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = item.rankScore.toString(),
                        style = TextStyle(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                    Text(
                        text = "分",
                        fontSize = 11.sp,
                        color = palette.textMuted,
                    )
                }
            }
        }

        if (isLoggedIn) {
            HorizontalDivider(thickness = 1.dp, color = palette.border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clickable(role = Role.Button, onClick = onOpenRanking),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .background(palette.brandTint, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "我",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.brandStrong,
                    )
                }
                Text(
                    text = HomeRules.myRankingText(myRanking),
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

// MARK: - 附近球馆

@Composable
private fun HomeNearbySection(
    phase: HomeSectionPhase,
    venues: List<VenueInfo>,
    feedback: LoadFailure.Feedback?,
    emptyAction: HomeVenueEmptyAction,
    onOpenVenueList: () -> Unit,
    onOpenVenueDetail: (Long) -> Unit,
    onOpenVenueSubmit: () -> Unit,
    onRetryOrPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SectionHeader(
            title = "附近球馆",
            moreTitle = "全部球馆",
            onMoreClick = onOpenVenueList,
        )

        when {
            feedback != null -> {
                HomeSectionErrorCard(
                    feedback = feedback,
                    onRetry = onRetryOrPermission,
                )
            }
            (phase == HomeSectionPhase.Loading || phase == HomeSectionPhase.Idle) && venues.isEmpty() -> {
                HomeSkeletonBlock(height = 96.dp)
            }
            venues.isNotEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.card)
                        .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp),
                ) {
                    venues.forEachIndexed { index, venue ->
                        if (index > 0) {
                            HorizontalDivider(thickness = 1.dp, color = palette.border)
                        }
                        HomeVenueRow(
                            venue = venue,
                            onClick = { onOpenVenueDetail(venue.id) },
                        )
                    }
                }
            }
            else -> {
                HomeVenueEmptyCard(
                    action = emptyAction,
                    onSubmit = onOpenVenueSubmit,
                )
            }
        }
    }
}

@Composable
private fun HomeVenueRow(
    venue: VenueInfo,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val address = when {
        venue.address.isNotEmpty() -> venue.address
        venue.city.isNotEmpty() -> venue.city
        else -> null
    }
    val tags = buildList {
        if (venue.tableCount > 0) add("${venue.tableCount}台")
        if (venue.priceRange.isNotEmpty()) add(venue.priceRange)
        if (venue.checkinCount > 0) add("${venue.checkinCount} 人次签到")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = venue.name.ifEmpty { "球馆" },
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (address != null) {
                Text(
                    text = address,
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (tags.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tags.forEach { tag ->
                        Text(
                            text = tag,
                            fontSize = 11.sp,
                            color = palette.textMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        val distance = venue.distance
        if (VenueDistance.isVisible(distance) && distance != null) {
            Text(
                text = HomeRules.venueDistance(distance),
                style = TextStyle(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.brandStrong,
                    fontFeatureSettings = "tnum",
                ),
            )
        }
    }
}

@Composable
private fun HomeVenueEmptyCard(
    action: HomeVenueEmptyAction,
    onSubmit: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.card)
            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(palette.subtle, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.LocationOn,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = "附近暂无球馆",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
        )
        Text(
            text = action.desc,
            fontSize = 12.sp,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .height(34.dp)
                .clip(CircleShape)
                .background(AppTheme.primary)
                .clickable(role = Role.Button, onClick = onSubmit)
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = action.text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppTheme.onPrimary,
            )
        }
    }
}

// MARK: - 发起对局菜单

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeStartMatchSheet(
    onDismiss: () -> Unit,
    onScanQr: () -> Unit,
    onShowMyQr: () -> Unit,
    onSelectOpponent: () -> Unit,
    onManualCode: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.card,
        contentColor = palette.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "发起对局",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                modifier = Modifier.padding(bottom = 4.dp),
            )

            HomeStartOptionRow(
                icon = Icons.Rounded.QrCodeScanner,
                title = "扫描对手二维码",
                subtitle = "扫一扫即可快速确认开局",
                onClick = onScanQr,
            )
            HomeStartOptionRow(
                icon = Icons.Rounded.QrCode2,
                title = "出示我的二维码",
                subtitle = "让对手扫码或输入 12 位匹配码",
                onClick = onShowMyQr,
            )
            HomeStartOptionRow(
                icon = Icons.Rounded.People,
                title = "选择好友或最近对手",
                subtitle = "从好友与历史对手中发起对局",
                onClick = onSelectOpponent,
            )
            HomeStartOptionRow(
                icon = Icons.Rounded.Pin,
                title = "输入匹配码",
                subtitle = "手动输入对手的 12 位匹配码",
                onClick = onManualCode,
            )

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun HomeStartOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = palette.subtle,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(palette.brandTint, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = palette.brandStrong,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

// MARK: - 状态块

@Composable
private fun HomePageFailureCard(
    feedback: LoadFailure.Feedback,
    onRetry: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.card)
            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            .padding(horizontal = 20.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            tint = palette.textMuted,
            modifier = Modifier.size(34.dp),
        )
        Text(
            text = feedback.title,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
        )
        Text(
            text = feedback.description,
            fontSize = 13.sp,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
        )
        if (feedback.retryable) {
            Spacer(modifier = Modifier.height(4.dp))
            AppPillButton(
                text = feedback.actionText.ifEmpty { "重新加载" },
                onClick = onRetry,
            )
        }
    }
}

@Composable
private fun HomeSectionErrorCard(
    feedback: LoadFailure.Feedback,
    onRetry: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.card)
            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = feedback.title,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
        )
        if (feedback.description.isNotEmpty()) {
            Text(
                text = feedback.description,
                fontSize = 12.sp,
                color = palette.textSecondary,
            )
        }
        if (feedback.retryable) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = feedback.actionText.ifEmpty { "重试" },
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.brandStrong,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(role = Role.Button, onClick = onRetry)
                    .padding(vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun HomeRetryBanner(
    text: String,
    onRetry: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.card)
            .border(1.dp, palette.border, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            color = palette.textSecondary,
            maxLines = 2,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "重试",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.brandStrong,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(role = Role.Button, onClick = onRetry)
                .padding(horizontal = 4.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun HomeInlineEmpty(text: String) {
    val palette = LocalAppPalette.current
    Text(
        text = text,
        fontSize = 12.sp,
        color = palette.textMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.subtle)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

@Composable
private fun HomeSkeletonBlock(height: Dp) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .alpha(0.6f)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.border),
    )
}

@Composable
private fun HomeMeTag(palette: AppPalette) {
    Box(
        modifier = Modifier
            .height(15.dp)
            .background(palette.brandTint, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "我",
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = palette.brandStrong,
        )
    }
}
