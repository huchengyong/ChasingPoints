package cn.dianzaozao.zhuifen.features.h2h

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 交锋记录页（月历 / 列表双视图 + 英雄概览 + 视角跳转），对应小程序 `subPages/user/h2hRecord.vue` 与 iOS `H2HRecordView.swift`。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun H2HRecordScreen(
    session: SessionStore,
    targetUserId: Long,
    targetName: String,
    targetAvatar: String,
    opponentId: Long,
    opponentName: String,
    navigator: AppNavigator,
    onBack: () -> Unit,
    model: H2HRecordModel? = null,
    modifier: Modifier = Modifier,
    toast: ToastCenter? = null,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val identity by session.identity.collectAsState()
    val resolvedModel = remember(model, session, targetUserId, targetName, targetAvatar, opponentId, opponentName) {
        model ?: H2HRecordModel(
            session = session,
            targetUserId = targetUserId,
            targetName = targetName,
            targetAvatar = targetAvatar,
            opponentId = opponentId,
            opponentName = opponentName,
        )
    }
    val state by resolvedModel.state.collectAsState()
    val viewModel = resolvedModel.viewModel
    val hero = resolvedModel.hero
    val pageStatus = resolvedModel.pageStatus
    val showSummaryCard = resolvedModel.showSummaryCard
    val calendar = resolvedModel.calendar
    val matchCards = resolvedModel.matchCards

    LaunchedEffect(resolvedModel) {
        resolvedModel.onAppear()
    }
    LaunchedEffect(resolvedModel, identity) {
        resolvedModel.onIdentityChanged()
    }
    LaunchedEffect(state.loadFailureAction) {
        val action = state.loadFailureAction ?: return@LaunchedEffect
        toast?.show(action.toastMessage)
        onBack()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        H2HTopBar(title = viewModel.navigationTitle, onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "请登录后查看交锋记录",
                actionTitle = "去登录",
                onAction = { navigator.openLogin() },
                modifier = Modifier
                    .weight(1f)
                    .navigationBarsPadding(),
            )
        } else {
            val showActionBar = showSummaryCard && !viewModel.isTargetMode

            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = { scope.launch { resolvedModel.reload(isRefresh = true) } },
                modifier = Modifier.weight(1f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .then(if (showActionBar) Modifier else Modifier.navigationBarsPadding()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (showSummaryCard) {
                        H2HSummaryCard(
                            hero = hero,
                            stats = state.stats,
                            subjectUserId = resolvedModel.subjectUserId,
                            opponentId = resolvedModel.resolvedOpponentId,
                            isOpponentMe = viewModel.isOpponentMe,
                        )
                    }

                    when {
                        state.isHidden -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(320.dp),
                            ) {
                                StateMessageView(
                                    icon = Icons.Rounded.Lock,
                                    title = H2HRules.HIDDEN_TITLE,
                                )
                            }
                        }
                        pageStatus == H2HPageStatus.LOADING -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 60.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = AppTheme.primary,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(32.dp),
                                )
                                Text(
                                    text = "加载中...",
                                    fontSize = 14.sp,
                                    color = palette.textSecondary,
                                )
                            }
                        }
                        pageStatus == H2HPageStatus.ERROR -> {
                            val feedback = resolvedModel.failureFeedback
                                ?: LoadFailure(LoadFailure.Category.BUSINESS, "").feedback(resource = "交锋数据")
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(320.dp),
                            ) {
                                StateMessageView(
                                    icon = Icons.Rounded.WarningAmber,
                                    title = feedback.title,
                                    detail = feedback.description,
                                    actionTitle = feedback.actionText,
                                    onAction = {
                                        if (feedback.retryable) {
                                            scope.launch { resolvedModel.retry() }
                                        } else {
                                            onBack()
                                        }
                                    },
                                )
                            }
                        }
                        else -> {
                            H2HHistorySection(
                                calendar = calendar,
                                viewMode = state.historyViewMode,
                                partialMessage = state.partialMessage,
                                matchCards = matchCards,
                                isLoadingMore = state.isLoadingMore,
                                hasMore = state.hasMore,
                                onShiftMonth = { offset ->
                                    scope.launch { resolvedModel.shiftMonth(offset) }
                                },
                                onSelectViewMode = { resolvedModel.setHistoryViewMode(it) },
                                onReload = { scope.launch { resolvedModel.reload() } },
                                onLoadMore = { scope.launch { resolvedModel.loadMore() } },
                                onOpenMatchDetail = { matchId ->
                                    navigator.open(
                                        AppRoute.MatchDetail(
                                            matchId = matchId,
                                            source = "history",
                                            perspectiveUserId = resolvedModel.subjectUserId,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }
            }

            if (showActionBar) {
                HorizontalDivider(thickness = 1.dp, color = palette.border)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.card)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    AppPrimaryButton(
                        text = hero.primaryActionText,
                        onClick = { navigator.open(resolvedModel.primaryActionRoute) },
                    )
                }
            }
        }
    }
}

