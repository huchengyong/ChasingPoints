package cn.dianzaozao.zhuifen.features.news

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.WorkspacePremium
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.RemoteImage
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 赛事详情：头部、冠军、赛程分栏与按天分组的对阵，逐条对应 `subPages/tournament/detail.vue` 与 iOS `NewsDetailView.swift`。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun NewsDetailScreen(
    session: SessionStore,
    eventId: Long,
    onBack: () -> Unit,
    model: SaiXunDetailModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val resolvedModel = remember(model, session, eventId) {
        model ?: SaiXunDetailModel(session = session, eventId = eventId)
    }

    val identity by session.identity.collectAsState()
    val uiState by resolvedModel.state.collectAsState()
    val listState = rememberLazyListState()

    var previousIdentity by remember(resolvedModel) { mutableStateOf(identity) }

    LaunchedEffect(resolvedModel) {
        resolvedModel.loadIfNeeded()
        if (!resolvedModel.skipAutoRefresh) {
            resolvedModel.refreshDisplay()
            // 页面离开时协程取消，定时刷新随之停止。
            resolvedModel.runAutoRefresh()
        }
    }

    LaunchedEffect(resolvedModel, identity) {
        if (identity != previousIdentity) {
            previousIdentity = identity
            resolvedModel.reloadForIdentityChange()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        NewsDetailTopBar(onBack = onBack)

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { scope.launch { resolvedModel.refresh() } },
            modifier = Modifier.fillMaxSize(),
        ) {
            when (val phase = uiState.phase) {
                SaiXunDetailModel.Phase.Idle,
                SaiXunDetailModel.Phase.Loading,
                -> NewsDetailSkeleton()

                is SaiXunDetailModel.Phase.Failed -> NewsDetailFailureState(
                    failure = phase.failure,
                    onRetry = { scope.launch { resolvedModel.retry() } },
                    onBack = onBack,
                )

                SaiXunDetailModel.Phase.Loaded -> {
                    val detail = uiState.detail
                    if (detail == null) {
                        NewsDetailSkeleton()
                    } else {
                        val activeTab = uiState.activeScheduleTab
                        val visibleDays = uiState.visibleDays
                        val lastVisibleMatchId = activeTab.matches
                            .take(uiState.scheduleRenderLimit)
                            .lastOrNull()
                            ?.id

                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding(),
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = 12.dp,
                                bottom = 24.dp,
                            ),
                        ) {
                            val refreshError = uiState.refreshError
                            if (!refreshError.isNullOrEmpty()) {
                                item(key = "refresh-error") {
                                    NewsRefreshBanner(
                                        message = refreshError,
                                        onRetry = { scope.launch { resolvedModel.retry() } },
                                        modifier = Modifier.padding(bottom = 10.dp),
                                    )
                                }
                            }

                            item(key = "header-card") {
                                DetailHeaderCard(detail = detail)
                            }

                            val champion = detail.champion
                            if (champion != null) {
                                item(key = "champion-card") {
                                    Box(modifier = Modifier.padding(top = 10.dp)) {
                                        DetailChampionCard(champion = champion)
                                    }
                                }
                            }

                            item(key = "schedule-heading") {
                                ScheduleHeaderRow(
                                    detail = detail,
                                    showScheduleTabs = uiState.showScheduleTabs,
                                    activeTabLabel = activeTab.label,
                                )
                            }

                            if (detail.rounds.isEmpty()) {
                                item(key = "schedule-empty") {
                                    ScheduleEmptyCard(message = "赛程待公布")
                                }
                            } else {
                                if (uiState.showScheduleTabs) {
                                    stickyHeader(key = "schedule-tabs") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(palette.page)
                                                .padding(vertical = 6.dp),
                                        ) {
                                            ScheduleTabsBar(
                                                tabs = detail.scheduleTabs,
                                                activeKey = activeTab.key,
                                                onSelectTab = { key ->
                                                    resolvedModel.selectScheduleTab(key)
                                                },
                                            )
                                        }
                                    }
                                }

                                if (activeTab.matches.isEmpty()) {
                                    item(key = "tab-empty") {
                                        ScheduleEmptyCard(
                                            message = if (activeTab.key == "ended") {
                                                "还没有已结束的比赛"
                                            } else {
                                                "本赛事的比赛已全部结束"
                                            },
                                        )
                                    }
                                } else {
                                    visibleDays.forEach { day ->
                                        item(key = "day-${activeTab.key}-${day.key}") {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 12.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = day.label,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = palette.textSecondary,
                                                    modifier = Modifier.padding(horizontal = 2.dp),
                                                )
                                                day.matches.forEach { match ->
                                                    MatchCard(match = match)
                                                    if (match.id == lastVisibleMatchId && uiState.hasMoreScheduleMatches) {
                                                        LaunchedEffect(lastVisibleMatchId, uiState.scheduleRenderLimit) {
                                                            resolvedModel.showMoreScheduleMatches()
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (detail.card.sourceText.isNotEmpty()) {
                                item(key = "source-footer") {
                                    Text(
                                        text = "数据来源：${detail.card.sourceText}",
                                        fontSize = 10.sp,
                                        color = palette.textMuted,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NewsDetailTopBar(onBack: () -> Unit) {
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
                text = "赛事详情",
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
private fun DetailHeaderCard(detail: SaiXunDetail) {
    val palette = LocalAppPalette.current
    val card = detail.card
    val shape = RoundedCornerShape(16.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card)
            .border(width = 1.dp, color = palette.border, shape = shape),
    ) {
        val coverUrl = (card.coverImage as? SaiXunImageSource.Remote)?.url
        if (card.hasCustomCover && coverUrl != null) {
            RemoteImage(
                url = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp),
                placeholder = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(palette.subtle),
                    )
                },
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(palette.gradientStart, palette.gradientEnd),
                        ),
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 14.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SaiXunStatusBadge(
                    tone = card.statusTone,
                    label = card.statusLabel,
                    showDot = card.statusTone == SaiXunStatusTone.LIVE,
                )
                Box(
                    modifier = Modifier
                        .height(20.dp)
                        .clip(CircleShape)
                        .background(palette.subtle)
                        .padding(horizontal = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = card.gameTypeText,
                        fontSize = 10.sp,
                        color = palette.textSecondary,
                    )
                }
            }

            Text(
                text = card.title,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                modifier = Modifier.padding(top = 9.dp),
            )

            if (card.originalTitle.isNotEmpty()) {
                Text(
                    text = card.originalTitle,
                    fontSize = 11.sp,
                    color = palette.textMuted,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }

            Column(
                modifier = Modifier.padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                DetailFactRow(
                    icon = Icons.Rounded.CalendarMonth,
                    text = if (detail.showTime) detail.timeText else detail.dateText,
                )
                if (detail.regionText.isNotEmpty()) {
                    DetailFactRow(
                        icon = Icons.Rounded.LocationOn,
                        text = detail.regionText,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailFactRow(
    icon: ImageVector,
    text: String,
) {
    val palette = LocalAppPalette.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.textMuted,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = text,
            fontSize = 12.sp,
            color = palette.textSecondary,
        )
    }
}

private val CHAMPION_GOLD = Color(0xFFF0C542)

@Composable
private fun DetailChampionCard(champion: SaiXunChampion) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(16.dp)
    val nameColor = if (palette.isDark) palette.textPrimary else Color.White
    val secondaryColor = if (palette.isDark) palette.textSecondary else Color.White.copy(alpha = 0.8f)

    val containerModifier = if (palette.isDark) {
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.subtle)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        AppTheme.primary.copy(alpha = 0.22f),
                        AppTheme.primary.copy(alpha = 0.04f),
                    ),
                    start = Offset.Zero,
                    end = Offset.Infinite,
                ),
            )
            .border(width = 1.dp, color = palette.border, shape = shape)
    } else {
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = palette.heroColors,
                    start = Offset.Zero,
                    end = Offset.Infinite,
                ),
            )
    }

    Row(
        modifier = containerModifier.padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SaiXunPlayerAvatar(
            source = champion.avatar,
            size = 60.dp,
            modifier = Modifier.border(
                width = 1.dp,
                color = AppTheme.primary.copy(alpha = 0.6f),
                shape = CircleShape,
            ),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.WorkspacePremium,
                    contentDescription = null,
                    tint = CHAMPION_GOLD,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = "冠军",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CHAMPION_GOLD,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SaiXunFlagView(flag = champion.flag)
                Text(
                    text = champion.name,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = nameColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (champion.subName.isNotEmpty()) {
                Text(
                    text = champion.subName,
                    fontSize = 11.sp,
                    color = secondaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = "决赛 ${champion.scoreText} 胜 ${champion.opponentName}",
                fontSize = 11.sp,
                color = secondaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ScheduleHeaderRow(
    detail: SaiXunDetail,
    showScheduleTabs: Boolean,
    activeTabLabel: String,
) {
    val palette = LocalAppPalette.current
    val heading = if (showScheduleTabs || detail.rounds.isEmpty()) "赛程赛果" else activeTabLabel

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp)
            .padding(top = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text = heading,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
        )
        if (detail.rounds.isNotEmpty() && !showScheduleTabs) {
            Text(
                text = "${detail.visibleMatchCount} 场",
                fontSize = 11.sp,
                color = palette.textMuted,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }
    }
}

@Composable
private fun ScheduleTabsBar(
    tabs: List<SaiXunScheduleTab>,
    activeKey: String,
    onSelectTab: (String) -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(palette.card)
            .border(width = 1.dp, color = palette.border, shape = CircleShape)
            .padding(3.dp),
    ) {
        tabs.forEach { tab ->
            val isActive = tab.key == activeKey
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .clip(CircleShape)
                    .background(if (isActive) AppTheme.primary else Color.Transparent)
                    .semantics { selected = isActive }
                    .clickable(role = Role.Tab) { onSelectTab(tab.key) },
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = tab.label,
                    fontSize = 13.sp,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isActive) AppTheme.onPrimary else palette.textSecondary,
                )
                Text(
                    text = tab.matches.size.toString(),
                    fontSize = 11.sp,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isActive) AppTheme.onPrimary else palette.textSecondary,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }
    }
}

@Composable
private fun ScheduleEmptyCard(message: String) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .clip(shape)
            .background(palette.card)
            .border(width = 1.dp, color = palette.border, shape = shape)
            .padding(horizontal = 16.dp, vertical = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            fontSize = 12.sp,
            color = palette.textSecondary,
        )
    }
}

private enum class MatchPlayerState {
    WINNER,
    LOSER,
    NORMAL,
}

private fun playerState(match: SaiXunMatch, side: Int): MatchPlayerState {
    if (match.winnerSide != 1 && match.winnerSide != 2) return MatchPlayerState.NORMAL
    return if (match.winnerSide == side) MatchPlayerState.WINNER else MatchPlayerState.LOSER
}

@Composable
private fun MatchCard(match: SaiXunMatch) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(16.dp)
    val cardModifier = if (match.isLive) {
        Modifier
            .fillMaxWidth()
            .border(width = 1.dp, color = palette.success, shape = shape)
    } else {
        Modifier.fillMaxWidth()
    }

    AppCard(
        modifier = cardModifier,
        contentPadding = PaddingValues(10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = match.clockText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textSecondary,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    Text(text = "·", fontSize = 11.sp, color = palette.textMuted)
                    Text(
                        text = match.roundName,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (match.metaText.isNotEmpty()) {
                        Text(text = "·", fontSize = 11.sp, color = palette.textMuted)
                        Text(
                            text = match.metaText,
                            fontSize = 11.sp,
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }
                if (match.isLive) {
                    SaiXunStatusBadge(tone = SaiXunStatusTone.LIVE, label = "进行中", showDot = true)
                } else if (match.status == 3) {
                    SaiXunStatusBadge(tone = SaiXunStatusTone.CANCELED, label = "已取消")
                }
            }

            MatchPlayerRow(
                name = match.homePlayerName,
                subName = match.homePlayerSubName,
                flag = match.homePlayerFlag,
                avatar = match.homePlayerAvatar,
                score = match.homeScore,
                showScore = match.showScore,
                state = playerState(match, side = 1),
            )
            MatchPlayerRow(
                name = match.awayPlayerName,
                subName = match.awayPlayerSubName,
                flag = match.awayPlayerFlag,
                avatar = match.awayPlayerAvatar,
                score = match.awayScore,
                showScore = match.showScore,
                state = playerState(match, side = 2),
            )
        }
    }
}

@Composable
private fun MatchPlayerRow(
    name: String,
    subName: String,
    flag: SaiXunFlag,
    avatar: SaiXunImageSource,
    score: Int,
    showScore: Boolean,
    state: MatchPlayerState,
) {
    val palette = LocalAppPalette.current
    val nameColor = when (state) {
        MatchPlayerState.WINNER, MatchPlayerState.NORMAL -> palette.textPrimary
        MatchPlayerState.LOSER -> palette.textMuted
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SaiXunPlayerAvatar(source = avatar, size = 28.dp)
        SaiXunFlagView(flag = flag)

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = name,
                fontSize = 14.sp,
                fontWeight = if (state == MatchPlayerState.WINNER) FontWeight.Bold else FontWeight.Medium,
                color = nameColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subName.isNotEmpty()) {
                Text(
                    text = subName,
                    fontSize = 10.sp,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (showScore) {
            Text(
                text = score.toString(),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = if (state == MatchPlayerState.WINNER) palette.brandStrong else nameColor,
                textAlign = TextAlign.End,
                style = TextStyle(fontFeatureSettings = "tnum"),
                modifier = Modifier.widthIn(min = 24.dp),
            )
        }
    }
}

@Composable
private fun NewsDetailSkeleton() {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.border),
        )
        DetailSkeletonBar(widthFraction = 0.56f, height = 20.dp)
        DetailSkeletonBar(widthFraction = 0.72f, height = 12.dp)
        DetailSkeletonBar(widthFraction = 0.4f, height = 12.dp)
    }
}

@Composable
private fun DetailSkeletonBar(widthFraction: Float, height: Dp) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .height(height)
            .clip(RoundedCornerShape(6.dp))
            .background(palette.border),
    )
}

@Composable
private fun NewsDetailFailureState(
    failure: LoadFailure,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val feedback = failure.feedback(resource = "赛事详情")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
            .padding(top = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(palette.brandTint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.CalendarMonth,
                contentDescription = null,
                tint = palette.brandStrong,
                modifier = Modifier.size(24.dp),
            )
        }
        Text(
            text = feedback.title,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = feedback.description,
            fontSize = 12.sp,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        AppPillButton(
            text = feedback.actionText,
            onClick = { if (feedback.retryable) onRetry() else onBack() },
        )
    }
}
