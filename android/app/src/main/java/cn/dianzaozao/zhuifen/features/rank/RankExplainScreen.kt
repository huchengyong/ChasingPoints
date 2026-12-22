package cn.dianzaozao.zhuifen.features.rank

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.core.domain.CdnAsset
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.domain.GameTypeOption
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.RemoteImage
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/** 段位说明：当前段位英雄卡、段位之路与计分规则，1:1 复刻 iOS `RankExplainView.swift`。 */
@Composable
fun RankExplainScreen(
    session: SessionStore,
    gameType: Int,
    onBack: () -> Unit,
    model: RankExplainModel? = null,
    modifier: Modifier = Modifier,
    onOpenLogin: () -> Unit = {},
    onOpenVitalityChaseRules: () -> Unit = {},
    toast: ToastCenter? = null,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val resolvedModel = remember(model, session, gameType) {
        model ?: RankExplainModel(session = session, gameType = gameType)
    }
    val state by resolvedModel.state.collectAsState()
    val identity by session.identity.collectAsState()
    var isRuleDetailsOpen by remember { mutableStateOf(false) }

    LaunchedEffect(resolvedModel) {
        resolvedModel.loadIfNeeded()
    }

    LaunchedEffect(resolvedModel, identity) {
        resolvedModel.reloadForIdentityChange()
    }

    LaunchedEffect(state.notice, toast) {
        val currentNotice = state.notice
        if (currentNotice != null && toast != null) {
            toast.show(currentNotice)
            resolvedModel.clearNotice()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        RankExplainTopBar(onBack = onBack)

        GameTypeTabsBar(
            currentGameType = state.currentGameType,
            isRefreshing = state.isRefreshing,
            onSelectGameType = { selectedType ->
                scope.launch { resolvedModel.selectGameType(selectedType) }
            },
        )

        val inlineNotice = if (toast == null) state.notice else null
        if (!inlineNotice.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.brandTint)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = inlineNotice,
                    fontSize = 12.sp,
                    color = palette.brandStrong,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "知道了",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.brandStrong,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { resolvedModel.clearNotice() }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val hero = state.heroModel
            when {
                identity == null -> {
                    StateMessageView(
                        icon = Icons.Rounded.Lock,
                        title = "登录后查看段位",
                        actionTitle = "去登录",
                        onAction = onOpenLogin,
                    )
                }
                state.isInitialLoading -> RankExplainLoadingState()
                state.isInitialError -> {
                    StateMessageView(
                        icon = Icons.Rounded.WarningAmber,
                        title = "段位数据加载失败",
                        detail = "请检查网络连接后重新加载",
                        actionTitle = "重新加载",
                        onAction = { scope.launch { resolvedModel.retry() } },
                    )
                }
                hero != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .navigationBarsPadding()
                            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RankHeroCard(
                            hero = hero,
                            gameTypeLabel = state.currentGameTypeLabel,
                        )
                        RankGrowthSection(steps = state.growthPath)
                        RankRulesSection(
                            rules = resolvedModel.rankRules,
                            isDetailsOpen = isRuleDetailsOpen,
                            onToggleDetails = { isRuleDetailsOpen = !isRuleDetailsOpen },
                            onOpenVitalityChaseRules = onOpenVitalityChaseRules,
                        )
                    }
                }
                else -> RankExplainLoadingState()
            }
        }
    }
}

