package cn.dianzaozao.zhuifen.features.season

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.font.FontWeight
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.app.NotificationInfo
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.achievement.AchievementApi
import cn.dianzaozao.zhuifen.features.achievement.HonorWallRules
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import java.net.URI
import java.net.URLDecoder
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/** 换季提醒弹窗内容；报告入口只能来自服务端给出的合法回顾路径。 */
data class SeasonRolloverAlert(
    val title: String,
    val content: String,
    val confirmText: String,
    val cancelText: String,
    val showCancel: Boolean,
    val reportRoute: AppRoute?,
)

/**
 * 展示最近一条未读换季通知：同一时刻只弹一次，关闭后才标已读。
 *
 * 1:1 复刻 iOS `SeasonRolloverPresenter.swift` 与小程序 `utils/honor-wall.js` 的 `presentLatestSeasonRollover`。
 */
class SeasonRolloverPresenter(
    private val session: SessionStore,
) {
    private val api = AchievementApi(session)
    private val lock = Any()

    private val _alert = MutableStateFlow<SeasonRolloverAlert?>(null)
    val alert: StateFlow<SeasonRolloverAlert?> = _alert.asStateFlow()

    private var isPresenting = false
    private var pendingResponse: CompletableDeferred<Boolean>? = null

    /** 优先使用调用方已缓存的未读通知；没有则自己读通知列表。 */
    suspend fun present(
        notification: NotificationInfo? = null,
        onRead: (() -> Unit)? = null,
        onNavigate: ((AppRoute) -> Unit)? = null,
    ) {
        val requestOwner = synchronized(lock) {
            val current = session.currentIdentity
            if (isPresenting || current == null) return
            isPresenting = true
            current
        }

        try {
            val target = notification ?: try {
                loadLatestUnread()
            } catch (e: CancellationException) {
                if (!coroutineContext.isActive) throw e
                null
            } catch (_: Throwable) {
                null
            }

            // 读取期间退出或切号时，旧账号的提醒不能弹给新身份。
            if (target == null || session.currentIdentity != requestOwner) return

            var rollover = HonorWallRules.seasonRollover(target, allowReport = onNavigate != null)
            val route = reportRoute(rollover.reportUrl)
            // 回顾地址解析不出报告页时不能给「查看回顾」，否则点了没有去处。
            if (route == null && onNavigate != null) {
                rollover = HonorWallRules.seasonRollover(target, allowReport = false)
            }

            val deferred = CompletableDeferred<Boolean>()
            synchronized(lock) {
                pendingResponse = deferred
            }
            _alert.value = SeasonRolloverAlert(
                title = rollover.title,
                content = rollover.content,
                confirmText = rollover.confirmText,
                cancelText = rollover.cancelText,
                showCancel = rollover.showCancel,
                reportRoute = route,
            )

            val confirmed = try {
                deferred.await()
            } catch (e: CancellationException) {
                if (!coroutineContext.isActive) throw e
                return
            } finally {
                synchronized(lock) {
                    if (pendingResponse === deferred) {
                        pendingResponse = null
                    }
                }
                _alert.value = null
            }

            if (session.currentIdentity != requestOwner) return
            try {
                api.markNotificationRead(notificationId = target.id)
            } catch (e: CancellationException) {
                if (!coroutineContext.isActive) throw e
                return
            } catch (_: Throwable) {
                // 标已读失败不影响用户关闭与后续跳转（与 iOS `try? await api.markNotificationRead` 一致）。
            }
            if (session.currentIdentity != requestOwner) return
            onRead?.invoke()
            if (confirmed && route != null) {
                onNavigate?.invoke(route)
            }
        } finally {
            synchronized(lock) {
                isPresenting = false
                pendingResponse = null
            }
            _alert.value = null
        }
    }

    /** 便捷入口：优先读取 [ActivityStore] 缓存的最新换季通知，并在关闭后同步清理本地未读态。 */
    suspend fun check(
        activity: ActivityStore? = null,
        onNavigate: ((AppRoute) -> Unit)? = null,
    ) {
        present(
            notification = activity?.state?.value?.latestSeasonRollover,
            onRead = if (activity != null) {
                {
                    activity.clearLatestSeasonRollover()
                    activity.decrementUnread()
                }
            } else {
                null
            },
            onNavigate = onNavigate,
        )
    }

    /** 关闭弹窗，携带用户是否点了确认；重复调用无效果。 */
    fun respond(confirmed: Boolean) {
        val deferred = synchronized(lock) {
            val current = pendingResponse
            pendingResponse = null
            current
        } ?: return
        _alert.value = null
        deferred.complete(confirmed)
    }

    /** 取消/关闭弹窗（等价于 `respond(confirmed = false)`）。 */
    fun dismiss() {
        respond(confirmed = false)
    }

    /** 点击主按钮打开赛季回顾（等价于 `respond(confirmed = true)`）。 */
    fun openReport() {
        respond(confirmed = true)
    }

    /** 重置弹窗状态；不触发标已读或跳转（适用于身份切换/强行清理场景）。 */
    fun reset() {
        val deferred = synchronized(lock) {
            val current = pendingResponse
            pendingResponse = null
            current
        }
        _alert.value = null
        deferred?.cancel()
    }

    private suspend fun loadLatestUnread(): NotificationInfo? {
        val list = api.latestSeasonRolloverNotifications()
        return HonorWallRules.latestUnreadSeasonRollover(list)
    }

    companion object {
        /** `/subPages/season/report?id=..&game_type=..` → 原生赛季报告路由。 */
        internal fun reportRoute(url: String): AppRoute? {
            if (url.isBlank()) return null
            val uri = runCatching { URI(url) }.getOrNull() ?: return null
            if (uri.path != HonorWallRules.seasonReportPath) return null
            val rawQuery = uri.rawQuery.orEmpty()
            if (rawQuery.isEmpty()) return null
            val params = parseQueryParams(rawQuery)
            val seasonId = params["id"]?.toLongOrNull() ?: return null
            if (seasonId <= 0L) return null
            val parsedGameType = params["game_type"]?.toIntOrNull() ?: 3
            val gameType = if (GameTypeCatalog.isSupported(parsedGameType)) parsedGameType else 3
            return AppRoute.SeasonReport(seasonId = seasonId, gameType = gameType)
        }

        private fun parseQueryParams(rawQuery: String): Map<String, String> {
            val result = LinkedHashMap<String, String>()
            for (pair in rawQuery.split('&')) {
                if (pair.isEmpty()) continue
                val eqIndex = pair.indexOf('=')
                val rawKey = if (eqIndex >= 0) pair.substring(0, eqIndex) else pair
                val rawValue = if (eqIndex >= 0) pair.substring(eqIndex + 1) else ""
                val key = decodeQueryComponent(rawKey)
                val value = decodeQueryComponent(rawValue)
                if (key.isNotEmpty() && !result.containsKey(key)) {
                    result[key] = value
                }
            }
            return result
        }

        private fun decodeQueryComponent(raw: String): String =
            runCatching { URLDecoder.decode(raw, Charsets.UTF_8.name()) }.getOrDefault(raw)
    }
}

/** 换季提醒弹窗宿主：关闭后才标已读，确认且有回顾入口时跳转。 */
@Composable
fun SeasonRolloverAlertHost(
    presenter: SeasonRolloverPresenter,
) {
    val activeAlert by presenter.alert.collectAsState()
    val current = activeAlert ?: return
    val palette = LocalAppPalette.current

    AlertDialog(
        onDismissRequest = { presenter.respond(confirmed = false) },
        containerColor = palette.card,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        title = {
            Text(
                text = current.title,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
        },
        text = {
            Text(
                text = current.content,
                color = palette.textSecondary,
            )
        },
        dismissButton = if (current.showCancel) {
            {
                TextButton(onClick = { presenter.respond(confirmed = false) }) {
                    Text(
                        text = current.cancelText,
                        color = palette.textSecondary,
                    )
                }
            }
        } else {
            null
        },
        confirmButton = {
            TextButton(onClick = { presenter.respond(confirmed = true) }) {
                Text(
                    text = current.confirmText,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.brandStrong,
                )
            }
        },
    )
}
