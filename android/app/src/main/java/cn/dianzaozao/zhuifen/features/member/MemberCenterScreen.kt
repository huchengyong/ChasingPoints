package cn.dianzaozao.zhuifen.features.member

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Lock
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.config.AppFlags
import cn.dianzaozao.zhuifen.core.domain.GameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.profile.MemberGrowthCard
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.MemberAvatarView
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * VIP 中心，对应小程序 `subPages/user/memberCenter.vue` 与 iOS `MemberCenterView.swift`。
 * 合规模式下只展示获赠权益与成长，不出现订阅、支付或下单入口。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemberCenterScreen(
    session: SessionStore,
    gameTypePreference: GameTypePreferenceStore,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: MemberCenterModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val resolvedModel = remember(model, session, gameTypePreference) {
        model ?: MemberCenterModel(session = session, gameTypePreference = gameTypePreference)
    }
    val identity by session.identity.collectAsState()
    val user by session.user.collectAsState()
    val overviewState by resolvedModel.overview.state.collectAsState()
    val ranksState by resolvedModel.ranks.state.collectAsState()
    val preferredGameType by resolvedModel.preferredGameType.collectAsState()

    // 保留 toast 参数以满足页面导出契约。
    @Suppress("UNUSED_EXPRESSION")
    toast

    LaunchedEffect(resolvedModel) {
        resolvedModel.onAppear()
    }

    LaunchedEffect(resolvedModel, identity) {
        resolvedModel.onIdentityChanged()
    }

    val ownUserId = identity?.userId ?: 0L
    val ownAvatar = user?.avatar.orEmpty()
    val ownName = user?.nickname?.trim()?.ifEmpty { "我" } ?: "我"

    // 显式读取已收集的 StateFlow 字段，确保概览、段位或常用球种变更触发重组。
    @Suppress("UNUSED_VARIABLE")
    val currentGameType = if (preferredGameType > 0) preferredGameType else 3
    val currentRankLevel = ranksState.value?.get(currentGameType)?.level ?: 0
    val summary = resolvedModel.summary
    val identityPreview = resolvedModel.identityPreview
    val growthCard = resolvedModel.growthCard
    val venueRewardClaimable = resolvedModel.venueRewardClaimable
    val venueRewardText = resolvedModel.venueRewardText

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        MemberCenterTopBar(onBack = onBack)

        if (identity == null) {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "登录后查看VIP中心",
                actionTitle = "去登录",
                onAction = { navigator.openLogin() },
                modifier = Modifier.weight(1f),
            )
        } else {
            val isPullRefreshing = overviewState.isRefreshing || ranksState.isRefreshing
            PullToRefreshBox(
                isRefreshing = isPullRefreshing,
                onRefresh = { scope.launch { resolvedModel.refresh() } },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val failureMessage = overviewState.failureMessage
                    if (!failureMessage.isNullOrBlank() && overviewState.value == null) {
                        MemberLoadFailureBanner(
                            message = failureMessage,
                            onRetry = { scope.launch { resolvedModel.overview.retry() } },
                        )
                    }

                    MemberHeroCard(summary = summary)

                    MemberIdentityShowcaseCard(
                        ownUserId = ownUserId,
                        ownAvatar = ownAvatar,
                        ownName = ownName,
                        rankLevel = currentRankLevel,
                        preview = identityPreview,
                    )

                    MemberAnalysisCard(
                        onOpenPerformance = {
                            navigator.open(AppRoute.Performance(gameType = currentGameType))
                        },
                        onOpenMatchHistory = {
                            navigator.open(AppRoute.MatchHistory)
                        },
                    )

                    MemberGrowthSectionCard(card = growthCard)

                    MemberTipsCard(
                        dailyCap = growthCard.dailyCap,
                        venueRewardClaimable = venueRewardClaimable,
                        venueRewardText = venueRewardText,
                    )
                }
            }
        }
    }
}

