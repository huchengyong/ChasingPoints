package cn.dianzaozao.zhuifen.features.reputation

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.core.state.PagedHistoryList
import cn.dianzaozao.zhuifen.core.state.ResourceLoader
import cn.dianzaozao.zhuifen.features.profile.ReputationStatus
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/** 信誉明细，对应小程序 `subPages/user/reputation.vue` 与 iOS `ReputationView.swift`。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReputationScreen(
    session: SessionStore,
    onOpenLogin: () -> Unit,
    onBack: () -> Unit,
    model: ReputationModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val resolvedModel = remember(model, session) {
        model ?: ReputationModel(session = session)
    }
    val identity by session.identity.collectAsState()
    val statusState by resolvedModel.status.state.collectAsState()
    val logsState by resolvedModel.logs.state.collectAsState()

    LaunchedEffect(resolvedModel) {
        resolvedModel.onAppear()
    }

    LaunchedEffect(resolvedModel, identity) {
        resolvedModel.onIdentityChanged()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        ReputationTopBar(onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "请登录后查看信誉明细",
                actionTitle = "去登录",
                onAction = onOpenLogin,
                modifier = Modifier.weight(1f),
            )
        } else {
            val isPullRefreshing = statusState.isRefreshing || logsState.isRefreshing
            PullToRefreshBox(
                isRefreshing = isPullRefreshing,
                onRefresh = { scope.launch { resolvedModel.refresh() } },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "summary") {
                        ReputationSummaryCard(
                            statusState = statusState,
                            onRetry = { scope.launch { resolvedModel.retryStatus() } },
                            onBack = onBack,
                        )
                    }

                    item(key = "logs_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Text(
                                text = "信誉记录",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            if (logsState.total > 0) {
                                Text(
                                    text = "共 ${logsState.total} 条",
                                    fontSize = 13.sp,
                                    color = palette.textSecondary,
                                )
                            }
                        }
                    }

                    if (logsState.items.isEmpty()) {
                        item(key = "logs_empty_state") {
                            when (val phase = logsState.phase) {
                                is PagedHistoryList.Phase.Failed -> {
                                    val feedback = resolvedModel.logsFeedback(phase.message)
                                    ReputationLogStateCard(
                                        icon = Icons.Rounded.WarningAmber,
                                        title = feedback.title,
                                        description = feedback.description,
                                        actionTitle = feedback.actionText,
                                        onAction = {
                                            if (feedback.retryable) {
                                                scope.launch { resolvedModel.retryLogs() }
                                            } else {
                                                onBack()
                                            }
                                        },
                                    )
                                }
                                PagedHistoryList.Phase.Empty -> {
                                    ReputationLogStateCard(
                                        icon = Icons.AutoMirrored.Rounded.FormatListBulleted,
                                        title = "暂时还没有信誉变更记录",
                                        description = null,
                                    )
                                }
                                PagedHistoryList.Phase.Idle,
                                PagedHistoryList.Phase.Loading,
                                PagedHistoryList.Phase.Loaded,
                                -> {
                                    AppCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(vertical = 28.dp, horizontal = 16.dp),
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            CircularProgressIndicator(
                                                color = AppTheme.primary,
                                                modifier = Modifier.size(28.dp),
                                            )
                                            Text(
                                                text = "正在加载信誉记录",
                                                fontSize = 14.sp,
                                                color = palette.textSecondary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        val refreshError = logsState.refreshError
                        if (!refreshError.isNullOrBlank()) {
                            item(key = "refresh_error") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = refreshError,
                                        fontSize = 13.sp,
                                        color = palette.textSecondary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "重试",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.brandStrong,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { scope.launch { resolvedModel.retryLogs() } }
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }

                        itemsIndexed(
                            items = logsState.items,
                            key = { _, item -> item.id },
                        ) { index, item ->
                            ReputationLogRow(item = item)
                            if (index == logsState.items.lastIndex && logsState.hasMore && !logsState.isLoadingMore) {
                                LaunchedEffect(logsState.items.size) {
                                    resolvedModel.logs.loadMore()
                                }
                            }
                        }

                        item(key = "footer") {
                            ReputationLogsFooter(
                                isLoadingMore = logsState.isLoadingMore,
                                hasMore = logsState.hasMore,
                                loadMoreError = logsState.loadMoreError,
                                onRetryLoadMore = { scope.launch { resolvedModel.logs.loadMore() } },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReputationTopBar(onBack: () -> Unit) {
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
                text = "信誉明细",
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
private fun ReputationSummaryCard(
    statusState: ResourceLoader.State<ReputationStatus>,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val status = statusState.value
    val displayScore = status?.score?.toString() ?: "--"
    val displayStatusText = when {
        !status?.statusText.isNullOrEmpty() -> status!!.statusText
        statusState.isLoading -> "加载中"
        else -> "暂不可用"
    }
    val isRestricted = status?.status == "restricted"
    val statusTone: Color = when {
        status == null -> palette.textSecondary
        isRestricted -> AppTheme.danger
        else -> palette.success
    }
    val banUntilText = status?.banUntil?.let { AppFormat.dateTime(it) }?.takeIf { it.isNotEmpty() }
    val statusFeedback: LoadFailure.Feedback? = if (statusState.phase is ResourceLoader.Phase.Failed) {
        statusState.failure?.feedback(resource = "信誉状态")
    } else {
        null
    }

    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "当前信誉",
                        fontSize = 13.sp,
                        color = palette.textSecondary,
                    )
                    Text(
                        text = displayScore,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.textPrimary,
                    )
                }

                Text(
                    text = displayStatusText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = statusTone,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(statusTone.copy(alpha = 0.16f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }

            if (banUntilText != null) {
                Text(
                    text = "禁赛至 $banUntilText",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.danger,
                )
            }

            Text(
                text = "异常比赛会扣减信誉，信誉会按规则恢复",
                fontSize = 13.sp,
                color = palette.textSecondary,
            )

            if (statusFeedback != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = statusFeedback.description,
                        fontSize = 13.sp,
                        color = palette.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = statusFeedback.actionText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.brandStrong,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                if (statusFeedback.retryable) onRetry() else onBack()
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ReputationLogRow(item: ReputationLog) {
    val palette = LocalAppPalette.current
    val scoreColor = when {
        item.changeScore > 0 -> palette.success
        item.changeScore < 0 -> AppTheme.danger
        else -> palette.textSecondary
    }
    val timeText = if (item.createdAt.isEmpty()) "--" else AppFormat.relativeTime(item.createdAt).ifEmpty { "--" }

    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = item.displayReason,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        text = item.displayType,
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.subtle)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }

                Text(
                    text = item.changeScoreText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = scoreColor,
                )
            }

            Text(
                text = "${item.beforeScore} → ${item.afterScore}",
                fontSize = 13.sp,
                color = palette.textSecondary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = timeText,
                    fontSize = 12.sp,
                    color = palette.textMuted,
                    modifier = Modifier.weight(1f),
                )
                if (item.isMatchLog && item.matchId != null) {
                    Text(
                        text = "对局ID ${item.matchId}",
                        fontSize = 12.sp,
                        color = palette.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReputationLogsFooter(
    isLoadingMore: Boolean,
    hasMore: Boolean,
    loadMoreError: String?,
    onRetryLoadMore: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            isLoadingMore -> {
                Text(
                    text = "加载更多...",
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                )
            }
            !loadMoreError.isNullOrBlank() -> {
                Text(
                    text = "$loadMoreError，点击重试",
                    fontSize = 13.sp,
                    color = palette.brandStrong,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onRetryLoadMore)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            !hasMore -> {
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
private fun ReputationLogStateCard(
    icon: ImageVector,
    title: String,
    description: String?,
    actionTitle: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(20.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                textAlign = TextAlign.Center,
            )
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            if (!actionTitle.isNullOrBlank() && onAction != null) {
                Spacer(modifier = Modifier.height(2.dp))
                AppPillButton(text = actionTitle, onClick = onAction)
            }
        }
    }
}
