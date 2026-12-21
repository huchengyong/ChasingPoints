package cn.dianzaozao.zhuifen.features.messages

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MailOutline
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.NotificationInfo
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import java.time.Instant
import kotlinx.coroutines.launch

/**
 * 消息 Tab 根页面，1:1 复刻 iOS `MessageCenterView.swift` 与小程序 `pages/message/index.vue`。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageCenterScreen(
    session: SessionStore,
    activity: ActivityStore,
    navigator: AppNavigator,
    toast: ToastCenter,
    model: MessageCenterModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val resolvedModel = remember(model, session, activity) {
        model ?: MessageCenterModel(session = session, activity = activity)
    }

    val identity by session.identity.collectAsState()
    val activityState by activity.state.collectAsState()
    val listState by resolvedModel.list.state.collectAsState()
    val overlayState by resolvedModel.overlay.collectAsState()

    val snapshot = resolvedModel.snapshot(
        listState = listState,
        overlayState = overlayState,
        activityState = activityState,
    )

    var previousIdentity by remember(resolvedModel) { mutableStateOf(identity) }

    LaunchedEffect(resolvedModel) {
        resolvedModel.onAppear()
    }

    LaunchedEffect(resolvedModel, identity) {
        if (identity != previousIdentity) {
            previousIdentity = identity
            resolvedModel.identityChanged()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, resolvedModel) {
        var pausedSinceResume = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> pausedSinceResume = true
                Lifecycle.Event.ON_RESUME -> {
                    if (pausedSinceResume) {
                        pausedSinceResume = false
                        scope.launch { resolvedModel.onAppear() }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val cardBorderColor = if (palette.isDark) {
        Color(0xFFF0C542).copy(alpha = 0.10f)
    } else {
        Color(0xFFE9E2CF)
    }
    val dividerColor = if (palette.isDark) {
        Color(0xFFFFF7E1).copy(alpha = 0.06f)
    } else {
        Color(0xFFE9E2CF).copy(alpha = 0.72f)
    }
    val unreadTintColor = if (palette.isDark) {
        Color(0xFFF0C542).copy(alpha = 0.045f)
    } else {
        Color(0xFFE0AE12).copy(alpha = 0.045f)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .statusBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Text(
                text = "消息",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )
        }

        if (identity == null) {
            MessageGuestState(
                palette = palette,
                onOpenLogin = { navigator.openLogin() },
            )
        } else {
            PullToRefreshBox(
                isRefreshing = snapshot.isRefreshing,
                onRefresh = { scope.launch { resolvedModel.refresh() } },
                modifier = Modifier.fillMaxSize(),
            ) {
                val now = resolvedModel.nowProvider()
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp),
                ) {
                    item(key = "entry-card") {
                        MessageEntryCard(
                            entries = snapshot.entries,
                            palette = palette,
                            cardBorderColor = cardBorderColor,
                            dividerColor = dividerColor,
                            onSelect = { entry -> navigator.open(entry.route) },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }

                    if (snapshot.phase == MessageCenterModel.Phase.Loaded &&
                        snapshot.items.isNotEmpty() &&
                        snapshot.unreadCount > 0
                    ) {
                        item(key = "top-bar") {
                            MessageUnreadTopBar(
                                unreadCount = snapshot.unreadCount,
                                palette = palette,
                                onMarkAllRead = {
                                    scope.launch {
                                        if (resolvedModel.markAllRead()) {
                                            toast.show("全部标为已读")
                                        } else {
                                            toast.show("操作失败")
                                        }
                                    }
                                },
                                modifier = Modifier.padding(
                                    start = 20.dp,
                                    end = 20.dp,
                                    top = 12.dp,
                                    bottom = 4.dp,
                                ),
                            )
                        }
                    }

                    val refreshError = snapshot.refreshError
                    if (!refreshError.isNullOrEmpty()) {
                        item(key = "refresh-error") {
                            MessageRefreshBanner(
                                message = refreshError,
                                palette = palette,
                                onRetry = { scope.launch { resolvedModel.retry() } },
                                modifier = Modifier.padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 8.dp,
                                    bottom = 4.dp,
                                ),
                            )
                        }
                    }

                    when (snapshot.phase) {
                        MessageCenterModel.Phase.Idle,
                        MessageCenterModel.Phase.Loading,
                        -> {
                            item(key = "loading") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(color = AppTheme.primary)
                                }
                            }
                        }

                        is MessageCenterModel.Phase.Failed -> {
                            item(key = "failed") {
                                val feedback = snapshot.failure?.feedback(resource = "消息中心")
                                    ?: LoadFailure.Feedback(
                                        title = "消息中心加载失败",
                                        description = "请稍后重试",
                                        actionText = "重试",
                                        retryable = true,
                                    )
                                StateMessageView(
                                    icon = Icons.Rounded.ErrorOutline,
                                    title = feedback.title,
                                    detail = feedback.description,
                                    actionTitle = feedback.actionText,
                                    onAction = { scope.launch { resolvedModel.retry() } },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 300.dp),
                                )
                            }
                        }

                        MessageCenterModel.Phase.Empty -> {
                            item(key = "empty") {
                                MessageEmptyState(palette = palette)
                            }
                        }

                        MessageCenterModel.Phase.Loaded -> {
                            val listItems = snapshot.items
                            itemsIndexed(
                                items = listItems,
                                key = { _, item -> item.id },
                            ) { index, item ->
                                val isFirst = index == 0
                                val isLast = index == listItems.lastIndex
                                val topPad = if (isFirst) {
                                    if (snapshot.unreadCount > 0) 4.dp else 12.dp
                                } else {
                                    0.dp
                                }
                                val bottomPad = if (isLast) 8.dp else 0.dp
                                val unread = !resolvedModel.isRead(item)

                                NotificationSwipeRow(
                                    item = item,
                                    unread = unread,
                                    now = now,
                                    isFirst = isFirst,
                                    isLast = isLast,
                                    palette = palette,
                                    cardBorderColor = cardBorderColor,
                                    dividerColor = dividerColor,
                                    unreadTintColor = unreadTintColor,
                                    onTap = {
                                        scope.launch {
                                            resolvedModel.markRead(item)
                                            MessageCenterRules.notificationRoute(
                                                type = item.type,
                                                data = item.data,
                                            )?.let { route ->
                                                navigator.open(route)
                                            }
                                        }
                                    },
                                    onDelete = {
                                        scope.launch {
                                            if (resolvedModel.delete(item)) {
                                                toast.show("已删除")
                                            } else {
                                                toast.show("删除失败")
                                            }
                                        }
                                    },
                                    modifier = Modifier.padding(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = topPad,
                                        bottom = bottomPad,
                                    ),
                                )
                            }

                            if (snapshot.hasMore) {
                                item(key = "load-more") {
                                    MessageLoadMoreRow(
                                        isLoadingMore = snapshot.isLoadingMore,
                                        palette = palette,
                                        onLoadMore = { scope.launch { resolvedModel.loadMore() } },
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
private fun MessageGuestState(
    palette: AppPalette,
    onOpenLogin: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
            .padding(top = 100.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .background(palette.brandTint, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Forum,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(30.dp),
            )
        }
        Text(
            text = "登录后查看消息",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
            modifier = Modifier.padding(top = 14.dp),
        )
        AppPillButton(
            text = "登录 / 注册",
            onClick = onOpenLogin,
            modifier = Modifier.padding(top = 20.dp),
        )
    }
}

@Composable
private fun MessageEntryCard(
    entries: List<MessageEntry>,
    palette: AppPalette,
    cardBorderColor: Color,
    dividerColor: Color,
    onSelect: (MessageEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = palette.card,
        border = BorderStroke(1.dp, cardBorderColor),
    ) {
        Column {
            entries.forEachIndexed { index, entry ->
                if (index > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 62.dp)
                            .height(1.dp)
                            .background(dividerColor),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(entry) }
                        .clearAndSetSemantics {
                            contentDescription = entry.accessibilityLabel
                            role = Role.Button
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(palette.brandTint, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = entryIcon(entry.id),
                            contentDescription = null,
                            tint = palette.brandStrong,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = entry.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (entry.countText.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                                .background(AppTheme.danger, CircleShape)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = entry.countText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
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
    }
}

@Composable
private fun MessageUnreadTopBar(
    unreadCount: Int,
    palette: AppPalette,
    onMarkAllRead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$unreadCount 条未读",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textSecondary,
        )
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = "全部已读",
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = palette.brandStrong,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onMarkAllRead)
                .padding(horizontal = 4.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun MessageRefreshBanner(
    message: String,
    palette: AppPalette,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(9.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = message,
                fontSize = 12.sp,
                color = palette.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationSwipeRow(
    item: NotificationInfo,
    unread: Boolean,
    now: Instant,
    isFirst: Boolean,
    isLast: Boolean,
    palette: AppPalette,
    cardBorderColor: Color,
    dividerColor: Color,
    unreadTintColor: Color,
    onTap: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowShape = RoundedCornerShape(
        topStart = if (isFirst) 14.dp else 0.dp,
        topEnd = if (isFirst) 14.dp else 0.dp,
        bottomStart = if (isLast) 14.dp else 0.dp,
        bottomEnd = if (isLast) 14.dp else 0.dp,
    )
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
            }
            // 删除成功时由列表数据移除该行；失败时自动回弹不留空白占位。
            false
        },
    )

    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier.clip(rowShape),
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(AppTheme.danger)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "删除",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "删除",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(rowShape)
                .background(palette.card)
                .then(
                    if (unread) Modifier.background(unreadTintColor) else Modifier,
                )
                .groupedRowBorder(
                    isFirst = isFirst,
                    isLast = isLast,
                    radius = 14.dp,
                    borderColor = cardBorderColor,
                )
                .clickable(onClick = onTap)
                .semantics {
                    stateDescription = if (unread) "未读" else "已读"
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(typeBgColor(item.type, palette))
                        .border(
                            width = 1.dp,
                            color = typeBorderColor(item.type, palette, cardBorderColor),
                            shape = RoundedCornerShape(12.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = typeIcon(item.type),
                        contentDescription = null,
                        tint = typeIconColor(item.type, palette),
                        modifier = Modifier.size(20.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                text = item.title,
                                fontSize = 14.sp,
                                fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (unread) palette.textPrimary else palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (unread) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .background(palette.brandStrong, CircleShape),
                                )
                            }
                        }
                        Text(
                            text = MessageCenterRules.formatNotificationTime(
                                createdAt = item.createdAt,
                                now = now,
                            ),
                            fontSize = 11.sp,
                            color = palette.textMuted,
                            maxLines = 1,
                            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                    Text(
                        text = item.content,
                        fontSize = 12.5.sp,
                        color = if (unread) palette.textSecondary else palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (!isLast) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 65.dp)
                        .height(1.dp)
                        .background(dividerColor),
                )
            }
        }
    }
}

@Composable
private fun MessageEmptyState(palette: AppPalette) {
    val outerRing = if (palette.isDark) {
        Color(0xFFF0C542).copy(alpha = 0.06f)
    } else {
        Color(0xFFE0AE12).copy(alpha = 0.08f)
    }
    val innerRing = if (palette.isDark) {
        Color(0xFFF0C542).copy(alpha = 0.13f)
    } else {
        Color(0xFFE0AE12).copy(alpha = 0.14f)
    }
    val ringBorder = if (palette.isDark) {
        Color(0xFFF0C542).copy(alpha = 0.20f)
    } else {
        Color(0xFFE0AE12).copy(alpha = 0.22f)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 72.dp, bottom = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .background(outerRing, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .background(innerRing, CircleShape)
                    .border(1.dp, ringBorder, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Notifications,
                    contentDescription = null,
                    tint = palette.brandStrong,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Text(
            text = "暂无消息通知",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

@Composable
private fun MessageLoadMoreRow(
    isLoadingMore: Boolean,
    palette: AppPalette,
    onLoadMore: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isLoadingMore, onClick = onLoadMore)
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isLoadingMore) {
            CircularProgressIndicator(
                color = AppTheme.primary,
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.dp,
            )
        } else {
            Text(
                text = "加载更多",
                fontSize = 13.sp,
                color = palette.brandStrong,
            )
        }
    }
}

/** 分组列表行外边框：首尾行带圆角，中间行仅画左右边，避免与缩进分割线冲突。 */
private fun Modifier.groupedRowBorder(
    isFirst: Boolean,
    isLast: Boolean,
    radius: Dp,
    borderColor: Color,
): Modifier = drawWithContent {
    drawContent()
    val strokeWidth = 1.dp.toPx()
    val half = strokeWidth / 2f
    val r = radius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
    val left = half
    val right = size.width - half
    val top = if (isFirst) half else 0f
    val bottom = if (isLast) size.height - half else size.height

    val path = Path().apply {
        when {
            isFirst && isLast -> {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        left = left,
                        top = half,
                        right = right,
                        bottom = size.height - half,
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
                    ),
                )
            }
            isFirst -> {
                moveTo(left, bottom)
                lineTo(left, top + r)
                arcTo(
                    rect = Rect(left, top, left + 2 * r, top + 2 * r),
                    startAngleDegrees = 180f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false,
                )
                lineTo(right - r, top)
                arcTo(
                    rect = Rect(right - 2 * r, top, right, top + 2 * r),
                    startAngleDegrees = 270f,
                    sweepAngleDegrees = 90f,
                    forceMoveTo = false,
                )
                lineTo(right, bottom)
            }
            isLast -> {
                moveTo(left, top)
                lineTo(left, bottom - r)
                arcTo(
                    rect = Rect(left, bottom - 2 * r, left + 2 * r, bottom),
                    startAngleDegrees = 180f,
                    sweepAngleDegrees = -90f,
                    forceMoveTo = false,
                )
                lineTo(right - r, bottom)
                arcTo(
                    rect = Rect(right - 2 * r, bottom - 2 * r, right, bottom),
                    startAngleDegrees = 90f,
                    sweepAngleDegrees = -90f,
                    forceMoveTo = false,
                )
                lineTo(right, top)
            }
            else -> {
                moveTo(left, top)
                lineTo(left, bottom)
                moveTo(right, top)
                lineTo(right, bottom)
            }
        }
    }
    drawPath(path = path, color = borderColor, style = Stroke(width = strokeWidth))
}

