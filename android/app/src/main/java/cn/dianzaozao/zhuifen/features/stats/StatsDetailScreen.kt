package cn.dianzaozao.zhuifen.features.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.launch

/**
 * 竞技分析页，1:1 复刻 iOS `StatsDetailView.swift` 与小程序 `subPages/user/statsDetail.vue`。
 * 趋势日历与段位分变化柱状图全部使用原生 Compose 布局与 `Canvas` 绘制。
 */
@Composable
fun StatsDetailScreen(
    session: SessionStore,
    gameType: Int,
    navigator: AppNavigator,
    onBack: () -> Unit,
    model: StatsDetailModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, gameType, model) {
        model ?: StatsDetailModel(session = session, gameType = gameType)
    }
    val identity by session.identity.collectAsState()
    val uiState by activeModel.state.collectAsState()

    LaunchedEffect(activeModel) {
        activeModel.loadIfNeeded()
    }

    var previousIdentity by remember(activeModel) { mutableStateOf(identity) }
    LaunchedEffect(activeModel, identity) {
        if (identity != previousIdentity) {
            previousIdentity = identity
            activeModel.reloadForIdentityChange()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        StatsTopBar(title = "竞技分析", onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "登录后查看竞技分析",
                actionTitle = "去登录",
                onAction = { navigator.openLogin() },
                modifier = Modifier.weight(1f),
            )
        } else {
            StatsDetailBody(
                model = activeModel,
                uiState = uiState,
                navigator = navigator,
                onBack = onBack,
                onSelectGameType = { selected ->
                    scope.launch { activeModel.selectGameType(selected) }
                },
                onRetry = {
                    scope.launch { activeModel.retry() }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatsTopBar(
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
                modifier = Modifier.weight(1f),
            )
        }
        HorizontalDivider(thickness = 1.dp, color = palette.border)
    }
}

@Composable
private fun StatsDetailBody(
    model: StatsDetailModel,
    uiState: StatsDetailModel.UiState,
    navigator: AppNavigator,
    onBack: () -> Unit,
    onSelectGameType: (Int) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current

    when {
        uiState.isInitialLoading -> {
            Column(
                modifier = modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(
                    color = AppTheme.primary,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "加载统计数据...",
                    fontSize = 14.sp,
                    color = palette.textSecondary,
                )
            }
        }

        uiState.isInitialError -> {
            val feedback = uiState.failureFeedback
                ?: LoadFailure(category = LoadFailure.Category.BUSINESS, message = "")
                    .feedback(resource = "统计数据")
            StateMessageView(
                icon = Icons.Rounded.WarningAmber,
                title = feedback.title,
                detail = feedback.description,
                actionTitle = feedback.actionText,
                onAction = {
                    if (feedback.retryable) onRetry() else onBack()
                },
                modifier = modifier,
            )
        }

        else -> {
            val highScore = model.computeHighScore(uiState)
            val trendCalendar = model.computeTrendCalendar(uiState)
            val rankDeltaChart = model.computeRankDeltaChart(uiState)

            Column(
                modifier = modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val refreshMsg = uiState.refreshMessage
                if (!refreshMsg.isNullOrEmpty()) {
                    StatsRefreshBanner(message = refreshMsg, onRetry = onRetry)
                }

                GameTypeStatsSection(
                    currentGameType = uiState.currentGameType,
                    isRefreshing = uiState.isRefreshing,
                    stats = uiState.currentStats,
                    onSelectGameType = onSelectGameType,
                )

                PerformanceEntryCard(
                    onClick = {
                        navigator.open(AppRoute.Performance(gameType = uiState.currentGameType))
                    },
                )

                MonthSwitchBar(
                    title = trendCalendar.title,
                    onShift = { offset -> model.shiftMonth(offset) },
                )

                TrendCalendarSection(calendar = trendCalendar)

                RankDeltaSection(
                    chart = rankDeltaChart,
                    trend = uiState.rankTrend,
                )

                HighScoreSection(highScore = highScore)

                DurationSection(duration = uiState.duration)

                OpponentStrengthSection(rows = uiState.opponentRows)

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun StatsRefreshBanner(
    message: String,
    onRetry: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(AppTheme.danger.copy(alpha = 0.10f))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = message,
            fontSize = 13.sp,
            color = palette.danger,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "重试",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.danger,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(role = Role.Button, onClick = onRetry)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

// MARK: - 分球种统计

@Composable
private fun GameTypeStatsSection(
    currentGameType: Int,
    isRefreshing: Boolean,
    stats: StatsGameTypeStats?,
    onSelectGameType: (Int) -> Unit,
) {
    val palette = LocalAppPalette.current
    val hasMatches = stats != null && stats.totalMatches > 0

    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        SectionTitle("分球种统计")
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            GameTypeCatalog.ordered.forEach { option ->
                val isActive = currentGameType == option.value
                val isPending = isRefreshing && isActive

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isActive) AppTheme.primary else palette.subtle)
                        .alpha(if (isPending) 0.78f else 1f)
                        .clickable(role = Role.Tab) { onSelectGameType(option.value) }
                        .semantics { selected = isActive }
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = option.label,
                        fontSize = 12.sp,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isActive) AppTheme.onPrimary else palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isPending) {
                        Spacer(modifier = Modifier.width(4.dp))
                        CircularProgressIndicator(
                            color = AppTheme.onPrimary,
                            strokeWidth = 1.5.dp,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(modifier = Modifier.fillMaxWidth()) {
            StatItem(
                value = if (hasMatches) "${StatsDetailRules.formatPercent(stats!!.winRate)}%" else "—",
                label = "胜率",
                color = palette.brandStrong,
                modifier = Modifier.weight(1f),
            )
            StatItem(
                value = if (hasMatches) stats!!.totalMatches.toString() else "—",
                label = "总场次",
                color = palette.textPrimary,
                modifier = Modifier.weight(1f),
            )
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            StatItem(
                value = if (hasMatches) stats!!.wins.toString() else "—",
                label = "胜场",
                color = palette.success,
                modifier = Modifier.weight(1f),
            )
            StatItem(
                value = if (hasMatches) stats!!.losses.toString() else "—",
                label = "负场",
                color = palette.danger,
                modifier = Modifier.weight(1f),
            )
        }

        if (hasMatches) {
            Spacer(modifier = Modifier.height(10.dp))
            val fraction = (stats!!.winRate.coerceIn(0.0, 100.0) / 100.0).toFloat()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(AppTheme.danger.copy(alpha = 0.18f)),
            ) {
                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction)
                            .clip(CircleShape)
                            .background(palette.success),
                    )
                }
            }
        }
    }
}

