package cn.dianzaozao.zhuifen.core.realtime

import cn.dianzaozao.zhuifen.core.network.ApiError
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString

/** WebSocket 连接的最小抽象，便于在测试里注入替身。 */
interface RealtimeSocket {
    suspend fun send(text: String)
    suspend fun receive(): String
    fun close()
}

interface RealtimeTransport {
    suspend fun connect(url: String): RealtimeSocket
}

/** 基于 OkHttp WebSocket 的实时传输实现，感知 HTTP 101 握手结果并在取消时主动断开。 */
class OkHttpRealtimeTransport(
    private val okHttpClient: OkHttpClient = defaultOkHttpClient(),
) : RealtimeTransport {
    override suspend fun connect(url: String): RealtimeSocket {
        val request = runCatching {
            Request.Builder().url(url).build()
        }.getOrElse {
            throw RealtimeError("实时连接地址无效")
        }

        val handshake = CompletableDeferred<RealtimeSocket>()
        val incoming = Channel<String>(capacity = Channel.UNLIMITED)
        var socketRef: OkHttpRealtimeSocket? = null

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val socket = socketRef ?: OkHttpRealtimeSocket(webSocket, incoming).also { socketRef = it }
                handshake.complete(socket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                incoming.trySend(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                incoming.trySend(bytes.utf8())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(NORMAL_CLOSURE_CODE, null)
                val closeError = RealtimeError("实时连接已关闭")
                handshake.completeExceptionally(closeError)
                incoming.close(closeError)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                val closeError = RealtimeError("实时连接已关闭")
                handshake.completeExceptionally(closeError)
                incoming.close(closeError)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val failure: Throwable = if (response != null && response.code != 101) {
                    ApiError(
                        message = "实时连接握手失败",
                        statusCode = response.code,
                        reason = null,
                    )
                } else {
                    t
                }
                handshake.completeExceptionally(failure)
                incoming.close(failure)
            }
        }

        val webSocket = okHttpClient.newWebSocket(request, listener)
        socketRef = OkHttpRealtimeSocket(webSocket, incoming)

        return try {
            handshake.await()
        } catch (error: Throwable) {
            webSocket.cancel()
            incoming.close(error)
            throw error
        }
    }

    companion object {
        private const val NORMAL_CLOSURE_CODE = 1000

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}

private class OkHttpRealtimeSocket(
    private val webSocket: WebSocket,
    private val incoming: Channel<String>,
) : RealtimeSocket {
    override suspend fun send(text: String) {
        if (!webSocket.send(text)) {
            throw RealtimeError("实时连接已关闭")
        }
    }

    override suspend fun receive(): String = try {
        incoming.receive()
    } catch (_: ClosedReceiveChannelException) {
        throw RealtimeError("实时连接已关闭")
    }

    override fun close() {
        webSocket.close(1000, null)
        incoming.close(RealtimeError("实时连接已关闭"))
    }
}
