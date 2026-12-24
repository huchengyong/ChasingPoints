package cn.dianzaozao.zhuifen.features.match.start

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.domain.GameTypeOption
import cn.dianzaozao.zhuifen.core.domain.GameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.match.rules.StartMatch
import cn.dianzaozao.zhuifen.features.match.rules.StartMatchModeOption
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.AppSecondaryButton
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 扫码确认页：开局选择球种 / 对局类型，或预览裁判码后确认执裁。
 * 1:1 复刻 `iOS/iOS/Features/Match/ScanConfirmView.swift` 并遵循 `DESIGN.md` 对比度红线。
 */
@Composable
fun ScanConfirmScreen(
    session: SessionStore,
    quickScan: QuickScanFlow,
    activity: ActivityStore,
    gameTypePreference: GameTypePreferenceStore,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: ScanConfirmModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val usesInjectedModel = model != null
    val activeModel = remember(session, gameTypePreference, model) {
        model ?: ScanConfirmModel(
            session = session,
            handoff = null,
            preferences = gameTypePreference,
        )
    }

    val uiState by activeModel.state.collectAsState()
    val identity by session.identity.collectAsState()
    var isRescanPresented by remember { mutableStateOf(false) }

    // 页面被移除（返回、替换或被其他页面盖住）后表单不会恢复，直接交还匹配码的占用。
    DisposableEffect(activeModel) {
        activeModel.onReleaseInvite = quickScan::releaseInvite
        onDispose { activeModel.leaveInvite() }
    }
    LaunchedEffect(activeModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { activeModel.keepInviteHold() }
    }

    LaunchedEffect(activeModel) {
        if (!usesInjectedModel) {
            val handoff = activeModel.takeInitialHandoff(
                from = quickScan,
                identity = session.currentIdentity,
            )
            if (handoff != null) {
                activeModel.apply(handoff)
            }
        }
        activeModel.loadIfNeeded()
    }

    var previousIdentity by remember(activeModel) { mutableStateOf(identity) }
    LaunchedEffect(activeModel, identity) {
        if (identity != previousIdentity) {
            previousIdentity = identity
            activeModel.handleIdentityChange()
        }
    }

    LaunchedEffect(uiState.liveMatchId) {
        val matchId = uiState.liveMatchId ?: return@LaunchedEffect
        activeModel.consumeNavigation()
        activity.markDirty()
        navigator.replaceTop(AppRoute.LiveMatch(matchId = matchId))
    }

    LaunchedEffect(uiState.toastMessage) {
        val message = uiState.toastMessage ?: return@LaunchedEffect
        activeModel.consumeToast()
        toast.show(message)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        MatchStartTopBar(
            title = uiState.navigationTitle,
            onBack = onBack,
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .navigationBarsPadding(),
        ) {
            when (uiState.stage) {
                ScanConfirmModel.Stage.LOADING -> {
                    RefereeLoadingBlock()
                }
                ScanConfirmModel.Stage.EXPIRED,
                ScanConfirmModel.Stage.ERROR,
                -> {
                    ExpiredOrErrorBlock(
                        errorMessage = uiState.errorMessage,
                        onRescan = { isRescanPresented = true },
                        onBack = onBack,
                    )
                }
                ScanConfirmModel.Stage.READY -> {
                    if (uiState.mode == ScanConfirmMode.START) {
                        StartConfirmForm(
                            uiState = uiState,
                            onSelectGameType = activeModel::selectGameType,
                            onToggleSetAsDefault = activeModel::toggleSetAsDefault,
                            onSelectMode = activeModel::selectMode,
                            onStart = { scope.launch { activeModel.start() } },
                            onRescan = { isRescanPresented = true },
                        )
                    } else {
                        RefereeConfirmForm(
                            uiState = uiState,
                            onJoin = { scope.launch { activeModel.join() } },
                            onCancel = onBack,
                        )
                    }
                }
            }
        }
    }

    val ongoingPrompt = uiState.selfOngoingPrompt
    if (ongoingPrompt != null) {
        AlertDialog(
            onDismissRequest = { activeModel.dismissSelfOngoing() },
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text(text = "你有未结束的对局") },
            text = { Text(text = ongoingPrompt.message) },
            confirmButton = {
                TextButton(onClick = { activeModel.confirmSelfOngoing() }) {
                    Text(
                        text = "进入对局",
                        color = palette.brandStrong,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { activeModel.dismissSelfOngoing() }) {
                    Text(text = "稍后处理", color = palette.textSecondary)
                }
            },
        )
    }

    val vitalityPrompt = uiState.selfVitalityPrompt
    if (vitalityPrompt != null) {
        AlertDialog(
            onDismissRequest = { activeModel.dismissSelfVitality() },
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text(text = vitalityPrompt.title.ifEmpty { "活力值不足" }) },
            text = { Text(text = vitalityPrompt.message) },
            confirmButton = {
                TextButton(
                    onClick = {
                        activeModel.dismissSelfVitality()
                        navigator.open(AppRoute.VitalityCenter)
                    },
                ) {
                    Text(
                        text = vitalityPrompt.confirmText.ifEmpty { "前往活力中心" },
                        color = palette.brandStrong,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { activeModel.switchToPracticeMode() }) {
                    Text(
                        text = vitalityPrompt.cancelText.ifEmpty { "改打练习赛" },
                        color = palette.textSecondary,
                    )
                }
            },
        )
    }

    if (isRescanPresented) {
        Dialog(
            onDismissRequest = { isRescanPresented = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            QrScannerScreen(
                onResult = { outcome ->
                    isRescanPresented = false
                    scope.launch {
                        handleRescanOutcome(
                            outcome = outcome,
                            session = session,
                            quickScan = quickScan,
                            activity = activity,
                            navigator = navigator,
                            toast = toast,
                            model = activeModel,
                        )
                    }
                },
            )
        }
    }
}

private suspend fun handleRescanOutcome(
    outcome: ScanOutcome,
    session: SessionStore,
    quickScan: QuickScanFlow,
    activity: ActivityStore,
    navigator: AppNavigator,
    toast: ToastCenter,
    model: ScanConfirmModel,
) {
    val result = runCatching {
        quickScan.start(rematch = model.rematch) { outcome }
    }.getOrNull() ?: return

    when (result) {
        is QuickScanResult.Confirm -> {
            model.apply(quickScan.takeHandoff(session.currentIdentity))
            model.loadIfNeeded()
        }
        QuickScanResult.Login -> navigator.openLogin()
        is QuickScanResult.Error -> toast.show(result.message ?: "扫码失败")
        QuickScanResult.Mismatch -> toast.show("请扫描指定对手的匹配码")
        is QuickScanResult.Spectate -> {
            activity.markDirty()
            navigator.replaceTop(AppRoute.LiveMatch(matchId = result.matchId))
        }
        QuickScanResult.Busy,
        QuickScanResult.Cancelled,
        QuickScanResult.Stale,
        -> Unit
    }
}

@Composable
private fun RefereeLoadingBlock() {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 100.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CircularProgressIndicator(
            color = AppTheme.primary,
            strokeWidth = 3.dp,
            modifier = Modifier.size(30.dp),
        )
        Text(
            text = "正在核验裁判码...",
            fontSize = 14.sp,
            color = palette.textSecondary,
        )
    }
}

