package cn.dianzaozao.zhuifen.features.vitalitychase

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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

private enum class ChaseRecordTab(val title: String) {
    LOGS("追分明细"),
    REDEMPTIONS("兑换记录"),
}

/**
 * 追分值页，1:1 复刻 `iOS/iOS/Features/VitalityChase/ChasePointsView.swift`。
 * 兑换成功后触发 [onRedeemed]（路由接线处回调 `activity.markDirty()`）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChasePointsScreen(
    session: SessionStore,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    model: ChasePointsModel? = null,
    onRedeemed: () -> Unit = {},
) {
    val palette = LocalAppPalette.current
    val activeModel = remember(session, model) {
        model ?: ChasePointsModel(session = session)
    }
    val state by activeModel.state.collectAsState()
    val identity by session.identity.collectAsState()
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableStateOf(ChaseRecordTab.LOGS) }
    var confirmTier by remember { mutableStateOf<ChaseRedeemTierItem?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(activeModel) {
        if (activeModel.account == null && identity != null) {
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
        VitalityTopBar(title = "追分值", onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "登录后查看追分值",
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
                val account = state.account
                val error = state.errorMessage
                if (account != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        ChaseHeroCard(
                            account = account,
                            onOpenRules = { navigator.open(AppRoute.VitalityChaseRules) },
                        )
                        ChaseWatermarksCard(account = account)
                        ChaseTiersCard(
                            state = state,
                            onRedeemTap = { tier ->
                                if (state.canRedeem(tier)) {
                                    confirmTier = tier
                                } else {
                                    toast.show(
                                        if (account.frozen) "追分值账户已冻结" else "可用追分值不足",
                                    )
                                }
                            },
                        )
                        ChaseRecordsCard(
                            state = state,
                            activeTab = activeTab,
                            onSelectTab = { activeTab = it },
                            onLoadMoreLogs = { scope.launch { activeModel.loadMoreLogs() } },
                            onLoadMoreRedemptions = { scope.launch { activeModel.loadMoreRedemptions() } },
                        )
                        Text(
                            text = "追分值仅来自真实排位新高与赛季奖励核验发放，仅限兑换本平台会员天数，不可购买、提现、转赠或用于对局押注。",
                            fontSize = 11.sp,
                            color = palette.textMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                        )
                    }
                } else if (error != null) {
                    StateMessageView(
                        icon = Icons.Rounded.ErrorOutline,
                        title = "追分值加载失败",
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

    val tierToRedeem = confirmTier
    if (tierToRedeem != null) {
        AlertDialog(
            onDismissRequest = { confirmTier = null },
            containerColor = palette.card,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text("确认兑换") },
            text = {
                Text(
                    "消耗 ${tierToRedeem.pointsCost.toString()} 追分值兑换「${tierToRedeem.name}」（+${tierToRedeem.memberDays.toString()} 天会员），确认后不可撤销。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = tierToRedeem
                        confirmTier = null
                        scope.launch {
                            if (activeModel.redeem(target)) {
                                onRedeemed()
                            }
                        }
                    },
                ) {
                    Text(
                        text = "确认兑换",
                        color = palette.brandStrong,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmTier = null }) {
                    Text(
                        text = "暂不",
                        color = palette.textSecondary,
                    )
                }
            },
        )
    }
}

@Composable
private fun ChaseHeroCard(
    account: ChasePointsAccountResponse,
    onOpenRules: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val heroScoreColor = if (palette.isDark) AppTheme.primary else Color.White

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
                    text = "可用追分值",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.76f),
                )
                Text(
                    text = account.availablePoints.toString(),
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                    color = heroScoreColor,
                )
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

        Row(
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier.padding(top = 4.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "待核验冻结",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.68f),
                )
                Text(
                    text = account.pendingPoints.toString(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
            val seasonName = account.currentSeasonName
            if (!seasonName.isNullOrEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "当前赛季",
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.68f),
                    )
                    Text(
                        text = seasonName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
            }
        }

        if (account.frozen) {
            val reason = account.frozenReason.orEmpty()
            Text(
                text = if (reason.isEmpty()) "账户追分值已冻结" else "账户追分值已冻结：$reason",
                fontSize = 12.sp,
                color = AppTheme.warning,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(AppTheme.warning.copy(alpha = 0.18f))
                    .padding(10.dp),
            )
        }
    }
}

@Composable
private fun ChaseWatermarksCard(account: ChasePointsAccountResponse) {
    val palette = LocalAppPalette.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "本赛季追分线",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "突破新高并核验开台后计入",
                    fontSize = 11.sp,
                    color = palette.textMuted,
                )
            }

            if (account.watermarks.isEmpty()) {
                Text(
                    text = "完成任意球种 10 场定级赛后，将建立对应追分线",
                    fontSize = 13.sp,
                    color = palette.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                )
            } else {
                account.watermarks.forEach { wm ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.subtle)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = wm.gameTypeName,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = "基线 ${wm.baselineScore.toString()} · 当前 ${wm.currentScore.toString()}",
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = "追分线 ${wm.watermarkScore.toString()}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = if (wm.gap > 0) "还差 ${wm.gap.toString()} 分突破" else "已位于新高线",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (wm.gap > 0) AppTheme.warning else palette.success,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChaseTiersCard(
    state: ChasePointsModel.State,
    onRedeemTap: (ChaseRedeemTierItem) -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "追分值兑换会员",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )

            if (state.tiers.isEmpty()) {
                Text(
                    text = "暂无开放兑换档位",
                    fontSize = 13.sp,
                    color = palette.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    state.tiers.chunked(2).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowItems.forEach { tier ->
                                val enabled = state.canRedeem(tier)
                                val visuallyDisabled = !enabled || state.isRedeeming
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(palette.subtle)
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = tier.name,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.textPrimary,
                                    )
                                    Text(
                                        text = "+${tier.memberDays.toString()} 天 VIP",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.brandStrong,
                                    )
                                    Text(
                                        text = "${tier.pointsCost.toString()} 追分值",
                                        fontSize = 12.sp,
                                        color = palette.textSecondary,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(CircleShape)
                                            .background(if (visuallyDisabled) palette.border else AppTheme.primary)
                                            .clickable(
                                                enabled = !state.isRedeeming,
                                                role = Role.Button,
                                                onClick = { onRedeemTap(tier) },
                                            )
                                            .padding(vertical = 7.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "立即兑换",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (visuallyDisabled) palette.textSecondary else AppTheme.onPrimary,
                                        )
                                    }
                                }
                            }
                            if (rowItems.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChaseRecordsCard(
    state: ChasePointsModel.State,
    activeTab: ChaseRecordTab,
    onSelectTab: (ChaseRecordTab) -> Unit,
    onLoadMoreLogs: () -> Unit,
    onLoadMoreRedemptions: () -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.subtle)
                    .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ChaseRecordTab.entries.forEach { tab ->
                    val isSelected = tab == activeTab
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) AppTheme.primary else palette.subtle,
                        shadowElevation = 0.dp,
                        tonalElevation = 0.dp,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .semantics { selected = isSelected }
                            .clickable(role = Role.Tab) { onSelectTab(tab) },
                    ) {
                        Text(
                            text = tab.title,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) AppTheme.onPrimary else palette.textSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 7.dp),
                        )
                    }
                }
            }

            if (activeTab == ChaseRecordTab.LOGS) {
                if ((state.isLoading || state.isLoadingRecords) && state.logs.isEmpty()) {
                    Text(
                        text = "正在加载明细...",
                        fontSize = 13.sp,
                        color = palette.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                    )
                } else if (state.logs.isEmpty()) {
                    Text(
                        text = "暂无追分值变动记录",
                        fontSize = 13.sp,
                        color = palette.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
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
                                    text = VitalityChaseRules.chaseBizTypeLabel(item.bizType),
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
                                    text = "${VitalityChaseRules.shortTime(item.createdAt)} · 可用 ${item.availableAfter.toString()}",
                                    fontSize = 11.sp,
                                    color = palette.textMuted,
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                if (item.availableChange != 0) {
                                    val prefix = if (item.availableChange > 0) "+" else ""
                                    Text(
                                        text = "$prefix${item.availableChange.toString()} 可用",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (item.availableChange > 0) palette.success else AppTheme.warning,
                                    )
                                }
                                if (item.pendingChange != 0) {
                                    val prefix = if (item.pendingChange > 0) "+" else ""
                                    Text(
                                        text = "$prefix${item.pendingChange.toString()} 待核验",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.brandStrong,
                                    )
                                }
                            }
                        }
                    }
                    if (state.hasMoreLogs) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 40.dp)
                                .clickable(onClick = onLoadMoreLogs),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "加载更多",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.brandStrong,
                            )
                        }
                    }
                }
            } else {
                if ((state.isLoading || state.isLoadingRecords) && state.redemptions.isEmpty()) {
                    Text(
                        text = "正在加载明细...",
                        fontSize = 13.sp,
                        color = palette.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                    )
                } else if (state.redemptions.isEmpty()) {
                    Text(
                        text = "暂无兑换记录",
                        fontSize = 13.sp,
                        color = palette.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                    )
                } else {
                    state.redemptions.forEach { item ->
                        HorizontalDivider(thickness = 1.dp, color = palette.border)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = "${item.tierName}（+${item.memberDays.toString()}天）",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary,
                                )
                                Text(
                                    text = "有效期至 ${VitalityChaseRules.shortTime(item.memberExpiresAfter)}",
                                    fontSize = 12.sp,
                                    color = palette.textSecondary,
                                )
                                Text(
                                    text = VitalityChaseRules.shortTime(item.createdAt),
                                    fontSize = 11.sp,
                                    color = palette.textMuted,
                                )
                            }
                            Text(
                                text = "-${item.pointsCost.toString()}",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = AppTheme.warning,
                            )
                        }
                    }
                    if (state.hasMoreRedemptions) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 40.dp)
                                .clickable(onClick = onLoadMoreRedemptions),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "加载更多",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.brandStrong,
                            )
                        }
                    }
                }
            }
        }
    }
}
