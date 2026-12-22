package cn.dianzaozao.zhuifen.features.match.replay

import cn.dianzaozao.zhuifen.core.config.AppFlags
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.features.match.rules.MatchReplayResponse
import cn.dianzaozao.zhuifen.features.match.rules.MemberReplayView
import cn.dianzaozao.zhuifen.features.match.rules.ReplayView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 单场复盘（小程序 `matchReplay`）状态模型，1:1 复刻 iOS `MatchReplayModel.swift`：
 * - 会员权益读取，结果绑定发起时的会话身份；
 * - 服务端对不存在、未完成、非参与者统一返回 `success=false`，不区分原因；
 * - 已有内容时刷新失败只提示，不清空旧复盘。
 */
class MatchReplayModel(
    private val session: SessionStore,
    val matchId: Long,
    private val api: MatchReplayApi = MatchReplayApi(session),
    private val canShowPurchase: () -> Boolean = { AppFlags.canShowPaidMembershipEntry },
    initialState: MatchReplayState = MatchReplayState(),
    val skipAutoLoad: Boolean = false,
) {
    sealed interface Phase {
        data object Loading : Phase
        data class Failed(val failure: LoadFailure) : Phase
        data class Loaded(val view: ReplayView) : Phase
    }

    data class MatchReplayState(
        val phase: Phase = Phase.Loading,
        val refreshFailure: LoadFailure? = null,
    )

    private val lock = Any()
    private var requestToken: Int = 0

    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<MatchReplayState> = _state.asStateFlow()

    val phase: Phase
        get() = _state.value.phase

    val refreshFailure: LoadFailure?
        get() = _state.value.refreshFailure

    val view: ReplayView?
        get() = (_state.value.phase as? Phase.Loaded)?.view

    suspend fun load() {
        if (matchId <= 0L) {
            _state.value = MatchReplayState(
                phase = Phase.Failed(
                    LoadFailure(category = LoadFailure.Category.NOT_FOUND, message = "缺少对局信息"),
                ),
                refreshFailure = null,
            )
            return
        }
        val identity = session.currentIdentity ?: return
        val token = synchronized(lock) {
            requestToken += 1
            requestToken
        }
        val isRefresh = view != null
        if (isRefresh) {
            _state.update { it.copy(refreshFailure = null) }
        } else {
            _state.value = MatchReplayState(phase = Phase.Loading, refreshFailure = null)
        }

        try {
            val response = api.replay(matchId = matchId)
            if (!isCurrent(token, identity)) return
            if (!response.success) {
                throw ApiError(message = "暂时无法查看这场对局的复盘", statusCode = 404)
            }
            val resolved = MemberReplayView.resolveReplayView(
                response = response,
                canShowPurchase = canShowPurchase(),
            )
            _state.value = MatchReplayState(
                phase = Phase.Loaded(resolved),
                refreshFailure = null,
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            if (!isCurrent(token, identity)) return
            if (error is ApiError && error.kind == ApiError.Kind.CANCELED) return
            // 服务端对本接口的 success=false 只表示未完成、不存在或非参与者，统一按资源不存在处理。
            val failure = if (error is ApiError && error.kind == ApiError.Kind.BUSINESS) {
                LoadFailure(category = LoadFailure.Category.NOT_FOUND, message = error.message)
            } else {
                LoadFailure(error)
            }
            if (isRefresh) {
                _state.update { it.copy(refreshFailure = failure) }
            } else {
                _state.value = MatchReplayState(
                    phase = Phase.Failed(failure),
                    refreshFailure = null,
                )
            }
        }
    }

    suspend fun retry() {
        load()
    }

    private fun isCurrent(
        token: Int,
        identity: cn.dianzaozao.zhuifen.core.session.SessionIdentity,
    ): Boolean = synchronized(lock) { token == requestToken } && session.currentIdentity == identity

    companion object {
        /** 供单元测试与 Robolectric 快照同步预填（会员完整复盘态或非会员锁定态），不触发网络请求。 */
        fun preloaded(
            session: SessionStore,
            matchId: Long,
            view: ReplayView,
            refreshFailure: LoadFailure? = null,
        ): MatchReplayModel = MatchReplayModel(
            session = session,
            matchId = matchId,
            initialState = MatchReplayState(
                phase = Phase.Loaded(view),
                refreshFailure = refreshFailure,
            ),
            skipAutoLoad = true,
        )

        /** 快捷预填锁定态（非会员），严格遵循 `AppFlags.canShowPaidMembershipEntry`。 */
        fun preloadedLocked(
            session: SessionStore,
            matchId: Long,
            gameType: Int = MemberReplayView.GAME_TYPE_CHINESE_EIGHT,
            frameCount: Int = 9,
            canShowPurchase: Boolean = AppFlags.canShowPaidMembershipEntry,
        ): MatchReplayModel = preloaded(
            session = session,
            matchId = matchId,
            view = MemberReplayView.resolveReplayView(
                response = MatchReplayResponse(
                    success = true,
                    gameType = gameType,
                    locked = true,
                    frameCount = frameCount,
                ),
                canShowPurchase = canShowPurchase,
            ),
        )

        /** 快捷预填失败态。 */
        fun preloadedFailed(
            session: SessionStore,
            matchId: Long,
            failure: LoadFailure,
        ): MatchReplayModel = MatchReplayModel(
            session = session,
            matchId = matchId,
            initialState = MatchReplayState(phase = Phase.Failed(failure)),
            skipAutoLoad = true,
        )
    }
}
