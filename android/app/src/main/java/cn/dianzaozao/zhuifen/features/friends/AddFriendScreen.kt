package cn.dianzaozao.zhuifen.features.friends

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 添加好友页，1:1 复刻 iOS `AddFriendView.swift` 与小程序 `subPages/social/addFriend.vue`。
 */
@Composable
fun AddFriendScreen(
    session: SessionStore,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: AddFriendModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, model) {
        model ?: AddFriendModel(session = session)
    }
    val identity by session.identity.collectAsState()
    val uiState by activeModel.state.collectAsState()

    LaunchedEffect(uiState.notice) {
        val message = uiState.notice ?: return@LaunchedEffect
        toast.show(message)
        activeModel.clearNotice()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        FriendTopBar(title = "添加好友", onBack = onBack)

        AddFriendSearchBar(
            keyword = uiState.keyword,
            isSearching = uiState.phase == AddFriendModel.Phase.Searching,
            palette = palette,
            onKeywordChange = { activeModel.updateKeyword(it) },
            onClear = { activeModel.clear() },
            onSearch = { scope.launch { activeModel.search() } },
        )

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "登录后添加好友",
                actionTitle = "去登录",
                onAction = { navigator.openLogin() },
                modifier = Modifier.weight(1f),
            )
        } else {
            when (uiState.phase) {
                AddFriendModel.Phase.Idle -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(top = 120.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = palette.textMuted,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                }

                AddFriendModel.Phase.Searching -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(
                            color = AppTheme.primary,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = "搜索中...",
                            fontSize = 14.sp,
                            color = palette.textMuted,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }

                is AddFriendModel.Phase.Failed -> {
                    val feedback = uiState.failure?.feedback(resource = "搜索结果")
                        ?: LoadFailure.Feedback(
                            title = "搜索用户失败",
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
                        modifier = Modifier.weight(1f),
                    )
                }

                AddFriendModel.Phase.Empty -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(top = 100.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "未找到相关用户",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                        )
                    }
                }

                AddFriendModel.Phase.Loaded -> {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            items = uiState.results,
                            key = { it.userId },
                        ) { item ->
                            val status = uiState.statuses[item.userId] ?: FriendRules.searchStatus(
                                isFriend = item.isFriend,
                                hasPendingRequest = item.hasPendingRequest,
                            )
                            val busy = item.userId in uiState.busyIds
                            AddFriendResultRow(
                                item = item,
                                status = status,
                                busy = busy,
                                palette = palette,
                                onAdd = {
                                    scope.launch {
                                        when (val outcome = activeModel.sendRequest(item)) {
                                            FriendActionOutcome.Success -> toast.show("请求已发送")
                                            is FriendActionOutcome.Failure -> toast.show(outcome.message)
                                        }
                                    }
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
private fun AddFriendSearchBar(
    keyword: String,
    isSearching: Boolean,
    palette: AppPalette,
    onKeywordChange: (String) -> Unit,
    onClear: () -> Unit,
    onSearch: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.card)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(38.dp)
                .clip(CircleShape)
                .background(palette.subtle)
                .padding(start = 12.dp, end = if (keyword.isNotEmpty()) 4.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(17.dp),
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (keyword.isEmpty()) {
                    Text(
                        text = "搜索昵称或手机号",
                        fontSize = 14.sp,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = keyword,
                    onValueChange = onKeywordChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 14.sp,
                        color = palette.textPrimary,
                    ),
                    cursorBrush = SolidColor(palette.brandStrong),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (keyword.isNotEmpty()) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cancel,
                        contentDescription = "清空搜索",
                        tint = palette.textMuted,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }

        Surface(
            modifier = Modifier
                .height(38.dp)
                .alpha(if (isSearching) 0.6f else 1f)
                .clip(CircleShape)
                .clickable(enabled = !isSearching, role = Role.Button, onClick = onSearch),
            shape = CircleShape,
            color = AppTheme.primary,
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "搜索",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppTheme.onPrimary,
                )
            }
        }
    }
}

@Composable
private fun AddFriendResultRow(
    item: SearchUserItem,
    status: FriendSearchStatus,
    busy: Boolean,
    palette: AppPalette,
    onAdd: () -> Unit,
) {
    val buttonTitle = when (status) {
        FriendSearchStatus.FRIEND -> "已是好友"
        FriendSearchStatus.PENDING -> "已发送"
        FriendSearchStatus.ADDABLE -> if (busy) "发送中…" else "添加"
    }
    val buttonTextColor = when (status) {
        FriendSearchStatus.FRIEND -> palette.success
        FriendSearchStatus.PENDING -> palette.textMuted
        // 遵循 DESIGN.md：品牌金底色配 AppTheme.onPrimary 深色字（对比度 ≥ 4.5:1）。
        FriendSearchStatus.ADDABLE -> AppTheme.onPrimary
    }
    val buttonBgColor = when (status) {
        FriendSearchStatus.FRIEND -> palette.success.copy(alpha = 0.12f)
        FriendSearchStatus.PENDING -> palette.subtle
        FriendSearchStatus.ADDABLE -> AppTheme.primary
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = palette.card,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AvatarView(
                avatar = item.avatar,
                userId = item.userId,
                size = 44.dp,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = FriendRules.displayName(item.nickname),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "ID: ${item.userId}",
                    fontSize = 12.sp,
                    color = palette.textMuted,
                )
            }

            Surface(
                modifier = Modifier
                    .height(30.dp)
                    .alpha(if (busy) 0.6f else 1f)
                    .clip(CircleShape)
                    .clickable(
                        enabled = status == FriendSearchStatus.ADDABLE && !busy,
                        role = Role.Button,
                        onClick = onAdd,
                    ),
                shape = CircleShape,
                color = buttonBgColor,
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = buttonTitle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = buttonTextColor,
                    )
                }
            }
        }
    }
}
