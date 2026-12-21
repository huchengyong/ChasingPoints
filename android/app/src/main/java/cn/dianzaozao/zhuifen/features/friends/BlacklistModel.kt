package cn.dianzaozao.zhuifen.features.friends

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
 * 黑名单列表状态：移出成功后本地移除，空态由剩余数据推导。
 *
 * 1:1 复刻 iOS `BlacklistModel.swift`。
 */
class BlacklistModel(
    private val session: SessionStore,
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
        val removedIds: Set<Long> = emptySet(),
        val busyIds: Set<Long> = emptySet(),
    )

    internal data class PreloadedSnapshot(
        val items: List<FriendBlacklistItem>,
        val phase: Phase,
        val hasMore: Boolean,
        val refreshError: String?,
    )

    val list: PagedHistoryList<FriendBlacklistItem> = PagedHistoryList(session = session) { page ->
        val response = api.blacklist(page = page)
        PageResult(items = response.list.orEmpty(), total = response.total.toInt())
    }

    private val stateLock = Any()
    private val _overlay = MutableStateFlow(OverlayState())
    val overlay: StateFlow<OverlayState> = _overlay.asStateFlow()

    @Volatile
    private var preloadedSnapshot: PreloadedSnapshot? = null

    val removedIds: Set<Long> get() = _overlay.value.removedIds
    val busyIds: Set<Long> get() = _overlay.value.busyIds

    val items: List<FriendBlacklistItem>
        get() {
            val raw = preloadedSnapshot?.items ?: list.state.value.items
            val removed = _overlay.value.removedIds
            return raw.filter { it.friendUserId !in removed }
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

    val isLoadingMore: Boolean
        get() = if (preloadedSnapshot != null) false else list.state.value.isLoadingMore

    val hasMore: Boolean
        get() {
            val pre = preloadedSnapshot
            if (pre != null) return pre.hasMore
            val ls = list.state.value
            if (ls.loadedPage <= 0) return false
            return items.size < max(0, ls.total - _overlay.value.removedIds.size)
        }

    fun isBusy(item: FriendBlacklistItem): Boolean =
        item.friendUserId in _overlay.value.busyIds

    suspend fun onAppear() {
        if (preloadedSnapshot != null) return
        if (session.currentIdentity == null) {
            list.syncIdentity()
            resetOverlay()
            return
        }
        list.loadIfNeeded()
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
    }

    suspend fun refresh() {
        preloadedSnapshot = null
        list.refresh()
    }

    suspend fun loadMore() {
        if (preloadedSnapshot != null) return
        list.loadMore()
    }

    suspend fun remove(item: FriendBlacklistItem): FriendActionOutcome {
        val userId = item.friendUserId
        val identity = synchronized(stateLock) {
            val currentIdentity = session.currentIdentity
            if (userId <= 0L || userId in _overlay.value.busyIds || currentIdentity == null) {
                return FriendActionOutcome.Failure("操作失败")
            }
            _overlay.value = _overlay.value.copy(busyIds = _overlay.value.busyIds + userId)
            currentIdentity
        }

        return try {
            api.removeFromBlacklist(friendUserId = userId)
            synchronized(stateLock) {
                if (session.currentIdentity != identity) {
                    FriendActionOutcome.Failure("操作失败")
                } else {
                    _overlay.value = _overlay.value.copy(
                        removedIds = _overlay.value.removedIds + userId,
                    )
                    FriendActionOutcome.Success
                }
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
            FriendActionOutcome.Failure(error.message.orEmpty().ifEmpty { "操作失败" })
        } finally {
            synchronized(stateLock) {
                _overlay.value = _overlay.value.copy(busyIds = _overlay.value.busyIds - userId)
            }
        }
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
            items: List<FriendBlacklistItem> = emptyList(),
            phase: Phase = if (items.isEmpty()) Phase.Empty else Phase.Loaded,
            hasMore: Boolean = false,
            refreshError: String? = null,
            now: () -> Instant = Instant::now,
        ): BlacklistModel = BlacklistModel(
            session = session,
            now = now,
        ).apply {
            preloadedSnapshot = PreloadedSnapshot(
                items = items,
                phase = phase,
                hasMore = hasMore,
                refreshError = refreshError,
            )
        }
    }
}
