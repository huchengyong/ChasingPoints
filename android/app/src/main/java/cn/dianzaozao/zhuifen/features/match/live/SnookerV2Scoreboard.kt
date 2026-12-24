package cn.dianzaozao.zhuifen.features.match.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.features.match.rules.SnookerDial
import cn.dianzaozao.zhuifen.features.match.rules.SnookerV2State
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.MemberAvatarView
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlin.math.abs

private val SYNCED_DOT = Color(0xFF18B05B)

private val BREAK_BALL_SIZE = 18.dp
private val BREAK_ROW_SPACING = 3.dp

/** 去掉字体自带的上下留白，数字才能落在圆心。 */
private val BREAK_COUNT_STYLE = TextStyle(
    fontWeight = FontWeight.Bold,
    fontFeatureSettings = "tnum",
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

/** 顶部居中的局分或赛制。 */
private val TOP_TITLE_STYLE = TextStyle(
    fontSize = 13.sp,
    fontWeight = FontWeight.SemiBold,
    fontFeatureSettings = "tnum",
)

/** 斜体窄体大比分，对应设计稿 `font: 900 64px 'Helvetica Neue'; skew(-10deg) scaleX(.82)`。Android 的 skewX 负值才是向右斜。 */
private val SCORE_STYLE = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Black,
    fontSize = 64.sp,
    lineHeight = 64.sp,
    fontFeatureSettings = "tnum",
    textGeometricTransform = TextGeometricTransform(scaleX = 0.82f, skewX = -0.18f),
)

/**
 * 斯诺克 V2 选手视角记分牌：顶部局数 / 局分 / 同步状态，头像和昵称在上，本局大比分居中；
 * 当前击球方用金色短条标出，本杆进的球画在其下方，底部是台面剩余分数与剩余红球。
 * 九球追分共用同一张记分牌：左上角是分差，大比分是整场总分，下方是最近一次得分。
 * 中式八球与美式九球也用它：左上角是第几局，中间是赛制，大比分是赢下的局数，下方是上一局的胜法。
 * 对应小程序 `playing.vue` 的 `snooker-board` 与 iOS `SnookerV2Scoreboard`。
 */
