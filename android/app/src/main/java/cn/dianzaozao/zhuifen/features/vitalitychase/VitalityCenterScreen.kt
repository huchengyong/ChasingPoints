package cn.dianzaozao.zhuifen.features.vitalitychase

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 活力中心页，1:1 复刻 `iOS/iOS/Features/VitalityChase/VitalityCenterView.swift`。
 * 按钮对比度严格遵循 DESIGN.md 9.1（品牌金底配 `AppTheme.onPrimary` 深色字）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VitalityCenterScreen(
    session: SessionStore,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    model: VitalityCenterModel? = null,
) {
    val palette = LocalAppPalette.current
    val activeModel = remember(session, model) {
        model ?: VitalityCenterModel(session = session)
    }
    val state by activeModel.state.collectAsState()
    val identity by session.identity.collectAsState()
    val scope = rememberCoroutineScope()

    var pendingReviveCard by remember { mutableStateOf<ReviveCardItem?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(activeModel) {
        if (activeModel.status == null && identity != null) {
            activeModel.syncIdentityAndLoad()
        }
    }

    var observedIdentity by remember(activeModel) { mutableStateOf(identity) }
    LaunchedEffect(identity) {
        if (identity != observedIdentity) {
            observedIdentity = identity
            activeModel.syncIdentityAndLoad()
        }
    }

    LaunchedEffect(state.toastMessage) {
        val message = state.toastMessage ?: return@LaunchedEffect
        toast.show(message)
        activeModel.clearToast()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .navigationBarsPadding(),
    ) {
        VitalityTopBar(title = "活力中心", onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "登录后查看活力中心",
                actionTitle = "去登录",
                onAction = { navigator.openLogin() },
            )
        } else {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    scope.launch {
                        isRefreshing = true
                        activeModel.refresh()
                        isRefreshing = false
                    }
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                val status = state.status
                val error = state.errorMessage
                if (status != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        VitalityHeroCard(
                            status = status,
                            onOpenRules = { navigator.open(AppRoute.VitalityChaseRules) },
                        )
                        VitalityChannelsCard(
                            status = status,
                            isActing = state.isActing,
                            onClaimMemberCard = { scope.launch { activeModel.claimMemberCard() } },
                            onOpenMemberCenter = { navigator.open(AppRoute.MemberCenter) },
                            onDailyCheckin = { scope.launch { activeModel.dailyCheckin() } },
                        )
                        VitalityCardsSection(
                            status = status,
                            availableCards = state.availableCards,
                            isActing = state.isActing,
                            onUseCard = { pendingReviveCard = it },
                        )
                        VitalityLogsSection(
                            state = state,
                            onLoadMore = { scope.launch { activeModel.loadMoreLogs() } },
                        )
                    }
                } else if (error != null) {
                    StateMessageView(
                        icon = Icons.Rounded.ErrorOutline,
                        title = "活力信息加载失败",
                        detail = error,
                        actionTitle = "重新加载",
                        onAction = { scope.launch { activeModel.refresh() } },
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 80.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(color = AppTheme.primary)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "加载中…",
                            fontSize = 14.sp,
                            color = palette.textSecondary,
                        )
                    }
                }
            }
        }
    }

    val confirmCard = pendingReviveCard
    if (confirmCard != null) {
        AlertDialog(
            onDismissRequest = { pendingReviveCard = null },
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text("确认使用复活卡") },
            text = {
                Text(
                    "确定使用「${VitalityChaseRules.reviveCardTypeLabel(confirmCard.cardType)}」吗？使用后回满当前活力，不可撤销。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = confirmCard
                        pendingReviveCard = null
                        scope.launch { activeModel.useReviveCard(target) }
                    },
                ) {
                    Text(
                        text = "确认使用",
                        color = palette.danger,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingReviveCard = null }) {
                    Text(
                        text = "取消",
                        color = palette.textSecondary,
                    )
                }
            },
        )
    }
}

@Composable
internal fun VitalityTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier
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
private fun VitalityHeroCard(
    status: VitalityStatusResponse,
    onOpenRules: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val heroAccentColor = if (palette.isDark) palette.brandStrong else Color.White

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                brush = Brush.linearGradient(
                    colors = palette.heroColors,
                    start = Offset.Zero,
                    end = Offset.Infinite,
                ),
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "今日排位活力",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.76f),
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = status.currentVitality.toString(),
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold,
                        color = heroAccentColor,
                        modifier = Modifier.alignByBaseline(),
                    )
                    Text(
                        text = "/ ${status.maxVitality.toString()}",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.80f),
                        modifier = Modifier.alignByBaseline(),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 44.dp, minHeight = 36.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.22f))
                    .clickable(role = Role.Button, onClick = onOpenRules)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "规则说明",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }

        val segmentCount = maxOf(1, status.maxVitality)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (index in 1..segmentCount) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (index <= status.currentVitality) {
                                heroAccentColor
                            } else {
                                Color.White.copy(alpha = 0.16f)
                            },
                        ),
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = if (status.gateEnabled) {
                    "排位输球扣 1 活力；定级赛前 10 场不扣，练习赛不限。"
                } else {
                    "当前未开启活力限制。"
                },
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.84f),
            )
            if (status.nextRefillAt.isNotEmpty()) {
                Text(
                    text = "下次自动补满：${VitalityChaseRules.shortTime(status.nextRefillAt)}",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.68f),
                )
            }
        }
    }
}

