package cn.dianzaozao.zhuifen.features.match.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.domain.ChallengeComposeTarget
import cn.dianzaozao.zhuifen.core.network.QiniuUploading
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.gear.GearStore
import cn.dianzaozao.zhuifen.features.match.ChasingScoreCard
import cn.dianzaozao.zhuifen.features.match.gear.MatchGearCardView
import cn.dianzaozao.zhuifen.features.match.live.LiveMatchText
import cn.dianzaozao.zhuifen.features.match.rules.MatchDetailMatch
import cn.dianzaozao.zhuifen.features.match.rules.MatchDetailRules
import cn.dianzaozao.zhuifen.features.match.rules.MatchDetailSide
import cn.dianzaozao.zhuifen.features.match.rules.MatchDetailViewData
import cn.dianzaozao.zhuifen.features.match.rules.MatchRefereeView
import cn.dianzaozao.zhuifen.features.match.rules.MatchReplayEntry
import cn.dianzaozao.zhuifen.features.match.rules.MatchRoundRecordView
import cn.dianzaozao.zhuifen.features.match.rules.RefereeIdentityCard
import cn.dianzaozao.zhuifen.features.vitalitychase.MatchVitalityChaseCard
import cn.dianzaozao.zhuifen.features.vitalitychase.MatchVitalityChaseCardRules
import cn.dianzaozao.zhuifen.features.vitalitychase.VoucherUploadSheet
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.AppSecondaryButton
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.MemberAvatarView
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 对局详情（参与者 / 观战 / 交锋历史三视角），1:1 复刻小程序 `subPages/match/matchDetail.vue`
 * 与 iOS `MatchDetailView.swift`。
 */
