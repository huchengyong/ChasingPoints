package cn.dianzaozao.zhuifen.core.realtime

import cn.dianzaozao.zhuifen.core.network.ApiError
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

/** 实时连接失败分类：与 `uniapp/utils/websocket-reconnect.js` 和 iOS `RealtimeReconnect.swift` 逐字对应。 */
enum class WebSocketFailureCategory(val rawValue: String) {
    SESSION_INVALID("session-invalid"),
    PERMISSION_DENIED("permission-denied"),
    RECOVERABLE("recoverable"),
}

/** 失败信息的原生形态，替代 JS 里结构不固定的 error 对象。 */
data class RealtimeFailure(
    val category: Kind? = null,
    val statusCode: Int? = null,
    val reason: String? = null,
) {
    enum class Kind(val rawValue: String) {
        SESSION("session"),
        FORBIDDEN("forbidden"),
        NETWORK("network"),
    }

    companion object {
        fun from(error: Throwable): RealtimeFailure {
            if (error is ApiError) {
                val kind = when {
                    error.kind == ApiError.Kind.SESSION_INVALID -> Kind.SESSION
                    error.statusCode == 403 -> Kind.FORBIDDEN
                    error.kind == ApiError.Kind.NETWORK -> Kind.NETWORK
                    else -> null
                }
                return RealtimeFailure(
                    category = kind,
                    statusCode = error.statusCode,
                    reason = error.reason,
                )
            }
            if (error is IOException) {
                return RealtimeFailure(category = Kind.NETWORK)
            }
            return RealtimeFailure()
        }
    }
}

data class ReconnectDecision(
    val allow: Boolean,
    val reason: Reason,
) {
    enum class Reason(val rawValue: String) {
        MANUAL_DISCONNECT("manual-disconnect"),
        BACKGROUND("background"),
        OFFLINE("offline"),
        SESSION_INVALID("session-invalid"),
        PERMISSION_DENIED("permission-denied"),
        TARGET_INACTIVE("target-inactive"),
        RECOVERABLE("recoverable"),
    }
}

object RealtimeReconnect {
    const val DEFAULT_BASE_DELAY_MS: Double = 3000.0
    const val DEFAULT_MAX_DELAY_MS: Double = 60000.0
    const val DEFAULT_JITTER_RATIO: Double = 0.2

    fun classifyWebSocketFailure(failure: RealtimeFailure? = null): WebSocketFailureCategory {
        val statusCode = failure?.statusCode ?: 0
        val category = failure?.category?.rawValue?.lowercase().orEmpty()
        val reason = failure?.reason.orEmpty().uppercase()

        if (category == "session" || statusCode == 401 || reason == "SESSION_INVALID") {
            return WebSocketFailureCategory.SESSION_INVALID
        }
        if (category == "forbidden" || statusCode == 403 || reason == "FORBIDDEN") {
            return WebSocketFailureCategory.PERMISSION_DENIED
        }
        return WebSocketFailureCategory.RECOVERABLE
    }

    /** 指数退避 + 抖动，单位毫秒。随机数可注入，便于测试复现。 */
    fun calculateReconnectDelay(
        attempt: Int,
        baseDelayMs: Double = DEFAULT_BASE_DELAY_MS,
        maxDelayMs: Double = DEFAULT_MAX_DELAY_MS,
        jitterRatio: Double = DEFAULT_JITTER_RATIO,
        random: () -> Double = { Random.nextDouble() },
    ): Int {
        val safeAttempt = max(1, attempt)
        val safeBase = max(0.0, if (baseDelayMs == 0.0) DEFAULT_BASE_DELAY_MS else baseDelayMs)
        val safeMax = max(safeBase, if (maxDelayMs == 0.0) DEFAULT_MAX_DELAY_MS else maxDelayMs)
        val capped = min(safeMax, safeBase * 2.0.pow((safeAttempt - 1).toDouble()))
        val safeJitter = max(0.0, min(1.0, jitterRatio))
        val jitter = capped * safeJitter * (random() * 2.0 - 1.0)
        val clamped = max(0.0, min(safeMax, (capped + jitter).roundToInt().toDouble()))
        return clamped.toInt()
    }

    fun shouldReconnectWebSocket(
        manualDisconnect: Boolean = false,
        foreground: Boolean = true,
        online: Boolean = true,
        sessionInvalid: Boolean = false,
        permissionDenied: Boolean = false,
        targetActive: Boolean = true,
        error: RealtimeFailure? = null,
    ): ReconnectDecision {
        val failure = classifyWebSocketFailure(error)
        if (manualDisconnect) return ReconnectDecision(allow = false, reason = ReconnectDecision.Reason.MANUAL_DISCONNECT)
        if (!foreground) return ReconnectDecision(allow = false, reason = ReconnectDecision.Reason.BACKGROUND)
        if (!online) return ReconnectDecision(allow = false, reason = ReconnectDecision.Reason.OFFLINE)
        if (sessionInvalid || failure == WebSocketFailureCategory.SESSION_INVALID) {
            return ReconnectDecision(allow = false, reason = ReconnectDecision.Reason.SESSION_INVALID)
        }
        if (permissionDenied || failure == WebSocketFailureCategory.PERMISSION_DENIED) {
            return ReconnectDecision(allow = false, reason = ReconnectDecision.Reason.PERMISSION_DENIED)
        }
        if (!targetActive) return ReconnectDecision(allow = false, reason = ReconnectDecision.Reason.TARGET_INACTIVE)
        return ReconnectDecision(allow = true, reason = ReconnectDecision.Reason.RECOVERABLE)
    }

    fun nextConnectionGeneration(currentGeneration: Int = 0): Int =
        max(0, currentGeneration) + 1

    fun isCurrentConnectionGeneration(currentGeneration: Int, callbackGeneration: Int): Boolean =
        currentGeneration == callbackGeneration
}
