package cn.dianzaozao.zhuifen.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.ResourceLoader
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/**
 * 空态 / 错误 / 登录引导：图标 → 标题 → 说明 → 可选操作，对应 iOS `StateMessageView.swift`。
 */
@Composable
fun StateMessageView(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    actionTitle: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val palette = LocalAppPalette.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.textMuted,
            modifier = Modifier.size(40.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.semantics(mergeDescendants = true) {},
        ) {
            Text(
                text = title,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                textAlign = TextAlign.Center,
            )
            if (!detail.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = detail,
                    fontSize = 14.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (!actionTitle.isNullOrBlank() && onAction != null) {
            Spacer(modifier = Modifier.height(16.dp))
            AppPillButton(
                text = actionTitle,
                onClick = onAction,
            )
        }
    }
}

/**
 * 把 `ResourceLoader` 的各状态渲染为标准界面：未登录引导、加载中、分类错误提示（重试或返回）、
 * 已加载内容与刷新失败横幅；自动监听 `session.identity` 变化并触发 `syncIdentity + loadIfNeeded`。
 */
@Composable
fun <T> LoadableContent(
    loader: ResourceLoader<T>,
    session: SessionStore,
    onOpenLogin: () -> Unit,
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit = {},
    requiresLogin: Boolean = true,
    loginPrompt: String = "登录后查看",
    resource: String = "内容",
    content: @Composable (T) -> Unit,
) {
    val identity by session.identity.collectAsState()
    val loaderState by loader.state.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(loader, identity) {
        loader.syncIdentity()
        loader.loadIfNeeded()
    }

    if (requiresLogin && identity == null) {
        StateMessageView(
            icon = Icons.Rounded.Lock,
            title = loginPrompt,
            actionTitle = "去登录",
            onAction = onOpenLogin,
            modifier = modifier,
        )
        return
    }

    when (val phase = loaderState.phase) {
        ResourceLoader.Phase.Idle,
        ResourceLoader.Phase.Loading,
        -> {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = AppTheme.primary)
            }
        }

        is ResourceLoader.Phase.Failed -> {
            val feedback = loaderState.failure?.feedback(resource = resource)
            StateMessageView(
                icon = Icons.Rounded.WarningAmber,
                title = feedback?.title ?: "加载失败",
                detail = feedback?.description ?: phase.message,
                actionTitle = feedback?.actionText ?: "重试",
                onAction = {
                    if (feedback != null && !feedback.retryable) {
                        onDismiss()
                    } else {
                        scope.launch { loader.retry() }
                    }
                },
                modifier = modifier,
            )
        }

        is ResourceLoader.Phase.Loaded -> {
            Column(modifier = modifier.fillMaxSize()) {
                val refreshError = loaderState.refreshError
                if (!refreshError.isNullOrBlank()) {
                    RefreshFailureBanner(
                        message = refreshError,
                        onRetry = { scope.launch { loader.retry() } },
                    )
                }
                content(phase.value)
            }
        }
    }
}

@Composable
private fun RefreshFailureBanner(
    message: String,
    onRetry: () -> Unit,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            fontSize = 14.sp,
            color = palette.textSecondary,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "重试",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.brandStrong,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onRetry)
                .padding(horizontal = 6.dp, vertical = 4.dp),
        )
    }
}
