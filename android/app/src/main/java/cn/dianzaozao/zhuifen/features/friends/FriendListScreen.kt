package cn.dianzaozao.zhuifen.features.friends

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PeopleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.MemberAvatarView
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

private sealed interface FriendConfirmAction {
    data class Delete(val friend: FriendInfo) : FriendConfirmAction
    data class Blacklist(val friend: FriendInfo) : FriendConfirmAction
}

/**
 * 好友列表页，1:1 复刻 iOS `FriendListView.swift` 与小程序 `subPages/social/friendList.vue`。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendListScreen(
    session: SessionStore,
    activity: ActivityStore,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: FriendListModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, activity, model) {
        model ?: FriendListModel(session = session, activity = activity)
    }
    val identity by session.identity.collectAsState()
    // 订阅分页、本地 overlay 与活动角标，确保任意状态变更立即重组。
    val listState by activeModel.list.state.collectAsState()
    val overlay by activeModel.overlay.collectAsState()
    val activityState by activity.state.collectAsState()

    var confirmAction by remember { mutableStateOf<FriendConfirmAction?>(null) }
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

    // 显式读取已收集快照，保持状态推导与最新流同步。
    val items = remember(listState, overlay, activeModel) { activeModel.items }
    val phase = remember(listState, overlay, activeModel) { activeModel.phase }
    val pendingCount = remember(activityState, activeModel) { activeModel.pendingCount }
    val refreshError = remember(listState, activeModel) { activeModel.refreshError }
    val loadMoreError = remember(listState, activeModel) { activeModel.loadMoreError }
    val isLoadingMore = remember(listState, activeModel) { activeModel.isLoadingMore }
    val hasMore = remember(listState, overlay, activeModel) { activeModel.hasMore }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        FriendTopBar(title = "好友列表", onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "登录后查看好友",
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
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "header") {
                        FriendListHeader(
                            pendingCount = pendingCount,
                            palette = palette,
                            onOpenAddFriend = { navigator.open(AppRoute.AddFriend) },
                            onOpenRequests = { navigator.open(AppRoute.FriendRequests) },
                        )
                    }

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
                        FriendListModel.Phase.Idle, FriendListModel.Phase.Loading -> {
                            item(key = "loading") {
                                FriendLoadingPlaceholder(
                                    text = "加载中...",
                                    palette = palette,
                                    topPaddingDp = 120,
                                )
                            }
                        }

                        is FriendListModel.Phase.Failed -> {
                            item(key = "failed") {
                                val feedback = activeModel.failure?.feedback(resource = "好友列表")
                                    ?: LoadFailure.Feedback(
                                        title = "好友列表加载失败",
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

                        FriendListModel.Phase.Empty -> {
                            item(key = "empty") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 100.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PeopleOutline,
                                        contentDescription = null,
                                        tint = palette.textMuted,
                                        modifier = Modifier.size(40.dp),
                                    )
                                    Text(
                                        text = "还没有好友",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.textPrimary,
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    AppPillButton(
                                        text = "添加好友",
                                        onClick = { navigator.open(AppRoute.AddFriend) },
                                    )
                                }
                            }
                        }

                        FriendListModel.Phase.Loaded -> {
                            items(
                                items = items,
                                key = { it.friendUserId },
                            ) { friend ->
                                FriendListRow(
                                    friend = friend,
                                    palette = palette,
                                    onOpenHomepage = { navigator.open(FriendRules.homepageRoute(friend)) },
                                    onRequestDelete = { confirmAction = FriendConfirmAction.Delete(friend) },
                                    onRequestBlacklist = { confirmAction = FriendConfirmAction.Blacklist(friend) },
                                )
                            }

                            if (hasMore || isLoadingMore || !loadMoreError.isNullOrEmpty()) {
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
                                            .padding(vertical = 14.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        when {
                                            isLoadingMore -> CircularProgressIndicator(
                                                color = AppTheme.primary,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            !loadMoreError.isNullOrEmpty() -> Text(
                                                text = loadMoreError,
                                                fontSize = 12.sp,
                                                color = palette.textMuted,
                                            )
                                            else -> Text(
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

    when (val action = confirmAction) {
        is FriendConfirmAction.Delete -> {
            AlertDialog(
                onDismissRequest = { confirmAction = null },
                containerColor = palette.card,
                title = {
                    Text(
                        text = "删除好友",
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                },
                text = {
                    Text(
                        text = FriendRules.deleteConfirmMessage(action.friend.nickname),
                        color = palette.textSecondary,
                    )
                },
                dismissButton = {
                    TextButton(onClick = { confirmAction = null }) {
                        Text("取消", color = palette.textSecondary)
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val targetFriend = action.friend
                            confirmAction = null
                            scope.launch {
                                if (activeModel.delete(targetFriend)) {
                                    toast.show("已删除")
                                } else {
                                    toast.show("删除失败")
                                }
                            }
                        },
                    ) {
                        Text("删除", fontWeight = FontWeight.SemiBold, color = palette.danger)
                    }
                },
            )
        }

        is FriendConfirmAction.Blacklist -> {
            AlertDialog(
                onDismissRequest = { confirmAction = null },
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
                        text = FriendRules.blacklistConfirmMessage(action.friend.nickname),
                        color = palette.textSecondary,
                    )
                },
                dismissButton = {
                    TextButton(onClick = { confirmAction = null }) {
                        Text("取消", color = palette.textSecondary)
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val targetFriend = action.friend
                            confirmAction = null
                            scope.launch {
                                if (activeModel.addToBlacklist(targetFriend)) {
                                    toast.show("已加入黑名单")
                                } else {
                                    toast.show("操作失败")
                                }
                            }
                        },
                    ) {
                        Text("确认拉黑", fontWeight = FontWeight.SemiBold, color = palette.danger)
                    }
                },
            )
        }

        null -> Unit
    }
}

@Composable
private fun FriendListHeader(
    pendingCount: Int,
    palette: AppPalette,
    onOpenAddFriend: () -> Unit,
    onOpenRequests: () -> Unit,
) {
    val badge = FriendRules.pendingBadgeText(pendingCount)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(36.dp)
                .clip(CircleShape)
                .background(palette.subtle)
                .clickable(role = Role.Button, onClick = onOpenAddFriend)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(17.dp),
            )
            Text(
                text = "搜索/添加好友",
                fontSize = 14.sp,
                color = palette.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .semantics {
                    contentDescription = if (pendingCount > 0) {
                        "好友申请，$pendingCount 条待处理"
                    } else {
                        "好友申请"
                    }
                }
                .clickable(role = Role.Button, onClick = onOpenRequests),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.AccountCircle,
                contentDescription = null,
                tint = palette.brandStrong,
                modifier = Modifier.size(28.dp),
            )
            if (badge != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-2).dp, y = 2.dp)
                        .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                        .clip(CircleShape)
                        .background(AppTheme.danger)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = badge,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun FriendListRow(
    friend: FriendInfo,
    palette: AppPalette,
    onOpenHomepage: () -> Unit,
    onRequestDelete: () -> Unit,
    onRequestBlacklist: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onOpenHomepage),
        shape = RoundedCornerShape(12.dp),
        color = palette.card,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MemberAvatarView(
                avatar = friend.avatar,
                userId = friend.friendUserId,
                vipLevel = friend.vipLevel,
                rankLevel = friend.rankLevel,
                size = 40.dp,
                reserveFrame = true,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = FriendRules.displayName(friend.nickname),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (friend.rankName.isNotEmpty()) {
                        Text(
                            text = friend.rankName,
                            fontSize = 11.sp,
                            color = palette.brandStrong,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(palette.brandTint)
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                }
                Text(
                    text = "ID: ${friend.friendUserId}",
                    fontSize = 12.sp,
                    color = palette.textMuted,
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "好友操作",
                        tint = palette.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = palette.card,
                ) {
                    DropdownMenuItem(
                        text = { Text("删除好友", color = palette.danger) },
                        onClick = {
                            menuExpanded = false
                            onRequestDelete()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("加入黑名单", color = palette.textPrimary) },
                        onClick = {
                            menuExpanded = false
                            onRequestBlacklist()
                        },
                    )
                }
            }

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
internal fun FriendTopBar(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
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
            actions()
        }
        HorizontalDivider(thickness = 1.dp, color = palette.border)
    }
}

@Composable
internal fun FriendRefreshBanner(
    message: String,
    palette: AppPalette,
    onRetry: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(9.dp),
        color = AppTheme.danger.copy(alpha = 0.10f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = message,
                fontSize = 12.sp,
                color = palette.danger,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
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
internal fun FriendLoadingPlaceholder(
    text: String,
    palette: AppPalette,
    topPaddingDp: Int = 120,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = topPaddingDp.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CircularProgressIndicator(
            color = AppTheme.primary,
            strokeWidth = 2.5.dp,
            modifier = Modifier.size(28.dp),
        )
        Text(
            text = text,
            fontSize = 14.sp,
            color = palette.textMuted,
        )
    }
}
