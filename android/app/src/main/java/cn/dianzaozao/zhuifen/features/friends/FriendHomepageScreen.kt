package cn.dianzaozao.zhuifen.features.friends

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MoreVert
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.domain.ChallengeComposeTarget
import cn.dianzaozao.zhuifen.core.domain.FriendHomepageTarget
import cn.dianzaozao.zhuifen.core.domain.OpponentRecordTarget
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.core.state.ResourceLoader
import cn.dianzaozao.zhuifen.features.opponents.OpponentCard
import cn.dianzaozao.zhuifen.features.opponents.OpponentRecordRules
import cn.dianzaozao.zhuifen.features.opponents.OpponentTone
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.AppSecondaryButton
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.MemberAvatarView
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 好友主页，1:1 复刻 iOS `FriendHomepageView.swift` 与小程序 `subPages/social/friendHomepage.vue`。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendHomepageScreen(
    session: SessionStore,
    target: FriendHomepageTarget,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: FriendHomepageModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, target, model) {
        model ?: FriendHomepageModel(session = session, target = target)
    }
    val identity by session.identity.collectAsState()
    val user by session.user.collectAsState()
    val loaderState by activeModel.loader.state.collectAsState()
    var isPullRefreshing by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showBlockConfirm by remember { mutableStateOf(false) }
    var isBlocking by remember { mutableStateOf(false) }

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

    val preloaded = activeModel.preloadedSnapshot
    val isFailed = if (preloaded != null) {
        preloaded.failure != null
    } else {
        loaderState.phase is ResourceLoader.Phase.Failed
    }
    val isLoaded = if (preloaded != null) {
        preloaded.failure == null
    } else {
        loaderState.phase is ResourceLoader.Phase.Loaded
    }
    val failure = if (preloaded != null) preloaded.failure else loaderState.failure
    val refreshError = if (preloaded != null) preloaded.refreshError else loaderState.refreshError

    val openCheckedRoute: (AppRoute) -> Unit = { route ->
        if (activeModel.target.userId <= 0L) {
            toast.show("好友信息异常")
        } else {
            navigator.open(route)
        }
    }

    val canModerateTarget = identity != null &&
        activeModel.target.userId > 0L &&
        activeModel.target.userId != identity?.userId

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        FriendTopBar(
            title = "好友主页",
            onBack = onBack,
            actions = {
                if (canModerateTarget) {
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "更多操作",
                                tint = palette.textPrimary,
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("举报用户") },
                                onClick = {
                                    showOverflowMenu = false
                                    navigator.open(
                                        AppRoute.Feedback(
                                            prefill = FriendRules.reportFeedbackPrefill(activeModel.target),
                                        ),
                                    )
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("拉黑该用户", color = palette.danger) },
                                enabled = !isBlocking,
                                onClick = {
                                    showOverflowMenu = false
                                    showBlockConfirm = true
                                },
                            )
                        }
                    }
                }
            },
        )

        if (showBlockConfirm) {
            AlertDialog(
                onDismissRequest = { if (!isBlocking) showBlockConfirm = false },
                title = { Text("加入黑名单") },
                text = { Text(FriendRules.blacklistConfirmMessage(activeModel.target.name)) },
                confirmButton = {
                    TextButton(
                        enabled = !isBlocking,
                        onClick = {
                            scope.launch {
                                isBlocking = true
                                val errorMessage = activeModel.addToBlacklist()
                                isBlocking = false
                                showBlockConfirm = false
                                if (errorMessage == null) {
                                    toast.show("已加入黑名单")
                                    onBack()
                                } else {
                                    toast.show(errorMessage)
                                }
                            }
                        },
                    ) {
                        Text("确认拉黑", fontWeight = FontWeight.SemiBold, color = palette.danger)
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !isBlocking,
                        onClick = { showBlockConfirm = false },
                    ) {
                        Text("取消")
                    }
                },
            )
        }

        when {
            isFailed -> {
                val feedback = failure?.feedback(resource = "好友主页")
                    ?: LoadFailure.Feedback(
                        title = "好友主页加载失败",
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

            !isLoaded -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    FriendLoadingPlaceholder(
                        text = "加载中…",
                        palette = palette,
                        topPaddingDp = 0,
                    )
                }
            }

            else -> {
                val summary = remember(loaderState, user, activeModel) { activeModel.summary }
                val cards = remember(loaderState, user, activeModel) { activeModel.cards }
                val hidden = remember(loaderState, activeModel) { activeModel.hidden }

                PullToRefreshBox(
                    isRefreshing = isPullRefreshing || loaderState.isRefreshing,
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
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (!refreshError.isNullOrEmpty()) {
                            FriendRefreshBanner(
                                message = refreshError,
                                palette = palette,
                                onRetry = { scope.launch { activeModel.refresh() } },
                            )
                        }

                        FriendHomepageHeroCard(
                            target = activeModel.target,
                            summary = summary,
                            hidden = hidden,
                            palette = palette,
                            onOpenPkReport = {
                                openCheckedRoute(AppRoute.FriendPkReport(target = activeModel.target))
                            },
                            onOpenHonorWall = {
                                openCheckedRoute(AppRoute.FriendHonorWall(userId = activeModel.target.userId))
                            },
                            onOpenGear = {
                                openCheckedRoute(
                                    AppRoute.GearFriend(
                                        userId = activeModel.target.userId,
                                        name = activeModel.target.name,
                                    ),
                                )
                            },
                            onOpenChallengeCompose = {
                                openCheckedRoute(
                                    AppRoute.ChallengeCompose(
                                        target = ChallengeComposeTarget(
                                            userId = activeModel.target.userId,
                                            nickname = FriendRules.displayName(activeModel.target.name),
                                            avatar = activeModel.target.avatar,
                                        ),
                                    ),
                                )
                            },
                        )

                        FriendHomepageBattleSection(
                            target = activeModel.target,
                            summary = summary,
                            hidden = hidden,
                            cards = cards,
                            palette = palette,
                            onOpenAllOpponents = {
                                openCheckedRoute(
                                    AppRoute.OpponentRecord(
                                        target = OpponentRecordTarget(
                                            userId = activeModel.target.userId,
                                            name = FriendRules.displayName(activeModel.target.name),
                                            avatar = activeModel.target.avatar,
                                        ),
                                    ),
                                )
                            },
                            onOpenH2h = { card ->
                                navigator.open(
                                    OpponentRecordRules.h2hRoute(
                                        opponent = card.opponent,
                                        targetUserId = activeModel.target.userId,
                                        targetName = activeModel.target.name,
                                        targetAvatar = activeModel.target.avatar,
                                    ),
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FriendHomepageHeroCard(
    target: FriendHomepageTarget,
    summary: FriendHomepageSummary,
    hidden: Boolean,
    palette: AppPalette,
    onOpenPkReport: () -> Unit,
    onOpenHonorWall: () -> Unit,
    onOpenGear: () -> Unit,
    onOpenChallengeCompose: () -> Unit,
) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (target.avatar.isNotEmpty() || target.vipLevel > 0) {
                    MemberAvatarView(
                        avatar = target.avatar,
                        userId = target.userId,
                        vipLevel = target.vipLevel,
                        rankLevel = target.rankLevel,
                        size = 60.dp,
                        reserveFrame = true,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(palette.brandTint),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = avatarInitial(target.name),
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.brandStrong,
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = FriendRules.displayName(target.name),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (target.rankName.isNotEmpty()) {
                            Text(
                                text = target.rankName,
                                fontSize = 11.sp,
                                color = palette.brandStrong,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(palette.brandTint)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = "ID: ${if (target.userId > 0L) target.userId.toString() else "--"}",
                        fontSize = 12.sp,
                        color = palette.textMuted,
                    )
                }
            }

            if (!hidden) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FriendFactChip(summary.totalMatchesText, palette)
                    FriendFactChip(summary.recordText, palette)
                    FriendFactChip(summary.recentMatchText, palette)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppPrimaryButton(
                    text = "PK 报表",
                    onClick = onOpenPkReport,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AppSecondaryButton(
                        text = "荣誉墙",
                        onClick = onOpenHonorWall,
                        modifier = Modifier.weight(1f),
                    )
                    AppSecondaryButton(
                        text = "TA 的装备",
                        onClick = onOpenGear,
                        modifier = Modifier.weight(1f),
                    )
                }
                AppSecondaryButton(
                    text = "发起约球",
                    onClick = onOpenChallengeCompose,
                )
            }
        }
    }
}

@Composable
private fun FriendFactChip(
    text: String,
    palette: AppPalette,
) {
    if (text.isEmpty()) return
    Text(
        text = text,
        fontSize = 11.sp,
        color = palette.textSecondary,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(palette.subtle)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
private fun FriendHomepageBattleSection(
    target: FriendHomepageTarget,
    summary: FriendHomepageSummary,
    hidden: Boolean,
    cards: List<OpponentCard>,
    palette: AppPalette,
    onOpenAllOpponents: () -> Unit,
    onOpenH2h: (OpponentCard) -> Unit,
) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = summary.battleSectionTitle,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                if (!hidden && target.userId > 0L) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(role = Role.Button, onClick = onOpenAllOpponents)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "过往对手",
                            fontSize = 12.sp,
                            color = palette.brandStrong,
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = palette.brandStrong,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }

            when {
                hidden -> FriendBattleEmptyBox(title = summary.hiddenTitle, detail = "", palette = palette)
                cards.isEmpty() -> FriendBattleEmptyBox(
                    title = summary.emptyTitle,
                    detail = summary.emptyDesc,
                    palette = palette,
                )
                else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (card in cards) {
                        FriendBattleRow(
                            card = card,
                            palette = palette,
                            onClick = { onOpenH2h(card) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FriendBattleEmptyBox(
    title: String,
    detail: String,
    palette: AppPalette,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.subtle)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
        )
        if (detail.isNotEmpty()) {
            Text(
                text = detail,
                fontSize = 12.sp,
                color = palette.textMuted,
            )
        }
    }
}

@Composable
private fun FriendBattleRow(
    card: OpponentCard,
    palette: AppPalette,
    onClick: () -> Unit,
) {
    val toneColor = when (card.tone) {
        OpponentTone.LEAD -> palette.success
        OpponentTone.TRAIL -> palette.danger
        OpponentTone.BALANCED -> palette.info
        OpponentTone.WAITING -> palette.textSecondary
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = palette.subtle,
        border = BorderStroke(1.dp, palette.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (card.opponent.avatar.isEmpty()) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(palette.brandTint),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = avatarInitial(card.opponent.name),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.brandStrong,
                    )
                }
            } else {
                AvatarView(
                    avatar = card.opponent.avatar,
                    userId = card.opponent.id,
                    size = 36.dp,
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = card.opponent.name.ifEmpty { "对手" },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (card.isMeOpponent) {
                        Text(
                            text = "我",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = AppTheme.onPrimary,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(AppTheme.primary)
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                    Text(
                        text = card.relationshipBadge,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = toneColor,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(toneColor.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = card.recordText,
                        fontSize = 10.sp,
                        color = palette.textSecondary,
                        maxLines = 1,
                    )
                    Text(
                        text = card.lastMatchText,
                        fontSize = 10.sp,
                        color = palette.textSecondary,
                        maxLines = 1,
                    )
                }
            }

            Spacer(modifier = Modifier.size(4.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = card.winRateText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    color = toneColor,
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

private fun avatarInitial(name: String): String {
    val first = name.trim().firstOrNull() ?: return "友"
    return first.uppercase()
}
