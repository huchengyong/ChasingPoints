package cn.dianzaozao.zhuifen.features.challenge

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.SolidColor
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
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.app.MainTab
import cn.dianzaozao.zhuifen.core.domain.ChallengeComposeTarget
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityGatePrompt
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 发起约球，对应小程序 `subPages/match/challengeCompose.vue` 与 iOS `ChallengeComposeView.swift`。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChallengeComposeScreen(
    session: SessionStore,
    activity: ActivityStore,
    target: ChallengeComposeTarget?,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: ChallengeComposeModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, activity, target, model) {
        model ?: ChallengeComposeModel(session = session, activity = activity, target = target)
    }
    val identity by session.identity.collectAsState()
    val uiState by activeModel.state.collectAsState()

    var pendingConflict by remember { mutableStateOf<PendingConflictDialog?>(null) }
    var vitalityPrompt by remember { mutableStateOf<VitalityGatePrompt?>(null) }
    var isSelectingOpponent by remember { mutableStateOf(false) }

    LaunchedEffect(activeModel) {
        activeModel.onAppear()
    }

    var previousIdentity by remember(activeModel) { mutableStateOf(identity) }
    LaunchedEffect(activeModel, identity) {
        if (identity != previousIdentity) {
            previousIdentity = identity
            isSelectingOpponent = false
            activeModel.onAppear()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        ChallengeTopBar(title = "发起约球", onBack = onBack)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OpponentSelectionCard(
                opponent = uiState.opponent,
                opponentName = uiState.opponentName,
                opponentAvatar = uiState.opponentAvatar,
                onSelectClick = { isSelectingOpponent = true },
            )

            ChallengeComposeFormCard(
                model = activeModel,
                uiState = uiState,
            )

            val validationMessage = uiState.validationMessage
            if (!validationMessage.isNullOrEmpty()) {
                Text(
                    text = validationMessage,
                    fontSize = 12.sp,
                    color = palette.danger,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            AppPrimaryButton(
                text = if (uiState.isSubmitting) "发送中…" else "发送约球",
                enabled = uiState.canSubmit,
                onClick = {
                    scope.launch {
                        when (val outcome = activeModel.submit()) {
                            is ChallengeComposeModel.SubmitOutcome.Success -> {
                                toast.show("约球已发送")
                                navigator.select(MainTab.HOME, isSignedIn = session.currentIdentity != null)
                                navigator.popToRoot(MainTab.HOME)
                            }
                            is ChallengeComposeModel.SubmitOutcome.PendingConflict -> {
                                if (outcome.challengeId != null) {
                                    pendingConflict = PendingConflictDialog(
                                        message = outcome.message,
                                        challengeId = outcome.challengeId,
                                    )
                                } else {
                                    toast.show(outcome.message)
                                }
                            }
                            is ChallengeComposeModel.SubmitOutcome.VitalityBlocked -> {
                                if (outcome.prompt.kind == VitalityGatePrompt.Kind.SELF_EMPTY) {
                                    vitalityPrompt = outcome.prompt
                                } else {
                                    toast.show(outcome.prompt.message)
                                }
                            }
                            is ChallengeComposeModel.SubmitOutcome.Failure -> {
                                toast.show(outcome.message)
                            }
                            ChallengeComposeModel.SubmitOutcome.Discarded -> Unit
                        }
                    }
                },
            )
        }
    }

    if (isSelectingOpponent) {
        ChallengeOpponentPickerSheet(
            session = session,
            selectedUserId = uiState.opponent?.userId,
            onDismiss = { isSelectingOpponent = false },
            onSelect = { candidate ->
                activeModel.replaceOpponent(
                    ChallengeComposeTarget(
                        userId = candidate.userId,
                        nickname = candidate.name,
                        avatar = candidate.avatar,
                    ),
                )
                isSelectingOpponent = false
            },
            onAddFriend = {
                isSelectingOpponent = false
                navigator.open(AppRoute.AddFriend)
            },
        )
    }

    val conflict = pendingConflict
    if (conflict != null) {
        AlertDialog(
            onDismissRequest = { pendingConflict = null },
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text(text = "约球未发送") },
            text = { Text(text = conflict.message) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingConflict = null
                        navigator.open(AppRoute.ChallengeWaiting(challengeId = conflict.challengeId))
                    },
                ) {
                    Text(text = "查看并取消", color = palette.brandStrong, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConflict = null }) {
                    Text(text = "稍后再说", color = palette.textSecondary)
                }
            },
        )
    }

    val gate = vitalityPrompt
    if (gate != null) {
        AlertDialog(
            onDismissRequest = { vitalityPrompt = null },
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text(text = gate.title) },
            text = { Text(text = gate.message) },
            confirmButton = {
                TextButton(
                    onClick = {
                        vitalityPrompt = null
                        navigator.open(AppRoute.VitalityCenter)
                    },
                ) {
                    Text(text = gate.confirmText, color = palette.brandStrong, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        vitalityPrompt = null
                        activeModel.selectMatchMode("practice")
                    },
                ) {
                    Text(
                        text = gate.cancelText.ifEmpty { "改打练习赛" },
                        color = palette.textSecondary,
                    )
                }
            },
        )
    }
}

