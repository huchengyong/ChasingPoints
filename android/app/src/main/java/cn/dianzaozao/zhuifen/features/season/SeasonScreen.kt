package cn.dianzaozao.zhuifen.features.season

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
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
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 赛季页，1:1 复刻 iOS `SeasonView.swift` 与小程序 `subPages/season/index.vue`。
 */
@Composable
fun SeasonScreen(
    session: SessionStore,
    navigator: AppNavigator,
    onBack: () -> Unit,
    model: SeasonModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, model) {
        model ?: SeasonModel(session = session)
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
            activeModel.loadIfNeeded()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        SeasonTopBar(title = "赛季", onBack = onBack)

        when (val phase = uiState.phase) {
            SeasonModel.Phase.Idle, SeasonModel.Phase.Loading -> {
                SeasonLoadingPane(
                    message = "加载中...",
                    modifier = Modifier.weight(1f),
                )
            }

            is SeasonModel.Phase.Failed -> {
                val feedback = phase.failure.feedback(resource = "赛季信息")
                StateMessageView(
                    icon = Icons.Rounded.WarningAmber,
                    title = feedback.title,
                    detail = feedback.description,
                    actionTitle = feedback.actionText,
                    onAction = {
                        if (feedback.retryable) {
                            scope.launch { activeModel.retry() }
                        } else {
                            onBack()
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            SeasonModel.Phase.Ready -> {
                SeasonContent(
                    model = activeModel,
                    uiState = uiState,
                    isGuest = identity == null,
                    navigator = navigator,
                    onSelectGameType = { gameType ->
                        scope.launch { activeModel.selectGameType(gameType) }
                    },
                    onRetry = {
                        scope.launch { activeModel.retry() }
                    },
                    onLoadMore = {
                        scope.launch { activeModel.loadMoreLeaderboard() }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SeasonContent(
    model: SeasonModel,
    uiState: SeasonModel.UiState,
    isGuest: Boolean,
    navigator: AppNavigator,
    onSelectGameType: (Int) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val timeline = model.seasonTimeline

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        uiState.refreshFailure?.let { failure ->
            SeasonRefreshBanner(
                description = failure.feedback(resource = "赛季信息").description,
                onRetry = onRetry,
            )
        }

        val season = uiState.season
        if (uiState.isActiveSeason && season != null) {
            SeasonHeroCard(
                season = season,
                timeline = timeline,
            )
        } else {
            val stateView = uiState.seasonStateView
            AppCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarMonth,
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        text = stateView.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                    Text(
                        text = stateView.description,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = palette.textMuted,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        SeasonHistoryEntryRow(
            onClick = {
                navigator.open(AppRoute.SeasonHistory(gameType = uiState.currentGameType))
            },
        )

        if (uiState.isActiveSeason) {
            SeasonSoftGameTypeTabs(
                currentGameType = uiState.currentGameType,
                onSelect = onSelectGameType,
            )

            when {
                uiState.isSwitchingGameType -> {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "加载中...",
                            fontSize = 13.sp,
                            color = palette.textMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                        )
                    }
                }

                uiState.seasonDataUnavailable -> {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "赛季数据暂时没加载出来",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = "排位成绩会照常记录，稍后重试即可",
                                fontSize = 12.sp,
                                color = palette.textMuted,
                            )
                            Text(
                                text = "重试",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.brandStrong,
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(role = Role.Button, onClick = onRetry)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }

                else -> {
                    if (!isGuest) {
                        SeasonRecordSection(
                            uiState = uiState,
                            onRetry = onRetry,
                        )
                    }
                    SeasonLeaderboardSection(
                        uiState = uiState,
                        onRetry = onRetry,
                        onLoadMore = onLoadMore,
                    )
                }
            }
        }
    }
}

@Composable
private fun SeasonHeroCard(
    season: SeasonInfo,
    timeline: SeasonLifecycleRules.Timeline,
) {
    val palette = LocalAppPalette.current
    val gradient = Brush.linearGradient(
        colors = palette.heroColors,
        start = Offset.Zero,
        end = Offset.Infinite,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(gradient)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = season.name,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${season.startDate} ~ ${season.endDate}",
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.7f),
        )
        if (season.status == 1) {
            val progressFraction = (timeline.progressPercent.coerceIn(0.0, 100.0) / 100.0).toFloat()
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.2f)),
                ) {
                    if (progressFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFraction)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(palette.success),
                        )
                    }
                }
                Text(
                    text = "剩余 ${timeline.remainDays} 天",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.8f),
                )
            }
        }
    }
}

