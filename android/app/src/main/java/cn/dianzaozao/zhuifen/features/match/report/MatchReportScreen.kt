package cn.dianzaozao.zhuifen.features.match.report

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.network.QiniuUploading
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.gear.GearStore
import cn.dianzaozao.zhuifen.features.match.ChasingScoreCard
import cn.dianzaozao.zhuifen.features.match.gear.MatchGearCardModel
import cn.dianzaozao.zhuifen.features.match.gear.MatchGearCardView
import cn.dianzaozao.zhuifen.features.match.history.MatchFormatting
import cn.dianzaozao.zhuifen.features.match.history.MatchOutcome
import cn.dianzaozao.zhuifen.features.match.rules.FinishCountdown
import cn.dianzaozao.zhuifen.features.match.rules.GearMatchRules
import cn.dianzaozao.zhuifen.features.match.rules.MatchCoreFlow
import cn.dianzaozao.zhuifen.features.match.rules.MatchRankSettlement
import cn.dianzaozao.zhuifen.features.match.rules.MatchRefereeView
import cn.dianzaozao.zhuifen.features.match.rules.MatchReplayEntry
import cn.dianzaozao.zhuifen.features.match.rules.MatchReport
import cn.dianzaozao.zhuifen.features.match.rules.MatchResultPage
import cn.dianzaozao.zhuifen.features.match.rules.MatchRewardState
import cn.dianzaozao.zhuifen.features.match.rules.MatchRewardView
import cn.dianzaozao.zhuifen.features.match.rules.RefereeIdentityCard
import cn.dianzaozao.zhuifen.features.member.MatchRankingRightsInput
import cn.dianzaozao.zhuifen.features.member.MemberRankingRights
import cn.dianzaozao.zhuifen.features.member.RankingRightsDetail
import cn.dianzaozao.zhuifen.features.vitalitychase.MatchVitalityChaseCard
import cn.dianzaozao.zhuifen.features.vitalitychase.MatchVitalityChaseCardRules
import cn.dianzaozao.zhuifen.features.vitalitychase.VoucherUploadSheet
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.AppSecondaryButton
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.MemberAvatarView
import cn.dianzaozao.zhuifen.ui.components.RemoteImage
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * 赛果页（小程序 `matchResult` / iOS `MatchReportView.swift`）：
 * 结论、排位变化、活力与追分值、荣誉奖励、本场用杆、裁判、亮点、九球追分得分构成、本场数据与底部操作。
 */