private data class PendingConflictDialog(
    val message: String,
    val challengeId: Long,
)

@Composable
internal fun ChallengeTopBar(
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
                modifier = Modifier.weight(1f),
            )
        }
        HorizontalDivider(thickness = 1.dp, color = palette.border)
    }
}

@Composable
private fun OpponentSelectionCard(
    opponent: ChallengeComposeTarget?,
    opponentName: String,
    opponentAvatar: String,
    onSelectClick: () -> Unit,
) {
    val palette = LocalAppPalette.current

    if (opponent != null && opponent.userId > 0L) {
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AvatarView(avatar = opponentAvatar, userId = opponent.userId, size = 46.dp)
                Text(
                    text = opponentName,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.brandTint)
                        .clickable(onClick = onSelectClick)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "更换",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.brandStrong,
                    )
                }
            }
        }
    } else {
        AppCard(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onSelectClick),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(palette.brandTint),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PersonAdd,
                        contentDescription = null,
                        tint = palette.brandStrong,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "选择球友",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                    Text(
                        text = "好友和最近对手都可以约",
                        fontSize = 12.sp,
                        color = palette.textMuted,
                    )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChallengeComposeFormCard(
    model: ChallengeComposeModel,
    uiState: ChallengeComposeModel.UiState,
) {
    val palette = LocalAppPalette.current
    val dayOptions = model.dayOptions
    val activeDayOffset = model.activeDayOffset
    val startHourChoices = model.startHourChoices
    val startHour = model.startHour
    val endChoices = model.endChoices
    val endDisplayLabel = model.endDisplayLabel

    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FormSectionLabel(text = "打什么")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (option in GameTypeCatalog.ordered) {
                    ComposeChoiceChip(
                        title = option.label,
                        active = uiState.gameType == option.value,
                        onClick = { model.selectGameType(option.value) },
                    )
                }
            }

            FormSectionLabel(text = "比赛类型")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ComposeChoiceChip(
                    title = "排位",
                    active = uiState.matchMode == "ranked",
                    onClick = { model.selectMatchMode("ranked") },
                )
                ComposeChoiceChip(
                    title = "练习",
                    active = uiState.matchMode == "practice",
                    onClick = { model.selectMatchMode("practice") },
                )
            }
            FormHintText(text = uiState.matchModeHint)

            FormSectionLabel(text = "预计什么时候")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (option in dayOptions) {
                    ComposeChoiceChip(
                        title = option.label,
                        active = activeDayOffset == option.value,
                        onClick = { model.chooseDay(option.value) },
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StartHourDropdown(
                    choices = startHourChoices,
                    currentHour = startHour,
                    onSelect = { model.setStartHour(it) },
                )
                Text(
                    text = "到",
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                )
                EndTimeDropdown(
                    choices = endChoices,
                    currentLabel = endDisplayLabel,
                    onSelect = { model.setEndAt(it) },
                )
            }
            FormHintText(text = "预计时间按本机时区显示，到期 12 小时后自动失效")

            FormSectionLabel(text = "附言（选填）")
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = palette.subtle,
                border = BorderStroke(1.dp, palette.border),
                shadowElevation = 0.dp,
                tonalElevation = 0.dp,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (uiState.message.isEmpty()) {
                        Text(
                            text = "给对方捎句话",
                            fontSize = 14.sp,
                            color = palette.textMuted,
                        )
                    }
                    BasicTextField(
                        value = uiState.message,
                        onValueChange = { model.updateMessage(it) },
                        maxLines = 4,
                        textStyle = TextStyle(
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = palette.textPrimary,
                        ),
                        cursorBrush = SolidColor(AppTheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "附言（选填）" },
                    )
                }
            }

            Text(
                text = "${uiState.message.length}/${ChallengeComposeModel.MAX_MESSAGE_LENGTH}",
                fontSize = 11.sp,
                color = palette.textMuted,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun FormSectionLabel(text: String) {
    val palette = LocalAppPalette.current
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = palette.textPrimary,
        modifier = Modifier.padding(top = 2.dp),
    )
}

@Composable
private fun FormHintText(text: String) {
    val palette = LocalAppPalette.current
    Text(
        text = text,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        color = palette.textMuted,
    )
}