private fun entryIcon(id: String): ImageVector = when (id) {
    "friend-requests" -> Icons.Rounded.PersonAdd
    else -> Icons.Rounded.MailOutline
}

private fun typeIcon(type: String): ImageVector = when (type) {
    "challenge" -> Icons.Rounded.LocalFireDepartment
    "tournament" -> Icons.Rounded.EmojiEvents
    "friend_request" -> Icons.Rounded.PersonAdd
    "follow" -> Icons.Rounded.Star
    "match_result" -> Icons.Rounded.Flag
    "rank_change" -> Icons.Rounded.BarChart
    "season_rollover" -> Icons.Rounded.Autorenew
    "system" -> Icons.Rounded.Campaign
    else -> Icons.Rounded.NotificationsActive
}

private fun typeIconColor(type: String, palette: AppPalette): Color = when (type) {
    "match_result", "rank_change", "season_rollover" -> palette.info
    "system" -> palette.textMuted
    else -> palette.brandStrong
}

private fun typeBgColor(type: String, palette: AppPalette): Color = when (type) {
    "match_result", "rank_change", "season_rollover" -> {
        palette.info.copy(alpha = if (palette.isDark) 0.14f else 0.10f)
    }
    "system" -> palette.subtle
    else -> Color(0xFFE0AE12).copy(alpha = if (palette.isDark) 0.16f else 0.13f)
}

private fun typeBorderColor(type: String, palette: AppPalette, cardBorderColor: Color): Color =
    when (type) {
        "match_result", "rank_change", "season_rollover" -> {
            palette.info.copy(alpha = if (palette.isDark) 0.22f else 0.18f)
        }
        "system" -> cardBorderColor
        else -> {
            if (palette.isDark) {
                Color(0xFFF0C542).copy(alpha = 0.24f)
            } else {
                Color(0xFFE0AE12).copy(alpha = 0.20f)
            }
        }
    }