@Composable
private fun ExpiredOrErrorBlock(
    errorMessage: String,
    onRescan: () -> Unit,
    onBack: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 80.dp, start = 4.dp, end = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "无法继续",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )
            Text(
                text = errorMessage,
                fontSize = 14.sp,
                color = palette.danger,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        AppPrimaryButton(text = "重新扫码", onClick = onRescan)
        AppSecondaryButton(text = "返回", onClick = onBack)
    }
}

@Composable
private fun StartConfirmForm(
    uiState: ScanConfirmModel.UiState,
    onSelectGameType: (Int) -> Unit,
    onToggleSetAsDefault: () -> Unit,
    onSelectMode: (Int) -> Unit,
    onStart: () -> Unit,
    onRescan: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AppCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                AvatarView(
                    avatar = uiState.opponent.avatar,
                    userId = uiState.opponent.id,
                    size = 48.dp,
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = uiState.opponent.nickname.ifEmpty { "对手" },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "已识别对手，选好球种和类型后开始对局",
                        fontSize = 12.sp,
                        color = palette.textMuted,
                    )
                }
            }
        }

        AppCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(
                    text = "球种",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GameTypeCatalog.ordered.forEach { option ->
                        GameTypeChip(
                            option = option,
                            isActive = uiState.gameType == option.value,
                            isDefault = uiState.defaultGameType == option.value,
                            onClick = { onSelectGameType(option.value) },
                        )
                    }
                }

                Text(
                    text = "对局类型",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    modifier = Modifier.padding(top = 3.dp),
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StartMatch.modeOptions.forEachIndexed { index, item ->
                        ModeOptionRow(
                            item = item,
                            isActive = uiState.modeIndex == index,
                            onClick = { onSelectMode(index) },
                        )
                    }
                }

                if (uiState.rankedVitalityHint.isNotEmpty()) {
                    Text(
                        text = uiState.rankedVitalityHint,
                        fontSize = 11.sp,
                        color = palette.textMuted,
                        lineHeight = 16.sp,
                    )
                }

                if (uiState.canSetDefault) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp)
                            .defaultMinSize(minHeight = 32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Checkbox, onClick = onToggleSetAsDefault)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = if (uiState.setAsDefault) {
                                Icons.Rounded.CheckBox
                            } else {
                                Icons.Rounded.CheckBoxOutlineBlank
                            },
                            contentDescription = null,
                            tint = if (uiState.setAsDefault) AppTheme.primary else palette.textMuted,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "将当前选择设为默认对局类型",
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                        )
                    }
                }
            }
        }

        if (uiState.errorMessage.isNotEmpty()) {
            Text(
                text = uiState.errorMessage,
                fontSize = 12.sp,
                color = palette.danger,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        AppPrimaryButton(
            text = if (uiState.submitting) "创建中..." else "开始对局",
            enabled = uiState.gameType > 0 && !uiState.submitting,
            onClick = onStart,
        )

        AppSecondaryButton(
            text = "重新扫码",
            enabled = !uiState.submitting,
            onClick = onRescan,
        )
    }
}

