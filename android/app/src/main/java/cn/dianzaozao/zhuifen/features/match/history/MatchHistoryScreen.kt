package cn.dianzaozao.zhuifen.features.match.history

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Autorenew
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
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
import cn.dianzaozao.zhuifen.app.MainTab
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.PagedHistoryList
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 对局记录页：参赛与执裁两个分栏，各自持有独立分页状态。
 * 对应 iOS `MatchHistoryView.swift`。
 */
@Composable
fun MatchHistoryScreen(
    session: SessionStore,
    navigator: AppNavigator,
    onBack: () -> Unit,
    model: MatchHistoryModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val identity by session.identity.collectAsState()
    val resolvedModel = remember(model, session) {
        model ?: MatchHistoryModel(session = session)
    }
    val section by resolvedModel.section.collectAsState()
    val ongoingMatch by resolvedModel.ongoingMatch.collectAsState()
    val participantState by resolvedModel.participant.state.collectAsState()
    val refereeState by resolvedModel.referee.state.collectAsState()

    LaunchedEffect(resolvedModel) {
        resolvedModel.onAppear()
    }
    LaunchedEffect(resolvedModel, identity) {
        resolvedModel.onIdentityChanged()
    }
    LaunchedEffect(resolvedModel, section, identity) {
        resolvedModel.loadCurrentSectionIfNeeded()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .navigationBarsPadding(),
    ) {
        HistoryTopBar(title = "对局记录", onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "请登录后查看对局记录",
                actionTitle = "去登录",
                onAction = { navigator.openLogin() },
                modifier = Modifier.weight(1f),
            )
        } else {
            HistorySectionSwitcher(
                selected = section,
                onSelect = { resolvedModel.selectSection(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            )

            when (section) {
                HistorySection.PARTICIPANT -> {
                    PagedHistoryListBody(
                        state = participantState,
                        emptyTitle = "暂无对局记录",
                        emptyHint = "快去发起一场PK吧！",
                        onRetry = { scope.launch { resolvedModel.participant.retry() } },
                        onRefresh = { scope.launch { resolvedModel.participant.refresh() } },
                        onLoadMore = { scope.launch { resolvedModel.participant.loadMore() } },
                        itemKey = { it.id },
                        modifier = Modifier.weight(1f),
                    ) { item ->
                        ParticipantHistoryRow(
                            item = item,
                            onClick = { navigator.open(AppRoute.MatchReport(item.id)) },
                        )
                    }
                }
                HistorySection.REFEREE -> {
                    Column(modifier = Modifier.weight(1f)) {
                        if (ongoingMatch != null) {
                            OngoingRefereeCard(
                                match = ongoingMatch!!,
                                onClick = { navigator.open(AppRoute.LiveMatch(ongoingMatch!!.matchId)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = 8.dp),
                            )
                        }
                        PagedHistoryListBody(
                            state = refereeState,
                            emptyTitle = "暂无执裁记录",
                            emptyHint = "去对局首页扫码担任裁判",
                            emptyActionTitle = "前往对局大厅",
                            onEmptyAction = {
                                navigator.select(MainTab.HOME, isSignedIn = identity != null)
                            },
                            onRetry = { scope.launch { resolvedModel.referee.retry() } },
                            onRefresh = { scope.launch { resolvedModel.referee.refresh() } },
                            onLoadMore = { scope.launch { resolvedModel.referee.loadMore() } },
                            itemKey = { it.id },
                            modifier = Modifier.weight(1f),
                        ) { item ->
                            val isNavigable = item.status == 2
                            RefereeHistoryRow(
                                item = item,
                                isNavigable = isNavigable,
                                onClick = if (isNavigable) {
                                    { navigator.open(AppRoute.MatchReport(item.id)) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryTopBar(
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
private fun HistorySectionSwitcher(
    selected: HistorySection,
    onSelect: (HistorySection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.subtle)
            .border(1.dp, palette.border, RoundedCornerShape(10.dp))
            .padding(3.dp),
    ) {
        HistorySegmentItem(
            title = "参赛",
            isSelected = selected == HistorySection.PARTICIPANT,
            onClick = { onSelect(HistorySection.PARTICIPANT) },
            modifier = Modifier.weight(1f),
        )
        HistorySegmentItem(
            title = "执裁",
            isSelected = selected == HistorySection.REFEREE,
            onClick = { onSelect(HistorySection.REFEREE) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun HistorySegmentItem(
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (isSelected) palette.card else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = isSelected }
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (isSelected) palette.textPrimary else palette.textSecondary,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <Item> PagedHistoryListBody(
    state: PagedHistoryList.State<Item>,
    emptyTitle: String,
    emptyHint: String,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    itemKey: (Item) -> Any,
    modifier: Modifier = Modifier,
    emptyActionTitle: String? = null,
    onEmptyAction: (() -> Unit)? = null,
    rowContent: @Composable (Item) -> Unit,
) {
    val palette = LocalAppPalette.current

    if (state.items.isEmpty()) {
        Box(modifier = modifier.fillMaxSize()) {
            when (val phase = state.phase) {
                is PagedHistoryList.Phase.Failed -> {
                    StateMessageView(
                        icon = Icons.Rounded.WarningAmber,
                        title = "加载失败",
                        detail = phase.message.ifEmpty { "请稍后重试" },
                        actionTitle = "重试",
                        onAction = onRetry,
                    )
                }
                PagedHistoryList.Phase.Empty -> {
                    StateMessageView(
                        icon = Icons.AutoMirrored.Rounded.List,
                        title = emptyTitle,
                        detail = emptyHint,
                        actionTitle = emptyActionTitle,
                        onAction = onEmptyAction,
                    )
                }
                PagedHistoryList.Phase.Idle,
                PagedHistoryList.Phase.Loading,
                PagedHistoryList.Phase.Loaded,
                -> {
                    CircularProgressIndicator(
                        color = AppTheme.primary,
                        strokeWidth = 3.dp,
                        modifier = Modifier
                            .size(32.dp)
                            .align(Alignment.Center),
                    )
                }
            }
        }
        return
    }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!state.refreshError.isNullOrBlank()) {
                item(key = "refresh_error") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(AppTheme.danger.copy(alpha = 0.1f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = state.refreshError.orEmpty(),
                            fontSize = 13.sp,
                            color = palette.danger,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "重试",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.danger,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onRefresh)
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            itemsIndexed(
                items = state.items,
                key = { _, item -> itemKey(item) },
            ) { index, item ->
                if (index == state.items.lastIndex && state.hasMore && !state.isLoadingMore) {
                    LaunchedEffect(state.items.size, state.loadedPage) {
                        onLoadMore()
                    }
                }
                rowContent(item)
            }

            item(key = "footer") {
                HistoryListFooter(
                    isLoadingMore = state.isLoadingMore,
                    loadMoreError = state.loadMoreError,
                    showNoMore = state.loadedPage > 0 && !state.hasMore,
                    onRetryLoadMore = onLoadMore,
                )
            }
        }
    }
}

@Composable
private fun HistoryListFooter(
    isLoadingMore: Boolean,
    loadMoreError: String?,
    showNoMore: Boolean,
    onRetryLoadMore: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            isLoadingMore -> {
                CircularProgressIndicator(
                    color = AppTheme.primary,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(22.dp),
                )
            }
            !loadMoreError.isNullOrBlank() -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = loadMoreError,
                        fontSize = 13.sp,
                        color = palette.textSecondary,
                    )
                    Text(
                        text = "重试",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.brandStrong,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onRetryLoadMore)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            showNoMore -> {
                Text(
                    text = "没有更多了",
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun ParticipantHistoryRow(
    item: MatchListItem,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val outcome = MatchOutcome.fromResult(item.result)
    val timeText = MatchTimeFormatting.relative(item.matchTime)
    val scoreText = "${item.myScore} - ${item.opponentScore}"
    val shape = RoundedCornerShape(16.dp)
    val accessibilityText =
        "对手${item.opponentName}，${item.gameTypeName}，$timeText，${outcome?.title ?: "结果未知"}，比分${item.myScore}比${item.opponentScore}"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = accessibilityText }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AvatarView(
            avatar = item.opponentAvatar,
            userId = item.opponentId,
            size = 44.dp,
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = item.opponentName,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                GameTypeTag(text = item.gameTypeName)
            }
            Text(
                text = timeText,
                fontSize = 13.sp,
                color = palette.textSecondary,
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutcomeBadge(outcome = outcome)
            Text(
                text = scoreText,
                style = TextStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = palette.textPrimary,
            )
        }

        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = palette.textSecondary,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun RefereeHistoryRow(
    item: RefereeHistoryItem,
    isNavigable: Boolean,
    onClick: (() -> Unit)?,
) {
    val palette = LocalAppPalette.current
    val isCancelled = item.status == 3
    val durationText = MatchFormatting.duration(item.refereeDurationSeconds)
    val statusText = item.statusText.ifEmpty { if (isCancelled) "已取消" else "已完成" }
    val matchup = "${item.player1Name} VS ${item.player2Name}"
    val accessibilityText = buildString {
        append("$matchup，${item.gameTypeName}，$statusText，比分${item.player1Score}比${item.player2Score}")
        if (durationText != null) append("，执裁$durationText")
    }
    val shape = RoundedCornerShape(16.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isCancelled) 0.6f else 1f)
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) { contentDescription = accessibilityText }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            RefereePlayerSlot(
                userId = item.player1Id,
                name = item.player1Name,
                avatarUrl = item.player1Avatar,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${item.player1Score} - ${item.player2Score}",
                style = TextStyle(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = palette.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.defaultMinSize(minWidth = 72.dp),
            )
            RefereePlayerSlot(
                userId = item.player2Id,
                name = item.player2Name,
                avatarUrl = item.player2Avatar,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GameTypeTag(text = item.gameTypeName)
            Text(
                text = statusText,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isCancelled) palette.textSecondary else palette.success,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.subtle)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
            Spacer(modifier = Modifier.weight(1f))
            if (durationText != null) {
                Text(
                    text = "执裁 $durationText",
                    fontSize = 11.sp,
                    color = palette.textMuted,
                )
            }
            if (isNavigable) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun RefereePlayerSlot(
    userId: Long,
    name: String,
    avatarUrl: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AvatarView(avatar = avatarUrl, userId = userId, size = 40.dp)
        Text(
            text = name,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun OngoingRefereeCard(
    match: OngoingRefereeMatch,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(16.dp)
    val accessibilityText =
        "继续执裁，${match.player1Name}对${match.player2Name}，比分${match.player1Score}比${match.player2Score}"

    Row(
        modifier = modifier
            .clip(shape)
            .background(palette.brandTint)
            .border(1.dp, AppTheme.primary.copy(alpha = 0.4f), shape)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = accessibilityText }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Autorenew,
                contentDescription = null,
                tint = AppTheme.primary,
                modifier = Modifier.size(26.dp),
            )
            Text(
                text = "继续执裁",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = "${match.player1Name} VS ${match.player2Name}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${match.player1Score} - ${match.player2Score}",
                style = TextStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = palette.textPrimary,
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
private fun OutcomeBadge(outcome: MatchOutcome?) {
    val palette = LocalAppPalette.current
    val isWin = outcome == MatchOutcome.WIN
    Text(
        text = outcome?.title ?: "结果未知",
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = if (isWin) palette.textPrimary else palette.textSecondary,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (isWin) AppTheme.primary.copy(alpha = 0.22f) else palette.subtle)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun GameTypeTag(text: String) {
    val palette = LocalAppPalette.current
    Text(
        text = text.ifEmpty { "台球" },
        fontSize = 12.sp,
        color = palette.textSecondary,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(palette.subtle)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}
