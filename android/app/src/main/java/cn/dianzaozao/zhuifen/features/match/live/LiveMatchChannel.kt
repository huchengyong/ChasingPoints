package cn.dianzaozao.zhuifen.features.match.live

import cn.dianzaozao.zhuifen.core.realtime.MatchRealtime
import cn.dianzaozao.zhuifen.core.realtime.RealtimeMessage
import cn.dianzaozao.zhuifen.core.realtime.WSMessageType
import cn.dianzaozao.zhuifen.core.session.SessionStore
import java.util.UUID

/** 实时计分与对局详情依赖的实时通道抽象；测试用替身推进消息，生产实现包装 `MatchRealtime`。 */
interface LiveMatchChannel {
    val isConnected: Boolean
    suspend fun openLive(matchId: Long, allowAnonymous: Boolean)
    suspend fun requestLiveSync()
    fun setLiveActive(active: Boolean)
    fun closeLive()
    fun observeLive(handler: (RealtimeMessage) -> Unit): UUID
    fun stopObservingLive(token: UUID)
}

/** `MatchRealtime` 的 `LiveMatchChannel` 适配器。 */
class MatchRealtimeLiveChannel(
    private val realtime: MatchRealtime,
) : LiveMatchChannel {
    constructor(session: SessionStore) : this(MatchRealtime(session = session))

    override val isConnected: Boolean
        get() = realtime.isConnected

    override suspend fun openLive(matchId: Long, allowAnonymous: Boolean) {
        realtime.connect(matchId = matchId, allowAnonymous = allowAnonymous)
    }

    override suspend fun requestLiveSync() {
        realtime.requestSync()
    }

    override fun setLiveActive(active: Boolean) {
        realtime.setTargetActive(active)
    }

    override fun closeLive() {
        realtime.disconnect()
    }

    override fun observeLive(handler: (RealtimeMessage) -> Unit): UUID =
        realtime.on(WSMessageType.any, handler)

    override fun stopObservingLive(token: UUID) {
        realtime.off(token)
    }
}
