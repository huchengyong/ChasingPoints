package cn.dianzaozao.zhuifen.core.realtime

import cn.dianzaozao.zhuifen.core.network.ApiError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 对齐 iOS `RealtimeReconnectTests.swift` 与小程序 `websocket-reconnect.test.mjs`。 */
class RealtimeReconnectTest {

    @Test
    fun reconnectDelayGrowsExponentiallyWithJitterAndCapsAtSixtySeconds() {
        assertEquals(3_000, RealtimeReconnect.calculateReconnectDelay(attempt = 1, random = { 0.5 }))
        assertEquals(6_000, RealtimeReconnect.calculateReconnectDelay(attempt = 2, random = { 0.5 }))
        assertEquals(60_000, RealtimeReconnect.calculateReconnectDelay(attempt = 6, random = { 0.5 }))
        assertEquals(60_000, RealtimeReconnect.calculateReconnectDelay(attempt = 6, random = { 1.0 }))
        assertEquals(9_600, RealtimeReconnect.calculateReconnectDelay(attempt = 3, random = { 0.0 }))
        assertEquals(14_400, RealtimeReconnect.calculateReconnectDelay(attempt = 3, random = { 1.0 }))
    }

    @Test
    fun reconnectPolicyStopsOnlyForLifecycleAndAuthTerminalConditions() {
        assertEquals(
            ReconnectDecision(allow = true, reason = ReconnectDecision.Reason.RECOVERABLE),
            RealtimeReconnect.shouldReconnectWebSocket(),
        )
        assertEquals(
            ReconnectDecision(allow = false, reason = ReconnectDecision.Reason.MANUAL_DISCONNECT),
            RealtimeReconnect.shouldReconnectWebSocket(manualDisconnect = true),
        )
        assertEquals(
            ReconnectDecision(allow = false, reason = ReconnectDecision.Reason.BACKGROUND),
            RealtimeReconnect.shouldReconnectWebSocket(foreground = false),
        )
        assertEquals(
            ReconnectDecision(allow = false, reason = ReconnectDecision.Reason.OFFLINE),
            RealtimeReconnect.shouldReconnectWebSocket(online = false),
        )
        assertEquals(
            ReconnectDecision(allow = false, reason = ReconnectDecision.Reason.SESSION_INVALID),
            RealtimeReconnect.shouldReconnectWebSocket(sessionInvalid = true),
        )
        assertEquals(
            ReconnectDecision(allow = false, reason = ReconnectDecision.Reason.PERMISSION_DENIED),
            RealtimeReconnect.shouldReconnectWebSocket(permissionDenied = true),
        )
        assertEquals(
            ReconnectDecision(allow = false, reason = ReconnectDecision.Reason.TARGET_INACTIVE),
            RealtimeReconnect.shouldReconnectWebSocket(targetActive = false),
        )
    }

    @Test
    fun ticketErrorsPreserveSessionAndPermissionTerminalBoundaries() {
        assertEquals(
            WebSocketFailureCategory.SESSION_INVALID,
            RealtimeReconnect.classifyWebSocketFailure(
                RealtimeFailure(category = RealtimeFailure.Kind.SESSION, statusCode = 401),
            ),
        )
        assertEquals(
            WebSocketFailureCategory.PERMISSION_DENIED,
            RealtimeReconnect.classifyWebSocketFailure(
                RealtimeFailure(category = RealtimeFailure.Kind.FORBIDDEN, statusCode = 403),
            ),
        )
        assertEquals(
            WebSocketFailureCategory.RECOVERABLE,
            RealtimeReconnect.classifyWebSocketFailure(
                RealtimeFailure(category = RealtimeFailure.Kind.NETWORK),
            ),
        )
        assertEquals(
            WebSocketFailureCategory.RECOVERABLE,
            RealtimeReconnect.classifyWebSocketFailure(
                RealtimeFailure(statusCode = 503),
            ),
        )
        assertEquals(
            ReconnectDecision(allow = false, reason = ReconnectDecision.Reason.SESSION_INVALID),
            RealtimeReconnect.shouldReconnectWebSocket(
                error = RealtimeFailure(reason = "SESSION_INVALID"),
            ),
        )
    }

    @Test
    fun connectionGenerationRejectsObsoleteCallbacks() {
        val first = RealtimeReconnect.nextConnectionGeneration()
        val second = RealtimeReconnect.nextConnectionGeneration(first)
        assertFalse(RealtimeReconnect.isCurrentConnectionGeneration(second, first))
        assertTrue(RealtimeReconnect.isCurrentConnectionGeneration(second, second))
    }

    @Test
    fun apiErrorMapsToFailureCategory() {
        val unauthorized = RealtimeFailure.from(
            ApiError(message = "x", statusCode = 401, kind = ApiError.Kind.UNAUTHORIZED),
        )
        assertEquals(
            WebSocketFailureCategory.SESSION_INVALID,
            RealtimeReconnect.classifyWebSocketFailure(unauthorized),
        )

        val forbidden = RealtimeFailure.from(
            ApiError(message = "x", statusCode = 403, kind = ApiError.Kind.SERVER),
        )
        assertEquals(
            WebSocketFailureCategory.PERMISSION_DENIED,
            RealtimeReconnect.classifyWebSocketFailure(forbidden),
        )

        val network = RealtimeFailure.from(
            ApiError(message = "x", kind = ApiError.Kind.NETWORK),
        )
        assertEquals(
            WebSocketFailureCategory.RECOVERABLE,
            RealtimeReconnect.classifyWebSocketFailure(network),
        )
    }
}