@Composable
fun MatchReportScreen(
    session: SessionStore,
    gearStore: GearStore,
    activity: ActivityStore,
    qiniuUploader: QiniuUploading,
    matchId: Long,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: MatchReportModel? = null,
    modifier: Modifier = Modifier,
    fromHistory: Boolean = false,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val activeModel = remember(session, matchId, model) {
        model ?: MatchReportModel(session = session, matchId = matchId)
    }
    val uiState by activeModel.state.collectAsState()
    val identity by session.identity.collectAsState()
    var isVoucherSheetPresented by remember { mutableStateOf(false) }

    LaunchedEffect(activeModel) {
        activeModel.load()
    }

    var previousIdentity by remember(activeModel) { mutableStateOf(identity) }
    LaunchedEffect(activeModel, identity) {
        if (identity != previousIdentity) {
            previousIdentity = identity
            if (!activeModel.skipAutoLoad) {
                onBack()
            }
        }
    }

    val navigationTitle = when (val phase = uiState.phase) {
        is MatchReportModel.Phase.Loaded -> MatchRefereeView.resultViewConfig(
            viewerRole = phase.report.viewerRole ?: "player1",
            status = phase.report.status,
        ).pageTitle
        else -> "战报"
    }

    val loadedReport = (uiState.phase as? MatchReportModel.Phase.Loaded)?.report
    val showFooter = loadedReport != null && (identity != null || activeModel.skipAutoLoad) && !loadedReport.isRefereeView

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        MatchReportTopBar(
            title = navigationTitle,
            onBack = onBack,
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (identity == null && !activeModel.skipAutoLoad) {
                StateMessageView(
                    icon = Icons.Rounded.Lock,
                    title = "请登录后查看战报",
                    actionTitle = "去登录",
                    onAction = { navigator.openLogin() },
                )
            } else {
                when (val phase = uiState.phase) {
                    MatchReportModel.Phase.Loading -> {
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
                                text = "正在生成本场战报...",
                                fontSize = 13.sp,
                                color = palette.textSecondary,
                            )
                        }
                    }

                    is MatchReportModel.Phase.Failed -> {
                        val feedback = phase.failure.feedback(resource = "战报")
                        StateMessageView(
                            icon = Icons.Rounded.WarningAmber,
                            title = feedback.title,
                            detail = feedback.description,
                            actionTitle = feedback.actionText,
                            onAction = {
                                if (feedback.retryable) {
                                    scope.launch { activeModel.reload() }
                                } else {
                                    onBack()
                                }
                            },
                        )
                    }

                    is MatchReportModel.Phase.Loaded -> {
                        val report = phase.report
                        val showGear = GearMatchRules.shouldShowMatchGear(
                            status = report.status,
                            viewerRole = report.viewerRole.orEmpty(),
                            isPlayer1 = report.isPlayer1 == true,
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(20.dp)
                                .then(if (!showFooter) Modifier.navigationBarsPadding() else Modifier),
                        ) {
                            MatchResultContent(
                                report = report,
                                reward = uiState.rewardView,
                                session = session,
                                gearStore = gearStore,
                                navigator = navigator,
                                toast = toast,
                                showGear = showGear,
                                preloadedGearModel = activeModel.preloadedGearModel,
                                onHonorWall = {
                                    navigator.open(
                                        AppRoute.AchievementWall(
                                            gameType = MatchResultPage.honorWallGameType(report.gameType),
                                        ),
                                    )
                                },
                                onUploadVoucher = { isVoucherSheetPresented = true },
                                onOpenVitalityRules = { navigator.open(AppRoute.VitalityChaseRules) },
                            )
                        }

                        if (isVoucherSheetPresented) {
                            VoucherUploadSheet(
                                session = session,
                                matchId = report.id,
                                toast = toast,
                                onSubmitted = {
                                    isVoucherSheetPresented = false
                                    activity.markDirty()
                                    scope.launch { activeModel.reload() }
                                },
                                onDismiss = { isVoucherSheetPresented = false },
                                uploader = qiniuUploader,
                            )
                        }
                    }
                }
            }
        }

        if (showFooter) {
            val reportForFooter = checkNotNull(loadedReport)
            MatchReportFooter(
                report = reportForFooter,
                fromHistory = fromHistory,
                onRematch = {
                    val context = MatchCoreFlow.rematch(reportForFooter)
                    if (context == null) {
                        toast.show("缺少对手信息，请重新扫码开局")
                    } else {
                        navigator.pendingRematch = context
                        navigator.requestScan(isSignedIn = session.currentIdentity != null)
                    }
                },
                onShare = {
                    navigator.open(AppRoute.ShareResult(matchId = reportForFooter.id))
                },
                onOpenH2h = {
                    val opponentId = reportForFooter.opponentId ?: 0L
                    if (opponentId <= 0L) {
                        toast.show("暂无可用的交锋记录")
                    } else {
                        navigator.open(
                            AppRoute.H2hRecord(
                                opponentId = opponentId,
                                targetUserId = 0L,
                                targetName = "",
                                targetAvatar = "",
                                opponentName = reportForFooter.opponentName.ifEmpty { "对手" },
                            ),
                        )
                    }
                },
                onOpenReplay = {
                    navigator.open(AppRoute.MatchReplay(matchId = reportForFooter.id))
                },
            )
        }
    }
}

@Composable
private fun MatchReportFooter(
    report: MatchReport,
    fromHistory: Boolean,
    onRematch: () -> Unit,
    onShare: () -> Unit,
    onOpenH2h: () -> Unit,
    onOpenReplay: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val canReplay = MatchReplayEntry.canOpenMatchReplay(
        status = report.status,
        viewerRole = report.viewerRole.orEmpty(),
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.card),
    ) {
        HorizontalDivider(thickness = 1.dp, color = palette.border)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!fromHistory) {
                    AppPrimaryButton(
                        text = "再来一局",
                        onClick = onRematch,
                        modifier = Modifier.weight(1f),
                    )
                }
                AppSecondaryButton(
                    text = if (fromHistory) "生成战绩海报" else "分享战绩",
                    onClick = onShare,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FooterTextAction(text = "查看交锋记录", onClick = onOpenH2h)
                if (canReplay) {
                    FooterTextAction(text = "单场复盘", onClick = onOpenReplay)
                }
            }
        }
    }
}

