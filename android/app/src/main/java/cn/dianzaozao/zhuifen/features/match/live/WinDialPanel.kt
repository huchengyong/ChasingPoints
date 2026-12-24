package cn.dianzaozao.zhuifen.features.match.live

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.features.match.rules.ScoringActionOption
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlin.math.asin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val RING_SIZE = 216.dp
private val HUB_SIZE = 117.dp

/** 中心球与半环之间的缝。 */
private val HUB_GAP = 5.dp
private val FOUL_SIZE = 66.dp

/** 圆环与犯规按钮互不重叠所需的宽度；更窄的屏幕整体缩小。 */
private val DIAL_WIDTH = 327.dp

/** 9 号球的黄、左半环浅金、右半环深金；亮暗主题同色，文字固定用 `AppTheme.onPrimary`。 */
internal fun winPaint(type: String): Color = when (type) {
    "small_gold", "continue_clear" -> Color(0xFFF8E6A8)
    "big_gold", "break_clear" -> AppTheme.primary
    else -> Color(0xFFF2C230)
}

private val EIGHT_BALL = Color(0xFF1C1710)

/** 深色卡片上给黑球描一圈细边，否则看不出边界。 */
private fun eightBallEdge(palette: AppPalette): Color = if (palette.isDark) Color(0xFF6E5F38) else Color.Transparent

/**
 * 九球追分、中式八球与美式九球共用的记分区，点一下记一次。选手视角中心是普胜（中八是 8 号球，其余是 9 号球），
 * 左右半环是两种特殊胜法，都记到对手；九球追分右下角的犯规记到我方。裁判视角两位选手并排，各自一列。
 * 对应小程序 `playing.vue` 的 `data-nine-panel` 与 iOS `WinDialPanel`。
 */
@Composable
internal fun WinDialPanel(
    uiState: LiveMatchUiState,
    model: LiveMatchModel,
    scope: CoroutineScope,
) {
    val palette = LocalAppPalette.current
    val hapticView = LocalView.current
    val shape = RoundedCornerShape(14.dp)

    // 提交中的点按不会记分，也不震动。
    fun record(action: suspend () -> Unit) {
        if (model.isSyncing) return
        hapticView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        scope.launch { action() }
    }
    fun recordWin(option: ScoringActionOption, winner: Int) = record { model.tapWin(option, actor = winner) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.border, shape)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (uiState.isReferee) {
            RefereeColumns(
                uiState = uiState,
                palette = palette,
                onWin = ::recordWin,
                onFoul = { actor -> record { model.foul(actor = actor) } },
            )
        } else {
            PlayerDial(
                uiState = uiState,
                palette = palette,
                onWin = { option -> recordWin(option, winner = 2) },
                onFoul = { record { model.foul(actor = 2) } },
            )
        }
        if (uiState.viewerUi.showUndoButton) {
            // 还没有记分时占住位置，记分后卡片高度不变。
            Box(modifier = Modifier.heightIn(min = 44.dp)) {
                if (uiState.hasRecordedWin) {
                    DialUndoButton(
                        title = if (uiState.isPoolLayout) "撤销上一局" else "撤销上一次",
                        palette = palette,
                        onClick = { scope.launch { model.undo() } },
                    )
                }
            }
        }
    }
}

private fun LiveMatchUiState.isEightBall(option: ScoringActionOption): Boolean = gameType == 3 && option.type == "normal"

/** 等待滑动确认最后一局时，只保留刚点的那一个，其余变淡。 */
private fun Modifier.winState(uiState: LiveMatchUiState, option: ScoringActionOption, actor: Int): Modifier {
    val pending = uiState.lastFrameWin
    val isChosen = pending != null && pending.option == option && pending.actor == actor
    return alpha(if (pending == null || isChosen) 1f else 0.3f).semantics {
        contentDescription = option.accessibilityLabel
        if (isChosen) selected = true
    }
}

// MARK: - 选手视角

@Composable
private fun PlayerDial(
    uiState: LiveMatchUiState,
    palette: AppPalette,
    onWin: (ScoringActionOption) -> Unit,
    onFoul: () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val scale = (maxWidth / DIAL_WIDTH).coerceAtMost(1f)
        // 圆环和按钮大小固定，文字不跟随系统字号，避免溢出或互相压住。
        CompositionLocalProvider(LocalDensity provides Density(density.density * scale, fontScale = 1f)) {
            Text(text = "记到对手", fontSize = 13.sp, color = palette.textSecondary)
            Box(modifier = Modifier.align(Alignment.TopCenter).size(RING_SIZE)) {
                // 依次是普胜、左半环、右半环。
                uiState.winDialOptions.forEachIndexed { index, option ->
                    val onClick = { onWin(option) }
                    val state = Modifier.winState(uiState, option, actor = 2)
                    when (index) {
                        0 -> HubButton(
                            option = option,
                            eightBallEdge = if (uiState.isEightBall(option)) eightBallEdge(palette) else null,
                            onClick = onClick,
                            modifier = Modifier.align(Alignment.Center).then(state),
                        )
                        1 -> HalfButton(option, isLeft = true, onClick, Modifier.align(AbsoluteAlignment.CenterLeft).then(state))
                        else -> HalfButton(option, isLeft = false, onClick, Modifier.align(AbsoluteAlignment.CenterRight).then(state))
                    }
                }
            }
            if (uiState.gameType == 2) {
                Text(
                    text = "对手犯规\n我方 +1",
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.danger,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(FOUL_SIZE)
                        .clip(CircleShape)
                        .background(AppTheme.danger.copy(alpha = 0.10f))
                        .border(1.dp, palette.danger.copy(alpha = 0.35f), CircleShape)
                        .clickable(role = Role.Button, onClick = onFoul)
                        .semantics { contentDescription = "对手犯规，我方加 1 分" }
                        .wrapContentHeight(),
                )
            }
        }
    }
}

