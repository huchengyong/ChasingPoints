package cn.dianzaozao.zhuifen.features.ranking

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.domain.GameTypeOption
import cn.dianzaozao.zhuifen.core.domain.MemberAvatarMetrics
import cn.dianzaozao.zhuifen.core.domain.MemberIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.ui.components.MemberAvatarView
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 排行榜：球种 Tab、前三领奖台、第 4 名起的列表与底部「我的排名」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RankingScreen(
    session: SessionStore,
    navigator: AppNavigator,
    onBack: () -> Unit,
    model: RankingModel? = null,
    modifier: Modifier = Modifier,
    toast: ToastCenter? = null,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, model) {
        model ?: RankingModel(session = session)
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
            activeModel.syncIdentity()
            activeModel.loadIfNeeded()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        RankingTopBar(onBack = onBack)

        Box(modifier = Modifier.weight(1f)) {
            when (val phase = uiState.phase) {
                RankingModel.Phase.Idle,
                RankingModel.Phase.Loading,
                -> RankingLoadingState()

                is RankingModel.Phase.Failed -> RankingFailureState(
                    failure = phase.failure,
                    onRetry = { scope.launch { activeModel.retry() } },
                    onBack = onBack,
                )

                RankingModel.Phase.Empty,
                RankingModel.Phase.Loaded,
                -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        RankingGameTypeTabs(
                            currentGameType = uiState.currentGameType,
                            onSelect = { gameType ->
                                scope.launch { activeModel.selectGameType(gameType) }
                            },
                        )

                        if (phase == RankingModel.Phase.Empty) {
                            StateMessageView(
                                icon = Icons.Rounded.EmojiEvents,
                                title = "暂无排行数据",
                                actionTitle = "发起PK",
                                onAction = { navigator.requestScan(isSignedIn = identity != null) },
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            PullToRefreshBox(
                                isRefreshing = uiState.isRefreshing,
                                onRefresh = { scope.launch { activeModel.refresh() } },
                                modifier = Modifier.weight(1f),
                            ) {
                                RankingLeaderboardList(
                                    uiState = uiState,
                                    onRetryRefresh = { scope.launch { activeModel.refresh() } },
                                    onLoadMore = { scope.launch { activeModel.loadMore() } },
                                    onItemClick = { toast?.show("对方隐藏战绩，无法查看") },
                                )
                            }
                        }
                    }
                }
            }
        }

        val myRanking = uiState.myRanking
        if (myRanking != null) {
            MyRankingCard(item = myRanking)
        }
    }
}

@Composable
private fun RankingTopBar(onBack: () -> Unit) {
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
                text = "排行榜",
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
private fun RankingLoadingState() {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = AppTheme.primary)
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "加载中...",
            fontSize = 14.sp,
            color = palette.textMuted,
        )
    }
}

@Composable
private fun RankingFailureState(
    failure: LoadFailure,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val feedback = failure.feedback(resource = "排行榜")
    StateMessageView(
        icon = Icons.Rounded.Info,
        title = feedback.title,
        detail = feedback.description,
        actionTitle = feedback.actionText,
        onAction = {
            if (feedback.retryable) onRetry() else onBack()
        },
    )
}

@Composable
private fun RankingGameTypeTabs(
    currentGameType: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (option in GameTypeCatalog.ordered) {
            RankingGameTypeTab(
                option = option,
                isActive = currentGameType == option.value,
                onClick = { onSelect(option.value) },
            )
        }
    }
}

