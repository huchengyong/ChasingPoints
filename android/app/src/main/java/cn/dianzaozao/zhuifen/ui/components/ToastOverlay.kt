package cn.dianzaozao.zhuifen.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 轻提示状态中心，对应 iOS `ToastCenter` 与小程序 `uni.showToast({ icon: 'none' })`。
 * 新消息会替换旧消息并重置计时，空白字符串忽略。
 */
class ToastCenter(
    private val scope: CoroutineScope,
    private val durationMs: Long = 2_000L,
) {
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var dismissJob: Job? = null
    private var showToken: Long = 0L

    fun show(message: String) {
        if (message.isBlank()) return
        val currentToken = ++showToken
        _message.value = message
        dismissJob?.cancel()
        val waitMs = durationMs.coerceAtLeast(0L)
        dismissJob = scope.launch {
            delay(waitMs)
            if (showToken == currentToken) {
                _message.value = null
                dismissJob = null
            }
        }
    }

    fun dismiss() {
        showToken++
        dismissJob?.cancel()
        dismissJob = null
        _message.value = null
    }
}

/**
 * 根容器轻提示浮层，不拦截下方触摸事件。
 */
@Composable
fun ToastOverlay(
    toastCenter: ToastCenter,
    modifier: Modifier = Modifier,
) {
    val currentMessage by toastCenter.message.collectAsState()
    var lastNonNullMessage by remember { mutableStateOf("") }
    if (currentMessage != null) {
        lastNonNullMessage = currentMessage.orEmpty()
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = currentMessage != null,
            enter = fadeIn(animationSpec = tween(durationMillis = 200)),
            exit = fadeOut(animationSpec = tween(durationMillis = 200)),
            modifier = Modifier.padding(start = 32.dp, end = 32.dp, bottom = 96.dp),
        ) {
            Box(
                modifier = Modifier
                    .background(
                        color = Color.Black.copy(alpha = 0.78f),
                        shape = CircleShape,
                    )
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Text(
                    text = lastNonNullMessage,
                    fontSize = 14.sp,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