/** 8 号球是黑色球身中间一块白底，9 号球是白色球面加黄色环带；[eightBallEdge] 为空时画 9 号球。 */
@Composable
private fun HubButton(
    option: ScoringActionOption,
    eightBallEdge: Color?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val white = Color(0xFFFFFDF6)
    Box(
        modifier = modifier
            .size(HUB_SIZE)
            .clip(CircleShape)
            .background(if (eightBallEdge == null) white else EIGHT_BALL)
            .border(1.dp, eightBallEdge ?: Color(0xFFE0C878), CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        WinLabel(
            option = option,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            modifier = if (eightBallEdge == null) {
                Modifier.fillMaxWidth().height(71.dp).background(winPaint(option.type)).wrapContentHeight()
            } else {
                Modifier.size(76.dp).background(white, CircleShape).wrapContentHeight()
            },
        )
    }
}

@Composable
private fun HalfButton(
    option: ScoringActionOption,
    isLeft: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = HalfRingShape(isLeft)
    Box(
        modifier = modifier
            .size(width = RING_SIZE / 2, height = RING_SIZE)
            .background(winPaint(option.type), shape)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = if (isLeft) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight,
    ) {
        // 文字落在半环最宽处的正中。
        WinLabel(
            option = option,
            fontSize = 16.sp,
            lineHeight = 20.sp,
            modifier = Modifier.width((RING_SIZE - HUB_SIZE) / 2 - HUB_GAP),
        )
    }
}

@Composable
private fun WinLabel(option: ScoringActionOption, fontSize: TextUnit, lineHeight: TextUnit, modifier: Modifier) {
    Text(
        text = option.lines,
        fontSize = fontSize,
        lineHeight = lineHeight,
        fontWeight = FontWeight.Bold,
        color = AppTheme.onPrimary,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

/** 名称和分值各占一行；没有分值时只有名称。 */
private val ScoringActionOption.lines: String get() = if (desc.isEmpty()) title else "$title\n$desc"

/** 一侧的半环，圆心在靠内竖边的中点；与另一侧之间留 4dp 的直缝。 */
private class HalfRingShape(private val isLeft: Boolean) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val center = Offset(if (isLeft) size.width else 0f, size.height / 2)
        val outer = size.height / 2
        val inner = with(density) { (HUB_SIZE / 2 + HUB_GAP).toPx() }
        val halfGap = with(density) { 2.dp.toPx() }
        // 内外两段弧的端点都离中线 2dp。
        val outerTrim = Math.toDegrees(asin(halfGap / outer).toDouble()).toFloat()
        val innerTrim = Math.toDegrees(asin(halfGap / inner).toDouble()).toFloat()
        val start = if (isLeft) 90f else -90f
        return Outline.Generic(
            Path().apply {
                arcTo(Rect(center, outer), start + outerTrim, 180f - outerTrim * 2, forceMoveTo = true)
                arcTo(Rect(center, inner), start + 180f - innerTrim, innerTrim * 2 - 180f, forceMoveTo = false)
                close()
            },
        )
    }
}

// MARK: - 裁判视角

@Composable
private fun RefereeColumns(
    uiState: LiveMatchUiState,
    palette: AppPalette,
    onWin: (ScoringActionOption, Int) -> Unit,
    onFoul: (Int) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        uiState.refereeWinGroups.forEach { group ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = group.label,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                )
                val normal = group.options.first()
                val isEightBall = uiState.isEightBall(normal)
                RefereeTile(
                    text = "${normal.title} ${normal.desc}".trimEnd(),
                    ink = if (isEightBall) Color(0xFFFFF7E1) else AppTheme.onPrimary,
                    fill = if (isEightBall) EIGHT_BALL else winPaint(normal.type),
                    border = if (isEightBall) eightBallEdge(palette) else Color.Transparent,
                    onClick = { onWin(normal, group.actor) },
                    modifier = Modifier.winState(uiState, normal, group.actor),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.options.drop(1).forEach { option ->
                        RefereeTile(
                            text = option.lines,
                            ink = AppTheme.onPrimary,
                            fill = winPaint(option.type),
                            onClick = { onWin(option, group.actor) },
                            modifier = Modifier.weight(1f).winState(uiState, option, group.actor),
                        )
                    }
                }
                if (uiState.gameType == 2) {
                    RefereeTile(
                        text = "犯规 · 对方 +1",
                        ink = palette.danger,
                        fill = AppTheme.danger.copy(alpha = 0.10f),
                        border = palette.danger.copy(alpha = 0.35f),
                        onClick = { onFoul(group.actor) },
                        modifier = Modifier.semantics {
                            contentDescription = "${group.label}犯规，${group.foulScoringLabel}加 1 分"
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RefereeTile(
    text: String,
    ink: Color,
    fill: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    border: Color = Color.Transparent,
) {
    val shape = RoundedCornerShape(12.dp)
    Text(
        text = text,
        fontSize = 15.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Bold,
        color = ink,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(shape)
            .background(fill)
            .border(1.dp, border, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .wrapContentHeight(),
    )
}
