package cn.dianzaozao.zhuifen.features.match.replay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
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
import cn.dianzaozao.zhuifen.features.match.rules.ReplayFrameView
import cn.dianzaozao.zhuifen.features.match.rules.ReplaySequenceItem
import cn.dianzaozao.zhuifen.features.match.rules.ReplaySummaryRow
import cn.dianzaozao.zhuifen.features.match.rules.ReplayTag
import cn.dianzaozao.zhuifen.features.match.rules.ReplayTrend
import cn.dianzaozao.zhuifen.features.match.rules.ReplayView
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlin.math.max
import kotlinx.coroutines.launch

/**
 * 单场复盘页，1:1 复刻小程序 `subPages/match/matchReplay.vue` 与 iOS `MatchReplayView.swift`。
 * 会员展示完整复盘与原生 Compose Canvas 趋势折线图；非会员锁定态仅展示局数与功能清单。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MatchReplayScreen(
    session: SessionStore,
    matchId: Long,
    navigator: AppNavigator,
    onBack: () -> Unit,
    model: MatchReplayModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val identity by session.identity.collectAsState()
    val resolvedModel = remember(model, session, matchId) {
        model ?: MatchReplayModel(session = session, matchId = matchId)
    }
    val uiState by resolvedModel.state.collectAsState()

    LaunchedEffect(resolvedModel, identity) {
        if (resolvedModel.skipAutoLoad) return@LaunchedEffect
        resolvedModel.load()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .navigationBarsPadding(),
    ) {
        // 顶部导航栏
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
                    text = "单场复盘",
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

        if (identity == null && !resolvedModel.skipAutoLoad) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "登录后查看单场复盘",
                actionTitle = "去登录",
                onAction = { navigator.openLogin() },
                modifier = Modifier.weight(1f),
            )
        } else {
            when (val phase = uiState.phase) {
                MatchReplayModel.Phase.Loading -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(
                            color = AppTheme.primary,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(32.dp),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "加载单场复盘...",
                            fontSize = 14.sp,
                            color = palette.textSecondary,
                        )
                    }
                }

                is MatchReplayModel.Phase.Failed -> {
                    val feedback = phase.failure.feedback(resource = "单场复盘")
                    StateMessageView(
                        icon = Icons.Rounded.Info,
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
                        modifier = Modifier.weight(1f),
                    )
                }

                is MatchReplayModel.Phase.Loaded -> {
                    val view = phase.view
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 16.dp)
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        val refreshFailure = uiState.refreshFailure
                        if (refreshFailure != null) {
                            ReplayRefreshBanner(
                                message = refreshFailure.feedback(resource = "单场复盘").description,
                                onRetry = { scope.launch { resolvedModel.retry() } },
                            )
                        }
                        if (view.locked) {
                            ReplayLockedContent(
                                view = view,
                                onOpenMemberCenter = { navigator.open(AppRoute.MemberCenter) },
                            )
                        } else {
                            ReplayUnlockedContent(view = view)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReplayRefreshBanner(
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
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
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
                .clickable(onClick = onRetry)
                .padding(horizontal = 4.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun ReplayLockedContent(
    view: ReplayView,
    onOpenMemberCenter: () -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "会员权益",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp,
                color = palette.brandStrong,
            )
            Text(
                text = "单场复盘",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )
            Text(
                text = if (view.wholeMatch) {
                    "回看这场九球追分的整场走势、双方得分构成与犯规。"
                } else {
                    "回看这场${view.gameTypeLabel}每一局的走势、关键局和胜局方式。"
                },
                fontSize = 13.sp,
                color = palette.textSecondary,
            )
            if (!view.wholeMatch) {
                Text(
                    text = "这场共打了 ${view.frameCount.toString()} 局",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.brandStrong,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }

    AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ReplayCardTitle("完整复盘包含")
            view.features.orEmpty().forEach { feature ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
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
            if (view.showPurchase) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AppPillButton(
                        text = "开通会员",
                        onClick = onOpenMemberCenter,
                    )
                }
            } else {
                Text(
                    text = "完整复盘为会员权益",
                    fontSize = 12.sp,
                    color = palette.textMuted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplayUnlockedContent(
    view: ReplayView,
) {
    val palette = LocalAppPalette.current
    val tnumStyle = TextStyle(fontFeatureSettings = "tnum")

    // Hero 总览卡
    AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = view.title.orEmpty(),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.brandStrong,
            )
            Text(
                text = view.scoreText.orEmpty(),
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                style = tnumStyle,
            )
            Text(
                text = if (view.wholeMatch) {
                    "左为我，右为对手"
                } else {
                    "共 ${view.frameCount.toString()} 局 · 左为我，右为对手"
                },
                fontSize = 12.sp,
                color = palette.textSecondary,
            )
        }
    }

    val notice = view.notice.orEmpty()
    if (notice.isNotEmpty()) {
        Text(
            text = notice,
            fontSize = 12.sp,
            color = palette.textSecondary,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(palette.brandTint)
                .padding(10.dp),
        )
    }

    val keyFrames = view.keyFrames.orEmpty()
    if (keyFrames.isNotEmpty()) {
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ReplayCardTitle("关键局")
                keyFrames.forEach { frame ->
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = frame.title,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary,
                            )
                            frame.tags.forEach { tag ->
                                ReplayTagChip(tag = tag)
                            }
                        }
                        Text(
                            text = keyDetailText(frame),
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                        )
                    }
                }
            }
        }
    }

    val summaryRows = view.summaryRows.orEmpty()
    if (summaryRows.isNotEmpty()) {
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ReplayCardTitle("整场数据")
                ReplayCompareTable(rows = summaryRows, labelHead = "")
            }
        }
    }

    val sequence = view.sequence.orEmpty()
    if (sequence.isNotEmpty()) {
        ReplaySequenceCard(
            sequence = sequence,
            winTypeRows = view.winTypeRows.orEmpty(),
        )
    }

    val frames = view.frames.orEmpty()
    if (frames.isNotEmpty()) {
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ReplayCardTitle(if (view.wholeMatch) "得分走势" else "每局详情")
                frames.forEachIndexed { index, frame ->
                    if (index > 0) {
                        HorizontalDivider(thickness = 1.dp, color = palette.border)
                    }
                    ReplayFrameBlock(frame = frame)
                }
            }
        }
    }

    if (view.empty == true) {
        Text(
            text = if (view.wholeMatch) "这场对局没有可展示的得分走势" else "这场对局没有可展示的局记录",
            fontSize = 12.sp,
            color = palette.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplaySequenceCard(
    sequence: List<ReplaySequenceItem>,
    winTypeRows: List<ReplaySummaryRow>,
) {
    val palette = LocalAppPalette.current
    val tnumStyle = TextStyle(fontFeatureSettings = "tnum")
    AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ReplayCardTitle("逐局胜负")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                sequence.forEach { item ->
                    val isMine = item.winner == "me"
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (isMine) AppTheme.primary else palette.subtle),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = item.frameNo.toString(),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isMine) AppTheme.onPrimary else palette.textSecondary,
                            style = tnumStyle,
                        )
                    }
                }
            }
            Text(
                text = "金色为我赢，灰色为对手赢",
                fontSize = 11.sp,
                color = palette.textMuted,
            )
            if (winTypeRows.isNotEmpty()) {
                ReplayCompareTable(
                    rows = winTypeRows,
                    labelHead = "胜局方式",
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplayFrameBlock(
    frame: ReplayFrameView,
) {
    val palette = LocalAppPalette.current
    val tnumStyle = TextStyle(fontFeatureSettings = "tnum")
    val winnerColor = when (frame.winner) {
        "me" -> palette.brandStrong
        "opponent" -> palette.textSecondary
        else -> palette.textMuted
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = frame.title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            Text(
                text = frame.winnerText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = winnerColor,
            )
            if (frame.scoreText.isNotEmpty()) {
                Text(
                    text = frame.scoreText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    style = tnumStyle,
                )
            }
            if (frame.winTypeText.isNotEmpty()) {
                Text(
                    text = frame.winTypeText,
                    fontSize = 11.sp,
                    color = palette.brandStrong,
                )
            }
            frame.tags.forEach { tag ->
                ReplayTagChip(tag = tag)
            }
        }

        val meta = listOf(frame.durationText, frame.deficitText).filter { it.isNotEmpty() }
        if (meta.isNotEmpty()) {
            Text(
                text = meta.joinToString(" · "),
                fontSize = 11.sp,
                color = palette.textMuted,
            )
        }

        if (frame.trend.hasData) {
            ReplayTrendChart(trend = frame.trend)
        }

        frame.details.forEach { detail ->
            ReplayCompareRow(
                label = detail.label,
                mine = detail.mine,
                opponent = detail.opponent,
                small = true,
            )
        }
    }
}

/**
 * 原生 Compose `Canvas` 得分走势折线 + 零轴柱状图：
 * 零轴以上表示我方领先（品牌金），以下表示对手领先（中性灰），叠加分差折线清晰反映反超与转折点。
 */
