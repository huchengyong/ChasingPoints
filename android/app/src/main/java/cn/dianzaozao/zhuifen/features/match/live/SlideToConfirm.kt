package cn.dianzaozao.zhuifen.features.match.live

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * 逐条对应小程序 `utils/slide-to-confirm.js` 与 `iOS/iOS/Features/Match/Live/SlideToConfirm.swift`：
 * 从左端滑块拖到轨道终点（>= 98%）并松手才算完成确认。
 */
object SlideToConfirmRules {
    const val COMPLETE_RATIO: Double = 0.98

    fun progress(deltaX: Float, maxTrack: Float): Double {
        if (!deltaX.isFinite() || !maxTrack.isFinite() || maxTrack <= 0f) return 0.0
        val clamped = deltaX.coerceIn(0f, maxTrack)
        return (clamped / maxTrack).toDouble()
    }

    /** 允许 1–2px 误差（>= 98%）。 */
    fun isComplete(deltaX: Float, maxTrack: Float): Boolean =
        progress(deltaX = deltaX, maxTrack = maxTrack) >= COMPLETE_RATIO

    fun shouldCommitOnRelease(deltaX: Float, maxTrack: Float): Boolean =
        isComplete(deltaX = deltaX, maxTrack = maxTrack)
}

/** 认输不是主操作，用中性色与金色的结束滑块区分：轨道是凹槽，滑块像一颗有高光的球嵌在里面；按住滑块时轻震一下，滑到底时再震一下提示松手即生效。 */
enum class SlideToConfirmStyle { FINISH, CONCEDE }

/**
 * 滑动确认控件；TalkBack 无障碍模式下整块作为按钮，双击直接触发确认。
 */
