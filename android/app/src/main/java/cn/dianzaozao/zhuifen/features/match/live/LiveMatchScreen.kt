package cn.dianzaozao.zhuifen.features.match.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.match.rules.MatchScoringTarget
import cn.dianzaozao.zhuifen.features.match.rules.PoolMatchFormat
import cn.dianzaozao.zhuifen.features.match.rules.ScoringActionOption
import cn.dianzaozao.zhuifen.features.match.rules.SnookerBall
import cn.dianzaozao.zhuifen.features.match.rules.SnookerMatchFormat
import cn.dianzaozao.zhuifen.features.match.rules.SnookerV2
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.AppSecondaryButton
import cn.dianzaozao.zhuifen.ui.components.MemberAvatarView
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 实时计分页（选手 / 裁判 / 观赛，支持中式八球、美式九球、九球追分、斯诺克 V1 与 V2），
 * 1:1 复刻小程序 `subPages/match/playing.vue` 与 iOS `LiveMatchView.swift`。
 */
@Composable
fun LiveMatchScreen(
    session: SessionStore,
    activity: ActivityStore,
    navigator: AppNavigator,
    toast: ToastCenter,
    matchId: Long,
    onBack: () -> Unit,
    entry: LiveMatchEntry = LiveMatchEntry.AUTOMATIC,
    model: LiveMatchModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val hostView = LocalView.current

    val usesInjectedModel = model != null
    val activeModel = remember(model, session, matchId, entry) {
        model ?: LiveMatchModel(
            session = session,
            matchId = matchId,
            entry = entry,
        )
    }
    val uiState by activeModel.state.collectAsState()
    val identity by session.identity.collectAsState()

    // 对局页面运行期间保持屏幕常亮（对齐 iOS UIApplication.isIdleTimerDisabled）。
    DisposableEffect(hostView, usesInjectedModel) {
        if (!usesInjectedModel) {
            hostView.keepScreenOn = true
        }
        onDispose {
            if (!usesInjectedModel) {
                hostView.keepScreenOn = false
            }
        }
    }

    LaunchedEffect(activeModel, activity, usesInjectedModel) {
        if (usesInjectedModel) return@LaunchedEffect
        activeModel.setSettlementHandlers(
            onMatchSettled = {
                activity.markDirty()
                activity.bumpUserDataRevision()
            },
            onRankInvalidated = {
                activity.bumpUserDataRevision()
            },
        )
        activeModel.start()
        while (isActive) {
            activeModel.tick()
            delay(1_000L)
        }
    }

    DisposableEffect(lifecycleOwner, activeModel, usesInjectedModel) {
        if (usesInjectedModel) {
            onDispose {}
        } else {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> activeModel.setVisible(true)
                    Lifecycle.Event.ON_STOP -> activeModel.setVisible(false)
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                activeModel.stop()
            }
        }
    }

    var previousIdentity by remember(activeModel) { mutableStateOf(identity) }
    LaunchedEffect(activeModel, identity, usesInjectedModel) {
        if (identity != previousIdentity) {
            previousIdentity = identity
            if (!usesInjectedModel) {
                activeModel.handleIdentityChange()
            }
        }
    }

    LaunchedEffect(uiState.toastMessage) {
        val message = uiState.toastMessage ?: return@LaunchedEffect
        activeModel.consumeToast()
        toast.show(message)
    }

    LaunchedEffect(uiState.shouldDismiss) {
        if (!uiState.shouldDismiss) return@LaunchedEffect
        activeModel.consumeDismiss()
        onBack()
    }

    LaunchedEffect(uiState.destination) {
        val dest = uiState.destination ?: return@LaunchedEffect
        activeModel.consumeDestination()
        when (dest) {
            is LiveMatchDestination.Result -> {
                navigator.replaceTop(AppRoute.MatchReport(matchId = dest.matchId))
            }
            is LiveMatchDestination.PublicDetail -> {
                navigator.replaceTop(AppRoute.PublicMatchDetail(matchId = dest.matchId))
            }
            LiveMatchDestination.MatchHistory -> {
                navigator.replaceTop(AppRoute.MatchHistory)
            }
        }
    }

    BackHandler(enabled = !usesInjectedModel) {
        when {
            uiState.isRefereeQRCodePresented -> activeModel.closeRefereeQRCode()
            uiState.showFinishConfirmDialog -> Unit
            else -> activeModel.requestBack()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            LiveMatchHeader(
                uiState = uiState,
                onBack = { activeModel.requestBack() },
                onSelectMenu = { option -> activeModel.selectMenu(option) },
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when (val phase = uiState.phase) {
                    LiveMatchModel.Phase.Loading -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            CircularProgressIndicator(
                                color = AppTheme.primary,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(30.dp),
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "正在加载对局...",
                                fontSize = 14.sp,
                                color = palette.textSecondary,
                            )
                        }
                    }

                    is LiveMatchModel.Phase.Failed -> {
                        StateMessageView(
                            title = "无法加载对局",
                            detail = phase.message,
                            icon = Icons.Rounded.WarningAmber,
                            actionTitle = "重试",
                            onAction = { scope.launch { activeModel.retry() } },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    LiveMatchModel.Phase.Ready -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ScoreboardCard(
                                uiState = uiState,
                                onInviteReferee = { scope.launch { activeModel.openRefereeQRCode() } },
                                onWithdrawFinish = { scope.launch { activeModel.withdrawFinish() } },
                            )

                            if (uiState.gameType == 1 && uiState.isSnookerV2) {
                                SnookerFormatOverviewCard(
                                    uiState = uiState,
                                    onToggleEditor = activeModel::toggleSnookerFormatEditor,
                                    onSelectMode = activeModel::selectSnookerFormatMode,
                                    onSetTargetWins = activeModel::setDraftSnookerTargetWins,
                                    onSave = { scope.launch { activeModel.saveSnookerFormat() } },
                                )
                            }

                            if (uiState.isPoolFormatVisible) {
                                PoolFormatOverviewCard(
                                    uiState = uiState,
                                    onToggleEditor = activeModel::toggleFormatEditor,
                                    onSelectMode = activeModel::selectFormatMode,
                                    onSetTargetWins = activeModel::setDraftTargetWins,
                                    onSave = { scope.launch { activeModel.saveMatchFormat() } },
                                )
                            }

                            LiveMatchActionArea(
                                uiState = uiState,
                                model = activeModel,
                                scope = scope,
                            )
                        }
                    }
                }
            }

            if (uiState.phase == LiveMatchModel.Phase.Ready) {
                LiveMatchFooter(
                    uiState = uiState,
                    onNextRound = activeModel::requestNextRound,
                    onCommitSlide = { scope.launch { activeModel.commitSlide() } },
                    onFinishMatch = activeModel::finishMatch,
                    onRequestFinish = activeModel::requestFinish,
                    onCancelUnscored = activeModel::cancelUnscoredMatch,
                    onUndo = { scope.launch { activeModel.undo() } },
                )
            }
        }

        if (uiState.showFinishConfirmDialog) {
            FinishConfirmOverlay(
                uiState = uiState,
                onConfirmSlide = { scope.launch { activeModel.commitSlide() } },
                onDispute = { scope.launch { activeModel.disputeFinish() } },
            )
        }

        if (uiState.isRefereeQRCodePresented) {
            RefereeQRCodeOverlay(
                uiState = uiState,
                onRefresh = { scope.launch { activeModel.refreshRefereeQRCode() } },
                onClose = activeModel::closeRefereeQRCode,
            )
        }
    }

    val confirm = uiState.confirm
    if (confirm != null) {
        AlertDialog(
            onDismissRequest = activeModel::cancelConfirm,
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text(text = confirm.title) },
            text = { Text(text = confirm.message) },
            confirmButton = {
                TextButton(onClick = activeModel::acceptConfirm) {
                    Text(
                        text = confirm.confirmTitle,
                        color = palette.danger,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = activeModel::cancelConfirm) {
                    Text(
                        text = confirm.cancelTitle,
                        color = palette.textSecondary,
                    )
                }
            },
        )
    }

    val choice = uiState.choice
    if (choice != null) {
        AlertDialog(
            onDismissRequest = activeModel::cancelChoice,
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = if (choice.title.isNotEmpty()) {
                { Text(text = choice.title) }
            } else {
                null
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    choice.options.forEachIndexed { index, option ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.subtle,
                            border = BorderStroke(1.dp, palette.border),
                            shadowElevation = 0.dp,
                            tonalElevation = 0.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) { activeModel.selectChoice(index) },
                        ) {
                            Text(
                                text = option.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.textPrimary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = activeModel::cancelChoice) {
                    Text(
                        text = "取消",
                        color = palette.textSecondary,
                    )
                }
            },
        )
    }
}

