package cn.dianzaozao.zhuifen.features.rules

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

/**
 * 术语词典页面状态：负责拉取全部术语并在本地按关键词实时过滤。
 */
class GlossaryModel(
    private val session: SessionStore,
    private val api: RulesApi = RulesApi(session),
) {
    sealed interface Phase {
        data object Idle : Phase
        data object Loading : Phase
        data class Loaded(val items: List<GlossaryItem>) : Phase
        data class Failed(val failure: LoadFailure) : Phase
    }

    data class UiState(
        val phase: Phase = Phase.Idle,
        val filterText: String = "",
    ) {
        val isFiltering: Boolean
            get() = filterText.trim().isNotEmpty()

        val items: List<GlossaryItem>
            get() = (phase as? Phase.Loaded)?.items.orEmpty()

        val filteredItems: List<GlossaryItem>
            get() = GlossaryFilter.filter(items, filterText)
    }

    private val stateLock = Any()
    private var owner: SessionIdentity? = session.currentIdentity
    private var requestToken: Int = 0
    private var skipAutoLoad: Boolean = false

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val phase: Phase get() = _state.value.phase
    val filterText: String get() = _state.value.filterText
    val items: List<GlossaryItem> get() = _state.value.items
    val filteredItems: List<GlossaryItem> get() = _state.value.filteredItems
    val isFiltering: Boolean get() = _state.value.isFiltering

    fun updateFilter(text: String) {
        synchronized(stateLock) {
            _state.value = _state.value.copy(filterText = text)
        }
    }

    fun syncIdentity() {
        synchronized(stateLock) {
            syncIdentityLocked()
        }
    }

    suspend fun loadIfNeeded() {
        val shouldFetch = synchronized(stateLock) {
            if (skipAutoLoad && session.currentIdentity == owner) return
            syncIdentityLocked()
            _state.value.phase == Phase.Idle
        }
        if (!shouldFetch) return
        fetch()
    }

    suspend fun retry() {
        val shouldFetch = synchronized(stateLock) {
            skipAutoLoad = false
            syncIdentityLocked()
            _state.value.phase != Phase.Loading
        }
        if (!shouldFetch) return
        fetch()
    }

    private fun syncIdentityLocked() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        requestToken += 1
        skipAutoLoad = false
        _state.value = _state.value.copy(phase = Phase.Idle)
    }

    private suspend fun fetch() {
        val (token, requestOwner) = synchronized(stateLock) {
            requestToken += 1
            _state.value = _state.value.copy(phase = Phase.Loading)
            requestToken to session.currentIdentity
        }

        try {
            val result = api.glossary()
            synchronized(stateLock) {
                if (token != requestToken || session.currentIdentity != requestOwner) return
                _state.value = _state.value.copy(phase = Phase.Loaded(result))
            }
        } catch (error: Throwable) {
            synchronized(stateLock) {
                if (token == requestToken && session.currentIdentity == requestOwner) {
                    val nextPhase = if (isCancellation(error)) {
                        Phase.Idle
                    } else {
                        Phase.Failed(LoadFailure(error))
                    }
                    _state.value = _state.value.copy(phase = nextPhase)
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
        /** 供快照测试与预览同步注入术语列表，跳过自动网络加载。 */
        fun preloaded(
            session: SessionStore,
            items: List<GlossaryItem> = emptyList(),
            filterText: String = "",
            phase: Phase = Phase.Loaded(items),
        ): GlossaryModel = GlossaryModel(session = session).apply {
            owner = session.currentIdentity
            skipAutoLoad = true
            _state.value = UiState(
                phase = phase,
                filterText = filterText,
            )
        }
    }
}