@Composable
private fun StatItem(
    value: String,
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier
            .padding(vertical = 8.dp)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
        )
        Text(
            text = label,
            fontSize = 12.sp,
            color = palette.textMuted,
        )
    }
}

// MARK: - 表现分析入口

@Composable
private fun PerformanceEntryCard(
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick),
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "表现分析",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                )
                Text(
                    text = "按对手实力与赛制长度，看清你近 90 天真实打出的水平",
                    fontSize = 12.sp,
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

// MARK: - 月份切换

@Composable
private fun MonthSwitchBar(
    title: String,
    onShift: (Int) -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MonthCircleButton(
                icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                label = "上个月",
                onClick = { onShift(-1) },
            )
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .defaultMinSize(minWidth = 84.dp)
                    .padding(horizontal = 8.dp),
            )
            MonthCircleButton(
                icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                label = "下个月",
                onClick = { onShift(1) },
            )
        }
    }
}

@Composable
private fun MonthCircleButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(palette.subtle)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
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

// MARK: - 近期趋势（日历视图）

@Composable
private fun TrendCalendarSection(
    calendar: StatsTrendCalendar,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        SectionTitle("近期趋势")
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "${calendar.summary.matchCount}场，胜率${calendar.summary.winRate}%",
            fontSize = 13.sp,
            color = palette.textSecondary,
        )
        Spacer(modifier = Modifier.height(10.dp))

        // 星期头
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            calendar.weekdays.forEach { weekday ->
                Text(
                    text = weekday,
                    fontSize = 11.sp,
                    color = palette.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // 6 周 × 7 天网格
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            calendar.cells.chunked(7).forEach { week ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    week.forEach { cell ->
                        TrendCalendarCell(
                            cell = cell,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LegendDot(color = palette.success, text = "胜")
            LegendDot(color = palette.danger, text = "负")
        }
    }
}

@Composable
private fun TrendCalendarCell(
    cell: StatsTrendCell,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 42.dp)
            .alpha(if (cell.isCurrentMonth) 1f else 0.35f)
            .clip(RoundedCornerShape(5.dp))
            .background(if (cell.hasMatches) palette.brandTint else palette.subtle)
            .padding(3.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(
            text = cell.day.toString(),
            fontSize = 10.sp,
            lineHeight = 12.sp,
            color = palette.textSecondary,
        )
        if (cell.isCurrentMonth && cell.hasMatches) {
            if (cell.winCount > 0) {
                TrendCellResultRow(color = palette.success, count = cell.winCount)
            }
            if (cell.lossCount > 0) {
                TrendCellResultRow(color = palette.danger, count = cell.lossCount)
            }
        }
    }
}

@Composable
private fun TrendCellResultRow(
    color: Color,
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
                .background(color, CircleShape),
        )
        Text(
            text = "×$count",
            fontSize = 9.sp,
            lineHeight = 11.sp,
            color = palette.textSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun LegendDot(
    color: Color,
    text: String,
) {
    val palette = LocalAppPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color, RoundedCornerShape(2.dp)),
        )
        Text(
            text = text,
            fontSize = 11.sp,
            color = palette.textMuted,
        )
    }
}

