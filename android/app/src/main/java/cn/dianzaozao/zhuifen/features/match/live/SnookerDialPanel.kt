package cn.dianzaozao.zhuifen.features.match.live

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import cn.dianzaozao.zhuifen.features.match.rules.SnookerDial
import cn.dianzaozao.zhuifen.features.match.rules.SnookerV2
import cn.dianzaozao.zhuifen.features.match.rules.SnookerV2State
import cn.dianzaozao.zhuifen.features.settings.SettingsSwitch
import cn.dianzaozao.zhuifen.ui.theme.AppPalette
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private fun dialColor(rgb: Long, alpha: Float = 1f): Color = Color(0xFF000000L or rgb).copy(alpha = alpha)

/** 记分轻震；提交中的点按不会记分，也不震动。 */
internal fun View.vibrateForScore(model: LiveMatchModel) {
    if (!model.isSyncing) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
}

/**
 * 斯诺克 V2 彩球拨盘：中心按钮跟随目标球，轻点记分；选手按住红球滑选彩球，
 * 裁判在红球后直接看到展开的彩边。对应小程序 `playing.vue` 的 `data-snooker-dial`
 * 与 iOS `SnookerDialPanel`。
 */
@Composable
internal fun SnookerDialPanel(
    uiState: LiveMatchUiState,
    model: LiveMatchModel,
    scope: CoroutineScope,
) {
    val palette = LocalAppPalette.current
    val hapticView = LocalView.current
    val view = uiState.snookerDialView
    val glow = view.glow?.let { rgb ->
        if (rgb == SnookerDial.BLACK) {
            palette.textPrimary.copy(alpha = if (palette.isDark) 0.06f else 0.05f)
        } else {
            dialColor(rgb, alpha = 0.10f)
        }
    }
    val shape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.card)
            .drawBehind {
                if (glow != null) {
                    val center = Offset(size.width / 2f, size.height * 0.52f)
                    // 横向半径取宽度一半，纵向按高宽比压扁，得到铺满卡片的椭圆光晕。
                    scale(scaleX = 1f, scaleY = size.height / size.width, pivot = center) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(glow, Color.Transparent),
                                center = center,
                                radius = size.width / 2f,
                            ),
                            radius = size.width / 2f,
                            center = center,
                        )
                    }
                }
            }
            .border(1.dp, palette.border, shape)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (view.status.isNotEmpty()) DialStatus(view = view, palette = palette)
        DialAlerts(state = uiState.snookerV2State, palette = palette)
        if (uiState.canRecordSnookerStroke) {
            val foulOpen = uiState.isSnookerFoulFanOpen
            // 罚分扇面会略微越过舞台底边，盖在提示文字上面。
            Box(modifier = Modifier.fillMaxWidth().zIndex(1f), contentAlignment = Alignment.Center) {
                Box(modifier = Modifier.alpha(if (foulOpen) 0.3f else 1f)) {
                    DialStage(view = view, model = model, scope = scope, palette = palette)
                }
                if (!uiState.isReferee) {
                    FoulControl(
                        uiState = uiState,
                        model = model,
                        scope = scope,
                        palette = palette,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .offset(y = SnookerDial.SIDE_BUTTON_OFFSET.dp),
                    )
                }
            }
        }
        Text(
            text = uiState.snookerDialTip,
            fontSize = 13.sp,
            color = palette.textSecondary,
            modifier = Modifier.heightIn(min = 18.dp),
        )
        if (uiState.canRecordSnookerStroke && uiState.snookerShotState.freeBallAvailable) {
            FreeBallButton(palette = palette, onClick = model::startSnookerV2FreeBall)
        }
        if (uiState.canRecordSnookerStroke && uiState.isReferee) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VisitButton(
                    title = "上手结束",
                    danger = false,
                    palette = palette,
                    onClick = {
                        hapticView.vibrateForScore(model)
                        scope.launch { model.snookerV2NoScore() }
                    },
                    modifier = Modifier.weight(1f),
                )
                VisitButton(
                    title = "记录犯规",
                    danger = true,
                    palette = palette,
                    onClick = model::toggleSnookerFoulEditor,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        // 认输滑块出现时，撤销移到底部与它并排。
        if (uiState.viewerUi.showUndoButton && !uiState.canConcedeSnookerFrame) {
            DialUndoButton(
                title = "撤销上一杆",
                palette = palette,
                onClick = { scope.launch { model.undo() } },
            )
        }
    }
}