@Composable
private fun RankExplainTopBar(onBack: () -> Unit) {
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
                text = "段位说明",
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
private fun GameTypeTabsBar(
    currentGameType: Int,
    isRefreshing: Boolean,
    onSelectGameType: (Int) -> Unit,
) {
    val palette = LocalAppPalette.current
    val barShape = RoundedCornerShape(14.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp)
            .clip(barShape)
            .background(palette.card)
            .border(width = 1.dp, color = palette.border, shape = barShape)
            .padding(4.dp),
    ) {
        GameTypeCatalog.ordered.forEach { option ->
            GameTypeTabItem(
                option = option,
                isActive = currentGameType == option.value,
                isPending = isRefreshing && currentGameType == option.value,
                onClick = { onSelectGameType(option.value) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun GameTypeTabItem(
    option: GameTypeOption,
    isActive: Boolean,
    isPending: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val itemShape = RoundedCornerShape(10.dp)
    val bgModifier = if (isActive) {
        Modifier.background(
            brush = Brush.linearGradient(
                colors = listOf(palette.gradientStart, palette.gradientEnd),
                start = Offset.Zero,
                end = Offset.Infinite,
            ),
            shape = itemShape,
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .height(34.dp)
            .alpha(if (isPending) 0.72f else 1f)
            .clip(itemShape)
            .then(bgModifier)
            .semantics { selected = isActive }
            .clickable(role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = option.label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isActive) AppTheme.onPrimary else palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RankExplainLoadingState() {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = AppTheme.primary)
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "加载中...",
            fontSize = 13.sp,
            color = palette.textMuted,
        )
    }
}

@Composable
private fun RankHeroCard(
    hero: RankHeroModel,
    gameTypeLabel: String,
) {
    val cardShape = RoundedCornerShape(19.dp)
    val gradientColors = RankHeroPalette.gradient(hero.level)
    val accentColor = RankHeroPalette.accent(hero.level)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(
                brush = Brush.linearGradient(
                    colors = gradientColors,
                    start = Offset.Zero,
                    end = Offset.Infinite,
                ),
            ),
    ) {
        // 顶部右上光晕与装饰环，对应 iOS RankExplainView heroCard。
        Canvas(modifier = Modifier.matchParentSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accentColor, Color.Transparent),
                    center = Offset(size.width - 20.dp.toPx(), 10.dp.toPx()),
                    radius = 120.dp.toPx(),
                ),
                radius = 120.dp.toPx(),
                center = Offset(size.width - 20.dp.toPx(), 10.dp.toPx()),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.10f),
                radius = 97.5.dp.toPx(),
                center = Offset(size.width - 12.dp.toPx(), 14.dp.toPx()),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "$gameTypeLabel · 当前段位",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                    Text(
                        text = hero.name,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = hero.rankScore.toString(),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Text(
                            text = "排位分",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.82f),
                            modifier = Modifier.padding(bottom = 1.dp),
                        )
                    }
                    if (hero.placementRemaining > 0) {
                        Text(
                            text = "定级赛 · 还剩 ${hero.placementRemaining} 场",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = RankHeroPalette.placementText,
                            modifier = Modifier
                                .padding(top = 3.dp)
                                .clip(CircleShape)
                                .background(RankHeroPalette.placementText.copy(alpha = 0.14f))
                                .border(
                                    width = 1.dp,
                                    color = RankHeroPalette.placementText.copy(alpha = 0.40f),
                                    shape = CircleShape,
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    if (hero.chaseGapHint.isNotEmpty()) {
                        Text(
                            text = hero.chaseGapHint,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier
                                .padding(top = 3.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }

                RemoteImage(
                    url = CdnAsset.urlFor(hero.icon),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(96.dp),
                )
            }

            if (hero.isMax) {
                RankHeroProgressBlock(
                    title = null,
                    value = "MAX",
                    percent = 100,
                    pill = "已达最高段位",
                )
            } else {
                RankHeroProgressBlock(
                    title = "晋级${hero.nextName.orEmpty()}",
                    value = "${hero.earned ?: 0} / ${hero.span ?: 0}",
                    percent = hero.progressPercent,
                    pill = "还差 ${hero.remaining ?: 0} 分",
                )
            }
        }
    }
}

@Composable
private fun RankHeroProgressBlock(
    title: String?,
    value: String,
    percent: Int,
    pill: String,
) {
    val fraction = (percent.coerceIn(0, 100)) / 100f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HorizontalDivider(thickness = 1.dp, color = Color.White.copy(alpha = 0.14f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (title != null) {
                Text(
                    text = title,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.78f),
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = value,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.16f)),
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(
                            brush = Brush.horizontalGradient(
                                colors = listOf(RankHeroPalette.progressStart, Color.White),
                            ),
                        ),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Text(
                text = pill,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = RankHeroPalette.placementText,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.10f))
                    .border(
                        width = 1.dp,
                        color = Color.White.copy(alpha = 0.16f),
                        shape = CircleShape,
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun RankGrowthSection(steps: List<RankGrowthStep>) {
    val palette = LocalAppPalette.current
    val cardShape = RoundedCornerShape(17.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(palette.card)
            .border(width = 1.dp, color = palette.border, shape = cardShape)
            .padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = "段位之路",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )
            Text(
                text = "达到对应排位分即可晋级",
                fontSize = 11.sp,
                color = palette.textMuted,
            )
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            // 贯穿 6 个段位节点的竖向时间线。
            if (steps.size > 1) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .padding(start = 13.dp, top = 26.dp, bottom = 26.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(palette.border),
                    )
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                steps.forEach { step ->
                    RankGrowthStepRow(step = step)
                }
            }
        }
    }
}

@Composable
private fun RankGrowthStepRow(step: RankGrowthStep) {
    val palette = LocalAppPalette.current
    val isCurrent = step.state == RankGrowthState.CURRENT
    val isReached = step.state == RankGrowthState.REACHED
    val rowShape = RoundedCornerShape(13.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(if (isCurrent) palette.brandTint else Color.Transparent)
            .then(
                if (isCurrent) {
                    Modifier.border(
                        width = 1.dp,
                        color = palette.brandStrong.copy(alpha = 0.32f),
                        shape = rowShape,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 7.dp, vertical = 6.dp)
            .height(44.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.width(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            val dotSize = if (isCurrent) 12.dp else 9.dp
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(if (isCurrent || isReached) AppTheme.primary else palette.card)
                    .border(
                        width = 2.dp,
                        color = if (isCurrent || isReached) AppTheme.primary else palette.border,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (isReached) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(7.dp),
                    )
                }
            }
        }

        RemoteImage(
            url = CdnAsset.urlFor(step.icon),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(40.dp)
                .alpha(if (isCurrent || isReached) 1f else 0.58f),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = step.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (isCurrent || palette.isDark) palette.textPrimary else palette.textSecondary,
            )
            Text(
                text = step.rangeText,
                fontSize = 11.sp,
                color = palette.textMuted,
            )
        }

        Text(
            text = step.stateText,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isCurrent) palette.brandStrong else palette.textMuted,
            modifier = Modifier.widthIn(min = 40.dp),
        )
    }
}

@Composable
private fun RankRulesSection(
    rules: RankRules,
    isDetailsOpen: Boolean,
    onToggleDetails: () -> Unit,
    onOpenVitalityChaseRules: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val cardShape = RoundedCornerShape(17.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(palette.card)
            .border(width = 1.dp, color = palette.border, shape = cardShape)
            .padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "段位分怎么算？",
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
        )

        if (rules.notice.isNotEmpty()) {
            val noticeShape = RoundedCornerShape(9.dp)
            Text(
                text = rules.notice,
                fontSize = 11.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.brandStrong,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(noticeShape)
                    .background(palette.brandTint)
                    .border(
                        width = 1.dp,
                        color = palette.brandStrong.copy(alpha = 0.36f),
                        shape = noticeShape,
                    )
                    .padding(horizontal = 10.dp, vertical = 9.dp),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            rules.summaryStats.forEach { stat ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(palette.subtle)
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = stat.value,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.brandStrong,
                        maxLines = 1,
                    )
                    Text(
                        text = stat.label,
                        fontSize = 10.sp,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.brandTint),
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(AppTheme.primary),
            )
            Text(
                text = rules.note,
                fontSize = 11.5.sp,
                lineHeight = 17.sp,
                color = palette.textSecondary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            )
        }

        val toggleShape = RoundedCornerShape(11.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(toggleShape)
                .background(palette.card)
                .border(
                    width = 1.dp,
                    color = palette.brandStrong.copy(alpha = 0.28f),
                    shape = toggleShape,
                )
                .semantics {
                    stateDescription = if (isDetailsOpen) "已展开" else "已收起"
                }
                .clickable(role = Role.Button, onClick = onToggleDetails),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isDetailsOpen) "收起完整计分规则" else "查看完整计分规则",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = palette.brandStrong,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = if (isDetailsOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = palette.brandStrong,
                modifier = Modifier.size(16.dp),
            )
        }

        if (isDetailsOpen) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(thickness = 1.dp, color = palette.border)
                rules.detailRows.forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = row.title,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textSecondary,
                            modifier = Modifier.width(72.dp),
                        )
                        Text(
                            text = row.description,
                            fontSize = 11.sp,
                            lineHeight = 17.sp,
                            color = palette.textSecondary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = palette.border)
                }

                Spacer(modifier = Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            brush = Brush.linearGradient(
                                colors = listOf(RankHeroPalette.exampleStart, RankHeroPalette.exampleEnd),
                                start = Offset.Zero,
                                end = Offset.Infinite,
                            ),
                        )
                        .padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = rules.example.title,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = RankHeroPalette.exampleTitle,
                    )
                    Text(
                        text = rules.example.formula,
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = Color.White,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .height(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(palette.brandTint)
                .clickable(role = Role.Button, onClick = onOpenVitalityChaseRules),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "查看活力值与追分值说明",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.brandStrong,
            )
        }
    }
}