@Composable
internal fun SnookerV2Scoreboard(
    uiState: LiveMatchUiState,
    onWithdrawFinish: () -> Unit,
    onEditFormat: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val strikerSide = uiState.snookerV2StrikerSide
    val isSnooker = uiState.isSnookerV2Layout

    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
            BoardTopRow(uiState = uiState, palette = palette, onEditFormat = onEditFormat)

            Spacer(modifier = Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                PlayerName(
                    name = uiState.myInfo.nickname.ifEmpty { "我" },
                    info = uiState.myInfo,
                    tag = uiState.viewerUi.leftIdentity,
                    mine = !uiState.isReferee && !uiState.isSpectator,
                    active = !isSnooker || strikerSide == 0,
                    palette = palette,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(28.dp))
                PlayerName(
                    name = uiState.opponentInfo.nickname.ifEmpty { "对手" },
                    info = uiState.opponentInfo,
                    tag = uiState.viewerUi.rightIdentity,
                    mine = false,
                    active = !isSnooker || strikerSide == 1,
                    palette = palette,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BigScore(
                    score = if (isSnooker) uiState.currentFrameMyScore else uiState.myScore,
                    label = uiState.viewerUi.leftIdentity + if (isSnooker) " 本局" else "",
                    unit = if (uiState.isPoolLayout) "局" else "分",
                    active = !isSnooker || strikerSide == 0,
                    palette = palette,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = ":",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.textMuted,
                    modifier = Modifier
                        .width(28.dp)
                        .padding(bottom = 6.dp)
                        .clearAndSetSemantics {},
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                BigScore(
                    score = if (isSnooker) uiState.currentFrameOpponentScore else uiState.opponentScore,
                    label = uiState.viewerUi.rightIdentity + if (isSnooker) " 本局" else "",
                    unit = if (uiState.isPoolLayout) "局" else "分",
                    active = !isSnooker || strikerSide == 1,
                    palette = palette,
                    modifier = Modifier.weight(1f),
                )
            }

            if (isSnooker) {
                SnookerDetail(uiState = uiState, palette = palette)
            } else {
                LastScoreRow(uiState = uiState, palette = palette)
            }

            if (uiState.refereeBound) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MemberAvatarView(
                        avatar = uiState.refereeAvatar,
                        userId = uiState.refereeUserId,
                        size = 20.dp,
                        showBadge = false,
                    )
                    Text(
                        text = "本场裁判：${uiState.refereeName.ifEmpty { "裁判" }}",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (uiState.showFinishConfirmPanel) {
                Spacer(modifier = Modifier.height(10.dp))
                FinishConfirmBanner(uiState = uiState, onWithdrawFinish = onWithdrawFinish)
            }
        }
    }
}

@Composable
private fun ColumnScope.SnookerDetail(uiState: LiveMatchUiState, palette: AppPalette) {
    val v2 = uiState.snookerV2State
    val strikerSide = uiState.snookerV2StrikerSide
    Spacer(modifier = Modifier.height(10.dp))
    Row(modifier = Modifier.fillMaxWidth().height(3.dp)) {
        StrikerBar(visible = strikerSide == 0, modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.width(28.dp))
        StrikerBar(visible = strikerSide == 1, modifier = Modifier.weight(1f))
    }

    Spacer(modifier = Modifier.height(8.dp))
    // 固定留出两行高度，进球和清彩时下面的拨盘不跳动。
    Row(modifier = Modifier.fillMaxWidth().height(BREAK_BALL_SIZE * 2 + BREAK_ROW_SPACING)) {
        BreakBalls(state = v2, visible = strikerSide == 0, modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.width(28.dp))
        BreakBalls(state = v2, visible = strikerSide == 1, modifier = Modifier.weight(1f))
    }

    HorizontalDivider(
        thickness = 1.dp,
        color = palette.border,
        modifier = Modifier.padding(vertical = 14.dp),
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (uiState.currentFrameStarted) {
            Row(
                modifier = Modifier.semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BoardStat(label = "剩余分数", value = uiState.snookerRemainingPoints, palette = palette)
                if (uiState.isSnookerOverScored) {
                    Text(
                        text = "已超分",
                        fontSize = 11.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.danger,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(palette.danger.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        BoardStat(label = "剩余红球", value = v2.redsRemaining, palette = palette)
    }
}

/** 最近一次得分或上一局胜法放在得分方比分下方；固定留出一行高度，记分后下面的按钮不跳动。 */
@Composable
private fun LastScoreRow(uiState: LiveMatchUiState, palette: AppPalette) {
    val last = uiState.boardLastScore
    Box(
        modifier = Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .heightIn(min = 24.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        contentAlignment = Alignment.Center,
    ) {
        if (last != null && last.side == -1) {
            Text(
                text = last.text,
                fontSize = 13.sp,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else if (last != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                listOf(uiState.viewerUi.leftIdentity, uiState.viewerUi.rightIdentity).forEachIndexed { side, identity ->
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (last.side == side) {
                            Text(
                                text = last.text,
                                fontSize = 13.sp,
                                lineHeight = 24.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (last.isFoul) palette.danger else AppTheme.onPrimary,
                                softWrap = false,
                                // 大字号下允许略宽于本侧，保证 +N 不被截掉。
                                modifier = Modifier
                                    .wrapContentWidth(unbounded = true)
                                    .clip(CircleShape)
                                    .background(if (last.isFoul) palette.danger.copy(alpha = 0.14f) else winPaint("normal"))
                                    .padding(horizontal = 10.dp)
                                    .semantics { contentDescription = "$identity ${last.text}" },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardTopRow(uiState: LiveMatchUiState, palette: AppPalette, onEditFormat: () -> Unit) {
    val isSnooker = uiState.isSnookerV2Layout
    // 左右两栏等宽，局分或赛制始终居中。
    Layout(
        content = {
            if (isSnooker || uiState.isPoolLayout) {
                Text(
                    text = uiState.currentRoundText,
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                )
            } else {
                BoardStat(label = "分差", value = abs(uiState.myScore - uiState.opponentScore), palette = palette)
            }
            when {
                isSnooker -> Text(
                    text = "局分 ${uiState.myScore} : ${uiState.opponentScore}",
                    style = TOP_TITLE_STYLE,
                    color = palette.textPrimary,
                    maxLines = 1,
                )
                uiState.isPoolFormatVisible -> FormatTitle(uiState = uiState, palette = palette, onEdit = onEditFormat)
                // 中间没有内容，留空占住布局里的位置。
                else -> Spacer(modifier = Modifier)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                uiState.isSyncing -> AppTheme.warning
                                uiState.isConnected -> SYNCED_DOT
                                else -> palette.danger
                            },
                        ),
                )
                Text(
                    text = when {
                        uiState.isSyncing -> "同步中"
                        uiState.isConnected -> "已同步"
                        else -> "未连接"
                    },
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0)
        val center = measurables[1].measure(loose)
        val side = ((constraints.maxWidth - center.width) / 2).coerceAtLeast(0)
        val left = measurables[0].measure(loose.copy(maxWidth = side))
        val right = measurables[2].measure(loose.copy(maxWidth = side))
        // 赛制胶囊比一行文字高，不计入行高，与只读时的卡片等高。
        val height = maxOf(left.height, right.height)
        layout(constraints.maxWidth, height) {
            left.placeRelative(0, (height - left.height) / 2)
            center.placeRelative((constraints.maxWidth - center.width) / 2, (height - center.height) / 2)
            right.placeRelative(constraints.maxWidth - right.width, (height - right.height) / 2)
        }
    }
}

/** 中式八球与美式九球的赛制：首局开始前由发起方点按修改，之后只读。 */
@Composable
private fun FormatTitle(uiState: LiveMatchUiState, palette: AppPalette, onEdit: () -> Unit) {
    val label = uiState.matchFormatLabel
    if (!uiState.canChangeMatchFormat) {
        Text(text = label, style = TOP_TITLE_STYLE, color = palette.textPrimary, maxLines = 1)
        return
    }
    Row(
        modifier = Modifier
            .heightIn(min = 26.dp)
            .clip(CircleShape)
            .background(palette.subtle)
            .border(1.dp, palette.border, CircleShape)
            .clickable(role = Role.Button, onClick = onEdit)
            .semantics { contentDescription = "对局赛制：$label，修改" }
            .padding(start = 12.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(text = label, style = TOP_TITLE_STYLE, color = palette.textPrimary, maxLines = 1)
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = palette.textSecondary,
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun PlayerName(
    name: String,
    info: LiveMatchPlayerInfo,
    tag: String,
    mine: Boolean,
    active: Boolean,
    palette: AppPalette,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MemberAvatarView(
            avatar = info.avatar,
            userId = info.userId,
            vipLevel = info.vipLevel,
            rankLevel = info.rankLevel,
            size = 48.dp,
            fitFrame = true,
            badgeBelow = true,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = name,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (active) palette.textPrimary else palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                text = tag,
                fontSize = 11.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (mine) palette.brandStrong else palette.textSecondary,
                maxLines = 1,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (mine) AppTheme.primary.copy(alpha = 0.18f) else palette.subtle)
                    .padding(horizontal = 7.dp),
            )
        }
    }
}

@Composable
private fun BigScore(
    score: Int,
    label: String,
    unit: String,
    active: Boolean,
    palette: AppPalette,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.clearAndSetSemantics { contentDescription = "$label $score $unit" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = score.toString(),
            style = SCORE_STYLE,
            color = if (active) palette.textPrimary else palette.textSecondary,
            maxLines = 1,
            softWrap = false,
            // Android 以基线为轴倾斜，字形整体偏右，左移 4dp 回到居中位置。
            modifier = Modifier.padding(end = 3.dp).offset(x = (-4).dp),
        )
    }
}

@Composable
private fun StrikerBar(visible: Boolean, modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (visible) {
            Box(
                modifier = Modifier
                    .width(22.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(AppTheme.primary),
            )
        }
    }
}

/** 单杆：每种球一颗，中间写入袋数。 */
@Composable
private fun BreakBalls(state: SnookerV2State, visible: Boolean, modifier: Modifier = Modifier) {
    val rows = if (visible) SnookerDial.breakRows(state.breakBalls) else emptyList()
    Column(
        modifier = modifier.clearAndSetSemantics {
            if (rows.isNotEmpty()) contentDescription = "单杆 ${state.currentBreak} 分"
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(BREAK_ROW_SPACING),
    ) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                row.forEach { ball ->
                    Box(
                        modifier = Modifier
                            .size(BREAK_BALL_SIZE)
                            .clip(CircleShape)
                            .background(Color(0xFF000000L or ball.paint))
                            .border(0.5.dp, Color.White.copy(alpha = 0.24f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = ball.count.toString(),
                            style = BREAK_COUNT_STYLE,
                            // 圆点大小固定，数字不跟随系统字号，避免被裁掉。
                            fontSize = with(LocalDensity.current) { 11.dp.toSp() },
                            color = Color(0xFF000000L or ball.ink),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardStat(label: String, value: Int, palette: AppPalette) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text = label, fontSize = 13.sp, color = palette.textSecondary)
        Text(
            text = value.toString(),
            style = TextStyle(
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = palette.textPrimary,
        )
    }
}