/** 记分卡片底部的撤销，九球追分共用。 */
@Composable
internal fun DialUndoButton(title: String, palette: AppPalette, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.Undo,
            contentDescription = null,
            tint = palette.textSecondary,
            modifier = Modifier.size(16.dp),
        )
        Text(text = title, fontSize = 15.sp, color = palette.textSecondary)
    }
}

/** 自由球、手中球与连续 Miss 警告以小标签显示在击球方下方。 */
@Composable
private fun DialAlerts(state: SnookerV2State, palette: AppPalette) {
    val alerts = buildList {
        if (state.freeBallAvailable) add("已宣告自由球" to false)
        if (state.cueBallInHand) add("母球 D 区手中球" to false)
        if (state.missWarningActive) add("连续 Miss 警告" to true)
    }
    if (alerts.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        alerts.forEach { (text, danger) ->
            Text(
                text = text,
                fontSize = 12.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (danger) palette.danger else palette.brandStrong,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (danger) palette.danger.copy(alpha = 0.14f) else AppTheme.primary.copy(alpha = 0.18f))
                    .padding(horizontal = 10.dp),
            )
        }
    }
}

@Composable
private fun DialStatus(view: SnookerDial.ViewState, palette: AppPalette) {
    Row(
        modifier = Modifier
            .heightIn(min = 26.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        view.dot?.let { dot ->
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(dialColor(dot))
                    .border(1.dp, palette.textPrimary.copy(alpha = if (palette.isDark) 0.35f else 0.2f), CircleShape),
            )
        }
        Text(
            text = view.status,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
        )
    }
}

