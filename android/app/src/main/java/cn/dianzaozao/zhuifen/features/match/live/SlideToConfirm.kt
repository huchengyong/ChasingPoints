package cn.dianzaozao.zhuifen.features.match.live

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val latestEnabled by rememberUpdatedState(enabled)
    val latestOnConfirm by rememberUpdatedState(onConfirm)

    val thumbSize = 52.dp
    val thumbSizePx = with(density) { thumbSize.toPx() }
    val dragOffsetPx = remember { Animatable(0f) }
    var reachedEnd by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(thumbSize)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(CircleShape)
            .background(palette.subtle)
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
        val maxTrackPx = (totalWidthPx - thumbSizePx).coerceAtLeast(0f)
        val currentOffset = dragOffsetPx.value.coerceIn(0f, maxTrackPx)
        val isCompleteNow = reachedEnd || SlideToConfirmRules.isComplete(
            deltaX = currentOffset,
            maxTrack = maxTrackPx,
        )

        if (currentOffset > 0f) {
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
                text = if (isCompleteNow) confirmedLabel else label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (isCompleteNow) palette.brandStrong else palette.textSecondary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .offset { IntOffset(x = currentOffset.roundToInt(), y = 0) }
                .size(thumbSize)
                .clip(CircleShape)
                .background(AppTheme.primary)
                .pointerInput(enabled, maxTrackPx) {
                    if (!enabled || maxTrackPx <= 0f) return@pointerInput
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val next = (dragOffsetPx.value + dragAmount).coerceIn(0f, maxTrackPx)
                            reachedEnd = SlideToConfirmRules.isComplete(deltaX = next, maxTrack = maxTrackPx)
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
                tint = AppTheme.onPrimary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