@Composable
private fun ReplayTrendChart(
    trend: ReplayTrend,
) {
    val palette = LocalAppPalette.current
    val upBarColor = palette.brandStrong.copy(alpha = 0.28f)
    val downBarColor = palette.textMuted.copy(alpha = 0.28f)
    val lineColor = palette.brandStrong
    val axisColor = palette.border
    val upDotColor = palette.brandStrong
    val downDotColor = palette.textMuted
    val cardColor = palette.card

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp),
        ) {
            val columns = trend.columns
            if (columns.isEmpty() || size.width <= 0f || size.height <= 0f) return@Canvas

            val midY = size.height / 2f
            val halfHeight = (size.height / 2f - 4.dp.toPx()).coerceAtLeast(4f)
            val axisStroke = 1.dp.toPx()

            // 1. 零分基准横轴
            drawLine(
                color = axisColor,
                start = Offset(0f, midY),
                end = Offset(size.width, midY),
                strokeWidth = axisStroke,
            )

            val count = columns.size
            val slotWidth = size.width / count.toFloat()
            val barWidth = (slotWidth * 0.52f).coerceIn(2.dp.toPx(), 12.dp.toPx())
            val barCorner = CornerRadius(barWidth / 2f, barWidth / 2f)

            val linePath = Path()
            val points = ArrayList<Pair<Offset, String>>(count)

            columns.forEachIndexed { index, column ->
                val centerX = slotWidth * (index + 0.5f)
                val fraction = (column.heightPercent.coerceIn(0.0, 100.0) / 100.0).toFloat()
                val magnitude = max(2.dp.toPx(), fraction * halfHeight)
                val pointY = when (column.direction) {
                    "up" -> {
                        val top = midY - magnitude
                        drawRoundRect(
                            color = upBarColor,
                            topLeft = Offset(centerX - barWidth / 2f, top),
                            size = Size(barWidth, magnitude),
                            cornerRadius = barCorner,
                        )
                        top
                    }
                    "down" -> {
                        drawRoundRect(
                            color = downBarColor,
                            topLeft = Offset(centerX - barWidth / 2f, midY),
                            size = Size(barWidth, magnitude),
                            cornerRadius = barCorner,
                        )
                        midY + magnitude
                    }
                    else -> midY
                }
                val pt = Offset(centerX, pointY)
                points.add(pt to column.direction)
                if (index == 0) {
                    linePath.moveTo(pt.x, pt.y)
                } else {
                    linePath.lineTo(pt.x, pt.y)
                }
            }

            // 2. 分差走势折线
            if (points.size >= 2) {
                drawPath(
                    path = linePath,
                    color = lineColor,
                    style = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }

            // 3. 节点圆点（点数不多时绘制全部，点数密集时绘制首尾与局部极值点保持清爽）
            val dotRadius = 2.75.dp.toPx()
            val showAllDots = points.size <= 24
            points.forEachIndexed { index, (pt, direction) ->
                val isEdge = index == 0 || index == points.lastIndex
                if (showAllDots || isEdge) {
                    val dotColor = if (direction == "down") downDotColor else upDotColor
                    drawCircle(color = cardColor, radius = dotRadius + 1.dp.toPx(), center = pt)
                    drawCircle(color = dotColor, radius = dotRadius, center = pt)
                }
            }
        }

        Text(
            text = "向上为我领先，向下为对手领先（最大分差 ${trend.maxAbs.toString()}）",
            fontSize = 11.sp,
            color = palette.textMuted,
        )
    }
}

