package cn.dianzaozao.zhuifen.features.friends

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
 * 黑名单页，1:1 复刻 iOS `BlacklistView.swift` 与小程序 `subPages/social/blacklist.vue`。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlacklistScreen(
    session: SessionStore,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: BlacklistModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, model) {
        model ?: BlacklistModel(session = session)
    }
    val identity by session.identity.collectAsState()
    val listState by activeModel.list.state.collectAsState()
    val overlay by activeModel.overlay.collectAsState()

    var pendingRemove by remember { mutableStateOf<FriendBlacklistItem?>(null) }
    var isPullRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(activeModel) {
        activeModel.onAppear()
    }

    var previousIdentity by remember(activeModel) { mutableStateOf(identity) }
    LaunchedEffect(activeModel, identity) {
        if (identity != previousIdentity) {
            previousIdentity = identity
            activeModel.identityChanged()
        }
    }

    val items = remember(listState, overlay, activeModel) { activeModel.items }
    val phase = remember(listState, overlay, activeModel) { activeModel.phase }
    val refreshError = remember(listState, activeModel) { activeModel.refreshError }
    val isLoadingMore = remember(listState, activeModel) { activeModel.isLoadingMore }
    val hasMore = remember(listState, overlay, activeModel) { activeModel.hasMore }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        FriendTopBar(title = "黑名单", onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "登录后查看黑名单",
                actionTitle = "返回",
                onAction = onBack,
                modifier = Modifier.weight(1f),
            )
        } else {
            PullToRefreshBox(
                isRefreshing = isPullRefreshing || listState.isRefreshing,
                onRefresh = {
                    scope.launch {
                        isPullRefreshing = true
                        try {
                            activeModel.refresh()
                        } finally {
                            isPullRefreshing = false
                        }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    if (!refreshError.isNullOrEmpty()) {
                        item(key = "refresh-error") {
                            FriendRefreshBanner(
                                message = refreshError,
                                palette = palette,
                                onRetry = { scope.launch { activeModel.retry() } },
                            )
                        }
                    }

                    when (phase) {
                        BlacklistModel.Phase.Idle, BlacklistModel.Phase.Loading -> {
                            item(key = "loading") {
                                FriendLoadingPlaceholder(
                                    text = "加载中...",
                                    palette = palette,
                                    topPaddingDp = 120,
                                )
                            }
                        }

                        is BlacklistModel.Phase.Failed -> {
                            item(key = "failed") {
                                val feedback = activeModel.failure?.feedback(resource = "黑名单")
                                    ?: LoadFailure.Feedback(
                                        title = "黑名单加载失败",
                                        description = "请稍后重试",
                                        actionText = "重试",
                                        retryable = true,
                                    )
                                StateMessageView(
                                    icon = Icons.Rounded.ErrorOutline,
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
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 320.dp),
                                )
                            }
                        }

                        BlacklistModel.Phase.Empty -> {
                            item(key = "empty") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 140.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Block,
                                        contentDescription = null,
                                        tint = palette.textMuted,
                                        modifier = Modifier.size(40.dp),
                                    )
                                    Text(
                                        text = "黑名单是空的",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.textPrimary,
                                    )
                                }
                            }
                        }

                        BlacklistModel.Phase.Loaded -> {
                            itemsIndexed(
                                items = items,
                                key = { _, item -> item.friendUserId },
                            ) { index, item ->
                                val busy = item.friendUserId in overlay.busyIds
                                BlacklistRow(
                                    item = item,
                                    busy = busy,
                                    blockedTimeText = FriendRules.blockedTime(
                                        createdAt = item.createdAt,
                                        now = activeModel.now(),
                                    ),
                                    palette = palette,
                                    onRemoveClick = { pendingRemove = item },
                                )
                                if (index == items.lastIndex && hasMore && !isLoadingMore) {
                                    LaunchedEffect(item.friendUserId, items.size) {
                                        activeModel.loadMore()
                                    }
                                }
                            }

                            if (hasMore || isLoadingMore) {
                                item(key = "load-more") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(
                                                enabled = !isLoadingMore,
                                                role = Role.Button,
                                                onClick = { scope.launch { activeModel.loadMore() } },
                                            )
                                            .padding(vertical = 12.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (isLoadingMore) {
                                            CircularProgressIndicator(
                                                color = AppTheme.primary,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        } else {
                                            Text(
                                                text = "加载更多",
                                                fontSize = 13.sp,
                                                color = palette.textSecondary,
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
    }

    pendingRemove?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            containerColor = palette.card,
            title = {
                Text(
                    text = "移出黑名单",
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
            },
            text = {
                Text(
                    text = FriendRules.unblacklistConfirmMessage(target.nickname),
                    color = palette.textSecondary,
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) {
                    Text("取消", color = palette.textSecondary)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRemove = null
                        scope.launch {
                            when (val outcome = activeModel.remove(target)) {
                                FriendActionOutcome.Success -> toast.show("已移出黑名单")
                                is FriendActionOutcome.Failure -> toast.show(outcome.message)
                            }
                        }
                    },
                ) {
                    Text("移出", fontWeight = FontWeight.SemiBold, color = palette.brandStrong)
                }
            },
        )
    }
}

@Composable
private fun BlacklistRow(
    item: FriendBlacklistItem,
    busy: Boolean,
    blockedTimeText: String,
    palette: AppPalette,
    onRemoveClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MemberAvatarView(
                avatar = item.avatar,
                userId = item.friendUserId,
                size = 44.dp,
                reserveFrame = true,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = FriendRules.displayName(item.nickname),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (blockedTimeText.isNotEmpty()) {
                    Text(
                        text = blockedTimeText,
                        fontSize = 11.sp,
                        color = palette.textMuted,
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .height(32.dp)
                    .alpha(if (busy) 0.6f else 1f)
                    .clip(CircleShape)
                    .clickable(enabled = !busy, role = Role.Button, onClick = onRemoveClick),
                shape = CircleShape,
                color = palette.subtle,
                border = BorderStroke(1.dp, palette.border),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "移出",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textSecondary,
                    )
                }
            }
        }
    }
}
