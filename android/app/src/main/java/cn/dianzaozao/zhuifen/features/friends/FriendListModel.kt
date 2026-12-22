package cn.dianzaozao.zhuifen.features.friends

import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.core.state.PageResult
import cn.dianzaozao.zhuifen.core.state.PagedHistoryList
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 好友列表状态：分页由 [PagedHistoryList] 负责，删除/拉黑成功后先用本地 overlay 移除。
 *
 * 1:1 复刻 iOS `FriendListModel.swift`。
 */
class FriendListModel(
    private val session: SessionStore,
    private val activity: ActivityStore,
    private val api: FriendApi = FriendApi(session),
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
    )

    internal data class PreloadedSnapshot(
        val items: List<FriendInfo>,
        val phase: Phase,
        val pendingCount: Int,
        val hasMore: Boolean,
        val refreshError: String?,
        val loadMoreError: String?,
    )

    val list: PagedHistoryList<FriendInfo> = PagedHistoryList(session = session) { page ->
        val response = api.list(page = page)
        PageResult(items = response.list.orEmpty(), total = response.total.toInt())
    }

    private val stateLock = Any()
    private val _overlay = MutableStateFlow(OverlayState())
    val overlay: StateFlow<OverlayState> = _overlay.asStateFlow()

    @Volatile
    private var preloadedSnapshot: PreloadedSnapshot? = null

    val removedIds: Set<Long>
        get() = _overlay.value.removedIds

    val items: List<FriendInfo>
        get() {
            val pre = preloadedSnapshot
            val raw = pre?.items ?: list.state.value.items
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

    val loadMoreError: String?
        get() = preloadedSnapshot?.loadMoreError ?: list.state.value.loadMoreError

    val isLoadingMore: Boolean
        get() = if (preloadedSnapshot != null) false else list.state.value.isLoadingMore

    val pendingCount: Int
        get() = preloadedSnapshot?.pendingCount ?: activity.state.value.pendingFriendRequestCount

    /** 已移除的好友不再计入总数，与小程序同步递减 total 的判断一致。 */
    val hasMore: Boolean
        get() {
            val pre = preloadedSnapshot
            if (pre != null) return pre.hasMore
            val ls = list.state.value
            if (ls.loadedPage <= 0) return false
            return items.size < max(0, ls.total - _overlay.value.removedIds.size)
        }

    suspend fun onAppear() {
        if (preloadedSnapshot != null) return
        if (session.currentIdentity == null) {
            list.syncIdentity()
            resetOverlay()
            return
        }
        list.loadIfNeeded()
        activity.refreshIfNeeded()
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
        activity.refreshIfNeeded()
    }

    suspend fun refresh() {
        preloadedSnapshot = null
        list.refresh()
        activity.refresh()
    }

    suspend fun loadMore() {
        if (preloadedSnapshot != null) return
        list.loadMore()
    }

    suspend fun delete(friend: FriendInfo): Boolean =
        remove(friend) { userId -> api.delete(friendUserId = userId) }

    suspend fun addToBlacklist(friend: FriendInfo): Boolean =
        remove(friend) { userId -> api.addToBlacklist(friendUserId = userId) }

    private suspend fun remove(
        friend: FriendInfo,
        action: suspend (Long) -> Unit,
    ): Boolean {
        val userId = friend.friendUserId
        val identity = session.currentIdentity
        if (userId <= 0L || identity == null) return false
        return try {
            action(userId)
            if (session.currentIdentity != identity) return false
            synchronized(stateLock) {
                _overlay.value = _overlay.value.copy(
                    removedIds = _overlay.value.removedIds + userId,
                )
            }
            activity.markDirty()
            true
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
            false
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
            activity: ActivityStore,
            items: List<FriendInfo> = emptyList(),
            phase: Phase = if (items.isEmpty()) Phase.Empty else Phase.Loaded,
            pendingCount: Int = 0,
            hasMore: Boolean = false,
            refreshError: String? = null,
            loadMoreError: String? = null,
        ): FriendListModel = FriendListModel(
            session = session,
            activity = activity,
        ).apply {
            preloadedSnapshot = PreloadedSnapshot(
                items = items,
                phase = phase,
                pendingCount = pendingCount,
                hasMore = hasMore,
                refreshError = refreshError,
                loadMoreError = loadMoreError,
            )
        }
    }
}
