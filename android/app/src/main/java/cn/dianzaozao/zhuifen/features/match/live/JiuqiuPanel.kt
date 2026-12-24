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

/** 9 号球的黄、小金浅金、大金深金；亮暗主题同色，文字固定用 `AppTheme.onPrimary`。 */
internal fun jiuqiuPaint(type: String): Color = when (type) {
    "small_gold" -> Color(0xFFF8E6A8)
    "big_gold" -> AppTheme.primary
    else -> Color(0xFFF2C230)
}

/**
 * 九球追分记分区，点一下记一次。选手视角中心是 9 号球（普胜），左右半环是小金和大金，都记到对手；
 * 右下角的犯规记到我方。裁判视角两位选手并排，各自一列。
 * 对应小程序 `playing.vue` 的 `data-nine-panel` 与 iOS `JiuqiuPanel`。
 */
@Composable
internal fun JiuqiuPanel(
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
    fun recordWin(option: ScoringActionOption, winner: Int) = record {
        model.addRoundWin(winType = option.type, score = option.score, winnerActor = winner)
    }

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
                groups = uiState.refereeJiuqiuGroups,
                palette = palette,
                onWin = ::recordWin,
                onFoul = { actor -> record { model.foul(actor = actor) } },
            )
        } else {
            PlayerDial(
                options = uiState.jiuqiuWinOptions,
                palette = palette,
                onWin = { option -> recordWin(option, winner = 2) },
                onFoul = { record { model.foul(actor = 2) } },
            )
        }
        if (uiState.viewerUi.showUndoButton) {
            // 还没有记分时占住位置，记分后卡片高度不变。
            Box(modifier = Modifier.heightIn(min = 44.dp)) {
                if (uiState.hasJiuqiuScore) {
                    DialUndoButton(
                        title = "撤销上一次",
                        palette = palette,
                        onClick = { scope.launch { model.undo() } },
                    )
                }
            }
        }
    }
}

// MARK: - 选手视角

@Composable
private fun PlayerDial(
    options: List<ScoringActionOption>,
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
                options.forEach { option ->
                    val onClick = { onWin(option) }
                    when (option.type) {
                        "normal" -> HubButton(option, onClick, Modifier.align(Alignment.Center))
                        "small_gold" -> HalfButton(option, isLeft = true, onClick, Modifier.align(AbsoluteAlignment.CenterLeft))
                        else -> HalfButton(option, isLeft = false, onClick, Modifier.align(AbsoluteAlignment.CenterRight))
                    }
                }
            }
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

/** 白色球面加黄色环带的 9 号球。 */
@Composable
private fun HubButton(option: ScoringActionOption, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(HUB_SIZE)
            .clip(CircleShape)
            .background(Color(0xFFFFFDF6))
            .border(1.dp, Color(0xFFE0C878), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = option.accessibilityLabel },
        contentAlignment = Alignment.Center,
    ) {
        WinLabel(
            option = option,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            modifier = Modifier
                .fillMaxWidth()
                .height(71.dp)
                .background(jiuqiuPaint(option.type))
                .wrapContentHeight(),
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
            .background(jiuqiuPaint(option.type), shape)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = option.accessibilityLabel },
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
        text = "${option.title}\n${option.desc}",
        fontSize = fontSize,
        lineHeight = lineHeight,
        fontWeight = FontWeight.Bold,
        color = AppTheme.onPrimary,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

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
    groups: List<LiveMatchJiuqiuGroup>,
    palette: AppPalette,
    onWin: (ScoringActionOption, Int) -> Unit,
    onFoul: (Int) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        groups.forEach { group ->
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
                RefereeTile(
                    text = "${normal.title} ${normal.desc}",
                    label = normal.accessibilityLabel,
                    ink = AppTheme.onPrimary,
                    fill = jiuqiuPaint(normal.type),
                    onClick = { onWin(normal, group.actor) },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.options.drop(1).forEach { option ->
                        RefereeTile(
                            text = "${option.title}\n${option.desc}",
                            label = option.accessibilityLabel,
                            ink = AppTheme.onPrimary,
                            fill = jiuqiuPaint(option.type),
                            onClick = { onWin(option, group.actor) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                RefereeTile(
                    text = "犯规 · 对方 +1",
                    label = "${group.label}犯规，${group.foulScoringLabel}加 1 分",
                    ink = palette.danger,
                    fill = AppTheme.danger.copy(alpha = 0.10f),
                    border = palette.danger.copy(alpha = 0.35f),
                    onClick = { onFoul(group.actor) },
                )
            }
        }
    }
}

@Composable
private fun RefereeTile(
    text: String,
    label: String,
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
            .semantics { contentDescription = label }
            .wrapContentHeight(),
    )
}
