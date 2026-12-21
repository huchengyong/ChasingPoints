package cn.dianzaozao.zhuifen.features.season

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 历届赛季页，1:1 复刻 iOS `SeasonHistoryView.swift` 与小程序 `subPages/season/history.vue`。
 */
@Composable
fun SeasonHistoryScreen(
    session: SessionStore,
    gameType: Int,
    navigator: AppNavigator,
    onBack: () -> Unit,
    model: SeasonHistoryModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, gameType, model) {
        model ?: SeasonHistoryModel(session = session, gameType = gameType)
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
        SeasonTopBar(title = "历届赛季", onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "登录后查看历届赛季",
                actionTitle = "去登录",
                onAction = { navigator.openLogin() },
                modifier = Modifier.weight(1f),
            )
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SeasonSoftGameTypeTabs(
                    currentGameType = uiState.currentGameType,
                    onSelect = { selected ->
                        scope.launch { activeModel.selectGameType(selected) }
                    },
                )

                SeasonHistoryListSection(
                    uiState = uiState,
                    onOpenReport = { seasonId ->
                        navigator.open(
                            AppRoute.SeasonReport(
                                seasonId = seasonId,
                                gameType = uiState.currentGameType,
                            ),
                        )
                    },
                    onRetry = { scope.launch { activeModel.retry() } },
                    onRetryRefresh = { scope.launch { activeModel.retryFailedRefresh() } },
                    onLoadMore = { scope.launch { activeModel.loadMore() } },
                    onBack = onBack,
                )
            }
        }
    }
}

@Composable
private fun SeasonHistoryListSection(
    uiState: SeasonHistoryModel.UiState,
    onOpenReport: (Long) -> Unit,
    onRetry: () -> Unit,
    onRetryRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onBack: () -> Unit,
) {
    val palette = LocalAppPalette.current

    if (uiState.isSwitchingGameType) {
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
        return
    }

    when (val phase = uiState.phase) {
        SeasonHistoryModel.Phase.Idle, SeasonHistoryModel.Phase.Loading -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(
                    color = AppTheme.primary,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(28.dp),
                )
                Text(
                    text = "加载中...",
                    fontSize = 14.sp,
                    color = palette.textMuted,
                )
            }
        }

        is SeasonHistoryModel.Phase.Failed -> {
            val feedback = phase.failure.feedback(resource = "历届赛季")
            StateMessageView(
                icon = Icons.Rounded.WarningAmber,
                title = feedback.title,
                detail = feedback.description,
                actionTitle = feedback.actionText,
                onAction = {
                    if (feedback.retryable) onRetry() else onBack()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 40.dp),
            )
        }

        SeasonHistoryModel.Phase.Empty -> {
            StateMessageView(
                icon = Icons.Rounded.EmojiEvents,
                title = "暂无已结束的赛季",
                detail = "赛季结算后，这里会留下你的排名与赛季报告",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 40.dp),
            )
        }

        SeasonHistoryModel.Phase.Ready -> {
            for (row in uiState.items) {
                SeasonHistoryItemCard(
                    row = row,
                    onClick = if (row.hasRecord) {
                        { onOpenReport(row.id) }
                    } else {
                        null
                    },
                )
            }
            SeasonHistoryFooter(
                uiState = uiState,
                onRetryRefresh = onRetryRefresh,
                onLoadMore = onLoadMore,
            )
        }
    }
}

@Composable
private fun SeasonHistoryItemCard(
    row: SeasonHistoryRow,
    onClick: (() -> Unit)?,
) {
    val palette = LocalAppPalette.current
    val baseModifier = Modifier
        .fillMaxWidth()
        .alpha(if (row.hasRecord) 1f else 0.72f)
        .clip(RoundedCornerShape(16.dp))
    val interactiveModifier = if (onClick != null) {
        baseModifier.clickable(role = Role.Button, onClick = onClick)
    } else {
        baseModifier
    }

    Surface(
        modifier = interactiveModifier,
        shape = RoundedCornerShape(16.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = row.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (row.dateRange.isNotEmpty()) {
                    Text(
                        text = row.dateRange,
                        fontSize = 11.sp,
                        color = palette.textMuted,
                    )
                }
            }

            if (row.hasRecord) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = row.rankText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.brandStrong,
                    )
                    Text(
                        text = "${row.matches} 场",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                    Text(
                        text = "${row.wins} 胜",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                    Text(
                        text = "胜率 ${row.winRate}%",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else {
                Text(
                    text = "未参加该球种排位",
                    fontSize = 12.sp,
                    color = palette.textMuted,
                )
            }
        }
    }
}

@Composable
private fun SeasonHistoryFooter(
    uiState: SeasonHistoryModel.UiState,
    onRetryRefresh: () -> Unit,
    onLoadMore: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val failure = uiState.refreshFailure
    when {
        failure != null -> {
            SeasonRefreshBanner(
                description = failure.feedback(resource = "历届赛季").description,
                onRetry = onRetryRefresh,
                bordered = true,
            )
        }

        uiState.hasMore -> {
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
                    text = if (uiState.isLoadingMore) "加载中..." else "加载更多",
                    fontSize = 13.sp,
                    color = palette.brandStrong,
                )
            }
        }

        else -> {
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