// MARK: - 段位分变化（原生 Canvas 双向柱状图）

@Composable
private fun RankDeltaSection(
    chart: StatsRankDeltaChart,
    trend: StatsRankTrend,
) {
    val palette = LocalAppPalette.current
    val netDelta = chart.summary.netDelta
    val netDeltaText = if (netDelta > 0) "+$netDelta" else netDelta.toString()
    val netDeltaColor = when {
        netDelta > 0 -> palette.success
        netDelta < 0 -> palette.danger
        else -> palette.textPrimary
    }

    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        SectionTitle("段位分变化")
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = trend.currentScore?.toString() ?: "—",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = palette.brandStrong,
                )
                Text(
                    text = "当前分",
                    fontSize = 12.sp,
                    color = palette.textMuted,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            RankMetaColumn(
                value = trend.peakScore?.toString() ?: "—",
                label = "最高分",
                color = palette.textPrimary,
            )
            RankMetaColumn(
                value = netDeltaText,
                label = "净变",
                color = netDeltaColor,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (chart.summary.upDays + chart.summary.downDays > 0) {
            RankDeltaCanvasChart(chart = chart)
        } else {
            Text(
                text = "暂无段位变化记录",
                fontSize = 13.sp,
                color = palette.textMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
            )
        }
    }
}

@Composable
private fun RankMetaColumn(
    value: String,
    label: String,
    color: Color,
) {
    val palette = LocalAppPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = color,
        )
        Text(
            text = label,
            fontSize = 11.sp,
            color = palette.textMuted,
        )
    }
}

