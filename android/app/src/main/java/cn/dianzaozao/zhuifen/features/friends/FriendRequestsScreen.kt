package cn.dianzaozao.zhuifen.features.friends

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 好友申请页，1:1 复刻 iOS `FriendRequestsView.swift` 与小程序 `subPages/social/friendRequests.vue`。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendRequestsScreen(
    session: SessionStore,
    activity: ActivityStore,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: FriendRequestsModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, activity, model) {
        model ?: FriendRequestsModel(session = session, activity = activity)
    }
    val identity by session.identity.collectAsState()
    val listState by activeModel.list.state.collectAsState()
    val overlay by activeModel.overlay.collectAsState()

    var pendingBlacklist by remember { mutableStateOf<FriendRequestInfo?>(null) }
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
    val hasMore = remember(listState, overlay, activeModel) { activeModel.hasMore }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        FriendTopBar(title = "好友申请", onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "登录后查看好友申请",
                actionTitle = "去登录",
                onAction = { navigator.openLogin() },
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
                        FriendRequestsModel.Phase.Idle, FriendRequestsModel.Phase.Loading -> {
                            item(key = "loading") {
                                FriendLoadingPlaceholder(
                                    text = "加载中...",
                                    palette = palette,
                                    topPaddingDp = 120,
                                )
                            }
                        }

                        is FriendRequestsModel.Phase.Failed -> {
                            item(key = "failed") {
                                val feedback = activeModel.failure?.feedback(resource = "好友申请")
                                    ?: LoadFailure.Feedback(
                                        title = "好友申请加载失败",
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

                        FriendRequestsModel.Phase.Empty -> {
                            item(key = "empty") {
                                FriendRequestsEmptyState(
                                    palette = palette,
                                    onOpenAddFriend = { navigator.open(AppRoute.AddFriend) },
                                )
                            }
                        }

                        FriendRequestsModel.Phase.Loaded -> {
                            items(
                                items = items,
                                key = { it.id },
                            ) { request ->
                                val status = overlay.statusOverrides[request.id] ?: request.status
                                val busy = request.id in overlay.busyIds
                                FriendRequestCard(
                                    request = request,
                                    status = status,
                                    busy = busy,
                                    timeText = FriendRules.requestTime(request.createdAt, now = activeModel.now()),
                                    palette = palette,
                                    onAccept = {
                                        scope.launch {
                                            when (val outcome = activeModel.accept(request)) {
                                                FriendActionOutcome.Success -> toast.show("已接受")
                                                is FriendActionOutcome.Failure -> toast.show(outcome.message)
                                            }
                                        }
                                    },
                                    onReject = {
                                        scope.launch {
                                            when (val outcome = activeModel.reject(request)) {
                                                FriendActionOutcome.Success -> toast.show("已拒绝")
                                                is FriendActionOutcome.Failure -> toast.show(outcome.message)
                                            }
                                        }
                                    },
                                    onRequestBlacklist = { pendingBlacklist = request },
                                )
                            }

                            if (hasMore) {
                                item(key = "load-more") {
                                    Text(
                                        text = "加载更多",
                                        fontSize = 13.sp,
                                        color = palette.textSecondary,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(role = Role.Button) {
                                                scope.launch { activeModel.loadMore() }
                                            }
                                            .padding(vertical = 10.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingBlacklist?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingBlacklist = null },
            containerColor = palette.card,
            title = {
                Text(
                    text = "加入黑名单",
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
            },
            text = {
                Text(
                    text = FriendRules.rejectAndBlacklistConfirmMessage(target.nickname),
                    color = palette.textSecondary,
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingBlacklist = null }) {
                    Text("取消", color = palette.textSecondary)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingBlacklist = null
                        scope.launch {
                            when (val outcome = activeModel.rejectAndBlacklist(target)) {
                                FriendActionOutcome.Success -> toast.show("已加入黑名单")
                                is FriendActionOutcome.Failure -> toast.show(outcome.message)
                            }
                        }
                    },
                ) {
                    Text("确认拉黑", fontWeight = FontWeight.SemiBold, color = palette.danger)
                }
            },
        )
    }
}

@Composable
private fun FriendRequestCard(
    request: FriendRequestInfo,
    status: Int,
    busy: Boolean,
    timeText: String,
    palette: AppPalette,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onRequestBlacklist: () -> Unit,
) {
    val message = FriendRules.requestMessage(request.message)
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AvatarView(
                    avatar = request.avatar,
                    userId = request.applicantUserId,
                    size = 48.dp,
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = FriendRules.displayName(request.nickname),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (timeText.isNotEmpty()) {
                            Text(
                                text = timeText,
                                fontSize = 11.sp,
                                color = palette.textMuted,
                                maxLines = 1,
                            )
                        }
                    }
                    if (!message.isNullOrEmpty()) {
                        Text(
                            text = message,
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (status == 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            enabled = !busy,
                            modifier = Modifier
                                .size(36.dp)
                                .alpha(if (busy) 0.6f else 1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreHoriz,
                                contentDescription = "更多操作",
                                tint = palette.textMuted,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            containerColor = palette.card,
                        ) {
                            DropdownMenuItem(
                                text = { Text("拒绝并加入黑名单", color = palette.danger) },
                                onClick = {
                                    menuExpanded = false
                                    onRequestBlacklist()
                                },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    FriendRequestActionButton(
                        title = "拒绝",
                        filled = false,
                        busy = busy,
                        palette = palette,
                        onClick = onReject,
                    )
                    FriendRequestActionButton(
                        title = "接受",
                        filled = true,
                        busy = busy,
                        palette = palette,
                        onClick = onAccept,
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Text(
                        text = FriendRules.requestStatusText(status),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (status == 1) palette.success else palette.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun FriendRequestActionButton(
    title: String,
    filled: Boolean,
    busy: Boolean,
    palette: AppPalette,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .height(32.dp)
            .alpha(if (busy) 0.6f else 1f)
            .clip(CircleShape)
            .clickable(enabled = !busy, role = Role.Button, onClick = onClick),
        shape = CircleShape,
        color = if (filled) AppTheme.primary else palette.subtle,
        border = if (filled) null else BorderStroke(1.dp, palette.border),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                // 遵循 DESIGN.md：品牌金底色配 AppTheme.onPrimary 深色字（对比度 ≥ 4.5:1）。
                color = if (filled) AppTheme.onPrimary else palette.textSecondary,
            )
        }
    }
}

@Composable
private fun FriendRequestsEmptyState(
    palette: AppPalette,
    onOpenAddFriend: () -> Unit,
) {
    val outerRing = if (palette.isDark) Color(0xFFF0C542).copy(alpha = 0.06f) else Color(0xFFE0AE12).copy(alpha = 0.08f)
    val innerRing = if (palette.isDark) Color(0xFFF0C542).copy(alpha = 0.13f) else Color(0xFFE0AE12).copy(alpha = 0.14f)
    val ringBorder = if (palette.isDark) Color(0xFFF0C542).copy(alpha = 0.20f) else Color(0xFFE0AE12).copy(alpha = 0.22f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 100.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(88.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(outerRing),
            )
            Surface(
                modifier = Modifier.size(60.dp),
                shape = CircleShape,
                color = innerRing,
                border = BorderStroke(1.dp, ringBorder),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.MarkEmailUnread,
                        contentDescription = null,
                        tint = palette.brandStrong,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        }

        Text(
            text = "暂无好友申请",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            modifier = Modifier.padding(top = 16.dp),
        )

        Spacer(modifier = Modifier.height(18.dp))

        AppPillButton(
            text = "添加好友",
            onClick = onOpenAddFriend,
        )
    }
}