@Composable
private fun ReplayCompareTable(
    rows: List<ReplaySummaryRow>,
    labelHead: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "我",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textMuted,
                textAlign = TextAlign.Start,
                modifier = Modifier.width(52.dp),
            )
            Text(
                text = labelHead,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "对手",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textMuted,
                textAlign = TextAlign.End,
                modifier = Modifier.width(52.dp),
            )
        }
        rows.forEach { row ->
            ReplayCompareRow(
                label = row.label,
                mine = row.mine,
                opponent = row.opponent,
                small = false,
            )
        }
    }
}

@Composable
private fun ReplayCompareRow(
    label: String,
    mine: String,
    opponent: String,
    small: Boolean,
) {
    val palette = LocalAppPalette.current
    val tnumStyle = TextStyle(fontFeatureSettings = "tnum")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = mine,
            fontSize = if (small) 12.sp else 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            style = tnumStyle,
            textAlign = TextAlign.Start,
            modifier = Modifier.width(52.dp),
        )
        Text(
            text = label,
            fontSize = if (small) 11.sp else 12.sp,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = opponent,
            fontSize = if (small) 12.sp else 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            style = tnumStyle,
            textAlign = TextAlign.End,
            modifier = Modifier.width(52.dp),
        )
    }
}

@Composable
private fun ReplayCardTitle(text: String) {
    val palette = LocalAppPalette.current
    Text(
        text = text,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = palette.textPrimary,
    )
}

@Composable
private fun ReplayTagChip(tag: ReplayTag) {
    val palette = LocalAppPalette.current
    Text(
        text = tag.label,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        color = palette.brandStrong,
        modifier = Modifier
            .clip(CircleShape)
            .background(palette.brandTint)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

private fun keyDetailText(frame: ReplayFrameView): String =
    listOf(frame.winnerText, frame.scoreText, frame.deficitText)
        .filter { it.isNotEmpty() }
        .joinToString(" · ")