@Composable
private fun VitalityChannelsCard(
    status: VitalityStatusResponse,
    isActing: Boolean,
    onClaimMemberCard: () -> Unit,
    onOpenMemberCenter: () -> Unit,
    onDailyCheckin: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val summary = if (status.isMember && status.memberDailyCardEnabled && !status.memberDailyCardClaimed) {
        "今日可领 1 张"
    } else {
        null
    }

    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "恢复活力途径",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                if (summary != null) {
                    Text(
                        text = summary,
                        fontSize = 12.sp,
                        color = palette.textMuted,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.subtle)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "会员每日领复活卡",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                    Text(
                        text = if (status.isMember) {
                            "当日有效，使用立即回满活力"
                        } else {
                            "开通 VIP 每日可领 1 张限时复活卡"
                        },
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                }
                if (status.isMember) {
                    val disabled = !status.memberDailyCardEnabled || status.memberDailyCardClaimed || isActing
                    val label = when {
                        status.memberDailyCardClaimed -> "今日已领"
                        status.memberDailyCardEnabled -> "立即领取"
                        else -> "未开启"
                    }
                    CompactActionPill(
                        text = label,
                        disabled = disabled,
                        onClick = onClaimMemberCard,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 44.dp, minHeight = 36.dp)
                            .clip(CircleShape)
                            .background(palette.brandTint)
                            .clickable(role = Role.Button, onClick = onOpenMemberCenter)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "去开通",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.brandStrong,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.subtle)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "连续签到 ${status.checkinStreakDays.toString()}/${status.checkinTargetDays.toString()} 天",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                    Text(
                        text = "满 ${status.checkinTargetDays.toString()} 天赠 1 张复活卡（${status.checkinCardValidDays.toString()} 天有效）",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                }
                val checkinDisabled = status.checkinTodayDone || isActing
                CompactActionPill(
                    text = if (status.checkinTodayDone) "今日已签" else "立即签到",
                    disabled = checkinDisabled,
                    onClick = onDailyCheckin,
                )
            }
        }
    }
}

@Composable
private fun VitalityCardsSection(
    status: VitalityStatusResponse,
    availableCards: List<ReviveCardItem>,
    isActing: Boolean,
    onUseCard: (ReviveCardItem) -> Unit,
) {
    val palette = LocalAppPalette.current
    val cardAction = VitalityChaseRules.reviveCardActionState(
        currentVitality = status.currentVitality,
        maxVitality = status.maxVitality,
    )

    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "我的复活卡",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${availableCards.size.toString()} 张可用",
                    fontSize = 12.sp,
                    color = palette.textMuted,
                )
            }

            if (availableCards.isEmpty()) {
                Text(
                    text = "暂无可用复活卡",
                    fontSize = 13.sp,
                    color = palette.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                )
            } else {
                availableCards.forEach { card ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.subtle)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = VitalityChaseRules.reviveCardTypeLabel(card.cardType),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = "过期时间：${VitalityChaseRules.shortTime(card.expiresAt)}",
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                            )
                        }
                        CompactActionPill(
                            text = cardAction.title,
                            disabled = cardAction.disabled || isActing,
                            onClick = { onUseCard(card) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VitalityLogsSection(
    state: VitalityCenterModel.State,
    onLoadMore: () -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "活力明细",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                if (state.logsTotal > 0L) {
                    Text(
                        text = "共 ${state.logsTotal.toString()} 条",
                        fontSize = 12.sp,
                        color = palette.textMuted,
                    )
                }
            }

            if ((state.isLoading || state.isLoadingLogs) && state.logs.isEmpty()) {
                Text(
                    text = "正在加载明细...",
                    fontSize = 13.sp,
                    color = palette.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                )
            } else if (state.logs.isEmpty()) {
                Text(
                    text = "暂无活力变化记录",
                    fontSize = 13.sp,
                    color = palette.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                )
            } else {
                state.logs.forEach { item ->
                    HorizontalDivider(thickness = 1.dp, color = palette.border)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = VitalityChaseRules.vitalityBizTypeLabel(item.bizType),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary,
                            )
                            if (item.remark.isNotEmpty()) {
                                Text(
                                    text = item.remark,
                                    fontSize = 12.sp,
                                    color = palette.textSecondary,
                                )
                            }
                            Text(
                                text = "${VitalityChaseRules.shortTime(item.createdAt)} · 结余 ${item.balanceAfter.toString()}",
                                fontSize = 11.sp,
                                color = palette.textMuted,
                            )
                        }
                        val changeText = if (item.changeAmount > 0) {
                            "+${item.changeAmount.toString()}"
                        } else {
                            item.changeAmount.toString()
                        }
                        val changeColor = when {
                            item.changeAmount > 0 -> palette.success
                            item.changeAmount < 0 -> AppTheme.warning
                            else -> palette.textSecondary
                        }
                        Text(
                            text = changeText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = changeColor,
                        )
                    }
                }

                if (state.hasMoreLogs) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !state.isLoadingMore, onClick = onLoadMore),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (state.isLoadingMore) "加载中..." else "加载更多",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (state.isLoadingMore) palette.textMuted else palette.brandStrong,
                        )
                    }
                }
            }
        }
    }
}

/** 胶囊操作按钮：可用态为品牌金底 + `AppTheme.onPrimary` 深色字（满足 DESIGN.md 对比度 ≥ 4.5:1）。 */
@Composable
internal fun CompactActionPill(
    text: String,
    disabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 34.dp)
            .clip(CircleShape)
            .background(if (disabled) palette.border else AppTheme.primary)
            .clickable(enabled = !disabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (disabled) palette.textSecondary else AppTheme.onPrimary,
            maxLines = 1,
        )
    }
}