@Composable
private fun FooterTextAction(
    text: String,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = palette.brandStrong,
        )
    }
}

@Composable
private fun MatchResultContent(
    report: MatchReport,
    reward: MatchRewardView,
    session: SessionStore,
    gearStore: GearStore,
    navigator: AppNavigator,
    toast: ToastCenter,
    showGear: Boolean,
    preloadedGearModel: MatchGearCardModel?,
    onHonorWall: () -> Unit,
    onUploadVoucher: () -> Unit,
    onOpenVitalityRules: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val config = MatchRefereeView.resultViewConfig(
        viewerRole = report.viewerRole ?: "player1",
        status = report.status,
    )
    val isReferee = report.isRefereeView
    val outcome = MatchResultPage.outcome(
        result = report.result,
        myScore = report.myScore,
        opponentScore = report.opponentScore,
    )
    val isWin = !isReferee && outcome == MatchOutcome.WIN
    val isDraw = !isReferee && outcome == MatchOutcome.DRAW
    val showRankChange = config.showRankChange &&
        (report.matchMode.isNullOrEmpty() || report.matchMode == "ranked")
    val showVitalityChase = MatchVitalityChaseCardRules.shouldShow(
        viewerRole = report.viewerRole,
        vitalityChange = report.vitalityChange,
        vitalityReason = report.vitalityReason,
        chasePoints = report.chasePoints,
    )
    val refereeCard = MatchRefereeView.identityCard(
        refereeBound = report.refereeBound == true,
        refereeUserId = report.refereeUserId ?: 0L,
        refereeName = report.refereeName.orEmpty(),
        refereeAvatar = report.refereeAvatar.orEmpty(),
        refereeDurationSeconds = report.refereeDurationSeconds ?: 0L,
        completedByUserId = report.completedByUserId ?: 0L,
        completionSource = report.completionSource.orEmpty(),
        status = report.status,
    )
    val scoreView = MatchResultPage.chasingScoreView(report)

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        HeroResultCard(
            report = report,
            isReferee = isReferee,
            outcome = outcome,
            isWin = isWin,
            isDraw = isDraw,
            palette = palette,
        )

        if (showRankChange) {
            RankChangeSection(report = report, palette = palette)
        }

        if (showVitalityChase) {
            MatchVitalityChaseCard(
                vitalityChange = report.vitalityChange,
                vitalityReason = report.vitalityReason,
                chasePoints = report.chasePoints,
                onUploadVoucher = onUploadVoucher,
                onOpenVitalityRules = onOpenVitalityRules,
            )
        }

        if (reward.visible) {
            RewardSection(
                reward = reward,
                onHonorWall = onHonorWall,
                palette = palette,
            )
        }

        if (showGear) {
            MatchGearCardView(
                session = session,
                matchId = report.id,
                enabled = true,
                gearStore = gearStore,
                navigator = navigator,
                toast = toast,
                model = preloadedGearModel,
            )
        }

        if (config.showRefereeCard && refereeCard.hasReferee) {
            RefereeSection(card = refereeCard, palette = palette)
        }

        if (config.showPersonalInsights) {
            InsightSection(report = report, palette = palette)
        }

        if (scoreView != null) {
            ChasingScoreCard(view = scoreView, showEvents = false)
        }

        if (config.showPersonalInsights && !report.summaryStats.isNullOrEmpty()) {
            StatsSection(report = report, palette = palette)
        }
    }
}