@Composable
private fun RankDeltaCanvasChart(
    chart: StatsRankDeltaChart,
) {
    val palette = LocalAppPalette.current
    val tickDays = chart.days.filter { it.showTick }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "段位分变化柱状图" },
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp),
        ) {
            val midY = size.height / 2f
            val topPadding = 8.dp.toPx()
            val maxBarHeight = max(1f, midY - topPadding)
            val guidelineColor = palette.border.copy(alpha = 0.45f)

            // 上下辅助线与零基准线
            drawLine(
                color = guidelineColor,
                start = Offset(0f, topPadding),
                end = Offset(size.width, topPadding),
                strokeWidth = 0.8.dp.toPx(),
            )
            drawLine(
                color = guidelineColor,
                start = Offset(0f, size.height - topPadding),
                end = Offset(size.width, size.height - topPadding),
                strokeWidth = 0.8.dp.toPx(),
            )
            drawLine(
                color = palette.border,
                start = Offset(0f, midY),
                end = Offset(size.width, midY),
                strokeWidth = 1.dp.toPx(),
            )

            val totalDays = max(chart.days.size, 1)
            val slotWidth = size.width / totalDays
            val barWidth = (slotWidth * 0.62f).coerceIn(2.dp.toPx(), 10.dp.toPx())
            val radius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            val maxAbs = max(chart.maxAbsDelta, 1)
            val minVisibleBar = 4.dp.toPx()

            chart.days.forEachIndexed { index, day ->
                if (!day.hasChange) return@forEachIndexed
                val ratio = abs(day.delta).toFloat() / maxAbs.toFloat()
                val barHeight = max(minVisibleBar, maxBarHeight * ratio)
                val left = index * slotWidth + (slotWidth - barWidth) / 2f
                val top = if (day.isUp) midY - barHeight else midY
                drawRoundRect(
                    color = if (day.isUp) palette.success else palette.danger,
                    topLeft = Offset(left, top),
                    size = Size(barWidth, barHeight),
                    cornerRadius = radius,
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            tickDays.forEach { day ->
                Text(
                    text = day.label,
                    fontSize = 10.sp,
                    color = palette.textMuted,
                )
            }
        }
    }
}

// MARK: - 单杆最高分 / 对局时长 / 强弱对手

@Composable
private fun HighScoreSection(
    highScore: StatsHighScoreSummary,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        SectionTitle("单杆最高分")
        Spacer(modifier = Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = highScore.personalBest?.toString() ?: "—",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = palette.brandStrong,
                )
                Text(
                    text = "个人最佳",
                    fontSize = 12.sp,
                    color = palette.textMuted,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = highScore.monthBest?.toString() ?: "—",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = palette.brandStrong,
                )
                Text(
                    text = "当月最佳",
                    fontSize = 12.sp,
                    color = palette.textMuted,
                )
            }
        }
    }
}

@Composable
private fun DurationSection(
    duration: StatsDurationValues,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        SectionTitle("对局时长")
        Spacer(modifier = Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            DurationItem(
                value = StatsDetailRules.formatDuration(duration.average),
                label = "平均",
                color = palette.textPrimary,
                modifier = Modifier.weight(1f),
            )
            DurationItem(
                value = StatsDetailRules.formatDuration(duration.fastest),
                label = "最快",
                color = palette.success,
                modifier = Modifier.weight(1f),
            )
            DurationItem(
                value = StatsDetailRules.formatDuration(duration.longest),
                label = "最长",
                color = palette.brandStrong,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DurationItem(
    value: String,
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier.semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = label,
            fontSize = 12.sp,
            color = palette.textMuted,
        )
    }
}

@Composable
private fun OpponentStrengthSection(
    rows: List<StatsOpponentStrengthRow>,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        SectionTitle("强弱对手分析")
        Spacer(modifier = Modifier.height(12.dp))
        if (rows.isEmpty()) {
            Text(
                text = "暂无对手分析数据",
                fontSize = 13.sp,
                color = palette.textMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { row ->
                    OpponentStrengthRow(row = row)
                }
            }
        }
    }
}

@Composable
private fun OpponentStrengthRow(
    row: StatsOpponentStrengthRow,
) {
    val palette = LocalAppPalette.current
    val isGood = row.winRate >= 50.0
    val color = if (isGood) palette.success else palette.danger
    val fraction = (row.winRate.coerceIn(0.0, 100.0) / 100.0).toFloat()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = row.tierName,
            fontSize = 12.sp,
            color = palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(88.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(10.dp)
                .clip(CircleShape)
                .background(palette.subtle),
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction)
                        .clip(CircleShape)
                        .background(color),
                )
            }
        }
        Text(
            text = "${StatsDetailRules.formatPercent(row.winRate)}%",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = color,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(54.dp),
        )
    }
}

@Composable
private fun SectionTitle(title: String) {
    val palette = LocalAppPalette.current
    Text(
        text = title,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        color = palette.textPrimary,
    )
}