/** 拨盘：中心按钮与贴在边框上的六段彩边。手势统一在舞台上处理，手指坐标即舞台坐标。 */
@Composable
private fun DialStage(
    view: SnookerDial.ViewState,
    model: LiveMatchModel,
    scope: CoroutineScope,
    palette: AppPalette,
) {
    var pressing by remember { mutableStateOf(false) }
    val hapticView = LocalView.current
    fun vibrateForHub() {
        val action = model.snookerDialView.hub.action
        if (action == SnookerDial.HubAction.POT || action == SnookerDial.HubAction.MISS) hapticView.vibrateForScore(model)
    }
    fun tapHub() {
        vibrateForHub()
        scope.launch { model.tapSnookerDialHub() }
    }
    // 长按但不能展开彩边：除了提示先记红球，其余等同轻点，也要震动。
    fun holdHub() {
        if (!model.snookerDialView.needsRed) vibrateForHub()
        scope.launch { model.holdSnookerDialHub() }
    }
    fun tapBall(value: Int) {
        hapticView.vibrateForScore(model)
        scope.launch { model.tapSnookerDialBall(value) }
    }
    Box(
        modifier = Modifier
            .size(SnookerDial.STAGE_SIZE.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val x = down.position.x.toDp().value.toDouble()
                    val y = down.position.y.toDp().value.toDouble()
                    val open = model.snookerDialView.open
                    val hubRadius = SnookerDial.HUB_SIZE / 2
                    val distance = SnookerDial.distanceFromCenter(x, y)
                    // 彩边展开后轻点某一段记该彩球。
                    if (open && distance > hubRadius && distance <= hubRadius + SnookerDial.RING_OPEN) {
                        val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                        up.consume()
                        tapBall(SnookerDial.pickBall(x, y))
                        return@awaitEachGesture
                    }
                    // 彩边收起时按在彩边上等同按中心按钮。
                    if (distance > hubRadius + (if (model.snookerDialView.canOpenColors) SnookerDial.RING_IDLE else 0.0)) return@awaitEachGesture

                    down.consume()
                    pressing = true
                    var dragStart: PointerInputChange? = null
                    try {
                        // 能选彩球时一拖就展开，不用等长按；其余时候不消费，页面照常滚动。
                        dragStart = withTimeout(viewConfiguration.longPressTimeoutMillis) {
                            awaitTouchSlopOrCancellation(down.id) { change, _ ->
                                if (model.snookerDialView.canOpenColors) change.consume()
                            }
                        }
                        if (dragStart == null) {
                            val up = currentEvent.changes.firstOrNull { it.id == down.id }
                            if (up != null && up.changedToUp() && !up.isOutOfBounds(size, extendedTouchPadding)) {
                                up.consume()
                                tapHub()
                            }
                            return@awaitEachGesture
                        }
                    } catch (_: PointerEventTimeoutCancellationException) {
                        // 按住够久，转入滑选。
                    } finally {
                        pressing = false
                    }
                    if (!model.openSnookerDialColors()) {
                        holdHub()
                        return@awaitEachGesture
                    }
                    hapticView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    var slidBall = 0
                    try {
                        fun slide(change: PointerInputChange) {
                            val slideX = change.position.x.toDp().value.toDouble()
                            val slideY = change.position.y.toDp().value.toDouble()
                            model.slideSnookerDial(slideX, slideY)
                            // 每滑到一段彩边轻震一下。
                            val ball = SnookerDial.pickBall(slideX, slideY)
                            if (ball != 0 && ball != slidBall) {
                                hapticView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            slidBall = ball
                        }
                        dragStart?.let(::slide)
                        // 消费移动事件，按住滑选时页面不跟着滚动。
                        val released = drag(down.id) { change ->
                            change.consume()
                            slide(change)
                        }
                        val value = model.releaseSnookerDial()
                        val ball = SnookerV2.balls.firstOrNull { it.value == value }
                        if (released && ball != null) {
                            hapticView.vibrateForScore(model)
                            scope.launch { model.potSnookerV2Ball(ball) }
                        }
                    } finally {
                        // 触摸被系统打断时收起彩边且不记分。
                        model.closeSnookerDialColors()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        view.balls.forEach { ball ->
            DialSegment(
                ball = ball,
                pressed = pressing && !view.hub.disabled,
                palette = palette,
                onClick = { tapBall(ball.value) },
            )
        }
        DialHub(view = view, model = model, onTap = ::tapHub, palette = palette)
    }
}

/** 一段彩边：占 60°，两侧各留 1° 间隔；展开时显示分值。点击由舞台手势处理，这里只提供无障碍操作。 */
@Composable
private fun DialSegment(
    ball: SnookerDial.Ball,
    pressed: Boolean,
    palette: AppPalette,
    onClick: () -> Unit,
) {
    val thickness by animateFloatAsState(
        targetValue = SnookerDial.ringThickness(ball.open, ball.active, pressed, ball.hidden).toFloat(),
        animationSpec = tween(durationMillis = 150),
        label = "snooker_dial_ring_thickness",
    )
    val startAngle = ((ball.value - 2) * SnookerDial.SEGMENT_ANGLE - 89).toFloat()
    val sweepAngle = (SnookerDial.SEGMENT_ANGLE - 2).toFloat()
    val (labelX, labelY) = SnookerDial.ballCenter(ball.value)
    Box(
        modifier = Modifier
            .size(SnookerDial.STAGE_SIZE.dp)
            .drawBehind {
                if (thickness <= 0f) return@drawBehind
                fun ring(radius: Float, width: Float, color: Color) = drawArc(
                    color = color,
                    startAngle = startAngle,
                    sweepAngle = sweepAngle,
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                    style = Stroke(width = width),
                )
                val inner = SnookerDial.HUB_SIZE.dp.toPx() / 2
                val width = thickness.dp.toPx()
                ring(inner + width / 2, width, dialColor(ball.paint))
                // 暗色卡片上给黑色彩边描浅边。
                if (palette.isDark && ball.paint == SnookerDial.BLACK) {
                    ring(inner + width, 1.dp.toPx(), palette.textPrimary.copy(alpha = 0.45f))
                }
            },
    ) {
        if (ball.open) {
            val labelSize = 44.0
            Box(
                modifier = Modifier
                    .offset(x = (labelX - labelSize / 2).dp, y = (labelY - labelSize / 2).dp)
                    .size(labelSize.dp)
                    .clearAndSetSemantics {
                        contentDescription = ball.accessibilityLabel
                        role = Role.Button
                        onClick {
                            onClick()
                            true
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = ball.value.toString(),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = dialColor(ball.ink),
                )
            }
        }
    }
}

/** 中心按钮的外观与无障碍操作；点按与滑选手势在 [DialStage]。 */
@Composable
private fun DialHub(
    view: SnookerDial.ViewState,
    model: LiveMatchModel,
    onTap: () -> Unit,
    palette: AppPalette,
) {
    val hub = view.hub
    Column(
        modifier = Modifier
            .size(SnookerDial.HUB_SIZE.dp)
            .clip(CircleShape)
            .background(if (hub.neutral) palette.subtle else dialColor(hub.paint))
            .border(1.dp, if (hub.neutral) palette.border else Color.Transparent, CircleShape)
            .clearAndSetSemantics {
                contentDescription = hub.accessibilityLabel
                if (hub.disabled) {
                    disabled()
                } else {
                    role = Role.Button
                    onClick {
                        onTap()
                        true
                    }
                    if (view.canOpenColors) {
                        onLongClick(label = "选彩球") {
                            model.openSnookerDialColors()
                        }
                    }
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        val ink = if (hub.neutral) palette.textPrimary else dialColor(hub.ink)
        Text(
            text = hub.title,
            fontSize = if (hub.neutral) 16.sp else 22.sp,
            fontWeight = FontWeight.Bold,
            color = ink,
        )
        if (hub.sub.isNotEmpty()) {
            Text(
                text = hub.sub,
                style = TextStyle(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = ink,
            )
        }
    }
}

/** 红球右侧的犯规按钮：按住向左展开 4～7 分，滑到罚分上松手记录，在别处松手取消。 */
@Composable
private fun FoulControl(
    uiState: LiveMatchUiState,
    model: LiveMatchModel,
    scope: CoroutineScope,
    palette: AppPalette,
    modifier: Modifier = Modifier,
) {
    val hapticView = LocalView.current
    val open = uiState.isSnookerFoulFanOpen
    val minimum = uiState.snookerPlayerFoulMinimum
    val currentMinimum by rememberUpdatedState(minimum)
    fun record(penalty: Int) {
        hapticView.vibrateForScore(model)
        scope.launch { model.recordSnookerFoul(penalty) }
    }
    Box(
        modifier = modifier
            .size(SnookerDial.FOUL_BUTTON_SIZE.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var dragStart: PointerInputChange? = null
                    try {
                        // 同红球：一拖就展开罚分，不用等长按；上一笔还在提交时先不接管。
                        dragStart = withTimeout(viewConfiguration.longPressTimeoutMillis) {
                            awaitTouchSlopOrCancellation(down.id) { change, _ ->
                                if (!model.isSyncing) change.consume()
                            }
                        }
                        if (dragStart == null) {
                            val up = currentEvent.changes.firstOrNull { it.id == down.id }
                            if (up != null && up.changedToUp() && !up.isOutOfBounds(size, extendedTouchPadding)) {
                                up.consume()
                                model.hintSnookerFoul()
                            }
                            return@awaitEachGesture
                        }
                    } catch (_: PointerEventTimeoutCancellationException) {
                        // 按住够久，转入滑选。
                    }
                    if (!model.openSnookerFoulFan()) return@awaitEachGesture
                    hapticView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    var slidPenalty = 0
                    try {
                        fun slide(change: PointerInputChange) {
                            val dx = (change.position.x - size.width / 2f).toDp().value.toDouble()
                            val dy = (change.position.y - size.height / 2f).toDp().value.toDouble()
                            model.slideSnookerFoul(dx, dy)
                            // 每滑到一档罚分轻震一下。
                            val penalty = SnookerDial.pickFoulPenalty(dx, dy, currentMinimum)
                            if (penalty != 0 && penalty != slidPenalty) {
                                hapticView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            slidPenalty = penalty
                        }
                        dragStart?.let(::slide)
                        val released = drag(down.id) { change ->
                            change.consume()
                            slide(change)
                        }
                        val penalty = model.releaseSnookerFoul()
                        if (released && penalty > 0) record(penalty)
                    } finally {
                        // 触摸被系统打断时收起扇面且不记录。
                        model.closeSnookerFoulFan()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        SnookerDial.FOUL_PENALTIES.forEach { value ->
            FoulSegment(
                value = value,
                open = open,
                active = open && uiState.snookerFoulFanPenalty == value,
                disabled = value < minimum,
                palette = palette,
            )
        }
        SideButtonFace(
            title = "犯规",
            color = palette.danger,
            fill = AppTheme.danger.copy(alpha = 0.10f),
            border = palette.danger.copy(alpha = 0.35f),
            modifier = Modifier
                .background(palette.card, CircleShape)
                .semantics {
                    role = Role.Button
                    customActions = SnookerDial.FOUL_PENALTIES.filter { it >= minimum }.map { value ->
                        CustomAccessibilityAction("犯规 ${value.toString()} 分") {
                            record(value)
                            true
                        }
                    }
                },
        )
    }
}

/** 犯规扇面的一段：占 45°，两侧各留 1° 间隔；画出按钮外框之外。 */
@Composable
private fun FoulSegment(value: Int, open: Boolean, active: Boolean, disabled: Boolean, palette: AppPalette) {
    val radius by animateFloatAsState(
        targetValue = when {
            !open -> SnookerDial.FOUL_BUTTON_SIZE / 2
            active -> SnookerDial.FOUL_ACTIVE_RADIUS
            else -> SnookerDial.FOUL_OPEN_RADIUS
        }.toFloat(),
        animationSpec = tween(durationMillis = 150),
        label = "snooker_foul_segment_radius",
    )
    if (!open) return
    val (labelX, labelY) = SnookerDial.foulLabelOffset(value)
    Box(
        modifier = Modifier
            .size(SnookerDial.FOUL_BUTTON_SIZE.dp)
            .alpha(if (disabled) 0.4f else 1f)
            .drawBehind {
                val r = radius.dp.toPx()
                // 从正上方起逆时针展开；先铺卡片底色，避免透出下面的拨盘。
                listOf(palette.card, if (active) palette.danger else AppTheme.danger.copy(alpha = 0.2f)).forEach { color ->
                    drawArc(
                        color = color,
                        startAngle = (-91 - (value - 4) * SnookerDial.FOUL_SEGMENT_ANGLE).toFloat(),
                        sweepAngle = -(SnookerDial.FOUL_SEGMENT_ANGLE - 2).toFloat(),
                        useCenter = true,
                        topLeft = Offset(center.x - r, center.y - r),
                        size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = value.toString(),
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = when {
                !active -> palette.danger
                palette.isDark -> AppTheme.onPrimary
                else -> Color.White
            },
            modifier = Modifier
                .offset(x = labelX.dp, y = labelY.dp)
                .clearAndSetSemantics {},
        )
    }
}

@Composable
private fun SideButtonFace(title: String, color: Color, fill: Color, border: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(SnookerDial.FOUL_BUTTON_SIZE.dp)
            .background(fill, CircleShape)
            .border(1.dp, border, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
private fun FreeBallButton(palette: AppPalette, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(palette.brandTint)
            .drawBehind {
                val inset = 0.5.dp.toPx()
                drawRoundRect(
                    color = AppTheme.primary,
                    topLeft = Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2),
                    cornerRadius = CornerRadius(12.dp.toPx()),
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                    ),
                )
            }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "记录自由球",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.brandStrong,
        )
    }
}

@Composable
private fun VisitButton(
    title: String,
    danger: Boolean,
    palette: AppPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .height(52.dp)
            .clip(shape)
            .background(if (danger) AppTheme.danger.copy(alpha = 0.10f) else palette.subtle)
            .border(1.dp, if (danger) palette.danger.copy(alpha = 0.35f) else palette.border, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = title },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (danger) palette.danger else palette.textPrimary,
        )
    }
}

// MARK: - 犯规底部弹层

/** 裁判的犯规记录底部弹层：标明犯规方与得分方；低于目标球分值的罚分不可选。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SnookerFoulSheet(
    uiState: LiveMatchUiState,
    model: LiveMatchModel,
    scope: CoroutineScope,
) {
    val palette = LocalAppPalette.current
    ModalBottomSheet(
        onDismissRequest = model::closeSnookerFoulEditor,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.card,
        contentColor = palette.textPrimary,
    ) {
        SnookerFoulSheetContent(uiState = uiState, model = model, scope = scope)
    }
}

@Composable
internal fun SnookerFoulSheetContent(
    uiState: LiveMatchUiState,
    model: LiveMatchModel,
    scope: CoroutineScope,
) {
    val palette = LocalAppPalette.current
    val hapticView = LocalView.current
    val v2 = uiState.snookerV2State
    val minimum = uiState.snookerFoulMinimumPenalty

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "${uiState.snookerFoulActorLabel}犯规",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = palette.danger,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = "罚分加给${uiState.snookerFoulScorerLabel}",
                fontSize = 14.sp,
                color = palette.textSecondary,
            )
        }

        if (uiState.snookerFoulState.ballOn == "color_choice") {
            SheetField(label = "本杆目标彩球", palette = palette) {
                uiState.snookerColorOptions.chunked(3).forEach { rowBalls ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowBalls.forEach { ball ->
                            SheetChip(
                                title = ball.label,
                                active = uiState.snookerFoulBallOnValue == ball.value,
                                palette = palette,
                                ball = ball.value,
                                onClick = { model.selectSnookerFoulBallOnValue(ball.value) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(3 - rowBalls.size) { Spacer(modifier = Modifier.weight(1f)) }
                    }
                }
            }
        }

        SheetField(label = "罚分", palette = palette) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(4, 5, 6, 7).forEach { value ->
                    SheetChip(
                        title = "${value.toString()} 分",
                        active = uiState.snookerFoulPenalty == value,
                        enabled = value >= minimum,
                        palette = palette,
                        onClick = { model.setSnookerFoulPenalty(value) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (v2.redsRemaining > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "犯规时离台红球",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                SheetStepButton(
                    icon = Icons.Rounded.Remove,
                    label = "离台红球减 1",
                    enabled = uiState.snookerFoulRedsRemoved > 0,
                    palette = palette,
                    onClick = { model.adjustSnookerFoulReds(-1) },
                )
                Text(
                    text = uiState.snookerFoulRedsRemoved.toString(),
                    style = TextStyle(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = palette.textPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(min = 32.dp),
                )
                SheetStepButton(
                    icon = Icons.Rounded.Add,
                    label = "离台红球加 1",
                    enabled = uiState.snookerFoulRedsRemoved < v2.redsRemaining,
                    palette = palette,
                    onClick = { model.adjustSnookerFoulReds(1) },
                )
            }
        }

        SheetField(label = "犯规后", palette = palette) {
            uiState.snookerFoulResolutions.forEach { item ->
                SheetChip(
                    title = item.label,
                    active = uiState.snookerFoulResolution == item.value,
                    palette = palette,
                    leading = true,
                    onClick = { model.selectSnookerFoulResolution(item.value) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SheetToggle("Foul and a Miss", uiState.snookerFoulAndMiss, palette, model::toggleSnookerFoulAndMiss)
            if (uiState.snookerFoulResolution == "offender_replays_original" && uiState.snookerFoulAndMiss) {
                SheetToggle(
                    "具备整球直线条件",
                    uiState.snookerMissSequenceEligible,
                    palette,
                    model::toggleSnookerMissSequenceEligible,
                )
            }
            if (uiState.snookerFoulResolution == "incoming_plays") {
                SheetToggle("宣告自由球", uiState.snookerFreeBallAwarded, palette, model::toggleSnookerFreeBallAwarded)
            }
            if (uiState.snookerFoulResolution != "offender_replays_original") {
                SheetToggle(
                    "母球D区手中球",
                    uiState.snookerFoulCueBallInHand,
                    palette,
                    model::toggleSnookerFoulCueBallInHand,
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val shape = RoundedCornerShape(12.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(shape)
                    .background(palette.subtle)
                    .border(1.dp, palette.border, shape)
                    .clickable(role = Role.Button, onClick = model::closeSnookerFoulEditor),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "取消", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = palette.textPrimary)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(shape)
                    .background(palette.danger)
                    .clickable(role = Role.Button) {
                        // 罚分低于目标球分值时只提示、不记分，也不震动。
                        if (uiState.snookerFoulPenalty >= minimum) hapticView.vibrateForScore(model)
                        scope.launch { model.submitSnookerV2Foul() }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "确认 · ${uiState.snookerFoulScorerLabel} +${uiState.snookerFoulPenalty.toString()}",
                    style = TextStyle(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (palette.isDark) AppTheme.onPrimary else Color.White,
                )
            }
        }
    }
}

@Composable
private fun SheetField(
    label: String,
    palette: AppPalette,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = palette.textSecondary,
        )
        content()
    }
}

@Composable
private fun SheetChip(
    title: String,
    active: Boolean,
    palette: AppPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    ball: Int = 0,
    leading: Boolean = false,
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(if (active) palette.brandTint else palette.subtle)
            .border(1.dp, if (active) AppTheme.primary else palette.border, shape)
            .selectable(selected = active, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (leading) {
            Arrangement.spacedBy(8.dp)
        } else {
            Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        },
    ) {
        if (ball > 0) {
            val dotEdge = if (palette.isDark && ball != 7) Color.Transparent else palette.textPrimary.copy(alpha = 0.3f)
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(dialColor(SnookerDial.paint[ball]))
                    .border(1.dp, dotEdge, CircleShape),
            )
        }
        Text(
            text = title,
            style = TextStyle(
                fontSize = 15.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                fontFeatureSettings = "tnum",
            ),
            color = palette.textPrimary,
            maxLines = 1,
        )
    }
}

@Composable
private fun SheetToggle(
    title: String,
    isOn: Boolean,
    palette: AppPalette,
    onToggle: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(palette.subtle)
            .border(1.dp, palette.border, shape)
            .toggleable(value = isOn, role = Role.Switch, onValueChange = { onToggle() })
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            color = palette.textPrimary,
            modifier = Modifier.weight(1f),
        )
        SettingsSwitch(isOn = isOn)
    }
}

@Composable
private fun SheetStepButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    palette: AppPalette,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .size(width = 44.dp, height = 40.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(palette.subtle)
            .border(1.dp, palette.border, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = palette.textPrimary,
            modifier = Modifier.size(18.dp),
        )
    }
}