@Composable
private fun H2HTopBar(
    title: String,
    onBack: () -> Unit,
) {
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
                text = title,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        HorizontalDivider(thickness = 1.dp, color = palette.border)
    }
}

@Composable
private fun H2HSummaryCard(
    hero: H2HHero,
    stats: H2HStats?,
    subjectUserId: Long,
    opponentId: Long,
    isOpponentMe: Boolean,
) {
    val palette = LocalAppPalette.current
    val totalMatchesText = (stats?.totalMatches ?: 0).toString()
    val avgDiffText = H2HRules.formatAvgScoreDiff(stats?.avgScoreDiff ?: 0.0)
    val maxStreakText = (stats?.maxWinStreak ?: 0).toString()

    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                H2HAvatarColumn(
                    name = hero.leftName,
                    avatar = hero.leftAvatar,
                    userId = subjectUserId,
                    showsMeBadge = false,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "VS",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textMuted,
                    modifier = Modifier.padding(top = 22.dp),
                )
                H2HAvatarColumn(
                    name = hero.rightName,
                    avatar = hero.rightAvatar,
                    userId = opponentId,
                    showsMeBadge = isOpponentMe,
                    modifier = Modifier.weight(1f),
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = hero.title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    textAlign = TextAlign.Center,
                )
                if (hero.subtitle.isNotEmpty()) {
                    Text(
                        text = hero.subtitle,
                        fontSize = 13.sp,
                        color = palette.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Text(
                text = hero.scoreText,
                style = TextStyle(
                    fontSize = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFeatureSettings = "tnum",
                ),
                color = palette.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                hero.badges.forEach { badge ->
                    Text(
                        text = badge,
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(palette.subtle)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                H2HStatItem(label = "总场次", value = totalMatchesText, modifier = Modifier.weight(1f))
                H2HStatItem(label = "平均分差", value = avgDiffText, modifier = Modifier.weight(1f))
                H2HStatItem(label = "最长连胜", value = maxStreakText, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun H2HAvatarColumn(
    name: String,
    avatar: String,
    userId: Long,
    showsMeBadge: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AvatarView(avatar = avatar, userId = userId, size = 56.dp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = name,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showsMeBadge) {
                Text(
                    text = "我",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.brandStrong,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.brandTint)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
    }
}

@Composable
private fun H2HStatItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = palette.textSecondary,
        )
        Text(
            text = value,
            style = TextStyle(
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = palette.textPrimary,
        )
    }
}

@Composable
private fun H2HHistorySection(
    calendar: H2HCalendar,
    viewMode: H2HHistoryViewMode,
    partialMessage: String?,
    matchCards: List<H2HMatchCard>,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    onShiftMonth: (Int) -> Unit,
    onSelectViewMode: (H2HHistoryViewMode) -> Unit,
    onReload: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenMatchDetail: (Long) -> Unit,
) {
    val palette = LocalAppPalette.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "比赛历史",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MonthStepButton(
                    icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    label = "上个月",
                    onClick = { onShiftMonth(-1) },
                )
                Text(
                    text = calendar.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.defaultMinSize(minWidth = 84.dp),
                )
                MonthStepButton(
                    icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    label = "下个月",
                    onClick = { onShiftMonth(1) },
                )
                Spacer(modifier = Modifier.weight(1f))
                H2HViewModeSwitch(
                    selected = viewMode,
                    onSelect = onSelectViewMode,
                )
            }
        }

        if (!partialMessage.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(AppTheme.danger.copy(alpha = 0.1f))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = partialMessage,
                    fontSize = 13.sp,
                    color = palette.danger,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "重新加载",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.danger,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onReload)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }

        if (viewMode == H2HHistoryViewMode.CALENDAR) {
            H2HCalendarCard(calendar = calendar)
        } else {
            H2HListPanel(
                matchCards = matchCards,
                isLoadingMore = isLoadingMore,
                hasMore = hasMore,
                onLoadMore = onLoadMore,
                onOpenMatchDetail = onOpenMatchDetail,
            )
        }
    }
}

@Composable
private fun MonthStepButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .size(44.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(palette.subtle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.textSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun H2HViewModeSwitch(
    selected: H2HHistoryViewMode,
    onSelect: (H2HHistoryViewMode) -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(palette.subtle)
            .padding(3.dp),
    ) {
        H2HViewModeButton(
            title = "月历",
            isSelected = selected == H2HHistoryViewMode.CALENDAR,
            onClick = { onSelect(H2HHistoryViewMode.CALENDAR) },
        )
        H2HViewModeButton(
            title = "列表",
            isSelected = selected == H2HHistoryViewMode.LIST,
            onClick = { onSelect(H2HHistoryViewMode.LIST) },
        )
    }
}

@Composable
private fun H2HViewModeButton(
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Text(
        text = title,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = if (isSelected) palette.textPrimary else palette.textSecondary,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (isSelected) palette.card else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = isSelected }
            .padding(horizontal = 12.dp, vertical = 5.dp),
    )
}

@Composable
private fun H2HCalendarCard(calendar: H2HCalendar) {
    val palette = LocalAppPalette.current
    val rows = remember(calendar.cells) { calendar.cells.chunked(7) }

    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                H2HCalendar.WEEKDAYS.forEach { weekday ->
                    Text(
                        text = weekday,
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rows.forEach { week ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        week.forEach { cell ->
                            H2HCalendarCellView(
                                cell = cell,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CalendarLegendItem(color = palette.success, text = "胜")
                CalendarLegendItem(color = AppTheme.danger, text = "负")
                CalendarLegendItem(color = palette.textMuted, text = "平")
            }
        }
    }
}

@Composable
private fun H2HCalendarCellView(
    cell: H2HCalendarCell,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val a11yLabel = H2HRules.calendarCellAccessibilityLabel(cell)
    val highlighted = cell.isCurrentMonth && cell.hasMatches

    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (highlighted) palette.brandTint else Color.Transparent)
            .clearAndSetSemantics { contentDescription = a11yLabel }
            .padding(vertical = 3.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = cell.day.toString(),
            fontSize = 12.sp,
            color = if (cell.isCurrentMonth) palette.textPrimary else palette.textMuted,
        )
        if (highlighted) {
            if (cell.winCount > 0) {
                CalendarResultLine(color = palette.success, label = "胜", count = cell.winCount)
            }
            if (cell.lossCount > 0) {
                CalendarResultLine(color = AppTheme.danger, label = "负", count = cell.lossCount)
            }
            if (cell.drawCount > 0) {
                CalendarResultLine(color = palette.textMuted, label = "平", count = cell.drawCount)
            }
        }
    }
}

@Composable
private fun CalendarResultLine(
    color: Color,
    label: String,
    count: Int,
) {
    val palette = LocalAppPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = "$label$count",
            fontSize = 9.sp,
            lineHeight = 11.sp,
            color = palette.textSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun CalendarLegendItem(
    color: Color,
    text: String,
) {
    val palette = LocalAppPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = text,
            fontSize = 12.sp,
            color = palette.textSecondary,
        )
    }
}

