package cn.dianzaozao.zhuifen.core.realtime

import cn.dianzaozao.zhuifen.core.config.AppConfiguration
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlin.random.Random

/** `MatchWebSocket`：按 `matchId` 连接，查询参数 `match_id` + 一次性 `ticket`（为 Phase 5 实时记分就位）。 */
class MatchRealtime(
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
    private val matchLock = Any()
    private var _matchId: Long? = null
    private var _allowAnonymous: Boolean = false

    val matchId: Long?
        get() = synchronized(matchLock) { _matchId }

    val allowAnonymous: Boolean
        get() = synchronized(matchLock) { _allowAnonymous }

    init {
        sessionInvalidHandler = onSessionInvalid
        this.ticketIssuer = ticketIssuer ?: { target ->
            if (target.allowAnonymous && session.currentIdentity == null) {
                null
            } else {
                val response: WSTicketResponse = session.authorizedPost(
                    path = "/api/match/ws-ticket",
                    body = MatchWSTicketRequest(matchId = target.matchId ?: 0L),
                )
                response.ticket
            }
        }
    }

    suspend fun connect(
        matchId: Long,
        allowAnonymous: Boolean = false,
        force: Boolean = false,
        ticketIssuer: RealtimeTicketIssuer? = null,
    ) {
        synchronized(matchLock) {
            _matchId = matchId
            _allowAnonymous = allowAnonymous
        }
        connectTarget(
            target = RealtimeTarget(
                key = "match:$matchId:$allowAnonymous",
                matchId = matchId,
                allowAnonymous = allowAnonymous,
            ),
            options = RealtimeConnectOptions(
                force = force,
                ticketIssuer = ticketIssuer,
            ),
        )
    }

    override fun socketPath(target: RealtimeTarget): String = "/api/match/ws"

    override fun queryItems(target: RealtimeTarget, ticket: String?): List<Pair<String, String>> = buildList {
        add("match_id" to (target.matchId ?: 0L).toString())
        if (ticket != null) {
            add("ticket" to ticket)
        }
    }

    override suspend fun onConnected() {
        requestSync()
    }

    override suspend fun onReuse() {
        requestSync()
    }

    /** 页面回到前台或复用连接后主动要一次快照。 */
    suspend fun requestSync() {
        send(type = WSMessageType.sync)
    }

    override fun disconnect() {
        super.disconnect()
        synchronized(matchLock) {
            _matchId = null
            _allowAnonymous = false
        }
    }

    @Serializable
    private data class MatchWSTicketRequest(
        val matchId: Long,
    )
}
