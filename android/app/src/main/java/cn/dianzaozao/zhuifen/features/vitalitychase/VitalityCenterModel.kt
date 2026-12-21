package cn.dianzaozao.zhuifen.features.vitalitychase

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 活力中心页面状态模型，1:1 复刻 `iOS/iOS/Features/VitalityChase/VitalityCenterModel.swift`。
 * 严格按 `SessionIdentity` 隔离状态，登出或切号立即清空旧账号数据并丢弃在途响应。
 */
class VitalityCenterModel(
    private val session: SessionStore,
    private val api: VitalityChaseApi = VitalityChaseApi(session),
    initialState: State = State(),
) {
    data class State(
        val status: VitalityStatusResponse? = null,
        val logs: List<VitalityLogItem> = emptyList(),
        val logsTotal: Long = 0L,
        val hasMoreLogs: Boolean = false,
        val isLoading: Boolean = false,
        val isLoadingLogs: Boolean = false,
        val isLoadingMore: Boolean = false,
        val isActing: Boolean = false,
        val errorMessage: String? = null,
        val toastMessage: String? = null,
    ) {
        val availableCards: List<ReviveCardItem>
            get() = status?.cards.orEmpty().filter { it.status == "available" }
    }

    private val lock = Any()
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<State> = _state.asStateFlow()

    val status: VitalityStatusResponse?
        get() = _state.value.status

    val logs: List<VitalityLogItem>
        get() = _state.value.logs

    val logsTotal: Long
        get() = _state.value.logsTotal

    val hasMoreLogs: Boolean
        get() = _state.value.hasMoreLogs

    val isLoading: Boolean
        get() = _state.value.isLoading

    val isLoadingLogs: Boolean
        get() = _state.value.isLoadingLogs

    val isLoadingMore: Boolean
        get() = _state.value.isLoadingMore

    val isActing: Boolean
        get() = _state.value.isActing

    val errorMessage: String?
        get() = _state.value.errorMessage

    val toastMessage: String?
        get() = _state.value.toastMessage

    val availableCards: List<ReviveCardItem>
        get() = _state.value.availableCards

    private var owner: SessionIdentity? = if (initialState.status != null) session.currentIdentity else null
    private var requestToken: Int = 0
    private var currentPage: Int = 1

    fun clearToast() {
        synchronized(lock) {
            if (_state.value.toastMessage != null) {
                _state.value = _state.value.copy(toastMessage = null)
            }
        }
    }

    suspend fun syncIdentityAndLoad() {
        val identity = session.currentIdentity
        if (identity == null) {
            synchronized(lock) { resetForSignedOutLocked() }
            return
        }
        synchronized(lock) {
            if (owner != identity) {
                resetStateLocked(identity)
            }
        }
        refresh()
    }

    suspend fun refresh() {
        val (identity, token) = synchronized(lock) {
            val id = session.currentIdentity
            if (id == null) {
                resetForSignedOutLocked()
                return
            }
            if (owner != id) {
                resetStateLocked(id)
            }
            requestToken += 1
            val t = requestToken
            _state.value = _state.value.copy(
                isLoading = _state.value.status == null,
                isLoadingLogs = true,
                errorMessage = null,
            )
            id to t
        }

        try {
            val (nextStatus, nextLogs) = coroutineScope {
                val statusReq = async { api.fetchVitalityStatus() }
                val logsReq = async { api.fetchVitalityLogs(page = 1, pageSize = 20) }
                statusReq.await() to logsReq.await()
            }
            synchronized(lock) {
                if (token != requestToken || session.currentIdentity != identity) return
                currentPage = 1
                _state.value = _state.value.copy(
                    status = nextStatus,
                    logs = nextLogs.list,
                    logsTotal = nextLogs.total,
                    hasMoreLogs = nextLogs.list.size.toLong() < nextLogs.total,
                    isLoading = false,
                    isLoadingLogs = false,
                    errorMessage = null,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) throw error
            synchronized(lock) {
                if (token != requestToken || session.currentIdentity != identity) return
                if (error is ApiError && error.kind == ApiError.Kind.CANCELED) {
                    _state.value = _state.value.copy(isLoading = false, isLoadingLogs = false)
                    return
                }
                _state.value = _state.value.copy(
                    isLoading = false,
                    isLoadingLogs = false,
                    errorMessage = (error as? ApiError)?.message ?: "加载活力信息失败",
                )
            }
        }
    }

    suspend fun loadMoreLogs() {
        val (identity, nextPage, token) = synchronized(lock) {
            val current = _state.value
            val id = session.currentIdentity ?: return
            if (!current.hasMoreLogs || current.isLoadingMore) return
            _state.value = current.copy(isLoadingMore = true)
            Triple(id, currentPage + 1, requestToken)
        }

        try {
            val resp = api.fetchVitalityLogs(page = nextPage, pageSize = 20)
            synchronized(lock) {
                if (token != requestToken || session.currentIdentity != identity) {
                    _state.value = _state.value.copy(isLoadingMore = false)
                    return
                }
                val merged = _state.value.logs + resp.list
                currentPage = nextPage
                _state.value = _state.value.copy(
                    logs = merged,
                    logsTotal = resp.total,
                    hasMoreLogs = merged.size.toLong() < resp.total,
                    isLoadingMore = false,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                synchronized(lock) { _state.value = _state.value.copy(isLoadingMore = false) }
                throw error
            }
            synchronized(lock) {
                if (token != requestToken || session.currentIdentity != identity) return
                _state.value = _state.value.copy(
                    isLoadingMore = false,
                    toastMessage = (error as? ApiError)?.message ?: "加载更多失败",
                )
            }
        }
    }

    suspend fun claimMemberCard() {
        val identity = synchronized(lock) {
            if (_state.value.isActing) return
            val id = session.currentIdentity ?: return
            _state.value = _state.value.copy(isActing = true)
            id
        }
        var shouldRefresh = false
        try {
            val resp = api.claimMemberReviveCard()
            synchronized(lock) {
                if (session.currentIdentity != identity) return
                _state.value = _state.value.copy(
                    isActing = false,
                    toastMessage = resp.message.ifEmpty { null },
                )
                shouldRefresh = true
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                synchronized(lock) { _state.value = _state.value.copy(isActing = false) }
                throw error
            }
            synchronized(lock) {
                if (session.currentIdentity != identity) return
                _state.value = _state.value.copy(
                    isActing = false,
                    toastMessage = (error as? ApiError)?.message ?: "领取失败",
                )
            }
        }
        if (shouldRefresh) {
            refresh()
        }
    }

    suspend fun dailyCheckin() {
        val identity = synchronized(lock) {
            if (_state.value.isActing) return
            val id = session.currentIdentity ?: return
            _state.value = _state.value.copy(isActing = true)
            id
        }
        var shouldRefresh = false
        try {
            val resp = api.dailyCheckin()
            synchronized(lock) {
                if (session.currentIdentity != identity) return
                _state.value = _state.value.copy(
                    isActing = false,
                    toastMessage = resp.message.ifEmpty { null },
                )
                shouldRefresh = true
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                synchronized(lock) { _state.value = _state.value.copy(isActing = false) }
                throw error
            }
            synchronized(lock) {
                if (session.currentIdentity != identity) return
                _state.value = _state.value.copy(
                    isActing = false,
                    toastMessage = (error as? ApiError)?.message ?: "签到失败",
                )
            }
        }
        if (shouldRefresh) {
            refresh()
        }
    }

    suspend fun useReviveCard(card: ReviveCardItem) {
        val identity = synchronized(lock) {
            val current = _state.value
            if (current.isActing) return
            val id = session.currentIdentity ?: return
            if ((current.status?.currentVitality ?: 0) > 0) {
                _state.value = current.copy(toastMessage = "当前活力值未耗尽，无需使用复活卡")
                return
            }
            _state.value = current.copy(isActing = true)
            id
        }
        var shouldRefresh = false
        try {
            val resp = api.useReviveCard(cardId = card.id)
            synchronized(lock) {
                if (session.currentIdentity != identity) return
                _state.value = _state.value.copy(
                    isActing = false,
                    toastMessage = resp.message.ifEmpty { null },
                )
                shouldRefresh = true
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                synchronized(lock) { _state.value = _state.value.copy(isActing = false) }
                throw error
            }
            synchronized(lock) {
                if (session.currentIdentity != identity) return
                _state.value = _state.value.copy(
                    isActing = false,
                    toastMessage = (error as? ApiError)?.message ?: "使用复活卡失败",
                )
            }
        }
        if (shouldRefresh) {
            refresh()
        }
    }

    private fun resetForSignedOutLocked() {
        requestToken += 1
        resetStateLocked(null)
    }

    private fun resetStateLocked(nextOwner: SessionIdentity?) {
        owner = nextOwner
        currentPage = 1
        _state.value = State()
    }
}
