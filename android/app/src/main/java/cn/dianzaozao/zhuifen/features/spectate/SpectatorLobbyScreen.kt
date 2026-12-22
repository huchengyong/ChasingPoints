package cn.dianzaozao.zhuifen.features.spectate

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 观赛大厅：状态标签、球种筛选与分页列表；访客可看公开大厅。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpectatorLobbyScreen(
    session: SessionStore,
    navigator: AppNavigator,
    onBack: () -> Unit,
    model: SpectatorLobbyModel? = null,
    modifier: Modifier = Modifier,
    toast: ToastCenter? = null,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, model) {
        model ?: SpectatorLobbyModel(session = session)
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

    LaunchedEffect(uiState.notice) {
        val message = uiState.notice ?: return@LaunchedEffect
        toast?.show(message)
        activeModel.clearNotice()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        SpectatorLobbyTopBar(onBack = onBack)

        SpectatorFilterBar(
            tabs = uiState.tabs,
            selectedTab = uiState.tab,
            gameType = uiState.gameType,
            selectedGameTypeLabel = uiState.selectedGameTypeLabel,
            onSelectTab = { tab -> scope.launch { activeModel.selectTab(tab) } },
            onSelectGameType = { gameType -> scope.launch { activeModel.selectGameType(gameType) } },
        )

        Box(modifier = Modifier.weight(1f)) {
            when (val phase = uiState.phase) {
                SpectatorLobbyModel.Phase.Idle,
                SpectatorLobbyModel.Phase.Loading,
                -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = AppTheme.primary)
                    }
                }

                is SpectatorLobbyModel.Phase.Failed -> {
                    SpectatorFailureState(
                        failure = phase.failure,
                        onRetry = { scope.launch { activeModel.retry() } },
                        onBack = onBack,
                    )
                }

                SpectatorLobbyModel.Phase.Empty -> {
                    SpectatorEmptyStateView(
                        uiState = uiState,
                        onAction = {
                            scope.launch {
                                if (uiState.gameType != 0) {
                                    activeModel.selectGameType(0)
                                } else if (uiState.tab == SpectatorLobbyTab.FRIENDS) {
                                    activeModel.selectTab(SpectatorLobbyTab.LIVE)
                                }
                            }
                        },
                    )
                }

                SpectatorLobbyModel.Phase.Loaded -> {
                    val sections = remember(uiState.matches, uiState.viewerId, uiState.tab) {
                        uiState.sections(now = activeModel.currentInstant())
                    }
                    val lastCardId = sections.lastOrNull()?.items?.lastOrNull()?.id

                    PullToRefreshBox(
                        isRefreshing = uiState.isRefreshing,
                        onRefresh = { scope.launch { activeModel.refresh() } },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        SpectatorMatchList(
                            uiState = uiState,
                            sections = sections,
                            lastCardId = lastCardId,
                            identity = identity,
                            onRetryRefresh = { scope.launch { activeModel.refresh() } },
                            onLoadMore = { scope.launch { activeModel.loadMore() } },
                            onOpenRoute = { route -> navigator.open(route) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpectatorLobbyTopBar(onBack: () -> Unit) {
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
                text = "观赛大厅",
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
private fun SpectatorFilterBar(
    tabs: List<SpectatorLobbyTab>,
    selectedTab: SpectatorLobbyTab,
    gameType: Int,
    selectedGameTypeLabel: String,
    onSelectTab: (SpectatorLobbyTab) -> Unit,
    onSelectGameType: (Int) -> Unit,
) {
    val palette = LocalAppPalette.current
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.page)
            .padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (tab in tabs) {
                SpectatorTabButton(
                    tab = tab,
                    isActive = selectedTab == tab,
                    onClick = { onSelectTab(tab) },
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Box {
            Row(
                modifier = Modifier
                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { menuExpanded = true }
                    .padding(horizontal = 6.dp)
                    .semantics { contentDescription = "球种筛选，当前$selectedGameTypeLabel" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = selectedGameTypeLabel,
                    fontSize = 12.sp,
                    fontWeight = if (gameType == 0) FontWeight.Medium else FontWeight.SemiBold,
                    color = if (gameType == 0) palette.textSecondary else palette.brandStrong,
                    maxLines = 1,
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = if (gameType == 0) palette.textSecondary else palette.brandStrong,
                    modifier = Modifier.size(16.dp),
                )
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = palette.card,
            ) {
                for (option in SpectatorLobbyRules.gameTypeOptions) {
                    val isSelected = option.value == gameType
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = option.label,
                                fontSize = 14.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSelected) palette.brandStrong else palette.textPrimary,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onSelectGameType(option.value)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SpectatorTabButton(
    tab: SpectatorLobbyTab,
    isActive: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    // 品牌金底配 brand-on-primary（#231C0B），满足 DESIGN.md 3.1 亮/暗对比度 ≥ 4.5:1。
    val textColor = if (isActive) AppTheme.onPrimary else palette.textSecondary
    val bgColor = if (isActive) AppTheme.primary else palette.card
    val border = if (isActive) null else BorderStroke(1.dp, palette.border)

    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 44.dp)
            .semantics { selected = isActive }
            .clickable(role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.height(30.dp),
            shape = CircleShape,
            color = bgColor,
            border = border,
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tab.label,
                    fontSize = 13.sp,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    color = textColor,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SpectatorMatchList(
    uiState: SpectatorLobbyModel.UiState,
    sections: List<SpectatorLobbySection>,
    lastCardId: Long?,
    identity: SessionIdentity?,
    onRetryRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenRoute: (AppRoute) -> Unit,
) {
    val palette = LocalAppPalette.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val refreshFailure = uiState.refreshFailure
        if (refreshFailure != null) {
            item(key = "refresh-banner") {
                SpectatorRefreshBanner(
                    failure = refreshFailure,
                    onRetry = onRetryRefresh,
                )
            }
        }

        for (section in sections) {
            if (section.title.isNotEmpty()) {
                item(key = "section-${section.key}") {
                    Text(
                        text = section.title,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 8.dp, bottom = 2.dp),
                    )
                }
            }

            items(
                items = section.items,
                key = { card -> "match-${section.key}-${card.id}" },
            ) { card ->
                val route = remember(card, identity) {
                    resolveMatchRoute(card = card, identity = identity)
                }
                if (card.id == lastCardId && uiState.hasMore && route != null) {
                    LaunchedEffect(lastCardId, uiState.page) {
                        onLoadMore()
                    }
                }
                SpectatorMatchCardView(
                    card = card,
                    onClick = route?.let { target -> { onOpenRoute(target) } },
                )
            }
        }

        item(key = "footer") {
            SpectatorListFooter(
                hasMore = uiState.hasMore,
                isLoadingMore = uiState.isLoadingMore,
                total = uiState.total,
                onLoadMore = onLoadMore,
            )
        }
    }
}

/**
 * 公开观赛对局卡片，可供观赛大厅与首页「正在进行」复用。
 */
@Composable
fun SpectatorMatchCardView(
    card: SpectatorMatchCard,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(12.dp)
    val borderColor = if (card.isMine) AppTheme.primary.copy(alpha = 0.55f) else palette.border
    val accessibilitySummary = remember(card) {
        val playersDesc = card.players.joinToString("，") { player ->
            val meTag = if (player.isMe) "（我）" else ""
            "${player.name}$meTag ${player.score}分"
        }
        "${card.metaText}，${card.statusText}，$playersDesc"
    }

    val clickableModifier = if (onClick != null) {
        Modifier
            .clip(shape)
            .clickable(onClick = onClick)
    } else {
        Modifier
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(clickableModifier)
            .clearAndSetSemantics { contentDescription = accessibilitySummary },
        shape = shape,
        color = palette.card,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = card.metaText,
                    fontSize = 11.sp,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                SpectatorStatePill(card = card)
            }

            for (player in card.players) {
                SpectatorPlayerRow(player = player)
            }
        }
    }
}

@Composable
private fun SpectatorStatePill(card: SpectatorMatchCard) {
    val palette = LocalAppPalette.current
    val bgColor = if (card.isLive) palette.success.copy(alpha = 0.12f) else palette.subtle
    val fgColor = if (card.isLive) palette.success else palette.textMuted

    Row(
        modifier = Modifier
            .height(20.dp)
            .clip(CircleShape)
            .background(bgColor)
            .padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (card.isLive) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(palette.success),
            )
        }
        Text(
            text = card.statusText,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = fgColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun SpectatorPlayerRow(player: SpectatorPlayer) {
    val palette = LocalAppPalette.current
    val isWinner = player.outcome == SpectatorPlayer.Outcome.WINNER
    val isLoser = player.outcome == SpectatorPlayer.Outcome.LOSER

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AvatarView(
            avatar = player.avatar,
            userId = player.id,
            size = 28.dp,
        )

        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = player.name,
                fontSize = 14.sp,
                fontWeight = if (isWinner) FontWeight.Bold else FontWeight.Medium,
                color = if (isLoser) palette.textMuted else palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )

            if (player.isMe) {
                Box(
                    modifier = Modifier
                        .height(15.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.brandTint)
                        .padding(horizontal = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "我",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.brandStrong,
                        lineHeight = 11.sp,
                    )
                }
            }
        }

        Text(
            text = player.score.toString(),
            style = TextStyle(
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = when {
                isLoser -> palette.textMuted
                isWinner -> palette.brandStrong
                else -> palette.textPrimary
            },
            maxLines = 1,
        )
    }
}

@Composable
private fun SpectatorListFooter(
    hasMore: Boolean,
    isLoadingMore: Boolean,
    total: Int,
    onLoadMore: () -> Unit,
) {
    val palette = LocalAppPalette.current

    if (hasMore) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = !isLoadingMore, onClick = onLoadMore)
                .padding(top = 18.dp, bottom = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (isLoadingMore) "加载中…" else "加载更多",
                fontSize = 11.sp,
                color = palette.textMuted,
                textAlign = TextAlign.Center,
            )
        }
    } else if (total > SpectatorLobbyRules.PAGE_SIZE) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(24.dp)
                    .height(1.dp)
                    .background(palette.border),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "没有更多对局了",
                fontSize = 11.sp,
                color = palette.textMuted,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .width(24.dp)
                    .height(1.dp)
                    .background(palette.border),
            )
        }
    }
}

