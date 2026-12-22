package cn.dianzaozao.zhuifen.features.match.start

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.serialization.Serializable

/**
 * `OpponentCandidate`：选择球友页展示的候选对手，字段与 `backend/chasing_points.api` 对齐。
 */
@Serializable
data class OpponentCandidate(
    val userId: Long = 0L,
    val name: String = "",
    val avatar: String = "",
    val rankName: String? = null,
    val source: String = "",
    val lastMatchAt: String? = null,
) {
    val id: Long
        get() = userId

    /** 服务端 `source` 只有 `friend` / `recent` 两种；其余按「最近对手」展示。 */
    val sourceText: String
        get() = if (source == "friend") "好友" else "最近对手"
}

@Serializable
data class OpponentCandidatesResponse(
    val success: Boolean = true,
    val list: List<OpponentCandidate>? = null,
)

/**
 * 选择球友：服务端已按「好友优先、最近对手按最近对局」去重排序，页面直接展示。
 */
class OpponentSelectorModel(
    private val session: SessionStore,
    private val loadCandidates: suspend () -> List<OpponentCandidate>,
) {
    constructor(
        session: SessionStore,
        api: MatchStartApi = MatchStartApi(session),
    ) : this(
        session = session,
        loadCandidates = { api.opponentCandidates() },
    )

    sealed interface Phase {
        data object Idle : Phase
        data object Loading : Phase
        data object Loaded : Phase
        data object Empty : Phase
        data class Failed(val failure: LoadFailure) : Phase
    }

    data class UiState(
        val phase: Phase = Phase.Idle,
        val opponents: List<OpponentCandidate> = emptyList(),
    )

    private val stateLock = Any()
    private var requestToken: Int = 0
    private var owner: SessionIdentity? = session.currentIdentity
    private var skipAutoLoad: Boolean = false

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val phase: Phase get() = _state.value.phase
    val opponents: List<OpponentCandidate> get() = _state.value.opponents

    suspend fun loadIfNeeded() {
        val shouldFetch = synchronized(stateLock) {
            if (skipAutoLoad && session.currentIdentity == owner) return
            _state.value.phase == Phase.Idle
        }
        if (!shouldFetch) return
        fetch()
    }

    suspend fun retry() {
        val shouldFetch = synchronized(stateLock) {
            skipAutoLoad = false
            _state.value.phase != Phase.Loading
        }
        if (!shouldFetch) return
        fetch()
    }

    private suspend fun fetch() {
        val (token, requestOwner) = synchronized(stateLock) {
            requestToken += 1
            owner = session.currentIdentity
            _state.value = _state.value.copy(phase = Phase.Loading)
            requestToken to session.currentIdentity
        }

        try {
            val candidates = loadCandidates()
            synchronized(stateLock) {
                // 迟到的响应只采纳最新一次请求，且必须仍属于发起时的账号。
                if (token != requestToken || session.currentIdentity != requestOwner) return
                _state.value = UiState(
                    phase = if (candidates.isEmpty()) Phase.Empty else Phase.Loaded,
                    opponents = candidates,
                )
            }
        } catch (error: Throwable) {
            synchronized(stateLock) {
                if (token == requestToken && session.currentIdentity == requestOwner) {
                    if (isCancellation(error)) {
                        _state.value = _state.value.copy(phase = Phase.Idle)
                    } else {
                        _state.value = UiState(
                            phase = Phase.Failed(LoadFailure(error)),
                            opponents = emptyList(),
                        )
                    }
                }
            }
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
        }
    }

    private fun isCancellation(error: Throwable): Boolean {
        if (error is ApiError && error.kind == ApiError.Kind.CANCELED) return true
        return error is CancellationException
    }

    companion object {
        /** 供快照测试与预览同步注入候选球友列表，跳过自动网络请求。 */
        fun preloaded(
            session: SessionStore,
            opponents: List<OpponentCandidate> = emptyList(),
            phase: Phase = if (opponents.isEmpty()) Phase.Empty else Phase.Loaded,
        ): OpponentSelectorModel = OpponentSelectorModel(
            session = session,
            loadCandidates = { opponents },
        ).apply {
            owner = session.currentIdentity
            skipAutoLoad = true
            _state.value = UiState(
                phase = phase,
                opponents = opponents,
            )
        }
    }
}