@Composable
fun MatchDetailScreen(
    session: SessionStore,
    gearStore: GearStore,
    qiniuUploader: QiniuUploading,
    matchId: Long,
    mode: String? = null,
    source: String? = null,
    perspectiveUserId: Long? = null,
    navigator: AppNavigator,
    toast: ToastCenter,
    onBack: () -> Unit,
    model: MatchDetailModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val resolvedModel = remember(model, session, matchId, mode, source, perspectiveUserId) {
        model ?: MatchDetailModel(
            session = session,
            matchId = matchId,
            mode = mode.orEmpty(),
            source = source.orEmpty(),
            perspectiveUserId = perspectiveUserId ?: 0L,
        )
    }
    val phase by resolvedModel.phase.collectAsState()
    val identity by session.identity.collectAsState()
    var lastIdentity by remember(resolvedModel) { mutableStateOf(identity) }
    var isVoucherSheetPresented by remember { mutableStateOf(false) }

    LaunchedEffect(resolvedModel) {
        if (resolvedModel.skipAutoStart) return@LaunchedEffect
        resolvedModel.start()
    }

    DisposableEffect(resolvedModel) {
        onDispose { resolvedModel.stop() }
    }

    LaunchedEffect(identity) {
        if (identity == lastIdentity) return@LaunchedEffect
        lastIdentity = identity
        if (resolvedModel.skipAutoStart) return@LaunchedEffect
        // 退出或切号后按新身份重新读取，公开详情与参与者详情不能混用。
        resolvedModel.load()
    }

    val loadedData = (phase as? MatchDetailModel.Phase.Loaded)?.data
    val navTitle = when {
        loadedData?.matchData?.viewerRole == "referee" -> "执裁详情"
        resolvedModel.isSpectate -> "观战"
        else -> "对局详情"
    }
    val showLoginHint = resolvedModel.isSpectate && identity == null

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        // 顶部导航栏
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
                    text = navTitle,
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

        // 中间主体
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (val current = phase) {
                MatchDetailModel.Phase.Loading -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(
                            color = AppTheme.primary,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(32.dp),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "加载中...",
                            fontSize = 13.sp,
                            color = palette.textSecondary,
                        )
                    }
                }

                is MatchDetailModel.Phase.Failed -> {
                    val feedback = current.failure.feedback(resource = "对局")
                    StateMessageView(
                        icon = Icons.Rounded.WarningAmber,
                        title = feedback.title,
                        detail = feedback.description,
                        actionTitle = feedback.actionText,
                        onAction = {
                            if (feedback.retryable) {
                                scope.launch { resolvedModel.load() }
                            } else {
                                onBack()
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                is MatchDetailModel.Phase.Loaded -> {
                    val data = current.data
                    val match = data.matchData
                    val refereeCard = MatchRefereeView.identityCard(
                        refereeBound = match.refereeBound,
                        refereeUserId = match.refereeUserId,
                        refereeName = match.refereeName,
                        refereeAvatar = match.refereeAvatar,
                        refereeJoinedAt = match.refereeJoinedAt,
                        refereeDurationSeconds = match.refereeDurationSeconds,
                        completedByUserId = match.completedByUserId,
                        completionSource = match.completionSource,
                        status = match.status,
                    )
                    val canReplay = MatchReplayEntry.canOpenMatchReplay(
                        status = match.status,
                        viewerRole = match.viewerRole,
                        source = resolvedModel.source,
                        perspectiveUserId = resolvedModel.perspectiveUserId,
                        currentUserId = identity?.userId ?: 0L,
                    )
                    val showH2H = match.status == 2 && match.viewerRole != "referee"
                    val rematch = MatchDetailRules.rematchTarget(data)
                    val gearEnabled = if (resolvedModel.skipAutoStart) {
                        resolvedModel.preloadedGearModel != null
                    } else {
                        MatchDetailRules.shouldShowMatchGear(data, isSpectate = resolvedModel.isSpectate)
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (resolvedModel.isSpectate) {
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(palette.info)
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Visibility,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "观战模式",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                )
                            }
                        }

                        MatchDetailPlayersCard(data = data)

                        if (refereeCard.hasReferee) {
                            MatchDetailRefereeCard(
                                card = refereeCard,
                                matchStatus = match.status,
                            )
                        }

                        if (canReplay || showH2H || rematch != null) {
                            MatchDetailEntrySection(
                                canReplay = canReplay,
                                showH2H = showH2H,
                                rematch = rematch,
                                onOpenReplay = {
                                    navigator.open(AppRoute.MatchReplay(matchId = resolvedModel.matchId))
                                },
                                onOpenH2H = {
                                    val player1Id = data.player1UserId
                                    val player2Id = data.player2UserId
                                    if (player1Id <= 0L || player2Id <= 0L) {
                                        toast.show("暂无可用的交锋记录")
                                    } else {
                                        navigator.open(
                                            AppRoute.H2hRecord(
                                                opponentId = player2Id,
                                                targetUserId = player1Id,
                                                targetName = data.player1Info.name,
                                                targetAvatar = data.player1Info.avatar,
                                                opponentName = data.player2Info.name,
                                            ),
                                        )
                                    }
                                },
                                onOpenRematch = { target ->
                                    navigator.open(AppRoute.ChallengeCompose(target = target))
                                },
                            )
                        }

                        MatchGearCardView(
                            session = session,
                            matchId = resolvedModel.matchId,
                            enabled = gearEnabled,
                            gearStore = gearStore,
                            navigator = navigator,
                            toast = toast,
                            model = resolvedModel.preloadedGearModel,
                        )

                        if (MatchVitalityChaseCardRules.shouldShow(
                                viewerRole = match.viewerRole,
                                vitalityChange = match.vitalityChange,
                                vitalityReason = match.vitalityReason,
                                chasePoints = match.chasePoints,
                            )
                        ) {
                            MatchVitalityChaseCard(
                                vitalityChange = match.vitalityChange,
                                vitalityReason = match.vitalityReason,
                                chasePoints = match.chasePoints,
                                isSpectating = resolvedModel.isSpectate || identity == null,
                                contentPadding = 14.dp,
                                showsBorder = true,
                                onUploadVoucher = { isVoucherSheetPresented = true },
                                onOpenVitalityRules = { navigator.open(AppRoute.VitalityChaseRules) },
                            )
                        }

                        val scoreBreakdown = data.scoreBreakdown
                        if (match.gameType == 2 && scoreBreakdown != null) {
                            ChasingScoreCard(view = scoreBreakdown, showEvents = true)
                        } else {
                            MatchDetailRoundHistoryCard(data = data)
                        }
                    }
                }
            }
        }

        if (showLoginHint) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.card)
                    .navigationBarsPadding(),
            ) {
                HorizontalDivider(thickness = 1.dp, color = palette.border)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "用追分记录你的比赛",
                        fontSize = 13.sp,
                        color = palette.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    AppPillButton(
                        text = "登录",
                        onClick = { navigator.openLogin() },
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.navigationBarsPadding())
        }
    }

    if (isVoucherSheetPresented) {
        VoucherUploadSheet(
            session = session,
            matchId = resolvedModel.matchId,
            toast = toast,
            uploader = qiniuUploader,
            onSubmitted = { scope.launch { resolvedModel.load() } },
            onDismiss = { isVoucherSheetPresented = false },
        )
    }
}