/** 段位英雄卡随段位变化的渐变与深色文字色，取值对齐 iOS `RankHeroPalette`。 */
private object RankHeroPalette {
    val placementText = Color(0xFFFFF1BD)
    val progressStart = Color(0xFFFFE28A)
    val exampleTitle = Color(0xFFFFE49A)
    val exampleStart = Color(0xFF2B230F)
    val exampleEnd = Color(0xFF664909)

    fun gradient(level: Int): List<Color> = when (level) {
        1 -> listOf(Color(0xFF17140D), Color(0xFF4A291A), Color(0xFF8A4D2A))
        2 -> listOf(Color(0xFF111827), Color(0xFF243A55), Color(0xFF3D6485))
        3 -> listOf(Color(0xFF17140D), Color(0xFF4C3608), Color(0xFF8F6507))
        4 -> listOf(Color(0xFF101827), Color(0xFF153963), Color(0xFF236998))
        5 -> listOf(Color(0xFF141327), Color(0xFF24234F), Color(0xFF433B82))
        else -> listOf(Color(0xFF1B120B), Color(0xFF4C230C), Color(0xFF8F5207))
    }

    fun accent(level: Int): Color = when (level) {
        1 -> Color(0xFFDE8F5B).copy(alpha = 0.30f)
        2 -> Color(0xFFCFE6FF).copy(alpha = 0.28f)
        3 -> Color(0xFFFFD75B).copy(alpha = 0.30f)
        4 -> Color(0xFF9EDCFF).copy(alpha = 0.28f)
        5 -> Color(0xFFAEB9FF).copy(alpha = 0.28f)
        else -> Color(0xFFFFCC66).copy(alpha = 0.32f)
    }
}
