package cn.dianzaozao.zhuifen.features.performance

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlin.math.max
import kotlinx.coroutines.launch

/**
 * 表现分析页，1:1 复刻 iOS `PerformanceView.swift` 与小程序 `subPages/user/performance.vue`。
 * 最近 6 个月实力曲线（月度表现分柱 + 月末排位分折线点）使用原生 Compose `Canvas` 绘制。
 */
@Composable
fun PerformanceScreen(
    session: SessionStore,
    gameType: Int,
    navigator: AppNavigator,
    onBack: () -> Unit,
    model: PerformanceModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, gameType, model) {
        model ?: PerformanceModel(session = session, gameType = gameType)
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
        PerformanceTopBar(title = "表现分析", onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "登录后查看表现分析",
                actionTitle = "去登录",
                onAction = { navigator.openLogin() },
                modifier = Modifier.weight(1f),
            )
        } else {
            PerformanceGameTypeTabs(
                currentGameType = uiState.currentGameType,
                onSelect = { selected ->
                    scope.launch { activeModel.selectGameType(selected) }
                },
            )

            PerformanceBody(
                uiState = uiState,
                navigator = navigator,
                onBack = onBack,
                onRetry = { scope.launch { activeModel.retry() } },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PerformanceTopBar(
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
private fun PerformanceGameTypeTabs(
    currentGameType: Int,
    onSelect: (Int) -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        GameTypeCatalog.ordered.forEach { option ->
            val isActive = currentGameType == option.value
            Surface(
                shape = CircleShape,
                color = if (isActive) AppTheme.primary else palette.card,
                border = if (isActive) null else BorderStroke(1.dp, palette.border),
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Tab) { onSelect(option.value) }
                    .semantics { selected = isActive },
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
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

@Composable
private fun PerformanceBody(
    uiState: PerformanceModel.UiState,
    navigator: AppNavigator,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current

    when {
        uiState.isInitialLoading -> {
            PerformanceLoadingView(modifier = modifier)
        }

        uiState.isInitialError -> {
            val feedback = uiState.failureFeedback
                ?: LoadFailure(category = LoadFailure.Category.BUSINESS, message = "")
                    .feedback(resource = "表现分析")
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

        uiState.data != null -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val refreshMsg = uiState.refreshMessage
                if (!refreshMsg.isNullOrEmpty()) {
                    PerformanceRefreshBanner(message = refreshMsg, onRetry = onRetry)
                }

                val locked = uiState.lockedView
                if (locked != null) {
                    LockedContent(
                        locked = locked,
                        onOpenMemberCenter = { navigator.open(AppRoute.MemberCenter) },
                    )
                } else {
                    MemberContent(
                        summary = uiState.summaryView,
                        notableViews = uiState.notableViews,
                        chart = uiState.chart,
                        onOpenMatchDetail = { matchId ->
                            navigator.open(
                                AppRoute.MatchDetail(
                                    matchId = matchId,
                                    source = null,
                                    perspectiveUserId = null,
                                ),
                            )
                        },
                    )
                }

                Text(
                    text = PerformanceRules.note,
                    fontSize = 11.sp,
                    color = palette.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                )
            }
        }

        else -> {
            PerformanceLoadingView(modifier = modifier)
        }
    }
}

@Composable
private fun PerformanceLoadingView(
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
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
            text = "加载表现分析...",
            fontSize = 14.sp,
            color = palette.textSecondary,
        )
    }
}

@Composable
private fun PerformanceRefreshBanner(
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

// MARK: - 锁定态（非会员）

@Composable
private fun LockedContent(
    locked: PerformanceLockedView,
    onOpenMemberCenter: () -> Unit,
) {
    val palette = LocalAppPalette.current

    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Text(
            text = "看清你真实打出的水平",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "表现分按你每场的对手实力与赛制长度，反推出这段时间的实际水平。",
            fontSize = 12.sp,
            color = palette.textSecondary,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = if (locked.hasSamples) {
                "近 90 天已有 ${locked.sampleText} 场可分析的排位"
            } else {
                "完成排位对局后开始积累分析样本"
            },
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.brandStrong,
        )
    }

    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        CardTitle("${locked.preview.monthText}表现分预览")
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (locked.preview.qualifier.isNotEmpty()) {
                Text(
                    text = locked.preview.qualifier,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            Text(
                text = if (locked.preview.available) locked.preview.value else "—",
                fontSize = 40.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (locked.preview.available) palette.textPrimary else palette.textMuted,
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = locked.preview.hint,
            fontSize = 12.sp,
            color = palette.textSecondary,
        )
    }

    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        CardTitle("完整分析包含")
        Spacer(modifier = Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            locked.features.forEach { feature ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = palette.brandStrong,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = feature,
                        fontSize = 13.sp,
                        color = palette.textPrimary,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        if (locked.showPurchase) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                AppPillButton(
                    text = "开通会员",
                    onClick = onOpenMemberCenter,
                )
            }
        } else {
            Text(
                text = "完整分析为会员权益",
                fontSize = 12.sp,
                color = palette.textMuted,
            )
        }
    }
}

// MARK: - 会员态

@Composable
private fun MemberContent(
    summary: PerformanceSummaryView,
    notableViews: List<PerformanceNotableMatchView>,
    chart: PerformanceMonthChart,
    onOpenMatchDetail: (Long) -> Unit,
) {
    SummaryCard(summary = summary)
    if (notableViews.isNotEmpty()) {
        NotableMatchesCard(
            items = notableViews,
            onOpenMatchDetail = onOpenMatchDetail,
        )
    }
    MonthChartCard(chart = chart)
}

@Composable
private fun SummaryCard(
    summary: PerformanceSummaryView,
) {
    val palette = LocalAppPalette.current
    val diffColor = when (summary.tone) {
        PerformanceTone.UP -> palette.success
        PerformanceTone.DOWN -> palette.danger
        PerformanceTone.FLAT -> palette.textSecondary
    }

    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        CardTitle("近 90 天表现分")
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (summary.rating.available && summary.rating.qualifier.isNotEmpty()) {
                Text(
                    text = summary.rating.qualifier,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            Text(
                text = if (summary.rating.available) summary.rating.value else "—",
                fontSize = 40.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (summary.rating.available) palette.textPrimary else palette.textMuted,
            )
        }

        if (summary.ratingHint.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = summary.ratingHint,
                fontSize = 12.sp,
                color = palette.textSecondary,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (summary.available) {
            Row(modifier = Modifier.fillMaxWidth()) {
                SummaryCell(
                    value = summary.wins.toString(),
                    label = "实际胜场",
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                SummaryCell(
                    value = summary.expectedText,
                    label = "期望胜场",
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                SummaryCell(
                    value = summary.diffText,
                    label = "差值",
                    color = diffColor,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "${summary.headline}（${summary.sampleText} 场样本）",
                fontSize = 12.sp,
                color = palette.textSecondary,
            )
        } else {
            Text(
                text = "近 90 天还没有可分析的排位样本",
                fontSize = 12.sp,
                color = palette.textSecondary,
            )
        }
    }
}

@Composable
private fun SummaryCell(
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
        )
        Text(
            text = label,
            fontSize = 11.sp,
            color = palette.textMuted,
        )
    }
}

@Composable
private fun NotableMatchesCard(
    items: List<PerformanceNotableMatchView>,
    onOpenMatchDetail: (Long) -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        CardTitle("值得回看")
        Spacer(modifier = Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider(thickness = 1.dp, color = palette.border)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { onOpenMatchDetail(item.matchId) }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = item.title,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (item.kind == PerformanceNotableKind.BEST_WIN) {
                                palette.success
                            } else {
                                palette.danger
                            },
                        )
                        Text(
                            text = item.headline,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = item.detail,
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                        )
                        if (item.playedAt.isNotEmpty()) {
                            Text(
                                text = AppFormat.dateTime(item.playedAt),
                                fontSize = 11.sp,
                                color = palette.textMuted,
                            )
                        }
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
    }
}

// MARK: - 最近 6 个月实力曲线（原生 Compose Canvas 柱状图 + 折线点）

@Composable
private fun MonthChartCard(
    chart: PerformanceMonthChart,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        CardTitle("最近 6 个月实力曲线")
        Spacer(modifier = Modifier.height(12.dp))

        if (chart.hasData) {
            PerformanceMonthCanvasChart(chart = chart)
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = PerformanceRules.monthFootnote,
                fontSize = 11.sp,
                color = palette.textMuted,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LegendSwatch(color = palette.brandStrong, text = "当月表现分", isBar = true)
                LegendSwatch(color = palette.info, text = "月末排位分", isBar = false)
            }
        } else {
            Text(
                text = "最近 6 个月还没有可画出曲线的排位记录",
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
private fun PerformanceMonthCanvasChart(
    chart: PerformanceMonthChart,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "最近 6 个月表现分与月末排位分" },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp),
        ) {
            val topPadding = 12.dp.toPx()
            val bottomPadding = 8.dp.toPx()
            val plotHeight = max(1f, size.height - topPadding - bottomPadding)
            val baseY = size.height - bottomPadding
            val gridColor = palette.border.copy(alpha = 0.5f)

            // 上、中、下三条水平刻度参考线
            for (fraction in listOf(0f, 0.5f, 1f)) {
                val y = topPadding + plotHeight * fraction
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = if (fraction == 1f) 1.dp.toPx() else 0.8.dp.toPx(),
                )
            }

            val count = max(chart.bars.size, 1)
            val slotWidth = size.width / count
            val barWidth = (slotWidth * 0.42f).coerceIn(10.dp.toPx(), 28.dp.toPx())
            val corner = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            val minBarPx = 4.dp.toPx()

            // 第一层：当月表现分柱
            chart.bars.forEachIndexed { index, bar ->
                if (bar.ratingValue != null) {
                    val ratio = (bar.heightPercent / 100.0).toFloat().coerceIn(0f, 1f)
                    val barHeight = max(minBarPx, plotHeight * ratio)
                    val centerX = index * slotWidth + slotWidth / 2f
                    drawRoundRect(
                        color = if (bar.isCurrent) AppTheme.primary else palette.brandStrong,
                        topLeft = Offset(centerX - barWidth / 2f, baseY - barHeight),
                        size = Size(barWidth, barHeight),
                        cornerRadius = corner,
                    )
                }
            }

            // 第二层：月末排位分连线（跨过缺失月份时不强行连接，仅相邻有效点连线）
            val dotPoints = chart.bars.mapIndexed { index, bar ->
                bar.dotPercent?.takeIf { bar.endRankScore > 0 }?.let { pct ->
                    val ratio = (pct / 100.0).toFloat().coerceIn(0f, 1f)
                    val centerX = index * slotWidth + slotWidth / 2f
                    val y = baseY - plotHeight * ratio
                    Offset(centerX, y)
                }
            }
            val lineColor = palette.info.copy(alpha = 0.55f)
            for (i in 0 until dotPoints.lastIndex) {
                val start = dotPoints[i]
                val end = dotPoints[i + 1]
                if (start != null && end != null) {
                    drawLine(
                        color = lineColor,
                        start = start,
                        end = end,
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }

            // 第三层：月末排位分圆点（附带卡片底色描边环，确保叠加在金色柱上依然清晰）
            val outerRadius = 5.5.dp.toPx()
            val innerRadius = 4.dp.toPx()
            dotPoints.forEach { point ->
                if (point != null) {
                    drawCircle(color = palette.card, radius = outerRadius, center = point)
                    drawCircle(color = palette.info, radius = innerRadius, center = point)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            chart.bars.forEach { bar ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = if (bar.isCurrent) "本月" else bar.label,
                        fontSize = 10.sp,
                        color = palette.textMuted,
                        maxLines = 1,
                    )
                    Text(
                        text = bar.ratingText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (bar.status == PerformanceMonthStatus.READY) {
                            palette.textPrimary
                        } else {
                            palette.textMuted
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (bar.note.isNotEmpty()) {
                        Text(
                            text = bar.note,
                            fontSize = 9.sp,
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendSwatch(
    color: Color,
    text: String,
    isBar: Boolean,
) {
    val palette = LocalAppPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (isBar) {
            Box(
                modifier = Modifier
                    .width(8.dp)
                    .height(10.dp)
                    .background(color, RoundedCornerShape(2.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(color, CircleShape),
            )
        }
        Text(
            text = text,
            fontSize = 11.sp,
            color = palette.textMuted,
        )
    }
}

@Composable
private fun CardTitle(text: String) {
    val palette = LocalAppPalette.current
    Text(
        text = text,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        color = palette.textPrimary,
    )
}