@Composable
private fun ComposeChoiceChip(
    title: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Surface(
        modifier = Modifier
            .height(32.dp)
            .clip(CircleShape)
            .semantics { selected = active }
            .clickable(role = Role.Tab, onClick = onClick),
        shape = CircleShape,
        color = if (active) palette.brandTint else palette.subtle,
        border = BorderStroke(1.dp, if (active) AppTheme.primary.copy(alpha = 0.5f) else Color.Transparent),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                color = if (active) palette.brandStrong else palette.textSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StartHourDropdown(
    choices: List<Int>,
    currentHour: Int,
    onSelect: (Int) -> Unit,
) {
    val palette = LocalAppPalette.current
    var expanded by remember { mutableStateOf(false) }

    Box {
        Surface(
            modifier = Modifier
                .height(36.dp)
                .clip(RoundedCornerShape(9.dp))
                .clickable(enabled = choices.isNotEmpty()) { expanded = true }
                .semantics { contentDescription = "开始时间" },
            shape = RoundedCornerShape(9.dp),
            color = palette.subtle,
            border = BorderStroke(1.dp, palette.border),
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = ChallengeRules.hourLabel(currentHour),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.textPrimary,
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = palette.card,
        ) {
            for (hour in choices) {
                val isSelected = hour == currentHour
                DropdownMenuItem(
                    text = {
                        Text(
                            text = ChallengeRules.hourLabel(hour),
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) palette.brandStrong else palette.textPrimary,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(hour)
                    },
                )
            }
        }
    }
}

@Composable
private fun EndTimeDropdown(
    choices: List<ChallengeRules.EndDurationOption>,
    currentLabel: String,
    onSelect: (String) -> Unit,
) {
    val palette = LocalAppPalette.current
    var expanded by remember { mutableStateOf(false) }

    Box {
        Surface(
            modifier = Modifier
                .height(36.dp)
                .clip(RoundedCornerShape(9.dp))
                .clickable(enabled = choices.isNotEmpty()) { expanded = true }
                .semantics { contentDescription = "结束时间" },
            shape = RoundedCornerShape(9.dp),
            color = palette.subtle,
            border = BorderStroke(1.dp, palette.border),
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = currentLabel,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.textPrimary,
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = palette.card,
        ) {
            for (option in choices) {
                val isSelected = option.label == currentLabel
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option.label,
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) palette.brandStrong else palette.textPrimary,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(option.endAt)
                    },
                )
            }
        }
    }
}

private sealed interface OpponentPickerPhase {
    data object Loading : OpponentPickerPhase
    data object Empty : OpponentPickerPhase
    data class Loaded(val candidates: List<ChallengeOpponentCandidate>) : OpponentPickerPhase
    data class Failed(val failure: LoadFailure) : OpponentPickerPhase
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChallengeOpponentPickerSheet(
    session: SessionStore,
    selectedUserId: Long?,
    onDismiss: () -> Unit,
    onSelect: (ChallengeOpponentCandidate) -> Unit,
    onAddFriend: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val api = remember(session) { ChallengeApi(session) }
    var phase by remember { mutableStateOf<OpponentPickerPhase>(OpponentPickerPhase.Loading) }
    var reloadNonce by remember { mutableStateOf(0) }

    LaunchedEffect(api, reloadNonce) {
        phase = OpponentPickerPhase.Loading
        phase = runCatching { api.opponentCandidates() }.fold(
            onSuccess = { list ->
                if (list.isEmpty()) OpponentPickerPhase.Empty else OpponentPickerPhase.Loaded(list)
            },
            onFailure = { error -> OpponentPickerPhase.Failed(LoadFailure(error)) },
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.page,
        contentColor = palette.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 280.dp, max = 560.dp)
                .padding(bottom = 20.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "选择球友",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) {
                    Text(text = "关闭", color = palette.textSecondary)
                }
            }
            HorizontalDivider(thickness = 1.dp, color = palette.border)

            when (val current = phase) {
                OpponentPickerPhase.Loading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(color = AppTheme.primary)
                        Text(
                            text = "加载球友中…",
                            fontSize = 13.sp,
                            color = palette.textSecondary,
                        )
                    }
                }

                OpponentPickerPhase.Empty -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "暂无可邀请的球友",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = "先添加好友或完成一场对局后再试",
                            fontSize = 13.sp,
                            color = palette.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        AppPillButton(text = "去添加好友", onClick = onAddFriend)
                    }
                }

                is OpponentPickerPhase.Failed -> {
                    val feedback = current.failure.feedback(resource = "球友")
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "加载球友失败",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = feedback.description,
                            fontSize = 13.sp,
                            color = palette.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        AppPillButton(text = "重试", onClick = { reloadNonce += 1 })
                    }
                }

                is OpponentPickerPhase.Loaded -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            items = current.candidates,
                            key = { candidate -> "candidate-${candidate.userId}" },
                        ) { candidate ->
                            val isSelected = selectedUserId != null && selectedUserId > 0L && selectedUserId == candidate.userId
                            val shape = RoundedCornerShape(11.dp)
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(shape)
                                    .semantics { selected = isSelected }
                                    .clickable { onSelect(candidate) },
                                shape = shape,
                                color = if (isSelected) palette.brandTint else palette.card,
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) AppTheme.primary else palette.border,
                                ),
                                shadowElevation = 0.dp,
                                tonalElevation = 0.dp,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 64.dp)
                                        .padding(11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    AvatarView(
                                        avatar = candidate.avatar,
                                        userId = candidate.userId,
                                        size = 46.dp,
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Text(
                                            text = ChallengeRules.displayName(candidate.name),
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = candidate.sourceText,
                                            fontSize = 12.sp,
                                            color = palette.textMuted,
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "已选中",
                                            tint = palette.brandStrong,
                                            modifier = Modifier.size(18.dp),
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