@Composable
private fun MemberCenterTopBar(onBack: () -> Unit) {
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
                text = "VIP中心",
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
private fun MemberLoadFailureBanner(
    message: String,
    onRetry: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(AppTheme.danger.copy(alpha = 0.10f))
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = message,
            fontSize = 12.sp,
            color = palette.danger,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "重试",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.danger,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onRetry)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun MemberHeroCard(summary: MemberCenterSummary) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(18.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = summary.title,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )
            if (summary.description.isNotEmpty()) {
                Text(
                    text = summary.description,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = palette.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun MemberIdentityShowcaseCard(
    ownUserId: Long,
    ownAvatar: String,
    ownName: String,
    rankLevel: Int,
    preview: MemberIdentityPreview,
) {
    val palette = LocalAppPalette.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MemberSectionHeader(
                title = "身份展示",
                tip = if (preview.active) "${preview.identity.tierLabel}外观" else null,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                MemberAvatarView(
                    avatar = ownAvatar,
                    userId = ownUserId,
                    vipLevel = preview.identity.vipLevel,
                    rankLevel = rankLevel,
                    size = 84.dp,
                    reserveFrame = true,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = ownName,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = preview.hint,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = palette.textSecondary,
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                preview.tiers.forEach { tier ->
                    val highlighted = tier.current || (tier.reached && preview.active)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (highlighted) palette.brandTint else palette.subtle)
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MemberAvatarView(
                            avatar = ownAvatar,
                            userId = ownUserId,
                            vipLevel = tier.sampleLevel,
                            size = 48.dp,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = tier.label,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = "成长 ${tier.levelText}",
                                fontSize = 11.5.sp,
                                color = palette.textSecondary,
                            )
                        }
                        if (tier.current) {
                            Text(
                                text = "当前",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.brandStrong,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(palette.brandTint)
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemberAnalysisCard(
    onOpenPerformance: () -> Unit,
    onOpenMatchHistory: () -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MemberSectionHeader(title = "深度分析", tip = null)
            MemberAnalysisRow(
                title = "表现分析",
                description = "按对手实力反推近 90 天真实水平，附 6 个月实力曲线",
                onClick = onOpenPerformance,
            )
            HorizontalDivider(thickness = 1.dp, color = palette.border)
            MemberAnalysisRow(
                title = "单场复盘",
                description = "在对局记录里打开已完成的对局，回看每局走势与关键局",
                onClick = onOpenMatchHistory,
            )
        }
    }
}

@Composable
private fun MemberAnalysisRow(
    title: String,
    description: String,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            Text(
                text = description,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = palette.textSecondary,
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

@Composable
private fun MemberGrowthSectionCard(card: MemberGrowthCard) {
    val palette = LocalAppPalette.current
    val progressFraction = (card.progressPercent.coerceIn(0, 100)) / 100f

    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "VIP成长",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                    )
                    Text(
                        text = card.statusText,
                        fontSize = 11.5.sp,
                        color = palette.textSecondary,
                    )
                }
                Text(
                    text = card.levelLabel,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.brandStrong,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MemberGrowthMetricBox(
                    label = "当前进度",
                    value = card.growthPointsText,
                    modifier = Modifier.weight(1f),
                )
                MemberGrowthMetricBox(
                    label = "今日成长",
                    value = card.todayProgressText,
                    modifier = Modifier.weight(1f),
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(palette.border),
                ) {
                    if (progressFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFraction)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(AppTheme.primary),
                        )
                    }
                }
                if (card.nextLevelText.isNotEmpty()) {
                    Text(
                        text = card.nextLevelText,
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                }
            }

            if (card.description.isNotEmpty()) {
                Text(
                    text = card.description,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = palette.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun MemberGrowthMetricBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.subtle)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = palette.textMuted,
        )
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
        )
    }
}

@Composable
private fun MemberTipsCard(
    dailyCap: Int,
    venueRewardClaimable: Boolean,
    venueRewardText: String,
) {
    val palette = LocalAppPalette.current
    val tips = buildList {
        if (AppFlags.complianceMode) {
            add("VIP权益由活动发放，到账后会自动同步到这里，无需订阅或支付。")
            if (venueRewardClaimable) {
                add("添加常玩球馆并审核通过后，可获得 $venueRewardText。")
            }
        } else {
            add("支付成功后会自动更新VIP状态。")
            add("如果你当前VIP仍在有效期内，续费会在现有到期时间基础上顺延。")
        }
        add("VIP成长只统计真实完赛对局，每天最多计入 $dailyCap 场。")
        add("VIP到期后成长会冻结但保留，续开VIP后会从原进度继续成长。")
        add("VIP不影响排位分：排位分只看胜负、对手实力与赛制长度，会员与普通用户规则相同；高光仍会记录在战报和成就里。")
        add("对局的基本流程对所有用户完整开放，VIP只提供身份展示与深度分析。")
    }

    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MemberSectionHeader(
                title = if (AppFlags.complianceMode) "权益说明" else "订阅说明",
                tip = null,
            )
            tips.forEach { tip ->
                Text(
                    text = tip,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = palette.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun MemberSectionHeader(
    title: String,
    tip: String?,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
            modifier = Modifier.weight(1f),
        )
        if (!tip.isNullOrEmpty()) {
            Text(
                text = tip,
                fontSize = 11.5.sp,
                color = palette.textMuted,
            )
        }
    }
}