@Composable
private fun H2HListPanel(
    matchCards: List<H2HMatchCard>,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    onLoadMore: () -> Unit,
    onOpenMatchDetail: (Long) -> Unit,
) {
    val palette = LocalAppPalette.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (matchCards.isEmpty()) {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "本月暂无对局记录",
                    fontSize = 14.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                )
            }
        } else {
            matchCards.forEach { card ->
                H2HMatchCardRow(
                    card = card,
                    onClick = if (card.id != 0L) {
                        { onOpenMatchDetail(card.id) }
                    } else {
                        null
                    },
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    isLoadingMore -> {
                        Text(
                            text = "加载中...",
                            fontSize = 13.sp,
                            color = palette.textSecondary,
                        )
                    }
                    hasMore -> {
                        Text(
                            text = "加载更多",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.brandStrong,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onLoadMore)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    else -> {
                        Text(
                            text = "没有更多了",
                            fontSize = 13.sp,
                            color = palette.textSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun H2HMatchCardRow(
    card: H2HMatchCard,
    onClick: (() -> Unit)?,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(16.dp)
    val resultColor = when (card.result) {
        1 -> palette.success
        2 -> AppTheme.danger
        else -> palette.textSecondary
    }
    val dateHeader = H2HRules.matchDateText(card.dateText)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) {}
            .padding(14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (dateHeader.isNotEmpty()) {
                Text(
                    text = dateHeader,
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                )
            }
            Text(
                text = card.gameTypeText,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            if (card.tags.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    card.tags.forEach { tag ->
                        Text(
                            text = tag,
                            fontSize = 11.sp,
                            color = palette.textSecondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.subtle)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = card.scoreText,
                style = TextStyle(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = palette.textPrimary,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = card.resultText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = resultColor,
                )
                Text(
                    text = card.diffText,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                )
            }
        }

        if (onClick != null) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier
                    .padding(top = 14.dp)
                    .size(18.dp),
            )
        }
    }
}
