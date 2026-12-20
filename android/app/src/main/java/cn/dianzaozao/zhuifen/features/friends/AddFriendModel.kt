package cn.dianzaozao.zhuifen.features.friends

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
 * 添加好友状态：搜索昵称/手机号，结果状态本地覆盖，发送成功后置为已发送。
 *
 * 1:1 复刻 iOS `AddFriendModel.swift`。
 */
class AddFriendModel(
    private val session: SessionStore,
    private val api: FriendApi = FriendApi(session),
) {
    sealed interface Phase {
        data object Idle : Phase
        data object Searching : Phase
        data object Loaded : Phase
        data object Empty : Phase
        data class Failed(val message: String) : Phase
    }

    data class UiState(
        val keyword: String = "",
        val results: List<SearchUserItem> = emptyList(),
        val phase: Phase = Phase.Idle,
        val hasSearched: Boolean = false,
        val failure: LoadFailure? = null,
        val busyIds: Set<Long> = emptySet(),
        val statuses: Map<Long, FriendSearchStatus> = emptyMap(),
        val notice: String? = null,
    )

    private val stateLock = Any()
    private var requestToken: Int = 0

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    var keyword: String
        get() = _state.value.keyword
        set(value) {
            synchronized(stateLock) {
                _state.value = _state.value.copy(keyword = value)
            }
        }

    val results: List<SearchUserItem> get() = _state.value.results
    val phase: Phase get() = _state.value.phase
    val hasSearched: Boolean get() = _state.value.hasSearched
    val failure: LoadFailure? get() = _state.value.failure
    val busyIds: Set<Long> get() = _state.value.busyIds
    val statuses: Map<Long, FriendSearchStatus> get() = _state.value.statuses
    val notice: String? get() = _state.value.notice

    fun updateKeyword(value: String) {
        keyword = value
    }

    fun statusOf(item: SearchUserItem): FriendSearchStatus =
        _state.value.statuses[item.userId] ?: FriendRules.searchStatus(
            isFriend = item.isFriend,
            hasPendingRequest = item.hasPendingRequest,
        )

    fun isBusy(item: SearchUserItem): Boolean =
        item.userId in _state.value.busyIds

    suspend fun search() {
        val (trimmed, token, identity) = synchronized(stateLock) {
            val clean = _state.value.keyword.trim()
            if (clean.isEmpty()) {
                _state.value = _state.value.copy(notice = "请输入搜索内容")
                return
            }
            val currentIdentity = session.currentIdentity
            if (currentIdentity == null) {
                _state.value = _state.value.copy(
                    phase = Phase.Failed("登录状态已失效"),
                    failure = LoadFailure(
                        category = LoadFailure.Category.SESSION,
                        message = "登录状态已失效",
                    ),
                )
                return
            }
            requestToken += 1
            val nextToken = requestToken
            _state.value = _state.value.copy(
                hasSearched = true,
                phase = Phase.Searching,
                failure = null,
            )
            Triple(clean, nextToken, currentIdentity)
        }

        try {
            val response = api.search(keyword = trimmed)
            synchronized(stateLock) {
                if (token != requestToken || session.currentIdentity != identity) return
                val list = response.list.orEmpty()
                _state.value = _state.value.copy(
                    results = list,
                    statuses = emptyMap(),
                    phase = if (list.isEmpty()) Phase.Empty else Phase.Loaded,
                )
            }
        } catch (error: Throwable) {
            synchronized(stateLock) {
                if (token != requestToken || session.currentIdentity != identity) return
                if (isCancellation(error)) {
                    _state.value = _state.value.copy(phase = Phase.Idle)
                } else {
                    _state.value = _state.value.copy(
                        phase = Phase.Failed(error.message.orEmpty().ifEmpty { "搜索用户失败" }),
                        failure = LoadFailure(error),
                    )
                }
            }
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
        }
    }

    suspend fun retry() {
        search()
    }

    fun clear() {
        synchronized(stateLock) {
            // 让在途搜索的响应失效，避免清空后又被写回。
            requestToken += 1
            _state.value = _state.value.copy(
                keyword = "",
                hasSearched = false,
                results = emptyList(),
                statuses = emptyMap(),
                failure = null,
                phase = Phase.Idle,
            )
        }
    }

    suspend fun sendRequest(to: SearchUserItem): FriendActionOutcome {
        val userId = to.userId
        val identity = synchronized(stateLock) {
            val currentIdentity = session.currentIdentity
            if (userId <= 0L || userId in _state.value.busyIds || currentIdentity == null) {
                return FriendActionOutcome.Failure("发送失败")
            }
            _state.value = _state.value.copy(busyIds = _state.value.busyIds + userId)
            currentIdentity
        }

        return try {
            api.sendRequest(toUserId = userId)
            synchronized(stateLock) {
                if (session.currentIdentity != identity) {
                    FriendActionOutcome.Failure("发送失败")
                } else {
                    _state.value = _state.value.copy(
                        statuses = _state.value.statuses + (userId to FriendSearchStatus.PENDING),
                    )
                    FriendActionOutcome.Success
                }
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
            FriendActionOutcome.Failure(error.message.orEmpty().ifEmpty { "发送失败" })
        } finally {
            synchronized(stateLock) {
                _state.value = _state.value.copy(busyIds = _state.value.busyIds - userId)
            }
        }
    }

    fun clearNotice() {
        synchronized(stateLock) {
            _state.value = _state.value.copy(notice = null)
        }
    }

    private fun isCancellation(error: Throwable): Boolean {
        if (error is ApiError && error.kind == ApiError.Kind.CANCELED) return true
        return error is CancellationException
    }

    companion object {
        /** 供快照测试与预览直接注入稳定状态，跳过网络请求。 */
        fun preloaded(
            session: SessionStore,
            keyword: String = "",
            results: List<SearchUserItem> = emptyList(),
            phase: Phase = if (results.isEmpty()) Phase.Idle else Phase.Loaded,
            hasSearched: Boolean = results.isNotEmpty() || phase != Phase.Idle,
            failure: LoadFailure? = null,
            statuses: Map<Long, FriendSearchStatus> = emptyMap(),
        ): AddFriendModel = AddFriendModel(session = session).apply {
            _state.value = UiState(
                keyword = keyword,
                results = results,
                phase = phase,
                hasSearched = hasSearched,
                failure = failure,
                statuses = statuses,
            )
        }
    }
}