@Composable
fun SlideToConfirm(
    label: String,
    confirmedLabel: String = "已确认",
    enabled: Boolean = true,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    accessibilityLabel: String = label,
    style: SlideToConfirmStyle = SlideToConfirmStyle.FINISH,
) {
    val isConcede = style == SlideToConfirmStyle.CONCEDE
    val hapticView = LocalView.current
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val latestEnabled by rememberUpdatedState(enabled)
    val latestOnConfirm by rememberUpdatedState(onConfirm)

    val trackHeight = if (isConcede) 56.dp else 52.dp
    val thumbInset = if (isConcede) 4.dp else 0.dp
    val thumbSize = trackHeight - thumbInset * 2
    val thumbSizePx = with(density) { thumbSize.toPx() }
    val thumbInsetPx = with(density) { thumbInset.toPx() }
    val dragOffsetPx = remember { Animatable(0f) }
    var reachedEnd by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(trackHeight)
            .alpha(if (enabled) 1f else 0.5f)
            .then(if (isConcede) Modifier.concedeTrack(isDark = palette.isDark) else Modifier.clip(CircleShape).background(palette.subtle))
            .border(width = 1.dp, color = palette.border, shape = CircleShape)
            .semantics(mergeDescendants = true) {
                contentDescription = accessibilityLabel
                role = Role.Button
                onClick(label = accessibilityLabel) {
                    if (!latestEnabled) return@onClick false
                    latestOnConfirm()
                    true
                }
            },
    ) {
        val totalWidthPx = with(density) { maxWidth.toPx() }
        val maxTrackPx = (totalWidthPx - thumbSizePx - thumbInsetPx * 2).coerceAtLeast(0f)
        val currentOffset = dragOffsetPx.value.coerceIn(0f, maxTrackPx)
        val isCompleteNow = reachedEnd || SlideToConfirmRules.isComplete(
            deltaX = currentOffset,
            maxTrack = maxTrackPx,
        )

        if (currentOffset > 0f && !isConcede) {
            val fillWidthDp = with(density) { (currentOffset + thumbSizePx * 0.5f).toDp() }
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(fillWidthDp)
                    .align(Alignment.CenterStart)
                    .background(palette.brandTint),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = thumbSize, end = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (isCompleteNow && !isConcede) confirmedLabel else label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (isCompleteNow && !isConcede) palette.brandStrong else palette.textSecondary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alpha(
                    if (isConcede) 1f - SlideToConfirmRules.progress(currentOffset, maxTrackPx).toFloat() else 1f,
                ),
            )
        }

        Box(
            modifier = Modifier
                .offset { IntOffset(x = (thumbInsetPx + currentOffset).roundToInt(), y = thumbInsetPx.roundToInt()) }
                .size(thumbSize)
                .then(if (isConcede) Modifier.concedeThumb(isDark = palette.isDark) else Modifier.clip(CircleShape).background(AppTheme.primary))
                .pointerInput(enabled, isConcede) {
                    if (!enabled || !isConcede) return@pointerInput
                    // 手指一按下就震，不等拖动开始；不消费事件，拖动照常识别。
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        hapticView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                }
                .pointerInput(enabled, maxTrackPx) {
                    if (!enabled || maxTrackPx <= 0f) return@pointerInput
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val next = (dragOffsetPx.value + dragAmount).coerceIn(0f, maxTrackPx)
                            val atEnd = SlideToConfirmRules.isComplete(deltaX = next, maxTrack = maxTrackPx)
                            if (isConcede && atEnd && !reachedEnd) {
                                hapticView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            }
                            reachedEnd = atEnd
                            scope.launch {
                                dragOffsetPx.snapTo(next)
                            }
                        },
                        onDragEnd = {
                            val committed = SlideToConfirmRules.shouldCommitOnRelease(
                                deltaX = dragOffsetPx.value,
                                maxTrack = maxTrackPx,
                            )
                            if (committed && latestEnabled) {
                                latestOnConfirm()
                            }
                            scope.launch {
                                dragOffsetPx.animateTo(
                                    targetValue = 0f,
                                    animationSpec = tween(durationMillis = 180),
                                )
                                reachedEnd = false
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                dragOffsetPx.animateTo(
                                    targetValue = 0f,
                                    animationSpec = tween(durationMillis = 180),
                                )
                                reachedEnd = false
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = if (isConcede && !palette.isDark) Color.White else AppTheme.onPrimary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private fun Modifier.concedeTrack(isDark: Boolean): Modifier = this
    .dropShadow(
        CircleShape,
        Shadow(
            radius = 0.dp,
            color = if (isDark) Color(0x14FFF7E1) else Color(0xE6FFFFFF),
            offset = DpOffset(0.dp, 1.dp),
        ),
    )
    .clip(CircleShape)
    .background(
        Brush.verticalGradient(
            if (isDark) listOf(Color(0xFF0B0804), Color(0xFF221B0E)) else listOf(Color(0xFFE8DFC8), Color(0xFFF8F4EA)),
        ),
    )
    .innerShadow(
        CircleShape,
        Shadow(
            radius = 6.dp,
            color = if (isDark) Color(0x99000000) else Color(0x29231C0B),
            offset = DpOffset(0.dp, 3.dp),
        ),
    )

private fun Modifier.concedeThumb(isDark: Boolean): Modifier = this
    .dropShadow(
        CircleShape,
        Shadow(
            radius = 8.dp,
            color = if (isDark) Color(0x99000000) else Color(0x5C231C0B),
            offset = DpOffset(0.dp, 4.dp),
        ),
    )
    .clip(CircleShape)
    .drawBehind {
        drawRect(
            Brush.radialGradient(
                colorStops = if (isDark) {
                    arrayOf(0f to Color.White, 0.46f to Color(0xFFF6EBCB), 1f to Color(0xFFCDB982))
                } else {
                    arrayOf(0f to Color(0xFF75633B), 0.44f to Color(0xFF3A2E14), 1f to Color(0xFF171106))
                },
                center = Offset(size.width * 0.36f, size.height * 0.22f),
                radius = size.width,
            ),
        )
    }
    .innerShadow(
        CircleShape,
        Shadow(
            radius = 5.dp,
            color = if (isDark) Color(0x616E561C) else Color(0x6B000000),
            offset = DpOffset(0.dp, (-3).dp),
        ),
    )
    .innerShadow(
        CircleShape,
        Shadow(
            radius = 2.dp,
            color = if (isDark) Color(0xE6FFFFFF) else Color(0x6BFFF7E1),
            offset = DpOffset(0.dp, 1.5.dp),
        ),
    )
