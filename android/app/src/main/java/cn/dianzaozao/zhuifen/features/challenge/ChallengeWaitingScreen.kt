package cn.dianzaozao.zhuifen.features.challenge

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.app.ChallengeInfo
import cn.dianzaozao.zhuifen.app.ChallengeTab
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppDangerButton
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.AppSecondaryButton
import cn.dianzaozao.zhuifen.ui.components.MemberAvatarView
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 等待对手，对应小程序 `subPages/match/challengeWaiting.vue` 与 iOS `ChallengeWaitingView.swift`。
 */
@Composable
fun ChallengeWaitingScreen(
    session: SessionStore,
    activity: ActivityStore,
    challengeId: Long,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: ChallengeWaitingModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, activity, challengeId, model) {
        model ?: ChallengeWaitingModel(
            session = session,
            activity = activity,
            challengeId = challengeId,
        )
    }
    val identity by session.identity.collectAsState()
    val uiState by activeModel.state.collectAsState()

    LaunchedEffect(activeModel) {
        activeModel.start()
    }

    DisposableEffect(activeModel) {
        onDispose { activeModel.stop() }
    }

    var previousIdentity by remember(activeModel) { mutableStateOf(identity) }
    LaunchedEffect(activeModel, identity) {
        if (identity != previousIdentity) {
            previousIdentity = identity
            activeModel.identityChanged()
        }
    }

    LaunchedEffect(uiState.feedback) {
        val message = uiState.feedback ?: return@LaunchedEffect
        toast.show(message)
        activeModel.clearFeedback()
    }

    LaunchedEffect(uiState.navigation) {
        val nav = uiState.navigation ?: return@LaunchedEffect
        activeModel.clearNavigation()
        when (nav) {
            is ChallengeWaitingModel.Navigation.Match -> {
                navigator.open(AppRoute.LiveMatch(matchId = nav.matchId))
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        ChallengeTopBar(title = "等待对手", onBack = onBack)

        Box(modifier = Modifier.weight(1f)) {
            if (identity == null) {
                StateMessageView(
                    icon = Icons.Rounded.Lock,
                    title = "登录后查看约球",
                    actionTitle = "去登录",
                    onAction = { navigator.openLogin() },
                )
            } else {
                when (uiState.phase) {
                    ChallengeWaitingModel.Phase.LOADING -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            CircularProgressIndicator(color = AppTheme.primary)
                            Text(
                                text = "加载中…",
                                fontSize = 13.sp,
                                color = palette.textMuted,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                        }
                    }

                    ChallengeWaitingModel.Phase.FAILED -> {
                        StateMessageView(
                            icon = Icons.Rounded.ErrorOutline,
                            title = "暂时无法确认约球状态",
                            actionTitle = "重新加载",
                            onAction = { scope.launch { activeModel.load() } },
                        )
                    }

                    ChallengeWaitingModel.Phase.LOADED -> {
                        val challenge = uiState.challenge
                        if (challenge != null) {
                            ChallengeWaitingLoadedContent(
                                model = activeModel,
                                uiState = uiState,
                                challenge = challenge,
                                navigator = navigator,
                            )
                        }
                    }
                }
            }
        }
    }

    val activePrompt = uiState.prompt
    if (activePrompt != null) {
        ChallengeWaitingPromptDialog(
            prompt = activePrompt,
            onDismiss = { activeModel.setPrompt(null) },
            onAcceptCloseOwn = {
                activeModel.setPrompt(null)
                scope.launch { activeModel.accept(confirmCloseOwn = true) }
            },
            onOpenSentChallenges = {
                activeModel.setPrompt(null)
                navigator.open(AppRoute.Challenges(tab = ChallengeTab.SENT))
            },
            onConfirmEarly = {
                activeModel.setPrompt(null)
                scope.launch { activeModel.enter(confirmEarly = true) }
            },
            onConfirmCancel = {
                activeModel.setPrompt(null)
                scope.launch { activeModel.cancel() }
            },
            onConfirmAbandon = {
                activeModel.setPrompt(null)
                scope.launch { activeModel.abandon() }
            },
            onOpenOngoingMatch = { matchId ->
                activeModel.setPrompt(null)
                navigator.open(AppRoute.LiveMatch(matchId = matchId))
            },
            onOpenVitalityCenter = {
                activeModel.setPrompt(null)
                navigator.open(AppRoute.VitalityCenter)
            },
        )
    }
}