@Composable
private fun GameTypeChip(
    option: GameTypeOption,
    isActive: Boolean,
    isDefault: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    // 遵循 DESIGN.md：品牌金填充底上必须配 AppTheme.onPrimary 深色字，禁止白色字。
    val backgroundColor = if (isActive) AppTheme.primary else palette.subtle
    val textColor = if (isActive) AppTheme.onPrimary else palette.textSecondary

    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(backgroundColor)
            .semantics { selected = isActive }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = option.label,
            fontSize = 13.sp,
            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor,
            maxLines = 1,
        )
        if (isDefault) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (isActive) {
                            AppTheme.onPrimary.copy(alpha = 0.14f)
                        } else {
                            palette.brandTint
                        },
                    )
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "默认",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isActive) AppTheme.onPrimary else palette.brandStrong,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ModeOptionRow(
    item: StartMatchModeOption,
    isActive: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = if (isActive) palette.brandTint else palette.subtle,
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) AppTheme.primary else palette.border,
        ),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { selected = isActive }
            .clickable(role = Role.RadioButton, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .border(
                        width = if (isActive) 5.dp else 1.dp,
                        color = if (isActive) AppTheme.primary else palette.textMuted,
                        shape = CircleShape,
                    ),
            )
            Text(
                text = item.label,
                fontSize = 13.sp,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun RefereeConfirmForm(
    uiState: ScanConfirmModel.UiState,
    onJoin: () -> Unit,
    onCancel: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val preview = uiState.refereePreview

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (preview != null) {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "确认担任本场裁判",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                    )
                    Text(
                        text = "确认后，你将负责本场记分和结算，双方选手会切换为只读。",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        lineHeight = 18.sp,
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.subtle)
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            RefereePlayerBadge(
                                avatar = preview.player1Avatar,
                                userId = preview.player1Id,
                                name = preview.player1Name.ifEmpty { "选手1" },
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "VS",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.textMuted,
                            )
                            RefereePlayerBadge(
                                avatar = preview.player2Avatar,
                                userId = preview.player2Id,
                                name = preview.player2Name.ifEmpty { "选手2" },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Text(
                            text = "${preview.player1Score.toString()} : ${preview.player2Score.toString()}",
                            fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.brandStrong,
                        )
                        Text(
                            text = "${preview.gameTypeName.ifEmpty { "对局" }} · ${uiState.refereeModeText}",
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                        )
                    }
                }
            }
        }

        AppPrimaryButton(
            text = if (uiState.joining) "确认中..." else "确认担任裁判",
            enabled = !uiState.joining,
            onClick = onJoin,
        )

        AppSecondaryButton(
            text = "暂不担任",
            enabled = !uiState.joining,
            onClick = onCancel,
        )
    }
}

@Composable
private fun RefereePlayerBadge(
    avatar: String,
    userId: Long,
    name: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        AvatarView(
            avatar = avatar,
            userId = userId,
            size = 43.dp,
        )
        Text(
            text = name,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
