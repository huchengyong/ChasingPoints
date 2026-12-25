package cn.dianzaozao.zhuifen.core.realtime

import cn.dianzaozao.zhuifen.core.config.AppConfiguration
import cn.dianzaozao.zhuifen.core.network.ApiClient
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.random.Random

/** 票据签发方：返回 null 表示该目标允许匿名连接、无需票据。 */
typealias RealtimeTicketIssuer = suspend (RealtimeTarget) -> String?

/** 可注入的睡眠（单位毫秒），测试用可控时钟替换，避免真实等待。 */
typealias RealtimeSleep = suspend (Long) -> Unit

data class RealtimeTarget(
    val key: String,
    val matchId: Long? = null,
    val allowAnonymous: Boolean = false,
)

data class RealtimeConnectOptions(
    val force: Boolean = false,
    val reconnect: Boolean = false,
    val ticketIssuer: RealtimeTicketIssuer? = null,
)

class RealtimeError(
    override val message: String,
) : Exception(message)

/** `uniapp/utils/websocket.js` 基类 `ManagedWebSocket` 与 iOS `RealtimeConnection.swift` 的原生实现。 */
open class RealtimeConnection(
    private val transport: RealtimeTransport = OkHttpRealtimeTransport(),
    private val wsBaseUrl: String = AppConfiguration.wsBaseUrl,
    private val baseReconnectDelayMs: Double = RealtimeReconnect.DEFAULT_BASE_DELAY_MS,
    private val random: () -> Double = { Random.nextDouble() },
    private val sleep: RealtimeSleep = { delay(it) },
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    enum class State(val rawValue: String) {
        IDLE("idle"),
        CONNECTING("connecting"),
        OPEN("open"),
        RECONNECTING("reconnecting"),
        CLOSED("closed"),
        ERROR("error"),
    }

    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val json = ApiClient.defaultJson()

    private var _state: State = State.IDLE
    private var _reconnectAttempts: Int = 0
    private var _isConnecting: Boolean = false
    private var _manualDisconnect: Boolean = false
    private var _connectionGeneration: Int = 0
    private var _target: RealtimeTarget? = null
    private var _targetActive: Boolean = false
    private var _foreground: Boolean = true
    private var _online: Boolean = true
    private var _sessionInvalid: Boolean = false
    private var _permissionDenied: Boolean = false

    private var _ticketIssuer: RealtimeTicketIssuer? = null
    private var _sessionInvalidHandler: ((ByteArray?) -> Unit)? = null
    private var _reconnectedHandler: (() -> Unit)? = null

    private var socket: RealtimeSocket? = null
    private var pendingConnect: Deferred<Unit>? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var receiveJob: Job? = null
    private var sessionInvalidNotified: Boolean = false
    private val messageHandlers = LinkedHashMap<String, LinkedHashMap<UUID, (RealtimeMessage) -> Unit>>()

    val state: State get() = synchronized(lock) { _state }
    val reconnectAttempts: Int get() = synchronized(lock) { _reconnectAttempts }
    val isConnecting: Boolean get() = synchronized(lock) { _isConnecting }
    val manualDisconnect: Boolean get() = synchronized(lock) { _manualDisconnect }
    val connectionGeneration: Int get() = synchronized(lock) { _connectionGeneration }
    val target: RealtimeTarget? get() = synchronized(lock) { _target }
    val targetActive: Boolean get() = synchronized(lock) { _targetActive }
    val foreground: Boolean get() = synchronized(lock) { _foreground }
    val online: Boolean get() = synchronized(lock) { _online }
    val sessionInvalid: Boolean get() = synchronized(lock) { _sessionInvalid }
    val permissionDenied: Boolean get() = synchronized(lock) { _permissionDenied }

    var ticketIssuer: RealtimeTicketIssuer?
        get() = synchronized(lock) { _ticketIssuer }
        set(value) = synchronized(lock) { _ticketIssuer = value }

    var sessionInvalidHandler: ((ByteArray?) -> Unit)?
        get() = synchronized(lock) { _sessionInvalidHandler }
        set(value) = synchronized(lock) { _sessionInvalidHandler = value }

    /** 同一通道断开后重新连上时触发：断线期间的推送不会补发，由上层补读。 */
    var reconnectedHandler: (() -> Unit)?
        get() = synchronized(lock) { _reconnectedHandler }
        set(value) = synchronized(lock) { _reconnectedHandler = value }

    val isConnected: Boolean
        get() = synchronized(lock) { _state == State.OPEN && socket != null }

    // 连接

    /** 同一目标已连接时复用并触发 `onReuse`；连接中则共享同一个在途连接。 */
    suspend fun connectTarget(
        target: RealtimeTarget,
        options: RealtimeConnectOptions = RealtimeConnectOptions(),
    ) {
        var reuseOpen = false
        var sharedConnect: Deferred<Unit>? = null
        var socketToClose: RealtimeSocket? = null
        var newConnect: Deferred<Unit>? = null

        synchronized(lock) {
            val sameTarget = _target?.key == target.key
            if (socket != null && _state == State.OPEN && sameTarget) {
                reuseOpen = true
                return@synchronized
            }
            if (_isConnecting && sameTarget && pendingConnect != null) {
                sharedConnect = pendingConnect
                return@synchronized
            }
            if (_isConnecting || socket != null) {
                socketToClose = cancelConnectionLocked(clearTarget = false, nextState = State.CLOSED)
            }

            if (!sameTarget || options.force) {
                _sessionInvalid = false
                _permissionDenied = false
                sessionInvalidNotified = false
            }
            if (!options.reconnect) {
                _manualDisconnect = false
            }

            _target = target
            _targetActive = true
            val decision = reconnectDecisionLocked()
            if (!decision.allow) {
                _state = State.CLOSED
                throw RealtimeError("实时连接暂不可恢复：${decision.reason.rawValue}")
            }

            clearReconnectTimerLocked()
            stopHeartbeatLocked()
            _isConnecting = true
            _state = if (_reconnectAttempts > 0) State.RECONNECTING else State.CONNECTING
            _connectionGeneration = RealtimeReconnect.nextConnectionGeneration(_connectionGeneration)
            val generation = _connectionGeneration

            val deferred = scope.async {
                // 主动断开会清空 target，所以目标没变就说明是同一通道的重连（含首次连接失败后的重试）。
                openConnection(
                    target = target,
                    generation = generation,
                    issuer = options.ticketIssuer,
                    reconnected = sameTarget,
                )
            }
            pendingConnect = deferred
            newConnect = deferred
        }

        socketToClose?.close()

        if (reuseOpen) {
            onReuse()
            return
        }
        sharedConnect?.let {
            it.await()
            return
        }
        newConnect?.await()
    }

    private suspend fun openConnection(
        target: RealtimeTarget,
        generation: Int,
        issuer: RealtimeTicketIssuer?,
        reconnected: Boolean,
    ) {
        try {
            val ticket = resolveTicket(target = target, issuer = issuer)
            if (!isActiveGeneration(generation)) {
                throw RealtimeError("实时连接已替换")
            }

            val url = makeSocketUrl(target = target, ticket = ticket)
            val newSocket = transport.connect(url = url)
            val accepted = synchronized(lock) {
                if (!isCurrentGenerationLocked(generation) || _manualDisconnect) {
                    false
                } else {
                    socket = newSocket
                    _isConnecting = false
                    _state = State.OPEN
                    _reconnectAttempts = 0
                    startHeartbeatLocked(newSocket, generation)
                    true
                }
            }
            if (!accepted) {
                newSocket.close()
                throw RealtimeError("实时连接已替换")
            }

            onConnected()
            val reconnectedCallback = synchronized(lock) {
                if (isCurrentSocketLocked(newSocket, generation)) {
                    startReceiveLoopLocked(newSocket, generation)
                }
                if (isCurrentGenerationLocked(generation)) {
                    pendingConnect = null
                    _reconnectedHandler.takeIf { reconnected }
                } else {
                    null
                }
            }
            reconnectedCallback?.invoke()
        } catch (error: Throwable) {
            val callback = synchronized(lock) {
                if (isCurrentGenerationLocked(generation)) {
                    pendingConnect = null
                    handleConnectionFailureLocked(error, generation)
                } else {
                    null
                }
            }
            callback?.invoke()
            throw error
        }
    }

    private suspend fun resolveTicket(target: RealtimeTarget, issuer: RealtimeTicketIssuer?): String? {
        val resolvedIssuer = issuer ?: ticketIssuer
            ?: throw RealtimeError("实时连接票据服务未初始化")
        val raw = resolvedIssuer(target)
        val ticket = raw?.trim().orEmpty()
        if (ticket.isEmpty()) {
            if (target.allowAnonymous) return null
            throw RealtimeError("实时连接票据无效")
        }
        return ticket
    }

    protected open fun socketPath(target: RealtimeTarget): String = ""

    protected open fun queryItems(target: RealtimeTarget, ticket: String?): List<Pair<String, String>> = emptyList()

    private fun makeSocketUrl(target: RealtimeTarget, ticket: String?): String {
        val trimmedBase = wsBaseUrl.trim().removeSuffix("/")
        if (trimmedBase.isEmpty()) throw RealtimeError("实时连接地址无效")
        val path = socketPath(target)
        val items = queryItems(target, ticket)
        if (items.isEmpty()) return trimmedBase + path
        val query = items.joinToString("&") { (key, value) ->
            "${percentEncode(key)}=${percentEncode(value)}"
        }
        return "$trimmedBase$path?$query"
    }

    // 收消息

    private fun startReceiveLoopLocked(targetSocket: RealtimeSocket, generation: Int) {
        receiveJob?.cancel()
        receiveJob = scope.launch {
            while (isActive) {
                val text = try {
                    targetSocket.receive()
                } catch (_: Throwable) {
                    handleSocketClosed(targetSocket, generation)
                    return@launch
                }
                val stillCurrent = synchronized(lock) {
                    isCurrentSocketLocked(targetSocket, generation)
                }
                if (!stillCurrent) return@launch
                handleMessage(text)
            }
        }
    }

    private fun handleMessage(text: String) {
        val message = RealtimeMessage.parse(text) ?: return
        var sessionCallback: (() -> Unit)? = null
        val handlersToInvoke: List<(RealtimeMessage) -> Unit>

        synchronized(lock) {
            if (message.type == WSMessageType.sessionInvalid) {
                val payload = message.payload
                val signal = payload?.let {
                    runCatching { json.decodeFromString<SessionInvalidSignal>(it.decodeToString()) }.getOrNull()
                }
                if (signal?.reason == "SESSION_INVALID") {
                    _sessionInvalid = true
                    clearReconnectTimerLocked()
                    stopHeartbeatLocked()
                    _state = State.CLOSED
                    sessionCallback = prepareSessionInvalidCallbackLocked(payload)
                }
            }

            val exact = messageHandlers[message.type]?.values?.toList().orEmpty()
            val wildcard = messageHandlers[WSMessageType.any]?.values?.toList().orEmpty()
            handlersToInvoke = exact + wildcard
        }

        sessionCallback?.invoke()
        for (handler in handlersToInvoke) {
            handler(message)
        }
    }

    fun on(type: String, handler: (RealtimeMessage) -> Unit): UUID {
        val id = UUID.randomUUID()
        synchronized(lock) {
            val map = messageHandlers.getOrPut(type) { LinkedHashMap() }
            map[id] = handler
        }
        return id
    }

    fun off(type: String, id: UUID) {
        synchronized(lock) {
            messageHandlers[type]?.remove(id)
        }
    }

    fun off(id: UUID) {
        synchronized(lock) {
            for (handlers in messageHandlers.values) {
                handlers.remove(id)
            }
        }
    }

    // 发消息

    /** 未连接时静默丢弃，与 JS / iOS 行为一致。 */
    suspend fun send(jsonObject: JsonObject) {
        val activeSocket = synchronized(lock) {
            if (_state == State.OPEN) socket else null
        } ?: return
        runCatching {
            activeSocket.send(jsonObject.toString())
        }
    }

    suspend fun send(type: String) {
        send(JsonObject(mapOf("type" to JsonPrimitive(type))))
    }

    // 心跳

    private fun startHeartbeatLocked(targetSocket: RealtimeSocket, generation: Int) {
        stopHeartbeatLocked()
        heartbeatJob = scope.launch {
            while (isActive) {
                try {
                    sleep(HEARTBEAT_INTERVAL_MS)
                } catch (_: CancellationException) {
                    return@launch
                } catch (_: Throwable) {
                    return@launch
                }
                val canPing = synchronized(lock) {
                    isCurrentSocketLocked(targetSocket, generation) && _state == State.OPEN
                }
                if (!canPing) return@launch
                send(type = WSMessageType.ping)
            }
        }
    }

    private fun stopHeartbeatLocked() {
        heartbeatJob?.cancel()
        heartbeatJob = null
    }

    // 失败与重连

    private fun handleConnectionFailureLocked(error: Throwable, generation: Int): (() -> Unit)? {
        if (!isCurrentGenerationLocked(generation)) return null
        stopHeartbeatLocked()
        _isConnecting = false
        socket = null
        _state = State.ERROR

        val failure = RealtimeFailure.from(error)
        val category = RealtimeReconnect.classifyWebSocketFailure(failure)
        _sessionInvalid = category == WebSocketFailureCategory.SESSION_INVALID
        _permissionDenied = category == WebSocketFailureCategory.PERMISSION_DENIED
        val callback = if (category == WebSocketFailureCategory.SESSION_INVALID) {
            prepareSessionInvalidCallbackLocked(null)
        } else {
            null
        }
        scheduleReconnectLocked(failure)
        return callback
    }

    private fun handleSocketClosed(closedSocket: RealtimeSocket, generation: Int) {
        synchronized(lock) {
            if (!isCurrentSocketLocked(closedSocket, generation)) return
            stopHeartbeatLocked()
            _isConnecting = false
            socket = null
            _state = State.CLOSED
            scheduleReconnectLocked(null)
        }
    }

    private fun scheduleReconnectLocked(failure: RealtimeFailure?) {
        val decision = reconnectDecisionLocked(error = failure)
        val activeTarget = _target
        if (!decision.allow || reconnectJob != null || _isConnecting || activeTarget == null) return

        val generation = _connectionGeneration
        _reconnectAttempts += 1
        _state = State.RECONNECTING
        val delayMs = RealtimeReconnect.calculateReconnectDelay(
            attempt = _reconnectAttempts,
            baseDelayMs = baseReconnectDelayMs,
            random = random,
        ).toLong()

        reconnectJob = scope.launch {
            try {
                sleep(delayMs)
            } catch (_: CancellationException) {
                return@launch
            } catch (_: Throwable) {
                return@launch
            }
            val shouldConnect = synchronized(lock) {
                reconnectJob = null
                isCurrentGenerationLocked(generation) &&
                    _target == activeTarget &&
                    reconnectDecisionLocked().allow
            }
            if (!shouldConnect) return@launch
            runCatching {
                connectTarget(activeTarget, RealtimeConnectOptions(reconnect = true))
            }
        }
    }

    private fun clearReconnectTimerLocked() {
        reconnectJob?.cancel()
        reconnectJob = null
    }

    private fun prepareSessionInvalidCallbackLocked(payload: ByteArray?): (() -> Unit)? {
        if (sessionInvalidNotified) return null
        sessionInvalidNotified = true
        val handler = _sessionInvalidHandler ?: return null
        return { handler(payload) }
    }

    fun reconnectDecision(error: RealtimeFailure? = null): ReconnectDecision =
        synchronized(lock) { reconnectDecisionLocked(error) }

    private fun reconnectDecisionLocked(error: RealtimeFailure? = null): ReconnectDecision =
        RealtimeReconnect.shouldReconnectWebSocket(
            manualDisconnect = _manualDisconnect,
            foreground = _foreground,
            online = _online,
            sessionInvalid = _sessionInvalid,
            permissionDenied = _permissionDenied,
            targetActive = _targetActive && _target != null,
            error = error,
        )

    private fun isActiveGeneration(generation: Int): Boolean =
        synchronized(lock) { isCurrentGenerationLocked(generation) && !_manualDisconnect }

    private fun isCurrentGenerationLocked(generation: Int): Boolean =
        RealtimeReconnect.isCurrentConnectionGeneration(_connectionGeneration, generation)

    private fun isCurrentSocketLocked(candidate: RealtimeSocket, generation: Int): Boolean =
        socket === candidate && isCurrentGenerationLocked(generation)

    // 生命周期

    fun setForeground(value: Boolean) {
        val changed = synchronized(lock) {
            if (_foreground == value) return
            _foreground = value
            true
        }
        if (!changed) return
        if (value) resumeConnection() else pauseConnection()
    }

    fun setNetworkOnline(value: Boolean) {
        val changed = synchronized(lock) {
            if (_online == value) return
            _online = value
            true
        }
        if (!changed) return
        if (value) resumeConnection() else pauseConnection()
    }

    fun setTargetActive(value: Boolean) {
        val changed = synchronized(lock) {
            if (_targetActive == value) return
            _targetActive = value
            true
        }
        if (!changed) return
        if (value) resumeConnection() else pauseConnection()
    }

    fun pauseConnection() {
        val toClose = synchronized(lock) {
            cancelConnectionLocked(clearTarget = false, nextState = State.CLOSED)
        }
        toClose?.close()
    }

    fun resumeConnection() {
        val activeTarget = synchronized(lock) {
            val currentTarget = _target ?: return
            if (!reconnectDecisionLocked().allow) return
            currentTarget
        }
        scope.launch {
            runCatching {
                connectTarget(activeTarget, RealtimeConnectOptions(reconnect = true))
            }
        }
    }

    open fun disconnect() {
        val toClose = synchronized(lock) {
            _manualDisconnect = true
            _targetActive = false
            _reconnectAttempts = 0
            _sessionInvalid = false
            _permissionDenied = false
            sessionInvalidNotified = false
            cancelConnectionLocked(clearTarget = true, nextState = State.IDLE)
        }
        toClose?.close()
    }

    private fun cancelConnectionLocked(clearTarget: Boolean, nextState: State): RealtimeSocket? {
        val activeSocket = socket
        // 代次递增后，旧 socket 的迟到回调与消息一律失效。
        _connectionGeneration = RealtimeReconnect.nextConnectionGeneration(_connectionGeneration)
        socket = null
        pendingConnect?.cancel()
        pendingConnect = null
        receiveJob?.cancel()
        receiveJob = null
        clearReconnectTimerLocked()
        stopHeartbeatLocked()
        _isConnecting = false
        _state = nextState
        if (clearTarget) {
            _target = null
            _targetActive = false
        }
        return activeSocket
    }

    // 子类扩展点

    protected open suspend fun onConnected() {}

    protected open suspend fun onReuse() {}

    @Serializable
    private data class SessionInvalidSignal(
        val reason: String? = null,
    )

    companion object {
        const val HEARTBEAT_INTERVAL_MS: Long = 30_000L

        private fun percentEncode(value: String): String {
            val bytes = value.encodeToByteArray()
            val sb = StringBuilder(bytes.size)
            for (b in bytes) {
                val c = b.toInt() and 0xFF
                val unreserved = (c in 'A'.code..'Z'.code) ||
                    (c in 'a'.code..'z'.code) ||
                    (c in '0'.code..'9'.code) ||
                    c == '-'.code || c == '.'.code || c == '_'.code || c == '~'.code
                if (unreserved) {
                    sb.append(c.toChar())
                } else {
                    sb.append('%')
                    sb.append(HEX_DIGITS[c ushr 4])
                    sb.append(HEX_DIGITS[c and 0x0F])
                }
            }
            return sb.toString()
        }

        private const val HEX_DIGITS = "0123456789ABCDEF"
    }
}

/** `POST /api/match/ws-ticket`、`POST /api/user/ws-ticket` 的响应。 */
@Serializable
data class WSTicketResponse(
    val success: Boolean? = null,
    val ticket: String = "",
)
