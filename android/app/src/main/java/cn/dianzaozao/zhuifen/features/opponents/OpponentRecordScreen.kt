package cn.dianzaozao.zhuifen.features.opponents

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PeopleOutline
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.core.domain.OpponentRecordTarget
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.core.state.PagedHistoryList
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 过往对手 / 对方战绩页，对应小程序 `subPages/user/opponentRecord.vue` 与 iOS `OpponentRecordView.swift`。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpponentRecordScreen(
    session: SessionStore,
    target: OpponentRecordTarget?,
    navigator: AppNavigator,
    onBack: () -> Unit,
    model: OpponentRecordModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val identity by session.identity.collectAsState()
    val resolvedModel = remember(model, session, target) {
        model ?: OpponentRecordModel(
            session = session,
            targetUserId = target?.userId ?: 0L,
            targetName = target?.name.orEmpty(),
            targetAvatar = target?.avatar.orEmpty(),
        )
    }
    val uiState by resolvedModel.uiState.collectAsState()
    val listState by resolvedModel.list.state.collectAsState()
    val viewModel = resolvedModel.viewModel
    val isStatsUnavailable = listState.phase is PagedHistoryList.Phase.Failed && listState.items.isEmpty()
    val totalOpponentsText = OpponentRecordRules.statDisplayText(uiState.totalOpponents, isFailed = isStatsUnavailable)
    val totalWinsText = OpponentRecordRules.statDisplayText(uiState.totalWins, isFailed = isStatsUnavailable)
    val cards = remember(listState.items, viewModel.subjectName) {
        OpponentRecordRules.cards(
            opponents = listState.items,
            subjectName = viewModel.subjectName,
        )
    }

    LaunchedEffect(resolvedModel) {
        resolvedModel.onAppear()
    }
    LaunchedEffect(resolvedModel, identity) {
        resolvedModel.onIdentityChanged()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .navigationBarsPadding(),
    ) {
        OpponentTopBar(title = viewModel.navigationTitle, onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = viewModel.loginHint,
                actionTitle = "去登录",
                onAction = { navigator.openLogin() },
                modifier = Modifier.weight(1f),
            )
        } else {
            val isSearching = uiState.keyword.trim().isNotEmpty()

            PullToRefreshBox(
                isRefreshing = listState.isRefreshing,
                onRefresh = { scope.launch { resolvedModel.refresh() } },
                modifier = Modifier.weight(1f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OpponentSearchBox(
                        keyword = uiState.keyword,
                        placeholder = viewModel.searchPlaceholder,
                        onKeywordChange = { resolvedModel.updateKeyword(it) },
                        onSearch = {
                            focusManager.clearFocus()
                            scope.launch { resolvedModel.search() }
                        },
                        onClear = {
                            resolvedModel.updateKeyword("")
                            scope.launch { resolvedModel.search() }
                        },
                    )

                    OpponentStatsCard(
                        totalOpponentsText = totalOpponentsText,
                        totalWinsText = totalWinsText,
                    )

                    if (listState.items.isEmpty()) {
                        when (val phase = listState.phase) {
                            is PagedHistoryList.Phase.Failed -> {
                                val feedback = LoadFailure(
                                    category = LoadFailure.Category.BUSINESS,
                                    message = phase.message,
                                ).feedback(resource = "过往对手")
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(300.dp),
                                ) {
                                    StateMessageView(
                                        icon = Icons.Rounded.WarningAmber,
                                        title = feedback.title,
                                        detail = feedback.description,
                                        actionTitle = feedback.actionText,
                                        onAction = {
                                            if (feedback.retryable) {
                                                scope.launch { resolvedModel.retry() }
                                            } else {
                                                onBack()
                                            }
                                        },
                                    )
                                }
                            }
                            PagedHistoryList.Phase.Empty -> {
                                val emptyTitle = if (isSearching) "没有找到匹配的对手" else viewModel.emptyText
                                val emptyDetail = if (isSearching) "换个昵称试试" else viewModel.emptyHint
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(300.dp),
                                ) {
                                    StateMessageView(
                                        icon = Icons.Rounded.PeopleOutline,
                                        title = emptyTitle,
                                        detail = emptyDetail.ifEmpty { null },
                                    )
                                }
                            }
                            PagedHistoryList.Phase.Idle,
                            PagedHistoryList.Phase.Loading,
                            PagedHistoryList.Phase.Loaded,
                            -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(
                                        color = AppTheme.primary,
                                        strokeWidth = 3.dp,
                                        modifier = Modifier.size(32.dp),
                                    )
                                    Text(
                                        text = "加载中...",
                                        fontSize = 14.sp,
                                        color = palette.textSecondary,
                                    )
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (!listState.refreshError.isNullOrBlank()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(AppTheme.danger.copy(alpha = 0.1f))
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = listState.refreshError.orEmpty(),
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
                                            .clickable { scope.launch { resolvedModel.refresh() } }
                                            .padding(horizontal = 6.dp, vertical = 4.dp),
                                    )
                                }
                            }

                            cards.forEach { card ->
                                OpponentCardRow(
                                    card = card,
                                    onClick = {
                                        navigator.open(
                                            OpponentRecordRules.h2hRoute(
                                                opponent = card.opponent,
                                                targetUserId = resolvedModel.targetUserId,
                                                targetName = resolvedModel.targetName,
                                                targetAvatar = resolvedModel.targetAvatar,
                                            ),
                                        )
                                    },
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                when {
                                    listState.isLoadingMore -> {
                                        Text(
                                            text = "加载中...",
                                            fontSize = 13.sp,
                                            color = palette.textSecondary,
                                        )
                                    }
                                    !listState.loadMoreError.isNullOrBlank() -> {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = listState.loadMoreError.orEmpty(),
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
                                                    .clickable { scope.launch { resolvedModel.list.loadMore() } }
                                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                    listState.hasMore -> {
                                        Text(
                                            text = "加载更多",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.brandStrong,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { scope.launch { resolvedModel.list.loadMore() } }
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                        )
                                    }
                                    else -> {
                                        Text(
                                            text = "没有更多了",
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

@Composable
private fun OpponentTopBar(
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
private fun OpponentSearchBox(
    keyword: String,
    placeholder: String,
    onKeywordChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = palette.textMuted,
            modifier = Modifier.size(18.dp),
        )
        Box(modifier = Modifier.weight(1f)) {
            if (keyword.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 15.sp,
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
                    fontSize = 15.sp,
                    color = palette.textPrimary,
                ),
                cursorBrush = SolidColor(palette.brandStrong),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (keyword.isNotEmpty()) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "清空搜索",
                tint = palette.textMuted,
                modifier = Modifier
                    .size(18.dp)
                    .clickable(onClick = onClear),
            )
        }
    }
}

@Composable
private fun OpponentStatsCard(
    totalOpponentsText: String,
    totalWinsText: String,
) {
    val palette = LocalAppPalette.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OpponentStatItem(
                label = "总对手数",
                value = totalOpponentsText,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(32.dp)
                    .background(palette.border),
            )
            OpponentStatItem(
                label = "总胜场",
                value = totalWinsText,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun OpponentStatItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = palette.textSecondary,
        )
        Text(
            text = value,
            style = TextStyle(
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = palette.textPrimary,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OpponentCardRow(
    card: OpponentCard,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(16.dp)
    val toneColor = when (card.tone) {
        OpponentTone.LEAD -> palette.success
        OpponentTone.TRAIL -> AppTheme.danger
        OpponentTone.BALANCED -> palette.info
        OpponentTone.WAITING -> palette.textSecondary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AvatarView(
            avatar = card.opponent.avatar,
            userId = card.opponent.id,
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
                    text = card.opponent.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    text = card.relationshipBadge,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = toneColor,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(toneColor.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                OpponentMetaChip(text = card.recordText)
                OpponentMetaChip(text = card.lastMatchText)
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = card.winRateText,
                style = TextStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = toneColor,
            )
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
private fun OpponentMetaChip(text: String) {
    val palette = LocalAppPalette.current
    Text(
        text = text,
        fontSize = 11.sp,
        color = palette.textSecondary,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(palette.subtle)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}
