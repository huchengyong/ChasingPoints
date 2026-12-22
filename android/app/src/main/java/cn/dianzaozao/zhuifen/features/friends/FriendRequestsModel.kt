package cn.dianzaozao.zhuifen.features.friends

import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.core.state.PageResult
import cn.dianzaozao.zhuifen.core.state.PagedHistoryList
import java.time.Instant
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 好友申请状态：只展示待处理申请；接受/拒绝用状态覆盖，拉黑后本地移除。
 *
 * 1:1 复刻 iOS `FriendRequestsModel.swift`。
 */
class FriendRequestsModel(
    private val session: SessionStore,
    private val activity: ActivityStore,
    private val api: FriendApi = FriendApi(session),
    internal val now: () -> Instant = Instant::now,
) {
    sealed interface Phase {
        data object Idle : Phase
        data object Loading : Phase
        data object Loaded : Phase
        data object Empty : Phase
        data class Failed(val message: String) : Phase
    }

    data class OverlayState(
        val statusOverrides: Map<Long, Int> = emptyMap(),
        val removedIds: Set<Long> = emptySet(),
        val busyIds: Set<Long> = emptySet(),
    )

    internal data class PreloadedSnapshot(
        val items: List<FriendRequestInfo>,
        val phase: Phase,
        val hasMore: Boolean,
        val refreshError: String?,
    )

    val list: PagedHistoryList<FriendRequestInfo> = PagedHistoryList(session = session) { page ->
        val response = api.requests(page = page)
        PageResult(items = response.list.orEmpty(), total = response.total.toInt())
    }

    private val stateLock = Any()
    private val _overlay = MutableStateFlow(OverlayState())
    val overlay: StateFlow<OverlayState> = _overlay.asStateFlow()

    @Volatile
    private var preloadedSnapshot: PreloadedSnapshot? = null

    val statusOverrides: Map<Long, Int> get() = _overlay.value.statusOverrides
    val removedIds: Set<Long> get() = _overlay.value.removedIds
    val busyIds: Set<Long> get() = _overlay.value.busyIds

    val items: List<FriendRequestInfo>
        get() {
            val raw = preloadedSnapshot?.items ?: list.state.value.items
            val removed = _overlay.value.removedIds
            return raw.filter { it.id !in removed }
        }

    val phase: Phase
        get() {
            val pre = preloadedSnapshot
            if (pre != null) {
                return when (pre.phase) {
                    Phase.Loaded -> if (items.isEmpty()) Phase.Empty else Phase.Loaded
                    else -> pre.phase
                }
            }
            val ls = list.state.value
            val p = ls.phase
            if (p is PagedHistoryList.Phase.Failed) return Phase.Failed(p.message)
            if (p is PagedHistoryList.Phase.Loading) return Phase.Loading
            if (items.isEmpty() && ls.loadedPage > 0) return Phase.Empty
            if (p is PagedHistoryList.Phase.Idle) return Phase.Idle
            return Phase.Loaded
        }

    val failure: LoadFailure?
        get() = (phase as? Phase.Failed)?.let {
            LoadFailure(category = LoadFailure.Category.BUSINESS, message = it.message)
        }

    val refreshError: String?
        get() = preloadedSnapshot?.refreshError ?: list.state.value.refreshError

    val hasMore: Boolean
        get() {
            val pre = preloadedSnapshot
            if (pre != null) return pre.hasMore
            val ls = list.state.value
            if (ls.loadedPage <= 0) return false
            return items.size < max(0, ls.total - _overlay.value.removedIds.size)
        }

    fun statusOf(request: FriendRequestInfo): Int =
        _overlay.value.statusOverrides[request.id] ?: request.status

    fun isBusy(request: FriendRequestInfo): Boolean =
        request.id in _overlay.value.busyIds

    suspend fun onAppear() {
        if (preloadedSnapshot != null) return
        if (session.currentIdentity == null) {
            list.syncIdentity()
            resetOverlay()
            return
        }
        list.loadIfNeeded()
        syncPendingCount()
    }

    suspend fun identityChanged() {
        preloadedSnapshot = null
        list.syncIdentity()
        resetOverlay()
        onAppear()
    }

    suspend fun retry() {
        preloadedSnapshot = null
        list.retry()
        syncPendingCount()
    }

    suspend fun refresh() {
        preloadedSnapshot = null
        list.refresh()
        syncPendingCount()
    }

    suspend fun loadMore() {
        if (preloadedSnapshot != null) return
        list.loadMore()
    }

    suspend fun accept(request: FriendRequestInfo): FriendActionOutcome {
        val outcome = perform(request) { api.accept(requestId = request.id) }
        if (outcome != FriendActionOutcome.Success) return outcome
        synchronized(stateLock) {
            _overlay.value = _overlay.value.copy(
                statusOverrides = _overlay.value.statusOverrides + (request.id to 1),
            )
        }
        decrementPendingCount()
        activity.markDirty()
        return FriendActionOutcome.Success
    }

    suspend fun reject(request: FriendRequestInfo): FriendActionOutcome {
        val outcome = perform(request) { api.reject(requestId = request.id) }
        if (outcome != FriendActionOutcome.Success) return outcome
        synchronized(stateLock) {
            _overlay.value = _overlay.value.copy(
                statusOverrides = _overlay.value.statusOverrides + (request.id to 2),
            )
        }
        decrementPendingCount()
        activity.markDirty()
        return FriendActionOutcome.Success
    }

    suspend fun rejectAndBlacklist(request: FriendRequestInfo): FriendActionOutcome {
        if (request.applicantUserId <= 0L) {
            return FriendActionOutcome.Failure("申请人信息异常")
        }
        val outcome = perform(request) { api.addToBlacklist(friendUserId = request.applicantUserId) }
        if (outcome != FriendActionOutcome.Success) return outcome
        synchronized(stateLock) {
            _overlay.value = _overlay.value.copy(
                removedIds = _overlay.value.removedIds + request.id,
            )
        }
        decrementPendingCount()
        activity.markDirty()
        return FriendActionOutcome.Success
    }

    private suspend fun perform(
        request: FriendRequestInfo,
        action: suspend () -> Unit,
    ): FriendActionOutcome {
        val id = request.id
        val identity = synchronized(stateLock) {
            val currentIdentity = session.currentIdentity
            if (id in _overlay.value.busyIds || currentIdentity == null) {
                return FriendActionOutcome.Failure("操作失败")
            }
            _overlay.value = _overlay.value.copy(busyIds = _overlay.value.busyIds + id)
            currentIdentity
        }

        return try {
            action()
            if (session.currentIdentity != identity) {
                FriendActionOutcome.Failure("操作失败")
            } else {
                FriendActionOutcome.Success
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
            FriendActionOutcome.Failure(error.message.orEmpty().ifEmpty { "操作失败" })
        } finally {
            synchronized(stateLock) {
                _overlay.value = _overlay.value.copy(busyIds = _overlay.value.busyIds - id)
            }
        }
    }

    /** 首屏/刷新成功后把待处理总数同步给消息 Tab 的角标。 */
    private fun syncPendingCount() {
        val ls = list.state.value
        if (ls.loadedPage <= 0 || ls.phase is PagedHistoryList.Phase.Failed) return
        activity.setPendingFriendRequestCount(ls.total)
    }

    private fun decrementPendingCount() {
        activity.setPendingFriendRequestCount(activity.state.value.pendingFriendRequestCount - 1)
    }

    private fun resetOverlay() {
        synchronized(stateLock) {
            _overlay.value = OverlayState()
        }
    }

    companion object {
        /** 供快照测试与预览直接注入稳定状态，跳过网络请求。 */
        fun preloaded(
            session: SessionStore,
            activity: ActivityStore,
            items: List<FriendRequestInfo> = emptyList(),
            phase: Phase = if (items.isEmpty()) Phase.Empty else Phase.Loaded,
            statusOverrides: Map<Long, Int> = emptyMap(),
            hasMore: Boolean = false,
            refreshError: String? = null,
            now: () -> Instant = Instant::now,
        ): FriendRequestsModel = FriendRequestsModel(
            session = session,
            activity = activity,
            now = now,
        ).apply {
            preloadedSnapshot = PreloadedSnapshot(
                items = items,
                phase = phase,
                hasMore = hasMore,
                refreshError = refreshError,
            )
            _overlay.value = OverlayState(statusOverrides = statusOverrides)
        }
    }
}