@Composable
private fun HeroResultCard(
    report: MatchReport,
    isReferee: Boolean,
    outcome: MatchOutcome,
    isWin: Boolean,
    isDraw: Boolean,
    palette: AppPalette,
) {
    val scoreGap = abs(report.myScore - report.opponentScore)
    val resultTagText = when {
        isReferee -> "裁判视角"
        isDraw -> "平局战报"
        isWin -> "胜利战报"
        else -> "复盘战报"
    }
    val tagColor = when {
        isReferee -> palette.textSecondary
        isDraw -> palette.info
        isWin -> palette.brandStrong
        else -> palette.textSecondary
    }
    val resultTitle = when {
        isReferee -> "执裁记录"
        isDraw -> "握手言和"
        isWin -> "拿下这一场"
        else -> "这场先记下"
    }
    val resultSubtitle = when {
        isReferee -> "你已完成本场执裁，对局结果已录入系统。"
        isDraw -> "双方打成平手，下一场再分高下。"
        report.isMatchConcession -> {
            if (isWin) "对手认输整场，本场判你获胜。" else "你已认输整场，本场记为失利。"
        }
        isWin -> {
            if (scoreGap >= 3) "整场节奏控制稳定，关键分兑现得更彻底。" else "比分咬得很紧，但你在收官阶段更稳。"
        }
        scoreGap <= 1 -> "差距很小，下一场把关键球处理得更坚决。"
        else -> "这场被对手带走节奏，回看数据后更容易找到突破口。"
    }
    val scoreSummaryText = MatchResultPage.scoreSummaryText(
        isReferee = isReferee,
        outcome = outcome,
        gameType = report.gameType,
        myScore = report.myScore,
        opponentScore = report.opponentScore,
        isMatchConcession = report.isMatchConcession,
    )
    val player1 = report.player1Id ?: 0L
    val player2 = report.player2Id ?: 0L
    val leftUserId = if (isReferee || report.isPlayer1 == true) player1 else player2
    val rightUserId = if (isReferee || report.isPlayer1 == true) player2 else player1
    val durationText = formatReportDuration(report.durationSeconds ?: 0L)
    val finishMethodText = FinishCountdown.resolveMethodText(MatchResultPage.makeFinishInput(report))

    ReportCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = resultTagText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tagColor,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.subtle)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = MatchResultPage.relativeTimeText(report),
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = resultTitle,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                )
                Text(
                    text = resultSubtitle,
                    fontSize = 14.sp,
                    color = palette.textSecondary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                PlayerColumn(
                    name = report.myName.ifEmpty { "我" },
                    avatar = report.myAvatar,
                    userId = leftUserId,
                    vipLevel = report.myVipLevel ?: 0,
                    rankLevel = report.myRankLevel ?: 0,
                    caption = if (isReferee) null else "${formatWinRate(report.myWinRate)} 胜率",
                    modifier = Modifier.weight(1f),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "${report.myScore.toString()} : ${report.opponentScore.toString()}",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    Text(
                        text = scoreSummaryText,
                        fontSize = 11.sp,
                        color = palette.textSecondary,
                        textAlign = TextAlign.Center,
                        lineHeight = 15.sp,
                    )
                }
                PlayerColumn(
                    name = report.opponentName.ifEmpty { "对手" },
                    avatar = report.opponentAvatar,
                    userId = rightUserId,
                    vipLevel = report.opponentVipLevel ?: 0,
                    rankLevel = report.opponentRankLevel ?: 0,
                    caption = if (isReferee) null else "${formatWinRate(report.opponentWinRate)} 胜率",
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetaPill(
                    label = "项目",
                    value = MatchFormatting.gameTypeName(report.gameType),
                    modifier = Modifier.weight(1f),
                )
                if (durationText.isNotEmpty()) {
                    MetaPill(
                        label = "用时",
                        value = durationText,
                        modifier = Modifier.weight(1f),
                    )
                }
                MetaPill(
                    label = MatchResultPage.timeMetaLabel(report),
                    value = MatchResultPage.fullTimeText(report),
                    modifier = Modifier.weight(1.3f),
                )
            }

            if (finishMethodText.isNotEmpty()) {
                Text(
                    text = "结束方式：$finishMethodText",
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun RankChangeSection(
    report: MatchReport,
    palette: AppPalette,
) {
    ReportSection(title = "排位变化") {
        when (val settlement = report.rankSettlement) {
            is MatchRankSettlement.Pending -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RankColumn(title = "我的排位分", placeholder = "待生效", modifier = Modifier.weight(1f))
                    RankColumn(title = "对手排位分", placeholder = "待生效", modifier = Modifier.weight(1f))
                }
                val note = settlement.effectiveClock?.let { "排位积分将于 $it 生效。" }
                    ?: "排位积分将在异议期结束后生效。"
                Text(text = note, fontSize = 12.sp, color = palette.textSecondary)
            }

            MatchRankSettlement.Voided -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RankColumn(title = "我的排位分", placeholder = "不计分", modifier = Modifier.weight(1f))
                    RankColumn(title = "对手排位分", placeholder = "不计分", modifier = Modifier.weight(1f))
                }
                Text(
                    text = "本场已提出异议，不计排位积分。",
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                )
            }

            MatchRankSettlement.Counted -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RankColumn(title = "我的排位分", change = report.myRankChange, modifier = Modifier.weight(1f))
                    RankColumn(title = "对手排位分", change = report.opponentRankChange, modifier = Modifier.weight(1f))
                }
                val details = report.myRankDetails.orEmpty()
                if (details.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        details.forEach { detail ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = detail.label,
                                    fontSize = 13.sp,
                                    color = palette.textSecondary,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = signedText(detail.value),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }
                        }
                    }
                } else if (report.myRankChange == 0) {
                    Text(
                        text = "本场对排位暂无直接影响，可能触发了平局或 0 分保护。",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun RewardSection(
    reward: MatchRewardView,
    onHonorWall: () -> Unit,
    palette: AppPalette,
) {
    if (reward.state is MatchRewardState.Pending) {
        ReportCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Sync,
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(22.dp),
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = "正在同步本场荣誉",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                    Text(
                        text = reward.message,
                        fontSize = 13.sp,
                        color = palette.textSecondary,
                    )
                    Text(
                        text = if (reward.shouldRetry) "即将自动重试，请稍候…" else "稍后再次进入本页即可继续查看",
                        fontSize = 12.sp,
                        color = palette.textMuted,
                    )
                }
            }
        }
        return
    }

    ReportCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = "本场新解锁",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.brandStrong,
                    )
                    Text(
                        text = "荣誉已永久记录",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                    )
                    Text(
                        text = reward.message,
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                }
                Text(
                    text = "+${reward.rewards.size.toString()}",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.brandStrong,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }

            reward.rewards.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    RewardIcon(iconUrl = item.iconUrl, palette = palette)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "新成就",
                            fontSize = 11.sp,
                            color = palette.textMuted,
                        )
                        Text(
                            text = item.displayName,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = item.displayDescription,
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                        )
                        val rewardTitle = item.rewardTitleName
                        if (!rewardTitle.isNullOrEmpty()) {
                            Text(
                                text = "奖励称号 · $rewardTitle",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.brandStrong,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onHonorWall)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "查看荣誉墙",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.brandStrong,
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.brandStrong,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun RefereeSection(
    card: RefereeIdentityCard,
    palette: AppPalette,
) {
    ReportSection(title = card.neutralLabel) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AvatarView(
                avatar = card.refereeAvatar,
                userId = card.refereeUserId,
                size = 48.dp,
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = card.refereeName,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
                if (card.refereeDurationText.isNotEmpty()) {
                    Text(
                        text = "执裁时长 ${card.refereeDurationText}",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                }
            }
        }
        if (card.hasReliableAttribution) {
            Text(
                text = card.completionLabel,
                fontSize = 12.sp,
                color = palette.textSecondary,
            )
        }
    }
}