// MARK: - 顶部栏

@Composable
private fun LiveMatchHeader(
    uiState: LiveMatchUiState,
    onBack: () -> Unit,
    onSelectMenu: (LiveMatchMenuOption) -> Unit,
) {
    val palette = LocalAppPalette.current
    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.card)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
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

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = uiState.gameTypeName,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = uiState.scoreboardSubtitle,
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "对局菜单",
                        tint = palette.textPrimary,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = palette.card,
                ) {
                    uiState.menuOptions.forEach { option ->
                        val isDestructive = option.kind != LiveMatchMenuOption.Kind.SETTINGS
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option.title,
                                    color = if (isDestructive) palette.danger else palette.textPrimary,
                                    fontWeight = if (isDestructive) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onSelectMenu(option)
                            },
                        )
                    }
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = palette.border)
    }
}

// MARK: - 记分牌

@Composable
private fun ScoreboardCard(
    uiState: LiveMatchUiState,
    onInviteReferee: () -> Unit,
    onWithdrawFinish: () -> Unit,
) {
    val palette = LocalAppPalette.current

    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PlayerScoreColumn(
                    info = uiState.myInfo,
                    identityLabel = uiState.viewerUi.leftIdentity,
                    gameType = uiState.gameType,
                    isSpectator = uiState.isSpectator,
                    isLeft = true,
                    modifier = Modifier.weight(1f),
                )

                ScoreboardCenterScore(
                    myScore = uiState.myScore,
                    opponentScore = uiState.opponentScore,
                )

                PlayerScoreColumn(
                    info = uiState.opponentInfo,
                    identityLabel = uiState.viewerUi.rightIdentity,
                    gameType = uiState.gameType,
                    isSpectator = uiState.isSpectator,
                    isLeft = false,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (uiState.gameType != 2) {
                    Text(
                        text = uiState.currentRoundText,
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                    Text(
                        text = " · ",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                }
                Text(
                    text = uiState.syncStatusText,
                    fontSize = 12.sp,
                    color = if (uiState.isSyncing) AppTheme.warning else palette.textSecondary,
                )
            }

            ViewerBanner(
                uiState = uiState,
                onInviteReferee = onInviteReferee,
            )

            val lastDescription = uiState.lastAction?.description.orEmpty()
            if (lastDescription.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = "最近操作",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textMuted,
                    )
                    Text(
                        text = lastDescription,
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (uiState.showFinishConfirmPanel) {
                FinishConfirmBanner(
                    uiState = uiState,
                    onWithdrawFinish = onWithdrawFinish,
                )
            }

            if (uiState.gameType == 1) {
                HorizontalDivider(thickness = 1.dp, color = palette.border)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "当前局比分",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textSecondary,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (uiState.currentFrameStarted) "进行中" else "待开始",
                        fontSize = 11.sp,
                        color = palette.textMuted,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = "${uiState.currentFrameMyScore.toString()} : ${uiState.currentFrameOpponentScore.toString()}",
                        style = TextStyle(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = palette.textPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ScoreboardCenterScore(
    myScore: Int,
    opponentScore: Int,
) {
    val palette = LocalAppPalette.current
    val hasThreeDigits = myScore >= 100 || opponentScore >= 100 || myScore <= -100 || opponentScore <= -100
    val scoreFontSize = if (hasThreeDigits) 22.sp else 28.sp
    val colonFontSize = if (hasThreeDigits) 18.sp else 22.sp

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = myScore.toString(),
            style = TextStyle(
                fontSize = scoreFontSize,
                fontWeight = FontWeight.ExtraBold,
                fontFeatureSettings = "tnum",
            ),
            color = palette.textPrimary,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            text = ":",
            fontSize = colonFontSize,
            fontWeight = FontWeight.Bold,
            color = palette.textMuted,
            maxLines = 1,
        )
        Text(
            text = opponentScore.toString(),
            style = TextStyle(
                fontSize = scoreFontSize,
                fontWeight = FontWeight.ExtraBold,
                fontFeatureSettings = "tnum",
            ),
            color = palette.textPrimary,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun PlayerScoreColumn(
    info: LiveMatchPlayerInfo,
    identityLabel: String,
    gameType: Int,
    isSpectator: Boolean,
    isLeft: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val metaParts = buildList {
        if (!isSpectator) add("胜率 ${info.winRate.toString()}%")
        if (gameType == 1) add("单杆 ${info.maxScore.toString()}")
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        MemberAvatarView(
            avatar = info.avatar,
            userId = info.userId,
            vipLevel = info.vipLevel,
            rankLevel = info.rankLevel,
            size = 44.dp,
            reserveFrame = true,
        )
        Text(
            text = identityLabel,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.brandStrong,
            maxLines = 1,
        )
        Text(
            text = info.nickname.ifEmpty { if (isLeft) "我" else "对手" },
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        if (metaParts.isNotEmpty()) {
            Text(
                text = metaParts.joinToString(" · "),
                style = TextStyle(
                    fontSize = 11.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = palette.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ViewerBanner(
    uiState: LiveMatchUiState,
    onInviteReferee: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(palette.brandTint)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = uiState.viewerUi.roleLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.brandStrong,
                )
            }

            if (uiState.refereeBound) {
                MemberAvatarView(
                    avatar = uiState.refereeAvatar,
                    userId = uiState.refereeUserId,
                    size = 20.dp,
                    showBadge = false,
                )
                Text(
                    text = "本场裁判：${uiState.refereeName.ifEmpty { "裁判" }}",
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }

            if (uiState.showInviteRefereeAction) {
                Spacer(modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(CircleShape)
                        .background(AppTheme.primary)
                        .clickable(role = Role.Button, onClick = onInviteReferee)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "邀请裁判扫码",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppTheme.onPrimary,
                        maxLines = 1,
                    )
                }
            }
        }

        if (uiState.viewerUi.readonlyHint.isNotEmpty()) {
            Text(
                text = uiState.viewerUi.readonlyHint,
                fontSize = 11.sp,
                color = palette.textSecondary,
            )
        }
    }
}

@Composable
private fun FinishConfirmBanner(
    uiState: LiveMatchUiState,
    onWithdrawFinish: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val view = uiState.finishConfirmView

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.subtle)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = view.title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            if (!view.finishing) {
                Text(
                    text = "· ${view.secondsLeft.toString()} 秒",
                    style = TextStyle(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = AppTheme.warning,
                )
            }
        }
        Text(
            text = view.desc,
            fontSize = 12.sp,
            color = palette.textSecondary,
        )
        if (view.showWithdraw) {
            AppSecondaryButton(
                text = "撤销结束",
                onClick = onWithdrawFinish,
            )
        }
    }
}

// MARK: - 赛制卡片（斯诺克 / 中八与美九）

@Composable
private fun SnookerFormatOverviewCard(
    uiState: LiveMatchUiState,
    onToggleEditor: () -> Unit,
    onSelectMode: (String) -> Unit,
    onSetTargetWins: (Int) -> Unit,
    onSave: () -> Unit,
) {
    FormatOverviewCard(
        formatLabel = uiState.snookerFormatLabel,
        formatHint = uiState.snookerFormatHint,
        canChange = uiState.canChangeSnookerFormat,
        isEditorShown = uiState.isSnookerFormatEditorShown,
        draftFormat = uiState.draftSnookerFormat,
        freeValue = SnookerMatchFormat.FREE,
        raceToValue = SnookerMatchFormat.RACE_TO,
        draftTargetWins = uiState.draftSnookerTargetWins,
        maxTargetWins = SnookerMatchFormat.MAX_TARGET_WINS,
        draftHint = uiState.draftSnookerFormatHint,
        errorMessage = uiState.snookerFormatError,
        isSaving = uiState.isSnookerFormatSaving,
        onToggleEditor = onToggleEditor,
        onSelectMode = onSelectMode,
        onSetTargetWins = onSetTargetWins,
        onSave = onSave,
    )
}

@Composable
private fun PoolFormatOverviewCard(
    uiState: LiveMatchUiState,
    onToggleEditor: () -> Unit,
    onSelectMode: (String) -> Unit,
    onSetTargetWins: (Int) -> Unit,
    onSave: () -> Unit,
) {
    FormatOverviewCard(
        formatLabel = uiState.matchFormatLabel,
        formatHint = uiState.matchFormatHint,
        canChange = uiState.canChangeMatchFormat,
        isEditorShown = uiState.isFormatEditorShown,
        draftFormat = uiState.draftMatchFormat,
        freeValue = PoolMatchFormat.FREE,
        raceToValue = PoolMatchFormat.RACE_TO,
        draftTargetWins = uiState.draftTargetWins,
        maxTargetWins = PoolMatchFormat.MAX_TARGET_WINS,
        draftHint = uiState.draftMatchFormatHint,
        errorMessage = uiState.formatError,
        isSaving = uiState.isFormatSaving,
        onToggleEditor = onToggleEditor,
        onSelectMode = onSelectMode,
        onSetTargetWins = onSetTargetWins,
        onSave = onSave,
    )
}

@Composable
private fun FormatOverviewCard(
    formatLabel: String,
    formatHint: String,
    canChange: Boolean,
    isEditorShown: Boolean,
    draftFormat: String,
    freeValue: String,
    raceToValue: String,
    draftTargetWins: Int,
    maxTargetWins: Int,
    draftHint: String,
    errorMessage: String,
    isSaving: Boolean,
    onToggleEditor: () -> Unit,
    onSelectMode: (String) -> Unit,
    onSetTargetWins: (Int) -> Unit,
    onSave: () -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "对局赛制",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textSecondary,
                )
                Spacer(modifier = Modifier.weight(1f))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = canChange, onClick = onToggleEditor)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = formatLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.brandStrong,
                    )
                    if (canChange) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "编辑赛制",
                            tint = palette.brandStrong,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Text(
                text = formatHint,
                fontSize = 11.sp,
                color = palette.textMuted,
            )

            if (isEditorShown) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FormatModeButton(
                            title = "自由局数",
                            active = draftFormat == freeValue,
                            onClick = { onSelectMode(freeValue) },
                            modifier = Modifier.weight(1f),
                        )
                        FormatModeButton(
                            title = "抢 N 局制",
                            active = draftFormat == raceToValue,
                            onClick = { onSelectMode(raceToValue) },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    if (draftFormat == raceToValue) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "抢 ${draftTargetWins.toString()} 局制",
                                style = TextStyle(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = palette.textPrimary,
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            StepperIconButton(
                                icon = Icons.Rounded.Remove,
                                contentDescription = "减少目标局数",
                                enabled = draftTargetWins > 1,
                                onClick = { onSetTargetWins((draftTargetWins - 1).coerceAtLeast(1)) },
                            )
                            Text(
                                text = draftTargetWins.toString(),
                                style = TextStyle(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = palette.textPrimary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.widthIn(min = 32.dp),
                            )
                            StepperIconButton(
                                icon = Icons.Rounded.Add,
                                contentDescription = "增加目标局数",
                                enabled = draftTargetWins < maxTargetWins,
                                onClick = { onSetTargetWins((draftTargetWins + 1).coerceAtMost(maxTargetWins)) },
                            )
                        }
                    }

                    Text(
                        text = draftHint,
                        fontSize = 11.sp,
                        color = palette.textMuted,
                    )

                    if (errorMessage.isNotEmpty()) {
                        Text(
                            text = errorMessage,
                            fontSize = 11.sp,
                            color = palette.danger,
                        )
                    }

                    AppPrimaryButton(
                        text = if (isSaving) "保存中..." else "保存赛制",
                        enabled = !isSaving,
                        onClick = onSave,
                    )
                }
            }
        }
    }
}

@Composable
private fun FormatModeButton(
    title: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    // 遵循 DESIGN.md：品牌金底必须配 AppTheme.onPrimary 深色字。
    val bgColor = if (active) AppTheme.primary else palette.subtle
    val textColor = if (active) AppTheme.onPrimary else palette.textSecondary

    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(1.dp, if (active) AppTheme.primary else palette.border, RoundedCornerShape(10.dp))
            .semantics { selected = active }
            .clickable(role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
        )
    }
}

