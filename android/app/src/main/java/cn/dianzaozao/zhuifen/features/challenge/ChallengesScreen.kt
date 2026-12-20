package cn.dianzaozao.zhuifen.features.challenge

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.app.ChallengeInfo
import cn.dianzaozao.zhuifen.app.ChallengeTab
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.MemberAvatarView
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 约球列表，对应小程序 `subPages/social/challenges.vue` 与 iOS `ChallengesView.swift`。
 */
@Composable
fun ChallengesScreen(
    session: SessionStore,
    activity: ActivityStore,
    initialTab: ChallengeTab,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: ChallengesModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, activity, initialTab, model) {
        model ?: ChallengesModel(
            session = session,
            activity = activity,
            initialTab = initialTab,
        )
    }
    val identity by session.identity.collectAsState()
    val uiState by activeModel.state.collectAsState()

    LaunchedEffect(activeModel) {
        activeModel.onAppear()
    }

    var previousIdentity by remember(activeModel) { mutableStateOf(identity) }
    LaunchedEffect(activeModel, identity) {
        if (identity != previousIdentity) {
            previousIdentity = identity
            activeModel.onAppear()
        }
    }

    LaunchedEffect(uiState.feedback) {
        val message = uiState.feedback ?: return@LaunchedEffect
        toast.show(message)
        activeModel.clearFeedback()
    }

    LaunchedEffect(uiState.navigation) {
        val nav = uiState.navigation ?: return@LaunchedEffect
        activeModel.clearNavigation()
        when (nav) {
            is ChallengesModel.Navigation.Waiting -> {
                navigator.open(AppRoute.ChallengeWaiting(challengeId = nav.challengeId))
            }
            is ChallengesModel.Navigation.Match -> {
                navigator.open(AppRoute.LiveMatch(matchId = nav.matchId))
            }
            is ChallengesModel.Navigation.Compose -> {
                navigator.open(AppRoute.ChallengeCompose(target = nav.target))
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        ChallengeTopBar(title = "约球", onBack = onBack)

        Box(modifier = Modifier.weight(1f)) {
            if (identity == null) {
                StateMessageView(
                    icon = Icons.Rounded.Lock,
                    title = "登录后查看约球",
                    actionTitle = "去登录",
                    onAction = { navigator.openLogin() },
                )
            } else {
                val myUserId = identity?.userId ?: 0L
                val currentItems = uiState.itemsFor(myUserId)
                val currentPhase = uiState.phaseFor(myUserId)
                val receivedCount = uiState.receivedCountFor(myUserId)

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (uiState.tab != ChallengeTab.HISTORY) {
                        item(key = "tip") {
                            ChallengeRuleTip()
                        }
                    }

                    item(key = "tab-bar") {
                        ChallengeSegmentedTabBar(
                            selectedTab = uiState.tab,
                            receivedCount = receivedCount,
                            onSelectTab = { targetTab ->
                                scope.launch { activeModel.switchTab(targetTab) }
                            },
                        )
                    }

                    val refreshError = uiState.refreshError
                    if (!refreshError.isNullOrEmpty()) {
                        item(key = "refresh-banner") {
                            ChallengeRefreshBanner(
                                message = refreshError,
                                onRetry = { scope.launch { activeModel.retry() } },
                            )
                        }
                    }

                    when (currentPhase) {
                        ChallengesModel.Phase.Loading -> {
                            item(key = "loading") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 90.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(color = AppTheme.primary)
                                    Text(
                                        text = "加载中…",
                                        fontSize = 13.sp,
                                        color = palette.textMuted,
                                    )
                                }
                            }
                        }

                        is ChallengesModel.Phase.Failed -> {
                            item(key = "failed") {
                                val resource = if (uiState.tab == ChallengeTab.HISTORY) "约球记录" else "约球"
                                val feedback = currentPhase.failure.feedback(resource = resource)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 90.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = feedback.title,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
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
                                            text = "重试",
                                            onClick = { scope.launch { activeModel.retry() } },
                                        )
                                    }
                                }
                            }
                        }

                        ChallengesModel.Phase.Empty -> {
                            item(key = "empty") {
                                ChallengeEmptyStateView(
                                    emptyText = uiState.emptyText,
                                    showComposeAction = uiState.tab != ChallengeTab.HISTORY,
                                    onCompose = { navigator.open(AppRoute.ChallengeCompose(target = null)) },
                                )
                            }
                        }

                        ChallengesModel.Phase.Loaded -> {
                            items(
                                items = currentItems,
                                key = { item -> "challenge-${uiState.tab.name}-${item.id}" },
                            ) { item ->
                                ChallengeListCard(
                                    model = activeModel,
                                    uiState = uiState,
                                    item = item,
                                    myUserId = myUserId,
                                    onAccept = { scope.launch { activeModel.accept(item) } },
                                    onReject = { scope.launch { activeModel.reject(item) } },
                                    onCancel = { activeModel.setPrompt(ChallengesModel.Prompt.Cancel(item)) },
                                    onAbandon = { activeModel.setPrompt(ChallengesModel.Prompt.Abandon(item)) },
                                    onOpenWaiting = { activeModel.openWaiting(item) },
                                    onOpenMatch = { activeModel.openMatch(item) },
                                    onOpenDetail = { activeModel.openDetail(item) },
                                    onRematch = { activeModel.rematch(item) },
                                )
                            }

                            if (uiState.tab == ChallengeTab.HISTORY) {
                                item(key = "history-footer") {
                                    ChallengeHistoryFooter(
                                        isLoadingMore = uiState.isLoadingMoreHistory,
                                        loadMoreError = uiState.historyLoadMoreError,
                                        hasMore = uiState.hasMoreHistory,
                                        onLoadMore = { scope.launch { activeModel.loadMoreHistory() } },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val activePrompt = uiState.prompt
    if (activePrompt != null) {
        ChallengesPromptDialog(
            prompt = activePrompt,
            onDismiss = { activeModel.setPrompt(null) },
            onConfirmCancel = { item ->
                activeModel.setPrompt(null)
                scope.launch { activeModel.cancel(item) }
            },
            onConfirmAbandon = { item ->
                activeModel.setPrompt(null)
                scope.launch { activeModel.abandon(item) }
            },
            onConfirmCloseOwn = { item ->
                activeModel.setPrompt(null)
                scope.launch { activeModel.accept(item, confirmCloseOwn = true) }
            },
            onSwitchToSent = {
                activeModel.setPrompt(null)
                scope.launch { activeModel.switchTab(ChallengeTab.SENT) }
            },
            onOpenVitalityCenter = {
                activeModel.setPrompt(null)
                navigator.open(AppRoute.VitalityCenter)
            },
        )
    }
}

@Composable
private fun ChallengeRuleTip() {
    val palette = LocalAppPalette.current
    val tipBg = if (palette.isDark) Color(0xFFE0AE12).copy(alpha = 0.08f) else Color(0xFFFCF8EA)
    val tipBorder = if (palette.isDark) Color(0xFFF0C542).copy(alpha = 0.16f) else Color(0xFFE0AE12).copy(alpha = 0.24f)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = tipBg,
        border = BorderStroke(1.dp, tipBorder),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = palette.brandStrong,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(16.dp),
            )
            Text(
                text = "双方各点一次「进入对局」即正式开局，未达成的约球不产生比赛。",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = palette.textSecondary,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ChallengeSegmentedTabBar(
    selectedTab: ChallengeTab,
    receivedCount: Int,
    onSelectTab: (ChallengeTab) -> Unit,
) {
    val palette = LocalAppPalette.current
    val trackBg = if (palette.isDark) Color(0xFF1A150B) else Color(0xFFEFEAE0)
    val trackBorder = if (palette.isDark) Color(0xFFFFF7E1).copy(alpha = 0.06f) else Color(0xFFE9E2CF).copy(alpha = 0.72f)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = trackBg,
        border = BorderStroke(1.dp, trackBorder),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ChallengeSegmentTab(
                title = "收到",
                tab = ChallengeTab.RECEIVED,
                isActive = selectedTab == ChallengeTab.RECEIVED,
                badgeCount = receivedCount,
                onClick = { onSelectTab(ChallengeTab.RECEIVED) },
                modifier = Modifier.weight(1f),
            )
            ChallengeSegmentTab(
                title = "进行中",
                tab = ChallengeTab.SENT,
                isActive = selectedTab == ChallengeTab.SENT,
                badgeCount = 0,
                onClick = { onSelectTab(ChallengeTab.SENT) },
                modifier = Modifier.weight(1f),
            )
            ChallengeSegmentTab(
                title = "约球记录",
                tab = ChallengeTab.HISTORY,
                isActive = selectedTab == ChallengeTab.HISTORY,
                badgeCount = 0,
                onClick = { onSelectTab(ChallengeTab.HISTORY) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ChallengeSegmentTab(
    title: String,
    tab: ChallengeTab,
    isActive: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val activeBg = if (palette.isDark) Color(0xFF2B2314) else Color.White
    val activeBorder = if (palette.isDark) Color(0xFFF0C542).copy(alpha = 0.22f) else Color(0xFFE9E2CF).copy(alpha = 0.85f)
    val activeText = if (palette.isDark) palette.brandStrong else palette.textPrimary
    val badgeLabel = if (badgeCount > 99) "99+" else badgeCount.toString()
    val accessibilityText = if (tab == ChallengeTab.RECEIVED && badgeCount > 0) {
        "收到，${badgeLabel}条待回应"
    } else {
        title
    }
    val shape = RoundedCornerShape(9.dp)

    Surface(
        modifier = modifier
            .height(34.dp)
            .clip(shape)
            .semantics {
                selected = isActive
                contentDescription = accessibilityText
            }
            .clickable(role = Role.Tab, onClick = onClick),
        shape = shape,
        color = if (isActive) activeBg else Color.Transparent,
        border = if (isActive) BorderStroke(1.dp, activeBorder) else null,
        shadowElevation = if (isActive) 1.dp else 0.dp,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        ) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isActive) activeText else palette.textMuted,
                maxLines = 1,
            )
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                        .clip(CircleShape)
                        .background(AppTheme.danger)
                        .padding(horizontal = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = badgeLabel,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        lineHeight = 12.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChallengeEmptyStateView(
    emptyText: String,
    showComposeAction: Boolean,
    onCompose: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val slotBorder = if (palette.isDark) Color(0xFFF0C542).copy(alpha = 0.22f) else Color(0xFFE0AE12).copy(alpha = 0.24f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.clearAndSetSemantics {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(palette.brandTint)
                    .border(1.dp, slotBorder, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "我",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.brandStrong,
                )
            }

            Text(
                text = "VS",
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp,
                color = palette.brandStrong,
            )

            Box(
                modifier = Modifier
                    .size(52.dp)
                    .alpha(0.7f),
                contentAlignment = Alignment.Center,
            ) {
                val strokeColor = palette.textMuted
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 1.5.dp.toPx()
                    drawCircle(
                        color = strokeColor,
                        radius = (size.minDimension - strokeWidth) / 2f,
                        style = Stroke(
                            width = strokeWidth,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f), 0f),
                        ),
                    )
                }
                Text(
                    text = "?",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textMuted,
                )
            }
        }

        Text(
            text = emptyText,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            modifier = Modifier.padding(top = 20.dp),
        )

        if (showComposeAction) {
            Spacer(modifier = Modifier.height(20.dp))
            AppPillButton(text = "发起约球", onClick = onCompose)
        }
    }
}

@Composable
private fun ChallengeListCard(
    model: ChallengesModel,
    uiState: ChallengesModel.UiState,
    item: ChallengeInfo,
    myUserId: Long,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onCancel: () -> Unit,
    onAbandon: () -> Unit,
    onOpenWaiting: () -> Unit,
    onOpenMatch: () -> Unit,
    onOpenDetail: () -> Unit,
    onRematch: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val opponent = model.opponent(item)
    val opponentVipLevel = if (opponent.direction == ChallengeListItemView.Direction.SENT) {
        item.toVipLevel ?: 0
    } else {
        item.fromVipLevel ?: 0
    }
    val scheduleText = ChallengeRules.schedule(
        challenge = item,
        serverTime = uiState.serverTime,
        zoneId = model.currentZoneId(),
    )
    val canOpenDetail = item.status == 1 || item.status == 6

    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (canOpenDetail) Modifier.clickable(onClick = onOpenDetail) else Modifier),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MemberAvatarView(
                    avatar = opponent.avatar,
                    userId = opponent.opponentId,
                    vipLevel = opponentVipLevel,
                    size = 44.dp,
                    reserveFrame = true,
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = ChallengeRules.displayName(opponent.nickname),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${GameTypeCatalog.label(item.gameType)} · ${ChallengeRules.matchModeLabel(item.matchMode)}",
                        fontSize = 12.sp,
                        color = palette.textMuted,
                        maxLines = 1,
                    )
                    if (scheduleText.isNotEmpty()) {
                        Text(
                            text = scheduleText,
                            fontSize = 12.sp,
                            color = palette.textMuted,
                            maxLines = 1,
                        )
                    }
                }

                ChallengeStatusPill(
                    label = model.statusLabel(item),
                    status = item.status,
                )
            }

            if (item.message.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.subtle)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "\"${item.message}\"",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = palette.textSecondary,
                    )
                }
            }

            ChallengeCardActions(
                tab = uiState.tab,
                item = item,
                myUserId = myUserId,
                isOpponentWaiting = model.isOpponentWaiting(item),
                isActing = uiState.isActing,
                onAccept = onAccept,
                onReject = onReject,
                onCancel = onCancel,
                onAbandon = onAbandon,
                onOpenWaiting = onOpenWaiting,
                onOpenMatch = onOpenMatch,
                onRematch = onRematch,
            )
        }
    }
}