@Composable
private fun InsightSection(
    report: MatchReport,
    palette: AppPalette,
) {
    val highlightItems = report.summaryHighlights.orEmpty()
    val rankingRights = MemberRankingRights.summary(
        MatchRankingRightsInput(
            matchMode = report.matchMode,
            rankRulesVersion = report.rankRulesVersion,
            achievements = report.achievements,
            myRankDetails = report.myRankDetails?.map {
                RankingRightsDetail(label = it.label, value = it.value)
            },
        ),
    )

    ReportSection(title = "本场亮点") {
        if (highlightItems.isEmpty()) {
            Text(
                text = "暂无特殊战绩，本场战绩已正常计入记录。",
                fontSize = 13.sp,
                color = palette.textMuted,
            )
        } else {
            highlightItems.forEach { item ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.subtle)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = item.value,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = toneColor(item.tone, palette),
                    )
                    Text(
                        text = item.label,
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                    if (!item.desc.isNullOrEmpty()) {
                        Text(
                            text = item.desc,
                            fontSize = 11.sp,
                            color = palette.textMuted,
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.brandTint)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = rankingRights.badgeText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = rankingToneColor(rankingRights.tone, palette),
                )
                Text(
                    text = rankingRights.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
            }
            Text(
                text = rankingRights.description,
                fontSize = 12.sp,
                color = palette.textSecondary,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun StatsSection(
    report: MatchReport,
    palette: AppPalette,
) {
    ReportSection(title = "本场数据") {
        report.summaryStats.orEmpty().forEach { item ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = item.label,
                        fontSize = 13.sp,
                        color = palette.textPrimary,
                    )
                    if (!item.desc.isNullOrEmpty()) {
                        Text(
                            text = item.desc,
                            fontSize = 11.sp,
                            color = palette.textMuted,
                        )
                    }
                }
                Text(
                    text = MatchResultPage.formatSummaryStatValue(item.value),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = toneColor(item.tone, palette),
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }
    }
}

@Composable
private fun ReportCard(
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalAppPalette.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = palette.card,
        contentColor = palette.textPrimary,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            content = content,
        )
    }
}

@Composable
private fun ReportSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalAppPalette.current
    ReportCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            content()
        }
    }
}

