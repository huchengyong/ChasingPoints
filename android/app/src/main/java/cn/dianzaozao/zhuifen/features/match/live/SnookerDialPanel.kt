package cn.dianzaozao.zhuifen.features.match.live

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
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

/**
 * 斯诺克 V2 彩球拨盘：中心按钮跟随目标球，轻点记分；选手按住红球滑选彩球，
 * 裁判在红球后直接看到展开的彩球。对应小程序 `playing.vue` 的 `data-snooker-dial`
 * 与 iOS `SnookerDialPanel`。
 */
@Composable
internal fun SnookerDialPanel(
    uiState: LiveMatchUiState,
    model: LiveMatchModel,
    scope: CoroutineScope,
) {
    val palette = LocalAppPalette.current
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
        DialStatus(view = view, palette = palette)
        DialAlerts(state = uiState.snookerV2State, palette = palette)
        if (uiState.canRecordSnookerStroke) {
            DialStage(view = view, model = model, scope = scope, palette = palette)
        }
        Text(
            text = if (uiState.canRecordSnookerStroke) view.tip else uiState.snookerV2BallOnLabel,
            fontSize = 13.sp,
            color = palette.textSecondary,
            modifier = Modifier.heightIn(min = 18.dp),
        )
        if (uiState.canRecordSnookerStroke && uiState.snookerShotState.freeBallAvailable) {
            FreeBallButton(palette = palette, onClick = model::startSnookerV2FreeBall)
        }
        if (uiState.canRecordSnookerStroke) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (uiState.isReferee) {
                    VisitButton(
                        title = "上手结束",
                        danger = false,
                        palette = palette,
                        onClick = { scope.launch { model.snookerV2NoScore() } },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    VisitButton(
                        title = "换我打",
                        danger = false,
                        palette = palette,
                        onClick = { scope.launch { model.snookerV2NoScore() } },
                        modifier = Modifier.weight(1f),
                        enabled = uiState.canRecordSnookerMiss,
                        accessibilityLabel = "对手没进球，换我打",
                    )
                }
                VisitButton(
                    title = if (uiState.isReferee) "记录犯规" else "我方犯规",
                    danger = true,
                    palette = palette,
                    onClick = model::toggleSnookerFoulEditor,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (uiState.viewerUi.showUndoButton) {
            Row(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { scope.launch { model.undo() } }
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
                Text(text = "撤销上一杆", fontSize = 15.sp, color = palette.textSecondary)
            }
        }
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

@Composable
private fun DialStage(
    view: SnookerDial.ViewState,
    model: LiveMatchModel,
    scope: CoroutineScope,
    palette: AppPalette,
) {
    val guide = palette.textPrimary
    Box(
        modifier = Modifier
            .size(SnookerDial.STAGE_WIDTH.dp, SnookerDial.STAGE_HEIGHT.dp)
            .drawBehind {
                // 两条导轨：外圈细线经过彩球中心，内圈点线贴近中心按钮，弧度 ±80°。
                val center = Offset(SnookerDial.CENTER_X.dp.toPx(), SnookerDial.CENTER_Y.dp.toPx())
                listOf(
                    Triple(SnookerDial.RADIUS, 1.dp.toPx(), null),
                    Triple(SnookerDial.RADIUS - 12, 6.dp.toPx(), PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 5.dp.toPx()))),
                ).forEach { (radius, width, effect) ->
                    val r = radius.dp.toPx()
                    drawArc(
                        color = guide.copy(alpha = if (effect == null) 0.14f else 0.22f),
                        startAngle = -170f,
                        sweepAngle = 160f,
                        useCenter = false,
                        topLeft = Offset(center.x - r, center.y - r),
                        size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                        style = Stroke(width = width, pathEffect = effect),
                    )
                }
            },
    ) {
        view.balls.forEach { ball ->
            DialBall(
                ball = ball,
                palette = palette,
                onClick = { scope.launch { model.tapSnookerDialBall(ball.value) } },
                modifier = Modifier.zIndex(if (ball.active) 1f else 0f).offset(
                    x = (ball.x - SnookerDial.BALL_SIZE / 2).dp,
                    y = (ball.y - SnookerDial.BALL_SIZE / 2).dp,
                ),
            )
        }
        DialHub(
            view = view,
            model = model,
            scope = scope,
            palette = palette,
        )
    }
}

@Composable
private fun DialBall(
    ball: SnookerDial.Ball,
    palette: AppPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scale by animateFloatAsState(
        targetValue = if (ball.active) 1.3f else if (ball.open) 1f else 0.44f,
        animationSpec = tween(durationMillis = 150),
        label = "snooker_dial_ball_scale",
    )
    // 亮色下每颗小球描细边，避免黄、粉球在白底上发虚；暗色下只给黑球描浅边。
    val edge = when {
        !palette.isDark -> palette.textPrimary.copy(alpha = 0.15f)
        ball.paint == SnookerDial.BLACK -> palette.textPrimary.copy(alpha = 0.45f)
        else -> Color.Transparent
    }
    val a11y = if (ball.hidden || ball.disabled) {
        Modifier.clearAndSetSemantics {}
    } else {
        Modifier.semantics { contentDescription = ball.accessibilityLabel }
    }
    Box(
        modifier = modifier
            .size(SnookerDial.BALL_SIZE.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (ball.hidden) 0f else 1f
            }
            .clip(CircleShape)
            .background(dialColor(ball.paint))
            .border(1.dp, edge, CircleShape)
            // 收起时只拦截点击，不调暗颜色；模型也会忽略不可点的彩球。
            .clickable(enabled = !ball.disabled, role = Role.Button, onClick = onClick)
            .then(a11y),
        contentAlignment = Alignment.Center,
    ) {
        if (ball.open) {
            Text(
                text = ball.value.toString(),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = dialColor(ball.ink),
            )
        }
    }
}

/** 中心按钮：点按记目标球，选手按住红球滑选彩球，按住时外环变粗。 */
@Composable
private fun DialHub(
    view: SnookerDial.ViewState,
    model: LiveMatchModel,
    scope: CoroutineScope,
    palette: AppPalette,
) {
    val hub = view.hub
    var pressing by remember { mutableStateOf(false) }
    val pressed = pressing && !hub.disabled
    val haloSize = SnookerDial.HUB_SIZE + 32
    val edge = if (hub.paint == SnookerDial.BLACK) palette.textPrimary else dialColor(hub.paint)

    Box(
        modifier = Modifier
            .offset(
                x = (SnookerDial.CENTER_X - haloSize / 2).dp,
                y = (SnookerDial.CENTER_Y - haloSize / 2).dp,
            )
            .size(haloSize.dp)
            .drawBehind {
                if (!hub.neutral) {
                    val hubRadius = SnookerDial.HUB_SIZE.dp.toPx() / 2f
                    drawCircle(
                        color = edge.copy(alpha = if (pressed) 0.12f else 0.08f),
                        radius = hubRadius + (if (pressed) 16.dp else 14.dp).toPx(),
                    )
                    val ringWidth = (if (pressed) 4.dp else 1.dp).toPx()
                    drawCircle(
                        color = edge.copy(alpha = if (pressed) 0.9f else 0.7f),
                        radius = hubRadius + (if (pressed) 7.dp else 5.dp).toPx(),
                        style = Stroke(width = ringWidth),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .size(SnookerDial.HUB_SIZE.dp)
                .clip(CircleShape)
                .background(if (hub.neutral) palette.subtle else dialColor(hub.paint))
                .border(1.dp, if (hub.neutral) palette.border else Color.Transparent, CircleShape)
                .pointerInput(Unit) {
                    // 手指坐标以中心按钮左上角为原点，换算成舞台坐标。
                    val hubLeft = SnookerDial.CENTER_X - SnookerDial.HUB_SIZE / 2
                    val hubTop = SnookerDial.CENTER_Y - SnookerDial.HUB_SIZE / 2
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        pressing = true
                        try {
                            val up = withTimeout(viewConfiguration.longPressTimeoutMillis) {
                                waitForUpOrCancellation()
                            }
                            if (up != null) {
                                up.consume()
                                scope.launch { model.tapSnookerDialHub() }
                            }
                            return@awaitEachGesture
                        } catch (_: PointerEventTimeoutCancellationException) {
                            // 按住够久，转入滑选。
                        } finally {
                            pressing = false
                        }
                        if (!model.openSnookerDialColors()) {
                            scope.launch { model.tapSnookerDialHub() }
                            return@awaitEachGesture
                        }
                        try {
                            // 消费移动事件，按住滑选时页面不跟着滚动。
                            val released = drag(down.id) { change ->
                                change.consume()
                                model.slideSnookerDial(
                                    x = hubLeft + change.position.x.toDp().value,
                                    y = hubTop + change.position.y.toDp().value,
                                )
                            }
                            val value = model.releaseSnookerDial()
                            val ball = SnookerV2.balls.firstOrNull { it.value == value }
                            if (released && ball != null) scope.launch { model.potSnookerV2Ball(ball) }
                        } finally {
                            // 触摸被系统打断时收起彩球且不记分。
                            model.closeSnookerDialColors()
                        }
                    }
                }
                .clearAndSetSemantics {
                    contentDescription = hub.accessibilityLabel
                    if (hub.disabled) {
                        disabled()
                    } else {
                        role = Role.Button
                        onClick {
                            scope.launch { model.tapSnookerDialHub() }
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
    enabled: Boolean = true,
    accessibilityLabel: String = title,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .height(52.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(if (danger) AppTheme.danger.copy(alpha = 0.10f) else palette.subtle)
            .border(1.dp, if (danger) palette.danger.copy(alpha = 0.35f) else palette.border, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = accessibilityLabel },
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

/** 犯规记录底部弹层：标明犯规方与得分方；低于目标球分值的罚分不可选。 */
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
                    .clickable(role = Role.Button) { scope.launch { model.submitSnookerV2Foul() } },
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
