package cn.dianzaozao.zhuifen.features.match.detail

import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.realtime.RealtimeMessage
import cn.dianzaozao.zhuifen.core.realtime.WSMessageType
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.features.match.gear.MatchGearCardModel
import cn.dianzaozao.zhuifen.features.match.live.LiveMatchApi
import cn.dianzaozao.zhuifen.features.match.live.LiveMatchChannel
import cn.dianzaozao.zhuifen.features.match.live.LiveMatchDetailResponse
import cn.dianzaozao.zhuifen.features.match.live.MatchRealtimeLiveChannel
import cn.dianzaozao.zhuifen.features.match.rules.LiveMatchSnapshot
import cn.dianzaozao.zhuifen.features.match.rules.MatchDetailRules
import cn.dianzaozao.zhuifen.features.match.rules.MatchDetailViewData
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * 对局详情（小程序 `matchDetail`）状态模型，1:1 复刻 iOS `MatchDetailModel.swift`：
 * - `mode == "spectate"` 或 `source == "history"` 读公开详情，其余入口读参与者详情；
 * - 进行中的对局连实时通道，比分推送就地更新；九球追分在推送后延迟静默补读得分明细；
 * - 对局结束改为重新读取详情，比分与局记录都来自同一份接口快照。
 */
class MatchDetailModel(
    private val session: SessionStore,
    val matchId: Long,
    val mode: String = "",
    val source: String = "",
    val perspectiveUserId: Long = 0L,
    private val api: LiveMatchApi = LiveMatchApi(session),
    private val channel: LiveMatchChannel = MatchRealtimeLiveChannel(session = session),
    private val refreshDelayMs: () -> Long = { 400L + Random.nextLong(600L) },
    private val sleep: suspend (Long) -> Unit = { ms -> delay(ms) },
    private val backgroundDispatcher: CoroutineDispatcher = Dispatchers.Default,
    initialPhase: Phase = Phase.Loading,
    val skipAutoStart: Boolean = false,
    val preloadedGearModel: MatchGearCardModel? = null,
) {
    sealed interface Phase {
        data object Loading : Phase
        data class Failed(val failure: LoadFailure) : Phase
        data class Loaded(val data: MatchDetailViewData) : Phase
    }

    private val lock = Any()

    private val _phase = MutableStateFlow(initialPhase)
    val phase: StateFlow<Phase> = _phase.asStateFlow()

    private var snapshot: LiveMatchSnapshot? = null
    private var messageToken: UUID? = null
    private var requestToken: Int = 0
    private var refreshToken: Int = 0
    private var refreshJob: Job? = null
    private var backgroundScope: CoroutineScope? = null
    private var isActive: Boolean = false

    val currentPhase: Phase
        get() = _phase.value

    val isSpectate: Boolean
        get() = mode == "spectate"

    /** 分享链接进来的访客：观战模式且未登录时给一条登录引导。 */
    val showsLoginHint: Boolean
        get() = isSpectate && session.currentIdentity == null

    val viewData: MatchDetailViewData?
        get() = (_phase.value as? Phase.Loaded)?.data

    /** 避免页面重组或重复触发二次加载。 */
    suspend fun start() {
        val shouldStart = synchronized(lock) {
            if (isActive) {
                false
            } else {
                isActive = true
                backgroundScope = CoroutineScope(SupervisorJob() + backgroundDispatcher)
                true
            }
        }
        if (!shouldStart) return

        val token = channel.observeLive { message ->
            handle(message)
        }
        synchronized(lock) {
            if (isActive) {
                messageToken = token
            } else {
                channel.stopObservingLive(token)
            }
        }
        load()
    }

    fun stop() {
        val (tokenToRemove, scopeToCancel) = synchronized(lock) {
            isActive = false
            cancelRefreshLocked()
            val token = messageToken
            messageToken = null
            val scope = backgroundScope
            backgroundScope = null
            token to scope
        }
        tokenToRemove?.let { channel.stopObservingLive(it) }
        scopeToCancel?.cancel()
        channel.closeLive()
    }

    suspend fun load() {
        if (matchId <= 0L) {
            _phase.value = Phase.Failed(
                LoadFailure(category = LoadFailure.Category.NOT_FOUND, message = "缺少对局信息"),
            )
            return
        }
        val token = synchronized(lock) {
            requestToken += 1
            cancelRefreshLocked()
            requestToken
        }
        val identity = session.currentIdentity
        _phase.value = Phase.Loading

        try {
            val response = fetch()
            if (!isCurrentRequest(token, identity)) return
            val match = response.match
            if (!response.success || match == null) {
                _phase.value = Phase.Failed(
                    LoadFailure(category = LoadFailure.Category.BUSINESS, message = "暂时无法查看这场对局"),
                )
                return
            }
            apply(match)
            connectIfLive()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            if (!isCurrentRequest(token, identity)) return
            if (error is ApiError && error.kind == ApiError.Kind.CANCELED) return
            _phase.value = Phase.Failed(failureFor(error))
        }
    }

    /** 业务失败（HTTP 200 + `success=false`）不区分不存在 / 非参与者，统一按同一句提示。 */
    private fun failureFor(error: Throwable): LoadFailure {
        if (error is ApiError && error.kind == ApiError.Kind.BUSINESS && error.statusCode == 200) {
            return LoadFailure(category = LoadFailure.Category.BUSINESS, message = "暂时无法查看这场对局")
        }
        return LoadFailure(error)
    }

    private suspend fun fetch(): LiveMatchDetailResponse =
        if (MatchDetailRules.shouldUsePublicMatchDetail(mode = mode, source = source)) {
            api.publicDetail(matchId = matchId)
        } else {
            api.detail(matchId = matchId)
        }

    private fun apply(match: LiveMatchSnapshot) {
        synchronized(lock) {
            snapshot = match
        }
        _phase.value = Phase.Loaded(
            MatchDetailRules.normalize(match = match, perspectiveUserId = perspectiveUserId),
        )
    }

    private suspend fun connectIfLive() {
        val shouldConnect = synchronized(lock) {
            isActive && snapshot?.status == 1 && !channel.isConnected
        }
        if (!shouldConnect) return
        try {
            channel.openLive(matchId = matchId, allowAnonymous = isSpectate)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            // 实时连接失败保留已读到的详情，下次进入页面再连。
        }
    }

    private fun handle(message: RealtimeMessage) {
        when (message.type) {
            WSMessageType.scoreUpdate -> {
                merge(message, isSync = false)
                scheduleRefresh()
            }
            WSMessageType.roundEnd -> {
                merge(message, isSync = false)
                scheduleRefresh()
                // 局记录不在比分推送里，向服务端要一次整场快照补齐。
                val scope = synchronized(lock) { backgroundScope }
                scope?.launch {
                    runCatching { channel.requestLiveSync() }
                }
            }
            WSMessageType.sync -> {
                merge(message, isSync = true)
                scheduleRefresh()
            }
            WSMessageType.matchEnd -> {
                // 结束时比分与局记录以详情接口为准，避免推送与列表短暂不一致。
                val scope = synchronized(lock) {
                    cancelRefreshLocked()
                    backgroundScope
                }
                scope?.launch {
                    refreshSilently()
                }
            }
            else -> Unit
        }
    }

    private fun merge(message: RealtimeMessage, isSync: Boolean) {
        val current = synchronized(lock) { snapshot } ?: return
        val incoming = message.decodePayload<LiveMatchSnapshot>(snapshotJson) ?: return
        apply(MatchDetailRules.mergePush(incoming = incoming, into = current, isSync = isSync))
    }

    /** 只有九球追分的得分构成是页面加载时取的，比分推送后延迟补读，避开大量观战者同时请求。 */
    private fun scheduleRefresh() {
        val scope = synchronized(lock) {
            val current = snapshot
            if (current?.gameType != 2 || current.status != 1) return
            cancelRefreshLocked()
            backgroundScope
        } ?: return

        val delayDuration = refreshDelayMs().coerceAtLeast(0L)
        val job = scope.launch {
            try {
                sleep(delayDuration)
            } catch (_: CancellationException) {
                return@launch
            }
            refreshSilently()
        }
        synchronized(lock) {
            if (isActive) {
                refreshJob = job
            } else {
                job.cancel()
            }
        }
    }

    private fun cancelRefreshLocked() {
        refreshJob?.cancel()
        refreshJob = null
        refreshToken += 1
    }

    /** 不切整页 loading；失败保留旧数据。 */
    private suspend fun refreshSilently() {
        val token = synchronized(lock) {
            if (matchId <= 0L || snapshot == null) return
            refreshToken += 1
            refreshToken
        }
        val identity = session.currentIdentity
        val response = try {
            fetch()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            return
        }
        val stillValid = synchronized(lock) { token == refreshToken } &&
            session.currentIdentity == identity
        val match = response.match
        if (!stillValid || !response.success || match == null) return
        apply(match)
    }

    private fun isCurrentRequest(token: Int, identity: SessionIdentity?): Boolean =
        synchronized(lock) { token == requestToken } && session.currentIdentity == identity

    private object NoopLiveMatchChannel : LiveMatchChannel {
        override val isConnected: Boolean = false
        override suspend fun openLive(matchId: Long, allowAnonymous: Boolean) = Unit
        override suspend fun requestLiveSync() = Unit
        override fun setLiveActive(active: Boolean) = Unit
        override fun closeLive() = Unit
        override fun observeLive(handler: (RealtimeMessage) -> Unit): UUID = UUID.randomUUID()
        override fun stopObservingLive(token: UUID) = Unit
    }

    companion object {
        private val snapshotJson: Json = ApiClient.defaultJson()

        /** 供单元测试与 Robolectric 快照同步预填，不建 WS 连接且不触发网络请求。 */
        fun preloaded(
            session: SessionStore,
            matchId: Long,
            viewData: MatchDetailViewData,
            mode: String = "",
            source: String = "",
            perspectiveUserId: Long = 0L,
            gearModel: MatchGearCardModel? = null,
        ): MatchDetailModel = MatchDetailModel(
            session = session,
            matchId = matchId,
            mode = mode,
            source = source,
            perspectiveUserId = perspectiveUserId,
            channel = NoopLiveMatchChannel,
            initialPhase = Phase.Loaded(viewData),
            skipAutoStart = true,
            preloadedGearModel = gearModel,
        )

        /** 直接从 `LiveMatchSnapshot` 归一化并预填，方便快照测试复用夹具。 */
        fun preloadedSnapshot(
            session: SessionStore,
            matchId: Long,
            snapshot: LiveMatchSnapshot,
            mode: String = "",
            source: String = "",
            perspectiveUserId: Long = 0L,
            gearModel: MatchGearCardModel? = null,
        ): MatchDetailModel = preloaded(
            session = session,
            matchId = matchId,
            viewData = MatchDetailRules.normalize(snapshot, perspectiveUserId = perspectiveUserId),
            mode = mode,
            source = source,
            perspectiveUserId = perspectiveUserId,
            gearModel = gearModel,
        )

        /** 预填失败态。 */
        fun preloadedFailed(
            session: SessionStore,
            matchId: Long,
            failure: LoadFailure,
            mode: String = "",
            source: String = "",
            perspectiveUserId: Long = 0L,
        ): MatchDetailModel = MatchDetailModel(
            session = session,
            matchId = matchId,
            mode = mode,
            source = source,
            perspectiveUserId = perspectiveUserId,
            channel = NoopLiveMatchChannel,
            initialPhase = Phase.Failed(failure),
            skipAutoStart = true,
        )
    }
}