@Composable
private fun MatchDetailPlayersCard(
    data: MatchDetailViewData,
) {
    val palette = LocalAppPalette.current
    val match = data.matchData
    val chasing = match.gameType == 2
    val tnumStyle = TextStyle(fontFeatureSettings = "tnum")

    DetailCardBox {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                PlayerColumn(
                    info = data.player1Info,
                    userId = data.player1UserId,
                    fallback = "选手1",
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "VS",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textMuted,
                    modifier = Modifier.padding(top = 36.dp, start = 8.dp, end = 8.dp),
                )
                PlayerColumn(
                    info = data.player2Info,
                    userId = data.player2UserId,
                    fallback = "选手2",
                    modifier = Modifier.weight(1f),
                )
            }

            Text(
                text = "${match.player1Score.toString()} : ${match.player2Score.toString()}",
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                style = tnumStyle,
            )

            Text(
                text = matchInfoText(match),
                fontSize = 12.sp,
                color = palette.textSecondary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!chasing) {
                    StatItem(
                        label = "总局数",
                        value = match.totalRounds.toString(),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (!chasing && match.status != 2) {
                    StatItem(
                        label = "当前局",
                        value = match.currentRound.toString(),
                        modifier = Modifier.weight(1f),
                    )
                }
                StatItem(
                    label = "状态",
                    value = statusText(match.status),
                    tint = if (match.status == 2 || match.status == 3) palette.textMuted else palette.success,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun PlayerColumn(
    info: MatchDetailSide,
    userId: Long,
    fallback: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MemberAvatarView(
            avatar = info.avatar,
            userId = userId,
            vipLevel = info.vipLevel,
            rankLevel = info.rankLevel,
            size = 50.dp,
            reserveFrame = true,
        )
        Text(
            text = info.name.ifEmpty { fallback },
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StatItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    tint: Color? = null,
) {
    val palette = LocalAppPalette.current
    val tnumStyle = TextStyle(fontFeatureSettings = "tnum")
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(palette.subtle)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            color = palette.textMuted,
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = tint ?: palette.textPrimary,
            style = tnumStyle,
        )
    }
}

@Composable
private fun MatchDetailRefereeCard(
    card: RefereeIdentityCard,
    matchStatus: Int,
) {
    val palette = LocalAppPalette.current
    DetailCardBox {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            AvatarView(
                avatar = card.refereeAvatar,
                userId = card.refereeUserId,
                size = 48.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = card.neutralLabel,
                    fontSize = 11.sp,
                    color = palette.textMuted,
                )
                Text(
                    text = card.refereeName,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
                if (card.refereeJoinedAtText.isNotEmpty()) {
                    Text(
                        text = "加入时间 ${card.refereeJoinedAtText}",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                }
                if (card.refereeDurationText.isNotEmpty()) {
                    Text(
                        text = "执裁时长 ${card.refereeDurationText}",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                }
                if (card.hasReliableAttribution) {
                    Text(
                        text = card.completionLabel,
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                } else if (matchStatus == 2) {
                    Text(
                        text = "本场曾绑定裁判",
                        fontSize = 12.sp,
                        color = palette.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun MatchDetailEntrySection(
    canReplay: Boolean,
    showH2H: Boolean,
    rematch: ChallengeComposeTarget?,
    onOpenReplay: () -> Unit,
    onOpenH2H: () -> Unit,
    onOpenRematch: (ChallengeComposeTarget) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (canReplay) {
            AppSecondaryButton(
                text = "单场复盘",
                onClick = onOpenReplay,
            )
        }
        if (showH2H) {
            AppSecondaryButton(
                text = "查看交锋记录",
                onClick = onOpenH2H,
            )
        }
        if (rematch != null) {
            AppPrimaryButton(
                text = "再约一场",
                onClick = { onOpenRematch(rematch) },
            )
        }
    }
}

@Composable
private fun MatchDetailRoundHistoryCard(
    data: MatchDetailViewData,
) {
    val palette = LocalAppPalette.current
    DetailCardBox {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "局记录",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            if (data.roundRecords.isEmpty()) {
                Text(
                    text = "暂无已完成的局",
                    fontSize = 13.sp,
                    color = palette.textMuted,
                )
            } else {
                data.roundRecords.forEach { round ->
                    RoundRecordRow(round = round, data = data)
                }
            }
        }
    }
}

@Composable
private fun RoundRecordRow(
    round: MatchRoundRecordView,
    data: MatchDetailViewData,
) {
    val palette = LocalAppPalette.current
    val tnumStyle = TextStyle(fontFeatureSettings = "tnum")
    val tone = when {
        data.roundRecordsNeutral -> palette.textPrimary
        round.winner == 1 -> palette.brandStrong
        else -> palette.textSecondary
    }
    val resultText = if (!data.roundRecordsNeutral) {
        round.resultText
    } else {
        val isRight = round.winner == 2
        val info = if (isRight) data.player2Info else data.player1Info
        val fallback = if (isRight) "选手2" else "选手1"
        "${info.name.ifEmpty { fallback }} 胜"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(palette.subtle)
            .padding(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = "第 ${round.roundNumber.toString()} 局",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            if (round.winTypeLabel.isNotEmpty()) {
                Text(
                    text = round.winTypeLabel,
                    fontSize = 11.sp,
                    color = palette.brandStrong,
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = "${round.player1Score.toString()} - ${round.player2Score.toString()}",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                style = tnumStyle,
            )
            Text(
                text = resultText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = tone,
            )
        }
    }
}

@Composable
private fun DetailCardBox(
    content: @Composable () -> Unit,
) {
    val palette = LocalAppPalette.current
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .padding(14.dp),
    ) {
        content()
    }
}

private fun matchInfoText(match: MatchDetailMatch): String {
    val name = LiveMatchText.gameTitle(match.gameType)
    val duration = LiveMatchText.duration(match.durationSeconds)
    return if (duration.isEmpty()) name else "$name · 用时 $duration"
}

private fun statusText(status: Int): String = when (status) {
    2 -> "已结束"
    3 -> "已取消"
    else -> "进行中"
}