@Composable
private fun SeasonHistoryEntryRow(
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "历届赛季",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            Spacer(modifier = Modifier.weight(1f))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SeasonRecordSection(
    uiState: SeasonModel.UiState,
    onRetry: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val record = uiState.myRecord
    val qualification = uiState.qualification
    val netChangeText = uiState.netChangeText

    when {
        uiState.recordUnavailable -> {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SeasonCardTitle("我的赛季数据")
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "数据暂时没加载出来",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = "排位成绩会照常记录，稍后重试即可",
                            fontSize = 12.sp,
                            color = palette.textMuted,
                        )
                        Text(
                            text = "重试",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.brandStrong,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(role = Role.Button, onClick = onRetry)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        record != null -> {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SeasonCardTitle("我的赛季数据")
                    Row(modifier = Modifier.fillMaxWidth()) {
                        SeasonStatItem(
                            value = record.matchesPlayed.toString(),
                            label = "场次",
                            modifier = Modifier.weight(1f),
                        )
                        SeasonStatItem(
                            value = record.wins.toString(),
                            label = "胜场",
                            modifier = Modifier.weight(1f),
                        )
                        SeasonStatItem(
                            value = "${uiState.winRate}%",
                            label = "胜率",
                            modifier = Modifier.weight(1f),
                        )
                        SeasonStatItem(
                            value = record.peakRankScore.toString(),
                            label = "峰值分",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (uiState.myRankAvailable && uiState.myRank > 0) {
                        Text(
                            text = "当前排名：第 ${uiState.myRank} 名",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.brandStrong,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else if (!qualification.qualified) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = "暂未达标，不参与赛季排名",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.textSecondary,
                            )
                            Text(
                                text = qualification.progressText,
                                fontSize = 11.sp,
                                color = palette.textMuted,
                            )
                        }
                    }
                    if (netChangeText.isNotEmpty()) {
                        Text(
                            text = "本季排位分 ${record.startRankScore} → ${record.endRankScore}（$netChangeText）",
                            fontSize = 11.sp,
                            color = palette.textMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        else -> {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "本赛季还没有排位记录",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                    Text(
                        text = "完成一场${uiState.currentGameTypeLabel}排位即可上榜",
                        fontSize = 12.sp,
                        color = palette.textMuted,
                    )
                    if (qualification.thresholdText.isNotEmpty()) {
                        Text(
                            text = qualification.thresholdText,
                            fontSize = 12.sp,
                            color = palette.textMuted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SeasonStatItem(
    value: String,
    label: String,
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
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            style = TextStyle(fontFeatureSettings = "tnum"),
            color = palette.textPrimary,
        )
        Text(
            text = label,
            fontSize = 11.sp,
            color = palette.textMuted,
        )
    }
}

@Composable
private fun SeasonLeaderboardSection(
    uiState: SeasonModel.UiState,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val rows = uiState.leaderboardRows

    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SeasonCardTitle("赛季排行榜")
            when {
                uiState.leaderboardUnavailable -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "榜单暂时没加载出来",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = "稍后重试即可查看最新排名",
                            fontSize = 12.sp,
                            color = palette.textMuted,
                        )
                        Text(
                            text = "重试",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.brandStrong,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(role = Role.Button, onClick = onRetry)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }

                rows.isEmpty() -> {
                    Text(
                        text = "暂无排行数据",
                        fontSize = 14.sp,
                        color = palette.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                    )
                }

                else -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        rows.forEachIndexed { index, row ->
                            SeasonLeaderboardRowView(row = row)
                            if (index < rows.lastIndex) {
                                HorizontalDivider(thickness = 1.dp, color = palette.border)
                            }
                        }
                    }

                    if (uiState.hasMoreLeaderboard) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(
                                    enabled = !uiState.isLoadingMore,
                                    role = Role.Button,
                                    onClick = onLoadMore,
                                )
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (uiState.isLoadingMore) {
                                CircularProgressIndicator(
                                    color = palette.brandStrong,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier
                                        .padding(end = 6.dp)
                                        .size(14.dp),
                                )
                            }
                            Text(
                                text = "加载更多",
                                fontSize = 13.sp,
                                color = palette.brandStrong,
                            )
                        }
                    } else {
                        Text(
                            text = "没有更多了",
                            fontSize = 12.sp,
                            color = palette.textMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SeasonLeaderboardRowView(
    row: SeasonLeaderboardRow,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(AppTheme.rankMedalBackground(row.rank.rank, palette)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = row.rank.text,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppTheme.rankMedalForeground(row.rank.rank, palette),
            )
        }

        AvatarView(
            avatar = row.item.avatar,
            userId = row.item.userId,
            size = 34.dp,
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = row.item.nickname.ifEmpty { "球友" },
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${row.item.rankScore} 分",
                fontSize = 11.sp,
                color = palette.textMuted,
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "${row.item.wins}胜",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = palette.brandStrong,
            )
            if (row.rank.unqualified) {
                Text(
                    text = "未达标",
                    fontSize = 10.sp,
                    color = palette.textMuted,
                )
            }
        }
    }
}

@Composable
internal fun SeasonTopBar(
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
internal fun SeasonSoftGameTypeTabs(
    currentGameType: Int,
    onSelect: (Int) -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (option in GameTypeCatalog.ordered) {
            val isActive = currentGameType == option.value
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(CircleShape)
                    .semantics { selected = isActive }
                    .clickable(role = Role.Tab) { onSelect(option.value) },
                shape = CircleShape,
                color = if (isActive) palette.brandTint else palette.card,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isActive) AppTheme.primary.copy(alpha = 0.22f) else palette.border,
                ),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = option.label,
                        fontSize = 12.sp,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isActive) palette.brandStrong else palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun SeasonLoadingPane(
    message: String?,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(
            color = AppTheme.primary,
            strokeWidth = 2.5.dp,
            modifier = Modifier.size(28.dp),
        )
        if (!message.isNullOrEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = message,
                fontSize = 14.sp,
                color = palette.textMuted,
            )
        }
    }
}

@Composable
internal fun SeasonRefreshBanner(
    description: String,
    onRetry: () -> Unit,
    bordered: Boolean = false,
) {
    val palette = LocalAppPalette.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = AppTheme.danger.copy(alpha = if (bordered) 0.08f else 0.10f),
        border = if (bordered) BorderStroke(1.dp, AppTheme.danger) else null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = description,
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
                    .clickable(role = Role.Button, onClick = onRetry)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
internal fun SeasonCardTitle(title: String) {
    val palette = LocalAppPalette.current
    Text(
        text = title,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        color = palette.textPrimary,
    )
}