@Composable
private fun ChallengeWaitingLoadedContent(
    model: ChallengeWaitingModel,
    uiState: ChallengeWaitingModel.UiState,
    challenge: ChallengeInfo,
    navigator: AppNavigator,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val myUserId = model.myUserId
    val opponentUserId = model.opponentUserId
    val expiredNow = model.expiredNow
    val showState = challenge.status == 1 && !expiredNow
    val scheduleText = model.scheduleLabel
    val metaHint = model.metaHint
    val statusLabel = model.statusLabel

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AppCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                WaitingPlayerColumn(
                    role = "发起方",
                    name = waitingPlayerDisplayName(
                        userId = challenge.fromUserId,
                        nickname = challenge.fromNickname,
                        myUserId = myUserId,
                    ),
                    avatar = challenge.fromAvatar,
                    userId = challenge.fromUserId,
                    vipLevel = challenge.fromVipLevel ?: 0,
                    waiting = model.isWaiting(challenge.fromUserId),
                    showState = showState,
                    modifier = Modifier.weight(1f),
                )

                Text(
                    text = "VS",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = palette.textMuted,
                    modifier = Modifier.clearAndSetSemantics {},
                )

                WaitingPlayerColumn(
                    role = "受邀方",
                    name = waitingPlayerDisplayName(
                        userId = challenge.toUserId,
                        nickname = challenge.toNickname,
                        myUserId = myUserId,
                    ),
                    avatar = challenge.toAvatar,
                    userId = challenge.toUserId,
                    vipLevel = challenge.toVipLevel ?: 0,
                    waiting = model.isWaiting(challenge.toUserId),
                    showState = showState,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Text(
            text = "${model.gameTypeLabel} · ${model.matchModeLabel}",
            fontSize = 13.sp,
            color = palette.textSecondary,
        )

        if (scheduleText.isNotEmpty()) {
            Text(
                text = scheduleText,
                fontSize = 13.sp,
                color = palette.textSecondary,
            )
        }

        if (metaHint.isNotEmpty()) {
            Text(
                text = metaHint,
                fontSize = 12.sp,
                color = palette.textMuted,
                textAlign = TextAlign.Center,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (challenge.status == 0 && !expiredNow) {
                if (challenge.toUserId == myUserId) {
                    AppPrimaryButton(
                        text = "接受约球",
                        enabled = !uiState.isActing,
                        onClick = { scope.launch { model.accept() } },
                    )
                    AppSecondaryButton(
                        text = "这次不了",
                        enabled = !uiState.isActing,
                        onClick = { scope.launch { model.reject() } },
                    )
                } else {
                    AppDangerButton(
                        text = "取消邀请",
                        enabled = !uiState.isActing,
                        onClick = { model.setPrompt(ChallengeWaitingModel.Prompt.Cancel) },
                    )
                }
            } else if (challenge.status == 1 && !expiredNow) {
                if (model.isWaiting(myUserId)) {
                    AppPrimaryButton(
                        text = "退出等待，保留约球",
                        enabled = !uiState.isActing,
                        onClick = { scope.launch { model.leave() } },
                    )
                    AppDangerButton(
                        text = "取消本次约球",
                        enabled = !uiState.isActing,
                        onClick = { model.setPrompt(ChallengeWaitingModel.Prompt.Cancel) },
                    )
                } else if (model.isWaiting(opponentUserId)) {
                    AppPrimaryButton(
                        text = "进入对局",
                        enabled = !uiState.isActing,
                        onClick = { scope.launch { model.enter(confirmEarly = true) } },
                    )
                    AppDangerButton(
                        text = "放弃本次约球",
                        enabled = !uiState.isActing,
                        onClick = { model.setPrompt(ChallengeWaitingModel.Prompt.Abandon) },
                    )
                } else {
                    AppPrimaryButton(
                        text = "进入对局",
                        enabled = !uiState.isActing,
                        onClick = { scope.launch { model.enter() } },
                    )
                    AppDangerButton(
                        text = "取消本次约球",
                        enabled = !uiState.isActing,
                        onClick = { model.setPrompt(ChallengeWaitingModel.Prompt.Cancel) },
                    )
                }
            } else if (challenge.status == 6 && (challenge.matchId ?: 0L) > 0L) {
                AppPrimaryButton(
                    text = "继续对局",
                    onClick = { navigator.open(AppRoute.LiveMatch(matchId = challenge.matchId!!)) },
                )
            } else if (!expiredNow && statusLabel.isNotEmpty()) {
                Text(
                    text = statusLabel,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(vertical = 10.dp),
                )
            }
        }
    }
}

private fun waitingPlayerDisplayName(
    userId: Long,
    nickname: String,
    myUserId: Long,
): String {
    if (userId > 0L && userId == myUserId) return "我"
    return ChallengeRules.displayName(nickname)
}

@Composable
private fun WaitingPlayerColumn(
    role: String,
    name: String,
    avatar: String,
    userId: Long,
    vipLevel: Int,
    waiting: Boolean,
    showState: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val accessibilityText = if (showState) {
        "$role，$name，${if (waiting) "已进入" else "待进入"}"
    } else {
        "$role，$name"
    }

    Column(
        modifier = modifier.clearAndSetSemantics { contentDescription = accessibilityText },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MemberAvatarView(
            avatar = avatar,
            userId = userId,
            vipLevel = vipLevel,
            size = 70.dp,
            reserveFrame = true,
        )
        Text(
            text = name,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (showState) {
            Text(
                text = if (waiting) "已进入" else "待进入",
                fontSize = 12.sp,
                fontWeight = if (waiting) FontWeight.SemiBold else FontWeight.Normal,
                color = if (waiting) palette.success else palette.textMuted,
            )
        }
    }
}

@Composable
private fun ChallengeWaitingPromptDialog(
    prompt: ChallengeWaitingModel.Prompt,
    onDismiss: () -> Unit,
    onAcceptCloseOwn: () -> Unit,
    onOpenSentChallenges: () -> Unit,
    onConfirmEarly: () -> Unit,
    onConfirmCancel: () -> Unit,
    onConfirmAbandon: () -> Unit,
    onOpenOngoingMatch: (Long) -> Unit,
    onOpenVitalityCenter: () -> Unit,
) {
    val palette = LocalAppPalette.current

    when (prompt) {
        ChallengeWaitingModel.Prompt.CloseOwn -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text(text = "接受这个约球？") },
            text = { Text(text = "接受后会自动关闭你已发出的邀请。") },
            confirmButton = {
                TextButton(onClick = onAcceptCloseOwn) {
                    Text(text = "确认接受", color = palette.brandStrong, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(text = "暂不", color = palette.textSecondary)
                }
            },
        )

        is ChallengeWaitingModel.Prompt.TypeConflict -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text(text = "约球类型不同") },
            text = { Text(text = prompt.message) },
            confirmButton = {
                TextButton(onClick = onOpenSentChallenges) {
                    Text(text = "查看邀请", color = palette.brandStrong, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(text = "知道了", color = palette.textSecondary)
                }
            },
        )

        is ChallengeWaitingModel.Prompt.ConfirmEarly -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text(text = "现在进入吗？") },
            text = { Text(text = "预计 ${prompt.schedule} 开始。双方进入后才会正式开局。") },
            confirmButton = {
                TextButton(onClick = onConfirmEarly) {
                    Text(text = "现在进入", color = palette.brandStrong, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(text = "稍后再打", color = palette.textSecondary)
                }
            },
        )

        ChallengeWaitingModel.Prompt.Cancel -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text(text = "取消本次约球？") },
            text = { Text(text = "取消后需要重新邀约才能再打。") },
            confirmButton = {
                TextButton(onClick = onConfirmCancel) {
                    Text(text = "取消约球", color = palette.danger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(text = "暂不", color = palette.textSecondary)
                }
            },
        )

        ChallengeWaitingModel.Prompt.Abandon -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text(text = "放弃本次约球？") },
            text = { Text(text = "对方将退出等待，约球结束。不会产生比赛和战绩。") },
            confirmButton = {
                TextButton(onClick = onConfirmAbandon) {
                    Text(text = "确认放弃", color = palette.danger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(text = "暂不", color = palette.textSecondary)
                }
            },
        )

        is ChallengeWaitingModel.Prompt.OngoingMatch -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text(text = "你有未结束的对局") },
            text = { Text(text = prompt.message) },
            confirmButton = {
                TextButton(onClick = { onOpenOngoingMatch(prompt.matchId) }) {
                    Text(text = "继续对局", color = palette.brandStrong, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(text = "稍后处理", color = palette.textSecondary)
                }
            },
        )

        is ChallengeWaitingModel.Prompt.VitalityEmpty -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text(text = prompt.prompt.title) },
            text = { Text(text = prompt.prompt.message) },
            confirmButton = {
                TextButton(onClick = onOpenVitalityCenter) {
                    Text(
                        text = prompt.prompt.confirmText,
                        color = palette.brandStrong,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(text = "知道了", color = palette.textSecondary)
                }
            },
        )
    }
}
