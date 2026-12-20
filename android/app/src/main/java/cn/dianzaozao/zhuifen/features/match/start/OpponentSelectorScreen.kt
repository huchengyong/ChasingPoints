package cn.dianzaozao.zhuifen.features.match.start

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.domain.ChallengeComposeTarget
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.challenge.ChallengeRules
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 选择球友：列出服务端按「好友优先、最近对手按最近对局」排序后的候选球友，
 * 点击默认进入发起约球页；传入 [onSelect] 时可作为嵌入选择器使用。
 * 1:1 复刻 `iOS/iOS/Features/Match/OpponentSelectorView.swift`。
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun OpponentSelectorScreen(
    session: SessionStore,
    quickScan: QuickScanFlow,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: OpponentSelectorModel? = null,
    modifier: Modifier = Modifier,
    selectedUserId: Long? = null,
    onSelect: ((OpponentCandidate) -> Unit)? = null,
    onAddFriend: (() -> Unit)? = null,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val activeModel = remember(session, model) {
        model ?: OpponentSelectorModel(session = session)
    }
    val uiState by activeModel.state.collectAsState()
    val identity by session.identity.collectAsState()
    var shouldReloadOnAppear by rememberSaveable { mutableStateOf(false) }
    val isPickerSheet = onSelect != null

    LaunchedEffect(activeModel) {
        if (shouldReloadOnAppear) {
            shouldReloadOnAppear = false
            activeModel.retry()
        } else {
            activeModel.loadIfNeeded()
        }
    }

    var previousIdentity by remember(activeModel) { mutableStateOf(identity) }
    LaunchedEffect(activeModel, identity) {
        if (identity != previousIdentity) {
            previousIdentity = identity
            if (identity != null) {
                activeModel.retry()
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        if (!isPickerSheet) {
            MatchStartTopBar(
                title = "选择球友",
                onBack = onBack,
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 14.dp)
                .navigationBarsPadding(),
        ) {
            when (val phase = uiState.phase) {
                OpponentSelectorModel.Phase.Idle,
                OpponentSelectorModel.Phase.Loading,
                -> {
                    SelectorStateBlock(isPickerSheet = isPickerSheet) {
                        CircularProgressIndicator(
                            color = AppTheme.primary,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(30.dp),
                        )
                        Text(
                            text = "加载球友中…",
                            fontSize = 13.sp,
                            color = palette.textSecondary,
                        )
                    }
                }

                OpponentSelectorModel.Phase.Empty -> {
                    SelectorStateBlock(isPickerSheet = isPickerSheet) {
                        Text(
                            text = "暂无可邀请的球友",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "先添加好友或完成一场对局后再试",
                            fontSize = 13.sp,
                            color = palette.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        AppPillButton(
                            text = "去添加好友",
                            onClick = {
                                if (onAddFriend != null) {
                                    onAddFriend()
                                } else {
                                    shouldReloadOnAppear = true
                                    navigator.open(AppRoute.AddFriend)
                                }
                            },
                        )
                    }
                }

                OpponentSelectorModel.Phase.Loaded -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        uiState.opponents.forEach { opponent ->
                            val isSelected = selectedUserId != null && selectedUserId > 0L && selectedUserId == opponent.userId
                            OpponentCandidateRow(
                                opponent = opponent,
                                isSelected = isSelected,
                                isPickerSheet = isPickerSheet,
                                onClick = {
                                    if (onSelect != null) {
                                        onSelect(opponent)
                                    } else {
                                        navigator.open(
                                            AppRoute.ChallengeCompose(
                                                target = ChallengeComposeTarget(
                                                    userId = opponent.userId,
                                                    nickname = opponent.name,
                                                    avatar = opponent.avatar,
                                                ),
                                            ),
                                        )
                                    }
                                },
                            )
                        }
                    }
                }

                is OpponentSelectorModel.Phase.Failed -> {
                    SelectorStateBlock(isPickerSheet = isPickerSheet) {
                        Text(
                            text = "加载球友失败",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = phase.failure.feedback(resource = "球友").description,
                            fontSize = 13.sp,
                            color = palette.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        AppPillButton(
                            text = "重试",
                            onClick = { scope.launch { activeModel.retry() } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectorStateBlock(
    isPickerSheet: Boolean,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (isPickerSheet) 48.dp else 80.dp, start = 16.dp, end = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        content()
    }
}

@Composable
private fun OpponentCandidateRow(
    opponent: OpponentCandidate,
    isSelected: Boolean,
    isPickerSheet: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Surface(
        shape = RoundedCornerShape(11.dp),
        color = if (isSelected) palette.brandTint else palette.card,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) AppTheme.primary else palette.border,
        ),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                if (isSelected) selected = true
            }
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AvatarView(
                avatar = opponent.avatar,
                userId = opponent.userId,
                size = 46.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = ChallengeRules.displayName(opponent.name),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = opponent.sourceText,
                    fontSize = 12.sp,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = palette.brandStrong,
                    modifier = Modifier.size(18.dp),
                )
            } else if (!isPickerSheet) {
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

@Composable
internal fun MatchStartTopBar(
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