@Composable
private fun MetaPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(palette.subtle)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            color = palette.textMuted,
            maxLines = 1,
        )
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PlayerColumn(
    name: String,
    avatar: String,
    userId: Long,
    vipLevel: Int,
    rankLevel: Int,
    caption: String?,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MemberAvatarView(
            avatar = avatar,
            userId = userId,
            vipLevel = vipLevel,
            rankLevel = rankLevel,
            size = 46.dp,
        )
        Text(
            text = name,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!caption.isNullOrEmpty()) {
            Text(
                text = caption,
                fontSize = 11.sp,
                color = palette.textSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RankColumn(
    title: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    change: Int = 0,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            fontSize = 12.sp,
            color = palette.textSecondary,
        )
        if (placeholder != null) {
            Text(
                text = placeholder,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textSecondary,
            )
        } else {
            val valueColor = when {
                change > 0 -> palette.success
                change < 0 -> AppTheme.danger
                else -> palette.textSecondary
            }
            Text(
                text = signedText(change),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }
    }
}

@Composable
private fun RewardIcon(
    iconUrl: String?,
    palette: AppPalette,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.brandTint),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.EmojiEvents,
            contentDescription = null,
            tint = palette.brandStrong,
            modifier = Modifier.size(22.dp),
        )
        if (!iconUrl.isNullOrEmpty()) {
            RemoteImage(
                url = iconUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp),
            )
        }
    }
}

@Composable
private fun MatchReportTopBar(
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

private fun formatWinRate(value: Double): String =
    "${value.roundToInt().toString()}%"

private fun signedText(value: Int): String =
    if (value > 0) "+${value.toString()}" else value.toString()

private fun toneColor(tone: String?, palette: AppPalette): Color = when (tone) {
    "gold" -> palette.brandStrong
    "orange" -> AppTheme.warning
    "red" -> AppTheme.danger
    "green", "emerald" -> palette.success
    "blue", "cyan" -> palette.info
    else -> palette.textPrimary
}

private fun rankingToneColor(tone: String, palette: AppPalette): Color = when (tone) {
    "gold" -> palette.brandStrong
    "emerald", "green" -> palette.success
    "blue" -> palette.info
    else -> palette.textSecondary
}

private fun formatReportDuration(seconds: Long): String {
    if (seconds <= 0L) return ""
    val totalMinutes = seconds / 60L
    if (totalMinutes < 1L) return "${seconds.toString()}秒"
    if (totalMinutes < 60L) return "${totalMinutes.toString()}分钟"
    val hours = totalMinutes / 60L
    val remainMinutes = totalMinutes % 60L
    if (hours < 24L) {
        return if (remainMinutes > 0L) {
            "${hours.toString()}小时${remainMinutes.toString()}分钟"
        } else {
            "${hours.toString()}小时"
        }
    }
    val days = hours / 24L
    val remainHours = hours % 24L
    return if (remainHours > 0L) {
        "${days.toString()}天${remainHours.toString()}小时"
    } else {
        "${days.toString()}天"
    }
}
