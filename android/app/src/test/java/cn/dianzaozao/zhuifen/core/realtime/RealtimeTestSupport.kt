package cn.dianzaozao.zhuifen.core.realtime

import java.io.EOFException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.job

/** 可控测试时钟：记录每次睡眠毫秒数，由测试手动放行，避免真实等待。 */
internal class TestRealtimeClock {
    private val lock = Any()
    private val delays = mutableListOf<Long>()
    private val waiters = mutableMapOf<CompletableDeferred<Unit>, Job>()

    val requestedDelays: List<Long>
        get() = synchronized(lock) { delays.toList() }

    /** 已取消但还没来得及退出的睡眠不算：否则旧心跳会被当成刚安排的重连，[releaseAll] 就放错了人。 */
    val pendingCount: Int
        get() = synchronized(lock) { waiters.values.count { it.isActive } }

    suspend fun sleep(delayMs: Long) {
        val gate = CompletableDeferred<Unit>()
        val job = currentCoroutineContext().job
        synchronized(lock) {
            delays.add(delayMs)
            waiters[gate] = job
        }
        try {
            gate.await()
        } finally {
            synchronized(lock) {
                waiters.remove(gate)
            }
        }
    }

    fun releaseAll() {
        val pending = synchronized(lock) {
            val copy = waiters.keys.toList()
            waiters.clear()
            copy
        }
        for (waiter in pending) {
            waiter.complete(Unit)
        }
    }
}

/** 挂起建连的闸门，用于测试同目标在途连接共享。 */
internal class FakeConnectGate {
    private val gate = CompletableDeferred<Unit>()

    suspend fun wait() {
        gate.await()
    }

    fun release() {
        gate.complete(Unit)
    }
}

/** 内存 WebSocket 替身：由测试手动注入下行消息和断连事件。 */
internal class FakeRealtimeSocket : RealtimeSocket {
    private val lock = Any()
    private val incoming = Channel<String>(Channel.UNLIMITED)
    private val _sentTexts = mutableListOf<String>()
    private var _closeCount: Int = 0

    val sentTexts: List<String>
        get() = synchronized(lock) { _sentTexts.toList() }

    val closeCount: Int
        get() = synchronized(lock) { _closeCount }

    override suspend fun send(text: String) {
        synchronized(lock) {
            _sentTexts.add(text)
        }
    }

    override suspend fun receive(): String {
        val result = incoming.receiveCatching()
        if (result.isClosed) {
            throw EOFException("fake socket closed")
        }
        return result.getOrThrow()
    }

    override fun close() {
        synchronized(lock) {
            _closeCount += 1
        }
        incoming.close()
    }

    fun emit(text: String) {
        incoming.trySend(text)
    }

    fun emitClose() {
        incoming.close()
    }
}

/** 内存传输层替身：记录每次建连的 URL 与 socket。 */
internal class FakeRealtimeTransport : RealtimeTransport {
    private val lock = Any()
    private val _urls = mutableListOf<String>()
    private val _sockets = mutableListOf<FakeRealtimeSocket>()

    @Volatile
    var connectError: Throwable? = null

    @Volatile
    var gate: (suspend () -> Unit)? = null

    val urls: List<String>
        get() = synchronized(lock) { _urls.toList() }

    val sockets: List<FakeRealtimeSocket>
        get() = synchronized(lock) { _sockets.toList() }

    override suspend fun connect(url: String): RealtimeSocket {
        synchronized(lock) {
            _urls.add(url)
        }
        gate?.invoke()
        connectError?.let { throw it }
        val socket = FakeRealtimeSocket()
        synchronized(lock) {
            _sockets.add(socket)
        }
        return socket
    }
}

/** 暴露 `onConnected` 与 `onReuse` 计数的测试子类。 */
internal class TestRealtimeConnection(
    transport: RealtimeTransport,
    wsBaseUrl: String = "wss://ws.example.test",
    random: () -> Double = { 0.5 },
    sleep: RealtimeSleep,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : RealtimeConnection(
    transport = transport,
    wsBaseUrl = wsBaseUrl,
    random = random,
    sleep = sleep,
    dispatcher = dispatcher,
) {
    private val countLock = Any()
    private var _connectedCount: Int = 0
    private var _reuseCount: Int = 0

    val connectedCount: Int
        get() = synchronized(countLock) { _connectedCount }

    val reuseCount: Int
        get() = synchronized(countLock) { _reuseCount }

    override fun socketPath(target: RealtimeTarget): String = "/api/test/ws"

    override fun queryItems(target: RealtimeTarget, ticket: String?): List<Pair<String, String>> =
        if (ticket != null) listOf("ticket" to ticket) else emptyList()

    override suspend fun onConnected() {
        synchronized(countLock) { _connectedCount += 1 }
    }

    override suspend fun onReuse() {
        synchronized(countLock) { _reuseCount += 1 }
    }
}

internal suspend fun awaitCondition(
    timeoutMs: Long = 3_000L,
    message: String = "Condition was not satisfied within ${timeoutMs}ms",
    condition: () -> Boolean,
) {
    val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
    while (!condition()) {
        if (System.nanoTime() >= deadline) {
            throw AssertionError(message)
        }
        delay(5L)
    }
}