@Composable
private fun ChallengeStatusPill(
    label: String,
    status: Int,
) {
    if (label.isEmpty()) return
    val palette = LocalAppPalette.current
    val fgColor = challengeStatusForeground(status, palette)
    val bgColor = challengeStatusBackground(status, palette)

    Box(
        modifier = Modifier
            .height(24.dp)
            .clip(CircleShape)
            .background(bgColor)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = fgColor,
            maxLines = 1,
        )
    }
}

private fun challengeStatusForeground(status: Int, palette: AppPalette): Color = when (status) {
    // 亮色使用深暖橙避免浅底对比度不足，暗色使用 warning 橙。
    0 -> if (palette.isDark) AppTheme.warning else Color(0xFFC2410C)
    1 -> palette.info
    6 -> palette.success
    else -> palette.textSecondary
}

private fun challengeStatusBackground(status: Int, palette: AppPalette): Color = when (status) {
    0 -> AppTheme.warning.copy(alpha = 0.12f)
    1 -> palette.info.copy(alpha = 0.12f)
    6 -> palette.success.copy(alpha = 0.12f)
    else -> palette.textMuted.copy(alpha = 0.14f)
}

@Composable
private fun ChallengeCardActions(
    tab: ChallengeTab,
    item: ChallengeInfo,
    myUserId: Long,
    isOpponentWaiting: Boolean,
    isActing: Boolean,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onCancel: () -> Unit,
    onAbandon: () -> Unit,
    onOpenWaiting: () -> Unit,
    onOpenMatch: () -> Unit,
    onRematch: () -> Unit,
) {
    when {
        tab == ChallengeTab.RECEIVED && item.status == 0 -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChallengeActionButton(
                    title = "这次不了",
                    primary = false,
                    enabled = !isActing,
                    onClick = onReject,
                    modifier = Modifier.weight(1f),
                )
                ChallengeActionButton(
                    title = "接受约球",
                    primary = true,
                    enabled = !isActing,
                    onClick = onAccept,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        ChallengeRules.isMineSentPending(item, userId = myUserId) -> {
            ChallengeActionButton(
                title = "取消约球",
                primary = false,
                enabled = !isActing,
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item.status == 1 -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isOpponentWaiting) {
                    ChallengeActionButton(
                        title = "放弃约球",
                        primary = false,
                        enabled = !isActing,
                        onClick = onAbandon,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    ChallengeActionButton(
                        title = "取消约球",
                        primary = false,
                        enabled = !isActing,
                        onClick = onCancel,
                        modifier = Modifier.weight(1f),
                    )
                }
                ChallengeActionButton(
                    title = "进入对局",
                    primary = true,
                    enabled = !isActing,
                    onClick = onOpenWaiting,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item.status == 6 && (item.matchId ?: 0L) > 0L -> {
            ChallengeActionButton(
                title = "查看对局",
                primary = true,
                enabled = !isActing,
                onClick = onOpenMatch,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        ChallengeRules.isTerminal(item) -> {
            ChallengeActionButton(
                title = "再约一场",
                primary = false,
                enabled = !isActing,
                onClick = onRematch,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ChallengeActionButton(
    title: String,
    primary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(12.dp)
    // 品牌金主按钮配 AppTheme.onPrimary（#231C0B），严格满足 DESIGN.md 3.1 对比度 ≥ 4.5:1。
    val bgColor = if (primary) AppTheme.primary else palette.subtle
    val textColor = if (primary) AppTheme.onPrimary else palette.textSecondary
    val border = if (primary) null else BorderStroke(1.dp, palette.border)

    Surface(
        modifier = modifier
            .height(36.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick),
        shape = shape,
        color = bgColor,
        border = border,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal,
                color = textColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ChallengeHistoryFooter(
    isLoadingMore: Boolean,
    loadMoreError: String?,
    hasMore: Boolean,
    onLoadMore: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            isLoadingMore -> CircularProgressIndicator(
                color = AppTheme.primary,
                modifier = Modifier.size(24.dp),
                strokeWidth = 2.dp,
            )
            !loadMoreError.isNullOrEmpty() -> Text(
                text = "${loadMoreError}，点击重试",
                fontSize = 12.sp,
                color = palette.danger,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onLoadMore)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            hasMore -> Text(
                text = "加载更多",
                fontSize = 13.sp,
                color = palette.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onLoadMore)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun ChallengeRefreshBanner(
    message: String,
    onRetry: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(9.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AppTheme.danger.copy(alpha = 0.10f))
            .clickable(onClick = onRetry)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = message,
            fontSize = 12.sp,
            color = palette.danger,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            text = "点击重试",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.danger,
        )
    }
}

@Composable
private fun ChallengesPromptDialog(
    prompt: ChallengesModel.Prompt,
    onDismiss: () -> Unit,
    onConfirmCancel: (ChallengeInfo) -> Unit,
    onConfirmAbandon: (ChallengeInfo) -> Unit,
    onConfirmCloseOwn: (ChallengeInfo) -> Unit,
    onSwitchToSent: () -> Unit,
    onOpenVitalityCenter: () -> Unit,
) {
    val palette = LocalAppPalette.current

    when (prompt) {
        is ChallengesModel.Prompt.Cancel -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text(text = "取消本次约球？") },
            text = { Text(text = "取消后需要重新邀约才能再打。") },
            confirmButton = {
                TextButton(onClick = { onConfirmCancel(prompt.item) }) {
                    Text(text = "取消约球", color = palette.danger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(text = "暂不", color = palette.textSecondary)
                }
            },
        )

        is ChallengesModel.Prompt.Abandon -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text(text = "放弃本次约球？") },
            text = { Text(text = "对方将退出等待，约球结束。不会产生比赛和战绩。") },
            confirmButton = {
                TextButton(onClick = { onConfirmAbandon(prompt.item) }) {
                    Text(text = "确认放弃", color = palette.danger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(text = "暂不", color = palette.textSecondary)
                }
            },
        )

        is ChallengesModel.Prompt.CloseOwn -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text(text = "接受这个约球？") },
            text = { Text(text = "接受后会自动关闭你已发出的邀请。") },
            confirmButton = {
                TextButton(onClick = { onConfirmCloseOwn(prompt.item) }) {
                    Text(text = "确认接受", color = palette.brandStrong, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(text = "暂不接受", color = palette.textSecondary)
                }
            },
        )

        is ChallengesModel.Prompt.TypeConflict -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text(text = "约球类型不同") },
            text = { Text(text = prompt.message) },
            confirmButton = {
                TextButton(onClick = onSwitchToSent) {
                    Text(text = "查看邀请", color = palette.brandStrong, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(text = "知道了", color = palette.textSecondary)
                }
            },
        )

        is ChallengesModel.Prompt.VitalityEmpty -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text(text = prompt.prompt.title) },
            text = { Text(text = prompt.prompt.message) },
            confirmButton = {
                TextButton(onClick = onOpenVitalityCenter) {
                    Text(
                        text = prompt.prompt.confirmText,
                        color = palette.brandStrong,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(text = "知道了", color = palette.textSecondary)
                }
            },
        )
    }
}