// MARK: - 记分操作区

@Composable
private fun LiveMatchActionArea(
    uiState: LiveMatchUiState,
    model: LiveMatchModel,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(12.dp),
    ) {
        if (uiState.viewerUi.showActionPanel) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "记分操作",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                    )
                    Text(
                        text = uiState.actionPanelDescription,
                        fontSize = 11.sp,
                        color = palette.textSecondary,
                    )
                }

                when {
                    uiState.isRoundWinMode -> {
                        if (uiState.isReferee) {
                            uiState.refereeRoundWinGroups.forEach { group ->
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "${group.label}获胜",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (group.actor == 1) palette.brandStrong else palette.textSecondary,
                                    )
                                    RoundWinActionGrid(
                                        options = group.options,
                                        onSelect = { option ->
                                            scope.launch {
                                                model.addRoundWin(
                                                    winType = option.type,
                                                    score = option.score,
                                                    winnerActor = group.actor,
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        } else {
                            RoundWinActionGrid(
                                options = uiState.roundWinActionOptions,
                                onSelect = { option ->
                                    scope.launch {
                                        model.addRoundWin(
                                            winType = option.type,
                                            score = option.score,
                                            winnerActor = 2,
                                        )
                                    }
                                },
                            )
                        }
                    }

                    uiState.gameType == 1 && uiState.isSnookerV2 -> {
                        SnookerV2Panel(
                            uiState = uiState,
                            model = model,
                            scope = scope,
                        )
                    }

                    uiState.gameType == 1 -> {
                        SnookerV1Panel(
                            uiState = uiState,
                            model = model,
                            scope = scope,
                        )
                    }

                    uiState.gameType == 2 -> {
                        JiuqiuPanel(
                            uiState = uiState,
                            model = model,
                            scope = scope,
                        )
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = uiState.readonlyTitle,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                )
                Text(
                    text = uiState.readonlyDescription,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun RoundWinActionGrid(
    options: List<ScoringActionOption>,
    onSelect: (ScoringActionOption) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(3).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowItems.forEach { option ->
                    ActionTile(
                        title = option.title,
                        desc = option.desc,
                        compact = false,
                        onClick = { onSelect(option) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(3 - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

// MARK: - 九球追分面板

@Composable
private fun JiuqiuPanel(
    uiState: LiveMatchUiState,
    model: LiveMatchModel,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    val palette = LocalAppPalette.current
    if (uiState.isReferee) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            uiState.refereeJiuqiuGroups.forEach { group ->
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "记到${group.label}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (group.actor == 1) palette.brandStrong else palette.textSecondary,
                    )
                    val first = group.options.firstOrNull()
                    if (first != null) {
                        ActionTile(
                            title = first.title,
                            desc = first.desc,
                            onClick = {
                                scope.launch {
                                    model.addRoundWin(
                                        winType = first.type,
                                        score = first.score,
                                        winnerActor = group.actor,
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        group.options.drop(1).forEach { option ->
                            ActionTile(
                                title = option.title,
                                desc = option.desc,
                                compact = true,
                                onClick = {
                                    scope.launch {
                                        model.addRoundWin(
                                            winType = option.type,
                                            score = option.score,
                                            winnerActor = group.actor,
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    ActionTile(
                        title = "${group.label}犯规",
                        desc = "${group.foulScoringLabel} +1 分",
                        compact = true,
                        onClick = { scope.launch { model.foul(actor = group.actor) } },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "记到对手",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textSecondary,
                )
                val normalOption = uiState.jiuqiuNormalOption
                ActionTile(
                    title = normalOption.title,
                    desc = normalOption.desc,
                    onClick = {
                        scope.launch {
                            model.addRoundWin(
                                winType = normalOption.type,
                                score = normalOption.score,
                                winnerActor = 2,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    uiState.jiuqiuGoldOptions.forEach { option ->
                        ActionTile(
                            title = option.title,
                            desc = option.desc,
                            compact = true,
                            onClick = {
                                scope.launch {
                                    model.addRoundWin(
                                        winType = option.type,
                                        score = option.score,
                                        winnerActor = 2,
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "记到我方",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.brandStrong,
                )
                ActionTile(
                    title = "对手犯规",
                    desc = "我方 +1 分",
                    onClick = { scope.launch { model.foul(actor = 2) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

// MARK: - 斯诺克 V1 面板

@Composable
private fun SnookerV1Panel(
    uiState: LiveMatchUiState,
    model: LiveMatchModel,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    val palette = LocalAppPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = uiState.snookerScoreTitle,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.brandStrong,
                    modifier = Modifier.weight(1f),
                )
                if (uiState.isReferee) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(1, 2).forEach { actor ->
                            ParticipantSwitchButton(
                                title = MatchScoringTarget.resolveScoringParticipantLabel(
                                    viewerRole = "referee",
                                    uiActor = actor,
                                ),
                                active = uiState.snookerScoringActor == actor,
                                onClick = { model.selectSnookerScoringActor(actor) },
                            )
                        }
                    }
                }
            }

            Text(
                text = uiState.snookerRedBallText,
                style = TextStyle(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = if (uiState.isSnookerRedDisabled) palette.textMuted else AppTheme.warning,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth(),
            )

            SnookerBallGrid(
                balls = SnookerV2.balls,
                isDisabled = { ball -> uiState.isSnookerScoreDisabled(ball.value) },
                onClickBall = { ball -> scope.launch { model.addSnookerScore(ball.value) } },
            )

            Text(
                text = uiState.snookerRedHintText,
                fontSize = 11.sp,
                color = palette.textMuted,
            )
        }

        HorizontalDivider(thickness = 1.dp, color = palette.border)

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = uiState.snookerFoulTitle,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                if (uiState.isReferee) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(1, 2).forEach { actor ->
                            ParticipantSwitchButton(
                                title = "${
                                    MatchScoringTarget.resolveScoringParticipantLabel(
                                        viewerRole = "referee",
                                        uiActor = actor,
                                    )
                                }犯规",
                                active = uiState.snookerFoulingActor == actor,
                                onClick = { model.selectSnookerFoulingActor(actor) },
                            )
                        }
                    }
                }
            }

            listOf(4, 5, 6, 7).chunked(2).forEach { rowScores ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowScores.forEach { score ->
                        ActionTile(
                            title = "犯规 ${score.toString()} 分",
                            desc = "加 ${score.toString()} 分",
                            onClick = { scope.launch { model.foulByScore(score) } },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

// MARK: - 斯诺克 V2 面板

@Composable
private fun SnookerV2Panel(
    uiState: LiveMatchUiState,
    model: LiveMatchModel,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    val palette = LocalAppPalette.current
    val v2 = uiState.snookerV2State

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SnookerV2StatusCard(uiState = uiState)

        if (v2.respottedBlackPending && v2.pendingConcessionActor == 0) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "选择重置黑球先打方",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textSecondary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(1, 2).forEach { actor ->
                        CompactActionButton(
                            title = "${uiState.snookerActorLabel(actor)}先打",
                            onClick = { scope.launch { model.startRespottedBlack(actor) } },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        } else if (uiState.isSnookerV2ScorePanelVisible) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "记录本杆结果",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textSecondary,
                )
                val showMultiRed = v2.ballOn == "red" && v2.redsRemaining >= 2
                if (showMultiRed && uiState.snookerV2PotOptions.size == 1) {
                    val redBall = uiState.snookerV2PotOptions.first()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SnookerBallButton(
                            ball = redBall,
                            disabled = false,
                            onClick = { scope.launch { model.potSnookerV2Ball(redBall) } },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.subtle,
                            border = BorderStroke(1.dp, palette.border),
                            shadowElevation = 0.dp,
                            tonalElevation = 0.dp,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable(role = Role.Button, onClick = model::startSnookerV2MultiRed),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "一杆多颗红球",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                } else {
                    SnookerBallGrid(
                        balls = uiState.snookerV2PotOptions,
                        isDisabled = { false },
                        onClickBall = { ball -> scope.launch { model.potSnookerV2Ball(ball) } },
                    )
                    if (showMultiRed) {
                        CompactActionButton(
                            title = "一杆多颗红球",
                            onClick = model::startSnookerV2MultiRed,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (v2.freeBallAvailable) {
                    CompactActionButton(
                        title = "记录自由球",
                        highlighted = true,
                        onClick = model::startSnookerV2FreeBall,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CompactActionButton(
                        title = "合法未进球 / 上手结束",
                        onClick = model::snookerV2NoScore,
                        modifier = Modifier.weight(1.45f),
                    )
                    CompactActionButton(
                        title = "记录犯规",
                        danger = true,
                        onClick = model::toggleSnookerFoulEditor,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (uiState.isSnookerFoulEditorShown && uiState.isSnookerV2ScorePanelVisible) {
            SnookerFoulEditorCard(
                uiState = uiState,
                model = model,
                scope = scope,
            )
        }

        if (v2.pendingConcessionActor > 0) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val scopeText = if (v2.pendingConcessionScope == "match") "整场" else "本局"
                Text(
                    text = "${uiState.snookerActorLabel(v2.pendingConcessionActor)}提出${scopeText}认输",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
                if (uiState.canRespondToSnookerConcession) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CompactActionButton(
                            title = "拒绝",
                            onClick = { scope.launch { model.respondToSnookerConcession(accept = false) } },
                            modifier = Modifier.weight(1f),
                        )
                        CompactActionButton(
                            title = "接受",
                            danger = true,
                            onClick = { scope.launch { model.respondToSnookerConcession(accept = true) } },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        } else if (uiState.currentFrameStarted && !v2.respottedBlackPending) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "局与比赛决定",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textSecondary,
                )
                if (uiState.isReferee) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CompactActionButton(
                            title = "判给选手1",
                            onClick = { model.awardSnookerFrame(winner = 1) },
                            modifier = Modifier.weight(1f),
                        )
                        CompactActionButton(
                            title = "判给选手2",
                            onClick = { model.awardSnookerFrame(winner = 2) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    CompactActionButton(
                        title = "记录双方已接受的认输",
                        danger = true,
                        onClick = model::recordRefereeAcceptedConcession,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CompactActionButton(
                            title = "提出本局认输",
                            onClick = { model.offerSnookerConcession(scope = "frame") },
                            modifier = Modifier.weight(1f),
                        )
                        CompactActionButton(
                            title = "认输整场比赛",
                            danger = true,
                            onClick = { model.offerSnookerConcession(scope = "match") },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SnookerV2StatusCard(uiState: LiveMatchUiState) {
    val palette = LocalAppPalette.current
    val v2 = uiState.snookerV2State

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.subtle)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = uiState.snookerV2PhaseLabel,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "当前击球：${uiState.snookerV2StrikerLabel}",
                fontSize = 11.sp,
                color = palette.textSecondary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "目标球：${uiState.snookerV2BallOnLabel}",
                fontSize = 11.sp,
                color = palette.textSecondary,
            )
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "红球剩余 ${v2.redsRemaining.toString()}",
                style = TextStyle(fontSize = 11.sp, fontFeatureSettings = "tnum"),
                color = palette.textSecondary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "第 ${v2.visitNo.toString()} 次上手 · 单杆 ${v2.currentBreak.toString()}",
                style = TextStyle(fontSize = 11.sp, fontFeatureSettings = "tnum"),
                color = palette.textSecondary,
            )
        }
        if (v2.freeBallAvailable) {
            Text(
                text = "裁判已宣告自由球",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = palette.brandStrong,
            )
        }
        if (v2.cueBallInHand) {
            Text(
                text = "母球为D区手中球",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = palette.brandStrong,
            )
        }
        if (v2.missWarningActive) {
            Text(
                text = "连续 Miss 警告：再次符合条件的失败将判负本局",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = palette.danger,
            )
        }
    }
}

@Composable
private fun SnookerFoulEditorCard(
    uiState: LiveMatchUiState,
    model: LiveMatchModel,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.subtle)
            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "犯规裁判决定",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textSecondary,
        )

        if (uiState.snookerV2State.ballOn == "color_choice") {
            Text(
                text = "本杆目标彩球",
                fontSize = 11.sp,
                color = palette.textMuted,
            )
            uiState.snookerColorOptions.chunked(3).forEach { rowBalls ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    rowBalls.forEach { ball ->
                        SelectableChip(
                            title = ball.label,
                            active = uiState.snookerFoulBallOnValue == ball.value,
                            onClick = { model.selectSnookerFoulBallOnValue(ball.value) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(3 - rowBalls.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Text(
            text = "罚分",
            fontSize = 11.sp,
            color = palette.textMuted,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(4, 5, 6, 7).forEach { value ->
                SelectableChip(
                    title = "${value.toString()} 分",
                    active = uiState.snookerFoulPenalty == value,
                    onClick = { model.setSnookerFoulPenalty(value) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "犯规杆离台红球",
                fontSize = 11.sp,
                color = palette.textMuted,
            )
            Spacer(modifier = Modifier.weight(1f))
            StepperIconButton(
                icon = Icons.Rounded.Remove,
                contentDescription = "减少离台红球数",
                enabled = uiState.snookerFoulRedsRemoved > 0,
                onClick = { model.adjustSnookerFoulReds(-1) },
            )
            Text(
                text = uiState.snookerFoulRedsRemoved.toString(),
                style = TextStyle(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = palette.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = 28.dp),
            )
            StepperIconButton(
                icon = Icons.Rounded.Add,
                contentDescription = "增加离台红球数",
                enabled = uiState.snookerFoulRedsRemoved < uiState.snookerV2State.redsRemaining,
                onClick = { model.adjustSnookerFoulReds(1) },
            )
        }

        Text(
            text = "犯规后选择",
            fontSize = 11.sp,
            color = palette.textMuted,
        )
        uiState.snookerFoulResolutions.forEach { item ->
            SelectableChip(
                title = item.label,
                active = uiState.snookerFoulResolution == item.value,
                onClick = { model.selectSnookerFoulResolution(item.value) },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        ToggleOptionRow(
            title = "Foul and a Miss",
            active = uiState.snookerFoulAndMiss,
            onClick = model::toggleSnookerFoulAndMiss,
        )
        if (uiState.snookerFoulResolution == "offender_replays_original" && uiState.snookerFoulAndMiss) {
            ToggleOptionRow(
                title = "具备整球直线条件",
                active = uiState.snookerMissSequenceEligible,
                onClick = model::toggleSnookerMissSequenceEligible,
            )
        }
        if (uiState.snookerFoulResolution == "incoming_plays") {
            ToggleOptionRow(
                title = "宣告自由球",
                active = uiState.snookerFreeBallAwarded,
                onClick = model::toggleSnookerFreeBallAwarded,
            )
        }
        if (uiState.snookerFoulResolution != "offender_replays_original") {
            ToggleOptionRow(
                title = "母球D区手中球",
                active = uiState.snookerFoulCueBallInHand,
                onClick = model::toggleSnookerFoulCueBallInHand,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompactActionButton(
                title = "取消",
                onClick = model::toggleSnookerFoulEditor,
                modifier = Modifier.weight(1f),
            )
            CompactActionButton(
                title = "确认犯规",
                danger = true,
                onClick = { scope.launch { model.submitSnookerV2Foul() } },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** 斯诺克彩球网格：展示标准球色圆点 + 球名 + 分值，亮/暗主题均保持清晰辨识与对比度。 */
@Composable
private fun SnookerBallGrid(
    balls: List<SnookerBall>,
    isDisabled: (SnookerBall) -> Boolean,
    onClickBall: (SnookerBall) -> Unit,
) {
    val columns = when {
        balls.size <= 1 -> 1
        balls.size == 2 -> 2
        else -> 3
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        balls.chunked(columns).forEach { rowBalls ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowBalls.forEach { ball ->
                    SnookerBallButton(
                        ball = ball,
                        disabled = isDisabled(ball),
                        onClick = { onClickBall(ball) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columns - rowBalls.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SnookerBallButton(
    ball: SnookerBall,
    disabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val bgColor = if (ball.value == 1) {
        AppTheme.danger.copy(alpha = 0.12f)
    } else {
        palette.subtle
    }
    val ballColor = snookerBallColor(ball.value)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = BorderStroke(1.dp, palette.border),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = modifier
            .alpha(if (disabled) 0.45f else 1f)
            .clickable(enabled = !disabled, role = Role.Button, onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                // 彩球色标：配柔和描边与左上高光，确保黄球在亮底与黑球在暗底均清晰可辨。
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(ballColor)
                        .border(
                            width = 1.dp,
                            color = if (ball.value == 7 && palette.isDark) {
                                Color.White.copy(alpha = 0.45f)
                            } else {
                                Color.Black.copy(alpha = 0.22f)
                            },
                            shape = CircleShape,
                        ),
                )
                Text(
                    text = ball.label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (disabled) palette.textMuted else palette.textPrimary,
                    maxLines = 1,
                )
            }
            Text(
                text = "${ball.value.toString()} 分",
                style = TextStyle(fontSize = 10.sp, fontFeatureSettings = "tnum"),
                color = palette.textMuted,
            )
        }
    }
}

private fun snookerBallColor(value: Int): Color = when (value) {
    1 -> Color(0xFFC62828) // 红球
    2 -> Color(0xFFE6B800) // 黄球
    3 -> Color(0xFF1F7A4D) // 绿球
    4 -> Color(0xFF7B4A27) // 咖啡球
    5 -> Color(0xFF1D62C2) // 蓝球
    6 -> Color(0xFFE06C9F) // 粉球
    7 -> Color(0xFF1C1C1E) // 黑球
    else -> Color(0xFF8C8C8C)
}

// MARK: - 通用交互子控件

@Composable
private fun ParticipantSwitchButton(
    title: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) AppTheme.primary else palette.subtle)
            .border(1.dp, if (active) AppTheme.primary else palette.border, RoundedCornerShape(8.dp))
            .semantics { selected = active }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) AppTheme.onPrimary else palette.textSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun SelectableChip(
    title: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) AppTheme.primary else palette.card)
            .border(1.dp, if (active) AppTheme.primary else palette.border, RoundedCornerShape(8.dp))
            .semantics { selected = active }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) AppTheme.onPrimary else palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ToggleOptionRow(
    title: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) palette.brandTint else palette.card)
            .border(1.dp, if (active) AppTheme.primary else palette.border, RoundedCornerShape(8.dp))
            .semantics { selected = active }
            .clickable(role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontSize = 12.sp,
            color = palette.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = if (active) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (active) palette.brandStrong else palette.textMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun CompactActionButton(
    title: String,
    danger: Boolean = false,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val bgColor = when {
        danger -> AppTheme.danger.copy(alpha = 0.12f)
        highlighted -> palette.brandTint
        else -> palette.subtle
    }
    val textColor = when {
        danger -> palette.danger
        highlighted -> palette.brandStrong
        else -> palette.textPrimary
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = BorderStroke(1.dp, palette.border),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = modifier
            .height(38.dp)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ActionTile(
    title: String,
    desc: String,
    compact: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.subtle,
        border = BorderStroke(1.dp, palette.border),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = modifier.clickable(role = Role.Button, onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = if (compact) 7.dp else 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                fontSize = if (compact) 12.sp else 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (desc.isNotEmpty()) {
                Text(
                    text = desc,
                    fontSize = if (compact) 9.sp else 10.sp,
                    color = palette.textMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun StepperIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(palette.card)
            .border(1.dp, palette.border, RoundedCornerShape(8.dp))
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.textPrimary,
            modifier = Modifier.size(16.dp),
        )
    }
}

// MARK: - 底部操作区

@Composable
private fun LiveMatchFooter(
    uiState: LiveMatchUiState,
    onNextRound: () -> Unit,
    onCommitSlide: () -> Unit,
    onFinishMatch: () -> Unit,
    onRequestFinish: () -> Unit,
    onCancelUnscored: () -> Unit,
    onUndo: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val showNextSnookerFrame = uiState.gameType == 1 &&
        uiState.viewerUi.showActionPanel &&
        (!uiState.isSnookerV2 || (!uiState.currentFrameStarted && uiState.canStartNextSnookerFrameValue))
    val showFinishButton = !uiState.isChallengeMatchFinishSlider && uiState.viewerUi.showFinishButton
    val showFinishRequestButton = !uiState.isChallengeMatchFinishSlider && uiState.viewerUi.showFinishRequestButton == true
    val showCancelUnscoredButton = !uiState.isChallengeMatchFinishSlider && uiState.showCancelUnscoredButton
    val primaryActionCount = listOf(
        showFinishButton,
        showFinishRequestButton,
        showCancelUnscoredButton,
    ).count { it }
    // 对齐 playing.vue / playing.scss：单个主/取消操作与撤销并排紧凑展示，避免九球追分等页面首屏被底部撑高。
    val isInlineFooterActions = !uiState.isChallengeMatchFinishSlider &&
        !showNextSnookerFrame &&
        uiState.viewerUi.showUndoButton &&
        primaryActionCount == 1
    val hasFooterContent = showNextSnookerFrame ||
        uiState.isChallengeMatchFinishSlider ||
        showFinishButton ||
        showFinishRequestButton ||
        showCancelUnscoredButton ||
        uiState.viewerUi.showUndoButton ||
        uiState.showUnscoredNineBallWaitHint

    if (!hasFooterContent) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.card)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(thickness = 1.dp, color = palette.border)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isInlineFooterActions) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppSecondaryButton(
                        text = "撤销",
                        onClick = onUndo,
                        modifier = Modifier.width(104.dp),
                    )
                    when {
                        showFinishButton -> AppPrimaryButton(
                            text = uiState.finishButtonLabel,
                            onClick = onFinishMatch,
                            modifier = Modifier.weight(1f),
                        )
                        showFinishRequestButton -> AppPrimaryButton(
                            text = uiState.finishRequestButtonLabel,
                            onClick = onRequestFinish,
                            modifier = Modifier.weight(1f),
                        )
                        showCancelUnscoredButton -> AppSecondaryButton(
                            text = "取消对局",
                            onClick = onCancelUnscored,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            } else {
                if (showNextSnookerFrame) {
                    AppSecondaryButton(
                        text = "开始下一局",
                        onClick = onNextRound,
                    )
                }

                if (uiState.isChallengeMatchFinishSlider) {
                    SlideToConfirm(
                        label = if (uiState.canRequestFinish) "向右滑动发起结束 ››" else "向右滑动结束对局 ››",
                        accessibilityLabel = if (uiState.canRequestFinish) "向右滑动发起结束" else "向右滑动结束对局",
                        onConfirm = onCommitSlide,
                    )
                    if (uiState.finishSlideNote.isNotEmpty()) {
                        Text(
                            text = uiState.finishSlideNote,
                            fontSize = 11.sp,
                            color = palette.textMuted,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    if (showFinishButton) {
                        AppPrimaryButton(
                            text = uiState.finishButtonLabel,
                            onClick = onFinishMatch,
                        )
                    }
                    if (showFinishRequestButton) {
                        AppPrimaryButton(
                            text = uiState.finishRequestButtonLabel,
                            onClick = onRequestFinish,
                        )
                    }
                    if (showCancelUnscoredButton) {
                        AppSecondaryButton(
                            text = "取消对局",
                            onClick = onCancelUnscored,
                        )
                    }
                }

                if (uiState.viewerUi.showUndoButton) {
                    Text(
                        text = "撤销",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button, onClick = onUndo)
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
            }

            if (uiState.showUnscoredNineBallWaitHint) {
                Text(
                    text = "尚未记分，开始记分后可结束，或由发起方取消对局",
                    fontSize = 11.sp,
                    color = palette.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

// MARK: - 模态弹层（结束确认 / 裁判二维码）

@Composable
private fun FinishConfirmOverlay(
    uiState: LiveMatchUiState,
    onConfirmSlide: () -> Unit,
    onDispute: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val view = uiState.finishConfirmView

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.card)
                .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = view.title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = view.desc,
                fontSize = 13.sp,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
            )
            if (view.showConfirm) {
                SlideToConfirm(
                    label = "向右滑动确认结束 ››",
                    accessibilityLabel = "滑动确认结束对局",
                    onConfirm = onConfirmSlide,
                )
            }
            if (view.showDispute) {
                Text(
                    text = "有异议，继续比赛",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.danger,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onDispute)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun RefereeQRCodeOverlay(
    uiState: LiveMatchUiState,
    onRefresh: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            )
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.card)
                .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "邀请裁判扫码",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )
            Text(
                text = "让球童、助教或第三方扫码后接管本场记分",
                fontSize = 12.sp,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
            )

            when {
                uiState.isRefereeQRCodeLoading -> {
                    CircularProgressIndicator(
                        color = AppTheme.primary,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = "生成中...",
                        fontSize = 13.sp,
                        color = palette.textSecondary,
                    )
                }

                uiState.refereeQRCodeBitmap != null -> {
                    // 二维码正文是凭证，只用于渲染，不进日志。
                    val imageBitmap = remember(uiState.refereeQRCodeBitmap) {
                        uiState.refereeQRCodeBitmap.asImageBitmap()
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White)
                            .padding(8.dp),
                    ) {
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = "邀请裁判二维码",
                            filterQuality = FilterQuality.None,
                            modifier = Modifier.size(220.dp),
                        )
                    }
                }

                uiState.refereeQRCodeMatrix != null -> {
                    val matrix = uiState.refereeQRCodeMatrix
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White)
                            .padding(8.dp),
                    ) {
                        Canvas(modifier = Modifier.size(220.dp)) {
                            val cols = matrix.width
                            val rows = matrix.height
                            if (cols > 0 && rows > 0) {
                                val cellW = size.width / cols.toFloat()
                                val cellH = size.height / rows.toFloat()
                                for (r in 0 until rows) {
                                    val row = matrix.modules[r]
                                    for (c in 0 until cols) {
                                        if (row[c]) {
                                            drawRect(
                                                color = Color.Black,
                                                topLeft = Offset(c * cellW, r * cellH),
                                                size = Size(cellW + 0.5f, cellH + 0.5f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                uiState.refereeQRCodeError.isNotEmpty() -> {
                    Text(
                        text = uiState.refereeQRCodeError,
                        fontSize = 13.sp,
                        color = palette.danger,
                        textAlign = TextAlign.Center,
                    )
                    AppSecondaryButton(
                        text = "刷新二维码",
                        onClick = onRefresh,
                    )
                }
            }

            Text(
                text = "裁判加入后，选手端会自动切换为只读比分视图。",
                fontSize = 11.sp,
                color = palette.textMuted,
                textAlign = TextAlign.Center,
            )

            Text(
                text = "关闭",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.brandStrong,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onClose)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
    }
}