@Composable
private fun SpectatorEmptyStateView(
    uiState: SpectatorLobbyModel.UiState,
    onAction: () -> Unit,
) {
    val empty = uiState.emptyState
    val actionTitle = when {
        uiState.gameType != 0 -> "查看全部球种"
        uiState.tab == SpectatorLobbyTab.FRIENDS -> "看看大厅对局"
        else -> null
    }
    StateMessageView(
        icon = Icons.Rounded.Visibility,
        title = empty.title,
        detail = empty.subtitle.ifEmpty { null },
        actionTitle = actionTitle,
        onAction = actionTitle?.let { { onAction() } },
    )
}

@Composable
private fun SpectatorFailureState(
    failure: LoadFailure,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val feedback = failure.feedback(resource = "观赛大厅")
    StateMessageView(
        icon = Icons.Rounded.WarningAmber,
        title = feedback.title,
        detail = feedback.description,
        actionTitle = feedback.actionText,
        onAction = {
            if (feedback.retryable) onRetry() else onBack()
        },
    )
}

@Composable
private fun SpectatorRefreshBanner(
    failure: LoadFailure,
    onRetry: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val feedback = failure.feedback(resource = "观赛大厅")

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(9.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = feedback.description,
                fontSize = 12.sp,
                color = palette.textSecondary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "重试",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.brandStrong,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
    }
}

private fun resolveMatchRoute(
    card: SpectatorMatchCard,
    identity: SessionIdentity?,
): AppRoute? = when (
    SpectatorLobbyRules.destination(
        card = card,
        userId = identity?.userId ?: 0L,
        isLoggedIn = identity != null,
    )
) {
    SpectatorMatchDestination.REPORT -> AppRoute.MatchDetail(
        matchId = card.id,
        source = null,
        perspectiveUserId = null,
    )

    SpectatorMatchDestination.PUBLIC_DETAIL -> AppRoute.PublicMatchDetail(matchId = card.id)
    SpectatorMatchDestination.LIVE -> AppRoute.LiveMatch(matchId = card.id)
    null -> null
}
