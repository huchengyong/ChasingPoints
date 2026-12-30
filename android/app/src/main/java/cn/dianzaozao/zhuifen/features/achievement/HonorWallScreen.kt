package cn.dianzaozao.zhuifen.features.achievement

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.domain.CdnAsset
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.season.SeasonRolloverAlertHost
import cn.dianzaozao.zhuifen.features.season.SeasonRolloverPresenter
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.RemoteImage
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.components.ToastOverlay
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlin.math.max
import kotlinx.coroutines.launch

/**
 * 荣誉墙页面，对应小程序 `subPages/achievement/index.vue` 与 iOS `HonorWallView.swift`。
 * 含 3 个分栏（生涯成就 / 当前赛季 / 历届荣誉；好友视角隐藏当前赛季）、称号选择面板及本人换季提醒弹窗。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HonorWallScreen(
    session: SessionStore,
    gameType: Int,
    userId: Long? = null,
    activity: ActivityStore,
    navigator: AppNavigator,
    onBack: () -> Unit,
    model: HonorWallModel? = null,
    modifier: Modifier = Modifier,
    toast: ToastCenter? = null,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val resolvedUserId = userId ?: 0L
    val resolvedModel = remember(model, session, gameType, resolvedUserId) {
        model ?: HonorWallModel(
            session = session,
            gameType = gameType,
            userId = resolvedUserId,
        )
    }
    val rolloverPresenter = remember(session) { SeasonRolloverPresenter(session) }
    val localToast = remember(scope) { ToastCenter(scope) }
    val activeToast = toast ?: localToast

    val identity by session.identity.collectAsState()
    val uiState by resolvedModel.state.collectAsState()
    var isTitleSelectorPresented by remember { mutableStateOf(false) }

    LaunchedEffect(resolvedModel, identity) {
        resolvedModel.loadIfNeeded()
        // 换季提醒只在本人荣誉墙弹出；关闭弹窗后才会标已读。
        if (!resolvedModel.skipAutoRolloverCheck && resolvedModel.hasLoaded && resolvedModel.isSelf) {
            rolloverPresenter.present(
                onRead = {
                    activity.decrementUnread()
                    activity.clearLatestSeasonRollover()
                },
            )
        }
    }

    val notice = uiState.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            activeToast.show(notice)
            resolvedModel.clearNotice()
        }
    }

    DisposableEffect(rolloverPresenter) {
        onDispose {
            rolloverPresenter.respond(confirmed = false)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize(),
        ) {
            HonorWallTopBar(onBack = onBack)

            val isInitialFailure = uiState.wall == null &&
                uiState.failure != null &&
                !uiState.isLoading &&
                identity != null

            when {
                identity == null -> {
                    StateMessageView(
                        icon = Icons.Rounded.Lock,
                        title = "登录后查看荣誉墙",
                        actionTitle = "去登录",
                        onAction = { navigator.openLogin() },
                    )
                }

                uiState.isInitialLoading -> {
                    HonorWallLoadingState()
                }

                isInitialFailure -> {
                    val error = uiState.loadError
                    StateMessageView(
                        icon = Icons.Rounded.WarningAmber,
                        title = error?.title ?: "荣誉墙暂时没加载出来",
                        detail = error?.description ?: "请稍后重试，已有荣誉不会受到影响",
                        actionTitle = if (error?.showRetry == true) "重新加载" else "返回",
                        onAction = {
                            if (error?.showRetry == true) {
                                scope.launch { resolvedModel.retry() }
                            } else {
                                onBack()
                            }
                        },
                    )
                }

                uiState.hasLoaded -> {
                    PullToRefreshBox(
                        isRefreshing = uiState.isRefreshing,
                        onRefresh = { scope.launch { resolvedModel.refresh() } },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        HonorWallContent(
                            uiState = uiState,
                            onOpenTitleSelector = {
                                isTitleSelectorPresented = true
                                scope.launch { resolvedModel.prepareTitleSelector() }
                            },
                            onSelectTab = { resolvedModel.switchTab(it) },
                            onSelectGameType = { gt ->
                                scope.launch { resolvedModel.selectGameType(gt) }
                            },
                            onSelectHistorySeason = { seasonId ->
                                scope.launch { resolvedModel.selectHistorySeason(seasonId) }
                            },
                            onLoadMoreHistory = {
                                scope.launch { resolvedModel.loadMoreHistory() }
                            },
                            onOpenAchievementDetail = { achievementId ->
                                navigator.open(AppRoute.AchievementDetail(achievementId = achievementId))
                            },
                        )
                    }
                }

                else -> {
                    HonorWallLoadingState()
                }
            }
        }

        SeasonRolloverAlertHost(presenter = rolloverPresenter)

        if (toast == null) {
            ToastOverlay(toastCenter = localToast)
        }
    }

    if (isTitleSelectorPresented) {
        TitleSelectorSheet(
            uiState = uiState,
            onDismiss = { isTitleSelectorPresented = false },
            onReloadTitles = { scope.launch { resolvedModel.loadTitles() } },
            onSelectTitle = { title ->
                scope.launch {
                    if (resolvedModel.selectTitle(title)) {
                        isTitleSelectorPresented = false
                    }
                }
            },
            onSelectNoTitle = {
                scope.launch {
                    if (resolvedModel.selectNoTitle()) {
                        isTitleSelectorPresented = false
                    }
                }
            },
        )
    }
}

@Composable
private fun HonorWallTopBar(onBack: () -> Unit) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.card)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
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
                text = "荣誉墙",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        HorizontalDivider(thickness = 1.dp, color = palette.border)
    }
}

@Composable
private fun HonorWallLoadingState() {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = AppTheme.primary)
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "正在整理荣誉墙",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
        )
    }
}

@Composable
private fun HonorWallContent(
    uiState: HonorWallUiState,
    onOpenTitleSelector: () -> Unit,
    onSelectTab: (HonorWallTab) -> Unit,
    onSelectGameType: (Int) -> Unit,
    onSelectHistorySeason: (Long) -> Unit,
    onLoadMoreHistory: () -> Unit,
    onOpenAchievementDetail: (Long) -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (uiState.isRefreshing) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    color = AppTheme.primary,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "正在更新",
                    fontSize = 12.sp,
                    color = palette.brandStrong,
                )
            }
        }

        HeroCard(
            uiState = uiState,
            onOpenTitleSelector = onOpenTitleSelector,
        )

        HonorWallTabs(
            tabs = uiState.tabs,
            activeTab = uiState.activeTab,
            onSelectTab = onSelectTab,
        )

        when (uiState.activeTab) {
            HonorWallTab.CAREER -> CareerPanel(
                uiState = uiState,
                onSelectGameType = onSelectGameType,
                onOpenAchievementDetail = onOpenAchievementDetail,
            )

            HonorWallTab.SEASON -> SeasonPanel(
                uiState = uiState,
                onSelectGameType = onSelectGameType,
            )

            HonorWallTab.HISTORY -> HistoryPanel(
                uiState = uiState,
                onSelectHistorySeason = onSelectHistorySeason,
                onLoadMoreHistory = onLoadMoreHistory,
            )
        }
    }
}

@Composable
private fun HeroCard(
    uiState: HonorWallUiState,
    onOpenTitleSelector: () -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AvatarView(
                    avatar = uiState.wall?.profile?.avatar.orEmpty(),
                    userId = uiState.wall?.profile?.userId ?: 0L,
                    size = 54.dp,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    if (uiState.profileKicker.isNotEmpty()) {
                        Text(
                            text = uiState.profileKicker,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.sp,
                            color = palette.brandStrong,
                        )
                    }
                    Text(
                        text = uiState.profileName,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (uiState.profileNote.isNotEmpty()) {
                        Text(
                            text = uiState.profileNote,
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                        )
                    }
                }
            }

            EquippedTitleRow(
                uiState = uiState,
                onClick = if (uiState.isSelf) onOpenTitleSelector else null,
            )

            Row(modifier = Modifier.fillMaxWidth()) {
                uiState.summaryItems.forEach { item ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .semantics(mergeDescendants = true) {},
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = item.value,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                        )
                        Text(
                            text = item.label,
                            fontSize = 10.sp,
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            RecentHonorsSection(uiState = uiState)
        }
    }
}

@Composable
private fun EquippedTitleRow(
    uiState: HonorWallUiState,
    onClick: (() -> Unit)?,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(12.dp)
    val baseModifier = Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(palette.subtle)
        .let { mod ->
            if (onClick != null) mod.clickable(role = Role.Button, onClick = onClick) else mod
        }
        .padding(10.dp)

    Row(
        modifier = baseModifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.brandTint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.WorkspacePremium,
                contentDescription = null,
                tint = palette.brandStrong,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "当前称号",
                fontSize = 11.sp,
                color = palette.textMuted,
            )
            Text(
                text = uiState.equippedTitleName,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (uiState.equippedTitleSource.isNotEmpty()) {
                Text(
                    text = uiState.equippedTitleSource,
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (uiState.isSelf) {
            Text(
                text = uiState.activeTitleActionText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.brandStrong,
            )
        }
    }
}

@Composable
private fun RecentHonorsSection(uiState: HonorWallUiState) {
    val palette = LocalAppPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "最近荣誉",
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
        )
        if (uiState.recentHonors.isEmpty()) {
            Text(
                text = if (uiState.isSelf) {
                    "完成第一项成就后，最近荣誉会出现在这里"
                } else {
                    "TA 暂无最近荣誉"
                },
                fontSize = 12.sp,
                color = palette.textSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                uiState.recentHonors.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(palette.subtle),
                            contentAlignment = Alignment.Center,
                        ) {
                            RemoteImage(
                                url = CdnAsset.urlFor(item.icon),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                                placeholder = {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        HonorIcon(sourceType = item.sourceType)
                                    }
                                },
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = item.name,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = item.sourceLabel,
                                    fontSize = 10.sp,
                                    color = palette.brandStrong,
                                )
                            }
                            Text(
                                text = item.detailText,
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                            )
                            if (item.earnedAt.isNotEmpty()) {
                                Text(
                                    text = item.earnedAt,
                                    fontSize = 10.sp,
                                    color = palette.textMuted,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HonorWallTabs(
    tabs: List<HonorWallTab>,
    activeTab: HonorWallTab,
    onSelectTab: (HonorWallTab) -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        tabs.forEach { tab ->
            val isActive = tab == activeTab
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .semantics { selected = isActive }
                    .clip(CircleShape)
                    .clickable(role = Role.Tab) { onSelectTab(tab) },
                shape = CircleShape,
                color = if (isActive) AppTheme.primary else palette.card,
                border = if (isActive) null else BorderStroke(1.dp, palette.border),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = tab.label,
                        fontSize = 13.sp,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isActive) AppTheme.onPrimary else palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// 生涯成就

@Composable
private fun CareerPanel(
    uiState: HonorWallUiState,
    onSelectGameType: (Int) -> Unit,
    onOpenAchievementDetail: (Long) -> Unit,
) {
    val summary = uiState.wall?.summary
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HonorWallSectionHeading(
            title = "生涯成就",
            description = "永久累计，不随赛季清零",
        )

        if (uiState.isSelf && !uiState.upcomingSection.hidden) {
            UpcomingCard(
                uiState = uiState,
                onOpenAchievementDetail = onOpenAchievementDetail,
            )
        }

        HonorWallSectionHeading(
            title = "通用成就",
            description = "跨球种累计",
            count = "${summary?.universalUnlocked ?: 0}/${summary?.universalTotal ?: 0}",
        )
        if (uiState.universalGroups.isEmpty()) {
            HonorWallEmptyCard(
                title = if (uiState.isSelf) "暂无通用成就" else "TA 暂无通用成就",
                detail = if (uiState.isSelf) "完成有效比赛后，通用进度会自动更新" else null,
            )
        } else {
            uiState.universalGroups.forEach { group ->
                AchievementGroupCard(
                    group = group,
                    isSelf = uiState.isSelf,
                    onOpenAchievementDetail = onOpenAchievementDetail,
                )
            }
        }

        HonorWallSectionHeading(
            title = "球种绝技",
            description = "只计算当前球种",
            count = "${summary?.specialtyUnlocked ?: 0}/${summary?.specialtyTotal ?: 0}",
        )
        GameTypeChips(
            currentGameType = uiState.currentGameType,
            onSelectGameType = onSelectGameType,
        )
        if (uiState.specialtyAchievements.isEmpty()) {
            HonorWallEmptyCard(
                title = if (uiState.isSelf) {
                    "暂无${uiState.currentGameTypeLabel}绝技"
                } else {
                    "TA 暂未解锁${uiState.currentGameTypeLabel}绝技"
                },
                detail = if (uiState.isSelf) "完成该球种的特殊战绩后会在这里点亮" else null,
            )
        } else {
            AppCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    uiState.specialtyAchievements.forEach { item ->
                        AchievementRow(
                            item = item,
                            showUnlockedTag = true,
                            interactive = uiState.isSelf,
                            showsChevron = uiState.isSelf,
                            onClick = { onOpenAchievementDetail(item.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpcomingCard(
    uiState: HonorWallUiState,
    onOpenAchievementDetail: (Long) -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CompactHeading(
                title = "即将达成",
                hint = "通用 + ${uiState.currentGameTypeLabel}",
            )
            if (uiState.upcomingSection.items.isEmpty()) {
                Text(
                    text = uiState.upcomingEmptyText,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    uiState.upcomingSection.items.forEach { item ->
                        UpcomingRow(
                            item = item,
                            interactive = uiState.isSelf && item.achievement.id > 0L,
                            onClick = { onOpenAchievementDetail(item.achievement.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpcomingRow(
    item: HonorWallUpcomingItem,
    interactive: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val achievement = item.achievement
    val rowModifier = Modifier
        .fillMaxWidth()
        .let { if (interactive) it.clickable(role = Role.Button, onClick = onClick) else it }

    Row(
        modifier = rowModifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        AchievementIcon(item = achievement)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = achievement.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${item.progressPercent}%",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.brandStrong,
                )
            }
            HonorWallProgressTrack(percent = item.progressPercent)
            Text(
                text = "${item.progressText} · ${item.remainingText}",
                fontSize = 10.sp,
                color = palette.textMuted,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = palette.textMuted,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun AchievementGroupCard(
    group: AchievementGroup,
    isSelf: Boolean,
    onOpenAchievementDetail: (Long) -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = AchievementPageRules.categoryIcon(group.key),
                    contentDescription = null,
                    tint = palette.brandStrong,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = group.label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${group.items.size} 项",
                    fontSize = 11.sp,
                    color = palette.textMuted,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                group.items.forEach { item ->
                    AchievementRow(
                        item = item,
                        showUnlockedTag = true,
                        interactive = isSelf,
                        showsChevron = isSelf,
                        onClick = { onOpenAchievementDetail(item.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AchievementRow(
    item: AchievementDef,
    showUnlockedTag: Boolean,
    interactive: Boolean,
    showsChevron: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val clickable = interactive && item.id > 0L
    val rowModifier = Modifier
        .fillMaxWidth()
        .let { if (clickable) it.clickable(role = Role.Button, onClick = onClick) else it }

    Row(
        modifier = rowModifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        AchievementIcon(item = item)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (showUnlockedTag && item.unlocked) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(palette.brandTint)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = "已解锁",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.brandStrong,
                        )
                    }
                }
            }
            if (item.description.isNotEmpty()) {
                Text(
                    text = item.description,
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            HonorWallProgressTrack(
                percent = AchievementPageRules.detailProgressPercent(
                    progress = item.progress,
                    threshold = item.threshold,
                    unlocked = item.unlocked,
                ),
            )
            val progressText = careerProgressText(item)
            if (progressText.isNotEmpty()) {
                Text(
                    text = progressText,
                    fontSize = 10.sp,
                    color = palette.textMuted,
                )
            }
        }
        if (showsChevron) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

private fun careerProgressText(item: AchievementDef): String {
    if (item.unlocked) {
        return item.unlockedAt.orEmpty()
    }
    return "${max(0, item.progress)}/${max(0, item.threshold)}"
}

@Composable
private fun GameTypeChips(
    currentGameType: Int,
    onSelectGameType: (Int) -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        GameTypeCatalog.ordered.forEach { option ->
            val isActive = currentGameType == option.value
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
                    .semantics { selected = isActive }
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { onSelectGameType(option.value) },
                shape = CircleShape,
                color = if (isActive) AppTheme.primary else palette.card,
                border = if (isActive) null else BorderStroke(1.dp, palette.border),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 4.dp),
                ) {
                    Text(
                        text = option.label,
                        fontSize = 12.sp,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isActive) AppTheme.onPrimary else palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// 当前赛季

@Composable
private fun SeasonPanel(
    uiState: HonorWallUiState,
    onSelectGameType: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HonorWallSectionHeading(
            title = "当前赛季",
            description = "每个赛季、每个球种独立累计",
        )
        GameTypeChips(
            currentGameType = uiState.currentGameType,
            onSelectGameType = onSelectGameType,
        )

        if (uiState.currentSeasonState.mode != HonorWallSeasonMode.ACTIVE) {
            IntermissionCard(seasonState = uiState.currentSeasonState)
        } else {
            SeasonBanner(uiState = uiState)
            ChallengeCard(challenges = uiState.currentChallenges)
        }
    }
}

@Composable
private fun IntermissionCard(seasonState: HonorWallSeasonState) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(18.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CalendarMonth,
                contentDescription = null,
                tint = palette.brandStrong,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = seasonState.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = seasonState.description,
                fontSize = 12.sp,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SeasonBanner(uiState: HonorWallUiState) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = "进行中的赛季",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp,
                color = palette.brandStrong,
            )
            Text(
                text = "${uiState.currentSeasonName} · ${uiState.currentGameTypeLabel}",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )
            Text(
                text = uiState.seasonDateText,
                fontSize = 11.sp,
                color = palette.textSecondary,
            )
        }
    }
}

@Composable
private fun ChallengeCard(challenges: List<HonorWallChallengeItem>) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CompactHeading(title = "本赛季挑战")
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                challenges.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        ChallengeIcon(item = item)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = item.name,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = item.progressText,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (item.completed) palette.success else palette.textSecondary,
                                )
                            }
                            Text(
                                text = item.description,
                                fontSize = 11.sp,
                                color = palette.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            HonorWallProgressTrack(percent = item.progressPercent)
                            Text(
                                text = item.remainingText,
                                fontSize = 10.sp,
                                color = palette.textMuted,
                            )
                        }
                    }
                }
            }
        }
    }
}

// 历届荣誉

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryPanel(
    uiState: HonorWallUiState,
    onSelectHistorySeason: (Long) -> Unit,
    onLoadMoreHistory: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HonorWallSectionHeading(
            title = "历届荣誉",
            description = "赛季排名与赛事名次永久保留",
            count = "${uiState.historyTotalText} 项",
        )

        if (uiState.isSelf && uiState.historySeasonOptions.isNotEmpty()) {
            ArchiveCard(
                uiState = uiState,
                onSelectHistorySeason = onSelectHistorySeason,
            )
        }

        if (uiState.historyHonors.isEmpty()) {
            HonorWallEmptyCard(
                title = if (uiState.isSelf) "暂无历届荣誉" else "TA 暂无历届荣誉",
                detail = null,
            )
        } else {
            HistoryCard(
                uiState = uiState,
                onLoadMoreHistory = onLoadMoreHistory,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArchiveCard(
    uiState: HonorWallUiState,
    onSelectHistorySeason: (Long) -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CompactHeading(title = "往届挑战记录", hint = "只读快照")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                uiState.historySeasonOptions.forEach { season ->
                    val isActive = uiState.selectedHistorySeasonId == season.id
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(CircleShape)
                            .background(if (isActive) AppTheme.primary else palette.subtle)
                            .semantics { selected = isActive }
                            .clickable(role = Role.Button) { onSelectHistorySeason(season.id) }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = season.label,
                            fontSize = 12.sp,
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isActive) AppTheme.onPrimary else palette.textSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }

            val challengeSeason = uiState.wall?.history?.challengeSeason
            if (challengeSeason != null) {
                Column(
                    modifier = Modifier.padding(top = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${challengeSeason.seasonName} · ${uiState.currentGameTypeLabel}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                    if (uiState.archivedChallenges.isEmpty()) {
                        Text(
                            text = "该赛季没有可回看的挑战记录",
                            fontSize = 11.sp,
                            color = palette.textSecondary,
                        )
                    } else {
                        uiState.archivedChallenges.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                ChallengeIcon(item = item, size = 30.dp)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = item.name,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.textPrimary,
                                    )
                                    Text(
                                        text = item.description,
                                        fontSize = 11.sp,
                                        color = palette.textSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = if (item.completed) {
                                        "已完成 · ${item.progress}/${item.threshold}"
                                    } else {
                                        "${item.progress}/${item.threshold}"
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (item.completed) palette.success else palette.textSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryCard(
    uiState: HonorWallUiState,
    onLoadMoreHistory: () -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                uiState.historyHonors.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(palette.subtle),
                            contentAlignment = Alignment.Center,
                        ) {
                            HonorIcon(sourceType = item.sourceType)
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = item.name,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val description = historyDescription(item)
                            if (description.isNotEmpty()) {
                                Text(
                                    text = description,
                                    fontSize = 11.sp,
                                    color = palette.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (item.earnedAt.isNotEmpty()) {
                                Text(
                                    text = item.earnedAt,
                                    fontSize = 10.sp,
                                    color = palette.textMuted,
                                )
                            }
                        }
                        Text(
                            text = if (item.sourceType == "season") "赛季" else "赛事",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.brandStrong,
                        )
                    }
                }
            }

            if (uiState.hasMoreHistory) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(
                            enabled = !uiState.isHistoryLoading,
                            role = Role.Button,
                            onClick = onLoadMoreHistory,
                        )
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (uiState.isHistoryLoading) {
                        CircularProgressIndicator(
                            color = palette.brandStrong,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = if (uiState.isHistoryLoading) "加载中" else "加载更多荣誉",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.brandStrong,
                    )
                }
            }
        }
    }
}

private fun historyDescription(item: HonorItem): String {
    if (!item.description.isNullOrEmpty()) return item.description
    if (!item.sourceRefName.isNullOrEmpty()) return item.sourceRefName
    return ""
}

// 通用组件

@Composable
private fun HonorWallSectionHeading(
    title: String,
    description: String,
    count: String? = null,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )
            Text(
                text = description,
                fontSize = 11.sp,
                color = palette.textSecondary,
            )
        }
        if (count != null) {
            Text(
                text = count,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textMuted,
            )
        }
    }
}

@Composable
private fun CompactHeading(
    title: String,
    hint: String? = null,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
            modifier = Modifier.weight(1f),
        )
        if (!hint.isNullOrEmpty()) {
            Text(
                text = hint,
                fontSize = 11.sp,
                color = palette.textMuted,
            )
        }
    }
}

@Composable
private fun HonorWallEmptyCard(
    title: String,
    detail: String?,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                textAlign = TextAlign.Center,
            )
            if (!detail.isNullOrEmpty()) {
                Text(
                    text = detail,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun HonorIcon(sourceType: String) {
    Icon(
        imageVector = AchievementPageRules.honorIcon(sourceType),
        contentDescription = null,
        tint = LocalAppPalette.current.brandStrong,
        modifier = Modifier.size(22.dp),
    )
}

@Composable
private fun AchievementIcon(item: AchievementDef) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .size(38.dp)
            .alpha(if (item.unlocked) 1f else 0.65f)
            .clip(RoundedCornerShape(9.dp))
            .background(palette.subtle),
        contentAlignment = Alignment.Center,
    ) {
        RemoteImage(
            url = CdnAsset.urlFor(item.icon),
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
            placeholder = {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AchievementPageRules.categoryIcon(item.category),
                        contentDescription = null,
                        tint = if (item.unlocked) palette.brandStrong else palette.textMuted,
                        modifier = Modifier.size(22.dp),
                    )
                }
            },
        )
    }
}

@Composable
private fun ChallengeIcon(
    item: HonorWallChallengeItem,
    size: Dp = 36.dp,
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(9.dp))
            .background(palette.subtle),
        contentAlignment = Alignment.Center,
    ) {
        RemoteImage(
            url = CdnAsset.urlFor(item.iconPath),
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
            placeholder = {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AchievementPageRules.challengeIcon(item.key),
                        contentDescription = null,
                        tint = palette.brandStrong,
                        modifier = Modifier.size(20.dp),
                    )
                }
            },
        )
    }
}

@Composable
private fun HonorWallProgressTrack(percent: Int) {
    val palette = LocalAppPalette.current
    val fraction = percent.coerceIn(0, 100) / 100f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape)
            .background(palette.border),
    ) {
        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(AppTheme.primary),
            )
        }
    }
}

// 称号选择面板

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TitleSelectorSheet(
    uiState: HonorWallUiState,
    onDismiss: () -> Unit,
    onReloadTitles: () -> Unit,
    onSelectTitle: (TitleInfo) -> Unit,
    onSelectNoTitle: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.page,
        contentColor = palette.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "选择佩戴称号",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "关闭",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.brandStrong,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }

            Text(
                text = "选择后立即生效，仅改变对外展示",
                fontSize = 12.sp,
                color = palette.textSecondary,
            )

            when {
                uiState.isTitleListLoading -> {
                    TitleSelectorState(
                        title = "正在加载已获称号",
                        detail = null,
                        showsSpinner = true,
                    )
                }

                uiState.isTitleListFailed -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TitleSelectorState(
                            title = "称号列表暂时没加载出来",
                            detail = "当前佩戴状态不会改变，可以重新加载后再选择",
                            showsSpinner = false,
                        )
                        AppPillButton(
                            text = "重新加载称号",
                            onClick = onReloadTitles,
                        )
                    }
                }

                uiState.isTitleListLoaded && uiState.titleList.isEmpty() -> {
                    TitleSelectorState(
                        title = "暂无可佩戴称号",
                        detail = "解锁生涯成就或获得赛季、赛事荣誉后，称号会出现在这里",
                        showsSpinner = false,
                    )
                    NoneTitleOption(
                        detail = null,
                        selected = uiState.currentTitleId == 0L,
                        enabled = !uiState.isTitleSubmitting,
                        onClick = onSelectNoTitle,
                    )
                }

                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        uiState.titleOptions.forEach { title ->
                            TitleOptionRow(
                                title = title,
                                enabled = !uiState.isTitleSubmitting,
                                onClick = { onSelectTitle(title) },
                            )
                        }
                        NoneTitleOption(
                            detail = "隐藏对外展示，已获称号仍永久保留",
                            selected = uiState.currentTitleId == 0L,
                            enabled = !uiState.isTitleSubmitting,
                            onClick = onSelectNoTitle,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TitleSelectorState(
    title: String,
    detail: String?,
    showsSpinner: Boolean,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showsSpinner) {
            CircularProgressIndicator(color = AppTheme.primary)
        }
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            textAlign = TextAlign.Center,
        )
        if (!detail.isNullOrEmpty()) {
            Text(
                text = detail,
                fontSize = 12.sp,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun TitleOptionRow(
    title: TitleInfo,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (title.equipped) palette.brandTint else palette.card)
            .border(
                width = 1.dp,
                color = if (title.equipped) AppTheme.primary.copy(alpha = 0.5f) else palette.border,
                shape = shape,
            )
            .semantics { selected = title.equipped }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.brandTint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.WorkspacePremium,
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
                text = title.titleName,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = AchievementPageRules.titleSourceDescription(title),
                fontSize = 11.sp,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (title.equipped) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "已佩戴",
                tint = palette.brandStrong,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun NoneTitleOption(
    detail: String?,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) palette.brandTint else palette.card)
            .border(
                width = 1.dp,
                color = if (selected) AppTheme.primary.copy(alpha = 0.5f) else palette.border,
                shape = shape,
            )
            .semantics { this.selected = selected }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.subtle),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "—",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textMuted,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "不佩戴称号",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            if (!detail.isNullOrEmpty()) {
                Text(
                    text = detail,
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "当前选择",
                tint = palette.brandStrong,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
