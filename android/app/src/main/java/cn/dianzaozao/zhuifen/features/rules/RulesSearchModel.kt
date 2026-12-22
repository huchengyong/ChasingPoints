package cn.dianzaozao.zhuifen.features.rules

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 规则百科首页搜索状态。只采纳最新一次搜索的结果，`clear()` 后到达的结果一律丢弃。
 */
class RulesSearchModel(
    private val api: RulesApi,
) {
    constructor(session: SessionStore) : this(RulesApi(session))

    sealed interface Phase {
        data object Idle : Phase
        data object Loading : Phase
        data class Loaded(val items: List<RuleContentItem>) : Phase
        data object Empty : Phase
        data class Failed(val failure: LoadFailure) : Phase
    }

    data class UiState(
        val keyword: String = "",
        val phase: Phase = Phase.Idle,
    )

    private val stateLock = Any()
    private var requestToken: Int = 0

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val keyword: String get() = _state.value.keyword
    val phase: Phase get() = _state.value.phase

    fun updateKeyword(value: String) {
        synchronized(stateLock) {
            _state.value = _state.value.copy(keyword = value)
        }
    }

    suspend fun search() {
        val (trimmed, token) = synchronized(stateLock) {
            val normalized = _state.value.keyword.trim()
            requestToken += 1
            val currentToken = requestToken
            if (normalized.isEmpty()) {
                _state.value = _state.value.copy(phase = Phase.Idle)
            } else {
                _state.value = _state.value.copy(phase = Phase.Loading)
            }
            normalized to currentToken
        }
        if (trimmed.isEmpty()) return

        try {
            val items = api.search(keyword = trimmed)
            synchronized(stateLock) {
                if (token != requestToken) return
                _state.value = _state.value.copy(
                    phase = if (items.isEmpty()) Phase.Empty else Phase.Loaded(items),
                )
            }
        } catch (error: Throwable) {
            synchronized(stateLock) {
                if (token == requestToken) {
                    if (isCancellation(error)) {
                        _state.value = _state.value.copy(phase = Phase.Idle)
                    } else {
                        _state.value = _state.value.copy(phase = Phase.Failed(LoadFailure(error)))
                    }
                }
            }
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
        }
    }

    fun clear() {
        synchronized(stateLock) {
            requestToken += 1
            _state.value = UiState(keyword = "", phase = Phase.Idle)
        }
    }

    private fun isCancellation(error: Throwable): Boolean {
        if (error is ApiError && error.kind == ApiError.Kind.CANCELED) return true
        return error is CancellationException
    }

    companion object {
        /** 供快照测试与预览同步注入搜索态，无需发起网络请求。 */
        fun preloaded(
            session: SessionStore,
            keyword: String = "",
            phase: Phase = Phase.Idle,
        ): RulesSearchModel = RulesSearchModel(session = session).apply {
            _state.value = UiState(
                keyword = keyword,
                phase = phase,
            )
        }
    }
}