@Composable
private fun RankingGameTypeTab(
    option: GameTypeOption,
    isActive: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val containerColor = if (isActive) palette.brandTint else palette.card
    val borderColor = if (isActive) palette.brandStrong.copy(alpha = 0.22f) else palette.border
    val textColor = if (isActive) palette.brandStrong else palette.textSecondary

    Surface(
        modifier = Modifier
            .height(36.dp)
            .clip(CircleShape)
            .semantics { selected = isActive }
            .clickable(role = Role.Tab, onClick = onClick),
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = option.label,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RankingLeaderboardList(
    uiState: RankingModel.UiState,
    onRetryRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onItemClick: (LeaderboardItem) -> Unit,
) {
    val lastId = uiState.list.lastOrNull()?.id

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val refreshFailure = uiState.refreshFailure
        if (refreshFailure != null) {
            item(key = "refresh-banner") {
                RankingRefreshBanner(
                    failure = refreshFailure,
                    onRetry = onRetryRefresh,
                )
            }
        }

        item(key = "podium") {
            RankingPodium(topThree = uiState.topThree)
        }

        items(
            items = uiState.list,
            key = { item -> "rank-${item.rank}-${item.userId}" },
        ) { item ->
            if (item.id == lastId && uiState.hasMore) {
                LaunchedEffect(lastId, uiState.page) {
                    onLoadMore()
                }
            }
            RankingRow(
                item = item,
                onClick = { onItemClick(item) },
            )
        }
    }
}

@Composable
private fun RankingPodium(topThree: List<LeaderboardItem>) {
    val slots = remember(topThree) { PodiumSlot.build(topThree) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp, bottom = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 340.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            for (slot in slots) {
                RankingPodiumColumn(
                    slot = slot,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RankingPodiumColumn(
    slot: PodiumSlot,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val isFirst = slot.placement == "first"
    val user = slot.user

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (user != null) {
            if (isFirst) {
                Box(
                    modifier = Modifier
                        .height(18.dp)
                        .offset(y = 6.dp)
                        .zIndex(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WorkspacePremium,
                        contentDescription = null,
                        tint = AppTheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            val avatarBoxSize = if (isFirst) 112.dp else 80.dp
            val rankBadgeSize = if (isFirst) 32.dp else 24.dp
            val memberIdentity = MemberIdentity.resolve(
                vipLevel = user.vipLevel ?: 0,
                rankLevel = user.rankLevel,
            )
            val avatarMetrics = MemberAvatarMetrics.resolve(
                size = avatarBoxSize.value,
                fitFrame = true,
                hasFrame = memberIdentity.frameUrl != null,
            )
            // 有 VIP 徽章时将名次圆章严格置于 VIP 徽章下方留出 4dp 间距，避免重叠遮挡；
            // 无 VIP 徽章时轻叠头像底缘，保持有/无 VIP 时的领奖台视觉高度一致。
            val rankBadgeTopDp = if (memberIdentity.showBadge) {
                val avatarBottom = (avatarMetrics.boxSize + avatarMetrics.avatarSize) / 2f
                val vipBottom = avatarBottom + avatarMetrics.badgeHeight * 0.35f
                vipBottom + 4f
            } else {
                avatarMetrics.boxSize - rankBadgeSize.value * 0.35f
            }
            val avatarContainerHeight = maxOf(avatarMetrics.boxSize, rankBadgeTopDp + rankBadgeSize.value).dp

            Box(
                modifier = Modifier
                    .padding(bottom = 4.dp)
                    .height(avatarContainerHeight)
                    .zIndex(2f),
                contentAlignment = Alignment.TopCenter,
            ) {
                MemberAvatarView(
                    avatar = user.avatar,
                    userId = user.userId,
                    vipLevel = user.vipLevel ?: 0,
                    rankLevel = user.rankLevel,
                    size = avatarBoxSize,
                    fitFrame = true,
                )
                Box(
                    modifier = Modifier
                        .padding(top = rankBadgeTopDp.dp)
                        .size(rankBadgeSize)
                        .clip(CircleShape)
                        .background(AppTheme.rankMedalBackground(slot.rank, palette)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = slot.rank.toString(),
                        fontSize = if (isFirst) 16.sp else 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppTheme.rankMedalForeground(slot.rank, palette),
                    )
                }
            }

            Text(
                text = user.nickname.ifEmpty { "球手" },
                fontSize = if (isFirst) 18.sp else 16.sp,
                fontWeight = if (isFirst) FontWeight.Bold else FontWeight.Medium,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            Text(
                text = "${user.rankScore}分",
                fontSize = if (isFirst) 16.sp else 14.sp,
                color = palette.textSecondary,
                maxLines = 1,
            )
        }

        RankingPodiumBase(slot = slot, isFirst = isFirst)
    }
}

@Composable
private fun RankingPodiumBase(
    slot: PodiumSlot,
    isFirst: Boolean,
) {
    val palette = LocalAppPalette.current
    val baseHeight = when (slot.placement) {
        "first" -> 100.dp
        "third" -> 80.dp
        else -> 70.dp
    }
    val horizontalInset = if (slot.placement == "second" || slot.placement == "third") 4.dp else 0.dp
    val shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)
    val titleColor = podiumBaseTitleColor(slot.placement, palette)
    val subtitleColor = podiumBaseSubtitleColor(slot.placement, palette)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalInset)
            .height(baseHeight)
            .clip(shape)
            .background(podiumBaseBrush(slot.placement, palette)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val user = slot.user
        if (user != null) {
            Text(
                text = user.rankName,
                fontSize = if (isFirst) 18.sp else 15.sp,
                fontWeight = if (isFirst) FontWeight.ExtraBold else FontWeight.SemiBold,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "胜率 ${user.winRate}%",
                fontSize = if (isFirst) 12.sp else 11.sp,
                color = subtitleColor,
                maxLines = 1,
            )
        }
    }
}

private fun podiumBaseBrush(placement: String, palette: AppPalette): Brush = when (placement) {
    "first" -> Brush.linearGradient(
        colors = listOf(palette.gradientStart, palette.gradientEnd),
        start = Offset.Zero,
        end = Offset.Infinite,
    )

    "third" -> SolidColor(
        if (palette.isDark) Color(0xFF8C5A2E) else AppTheme.rankBronze,
    )

    else -> if (palette.isDark) {
        SolidColor(palette.border)
    } else {
        Brush.linearGradient(
            colors = listOf(AppTheme.rankSilverStart, AppTheme.rankSilverEnd),
            start = Offset.Zero,
            end = Offset.Infinite,
        )
    }
}

private fun podiumBaseTitleColor(placement: String, palette: AppPalette): Color = when (placement) {
    // 品牌金渐变底使用 brand-on-primary 保证亮/暗模式对比度 ≥ 4.5:1（DESIGN.md 3.1）。
    "first" -> AppTheme.onPrimary
    "second" -> if (palette.isDark) palette.textPrimary else AppTheme.rankSilverForeground
    "third" -> if (palette.isDark) Color.White else AppTheme.onPrimary
    else -> palette.textPrimary
}

private fun podiumBaseSubtitleColor(placement: String, palette: AppPalette): Color = when (placement) {
    "first" -> AppTheme.onPrimary.copy(alpha = 0.82f)
    "second" -> if (palette.isDark) palette.textSecondary else AppTheme.rankSilverForeground.copy(alpha = 0.85f)
    "third" -> if (palette.isDark) Color.White.copy(alpha = 0.92f) else AppTheme.onPrimary.copy(alpha = 0.82f)
    else -> palette.textSecondary
}

@Composable
private fun RankingRow(
    item: LeaderboardItem,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(8.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = palette.card,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = item.rank.toString(),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(24.dp),
            )

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MemberAvatarView(
                    avatar = item.avatar,
                    userId = item.userId,
                    vipLevel = item.vipLevel ?: 0,
                    rankLevel = item.rankLevel,
                    size = 48.dp,
                    reserveFrame = true,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = item.nickname.ifEmpty { "球手" },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${item.rankName} | ${item.rankScore}分",
                        fontSize = 14.sp,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Text(
                text = "胜率 ${item.winRate}%",
                fontSize = 14.sp,
                color = palette.textSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MyRankingCard(item: LeaderboardItem) {
    val palette = LocalAppPalette.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.card)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(thickness = 1.dp, color = palette.border)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (item.rank > 0) item.rank.toString() else "-",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(24.dp),
            )

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MemberAvatarView(
                    avatar = item.avatar,
                    userId = item.userId,
                    vipLevel = item.vipLevel ?: 0,
                    rankLevel = item.rankLevel,
                    size = 40.dp,
                    reserveFrame = true,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = if (item.rank > 0) "我的排名" else "暂未上榜",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.textPrimary,
                        maxLines = 1,
                    )
                    Text(
                        text = if (item.rank > 0) item.rankName else "打一场排位赛即可上榜",
                        fontSize = 14.sp,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 未上榜时左侧已写「暂未上榜」，右侧不再重复。
            if (item.rank > 0) {
                Text(
                    text = "${item.rankScore}分",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.textPrimary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun RankingRefreshBanner(
    failure: LoadFailure,
    onRetry: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val feedback = failure.feedback(resource = "排行榜")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(7.dp))
            .background(AppTheme.danger.copy(alpha = 0.10f))
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = feedback.description,
            fontSize = 12.sp,
            color = palette.danger,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "重试",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.danger,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onRetry)
                .padding(horizontal = 4.dp, vertical = 2.dp),
        )
    }
}
