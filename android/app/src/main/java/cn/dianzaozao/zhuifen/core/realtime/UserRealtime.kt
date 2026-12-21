package cn.dianzaozao.zhuifen.core.realtime

import cn.dianzaozao.zhuifen.core.config.AppConfiguration
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlin.random.Random

/** `UserWebSocket`：用户级实时通道，只带一次性 `ticket`。 */
class UserRealtime(
    session: SessionStore,
    onSessionInvalid: ((ByteArray?) -> Unit)? = null,
    transport: RealtimeTransport = OkHttpRealtimeTransport(),
    wsBaseUrl: String = AppConfiguration.wsBaseUrl,
    baseReconnectDelayMs: Double = RealtimeReconnect.DEFAULT_BASE_DELAY_MS,
    random: () -> Double = { Random.nextDouble() },
    sleep: RealtimeSleep = { delay(it) },
    ticketIssuer: RealtimeTicketIssuer? = null,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : RealtimeConnection(
    transport = transport,
    wsBaseUrl = wsBaseUrl,
    baseReconnectDelayMs = baseReconnectDelayMs,
    random = random,
    sleep = sleep,
    dispatcher = dispatcher,
) {
    private val genLock = Any()
    private var _authGeneration: Int? = null

    val authGeneration: Int?
        get() = synchronized(genLock) { _authGeneration }

    init {
        sessionInvalidHandler = onSessionInvalid
        this.ticketIssuer = ticketIssuer ?: {
            val response: WSTicketResponse = session.authorizedPost(
                path = "/api/user/ws-ticket",
                body = UserWSTicketRequest(),
            )
            response.ticket
        }
    }

    /** 认证代次变化（切号）时先断开旧连接，再按新代次重连。 */
    suspend fun connect(authGeneration: Int? = null) {
        if (authGeneration != null) {
            val shouldRotate = synchronized(genLock) {
                val current = _authGeneration
                current != null && current != authGeneration
            }
            if (shouldRotate) {
                disconnect()
            }
            synchronized(genLock) {
                _authGeneration = authGeneration
            }
        }
        connectTarget(RealtimeTarget(key = "user"))
    }

    override fun socketPath(target: RealtimeTarget): String = "/api/user/ws"

    override fun queryItems(target: RealtimeTarget, ticket: String?): List<Pair<String, String>> =
        if (ticket != null) listOf("ticket" to ticket) else emptyList()

    override fun disconnect() {
        super.disconnect()
        synchronized(genLock) {
            _authGeneration = null
        }
    }

    @Serializable
    private class UserWSTicketRequest
}
