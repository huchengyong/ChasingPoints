package cn.dianzaozao.zhuifen.features.messages

import cn.dianzaozao.zhuifen.app.ActivityState
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.NotificationInfo
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.core.state.PageResult
import cn.dianzaozao.zhuifen.core.state.PagedHistoryList
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 消息中心模型：顶部入口计数来自 `ActivityStore`，通知列表按身份与活动状态脏标记决定是否回源。
 * 1:1 复刻 iOS `MessageCenterModel.swift`，并支持 `preloaded(...)` 同步快照工厂。
 */
class MessageCenterModel private constructor(
    private val session: SessionStore,
    private val activity: ActivityStore,
    private val preloadedSnapshot: PreloadedSnapshot?,
    internal val nowProvider: () -> Instant,
) {
    sealed interface Phase {
        data object Idle : Phase
        data object Loading : Phase
        data object Loaded : Phase
        data object Empty : Phase
        data class Failed(val message: String) : Phase
    }

    data class LocalOverlay(
        val readIds: Set<Long> = emptySet(),
        val deletedIds: Set<Long> = emptySet(),
        val isAllRead: Boolean = false,
    )

    data class Snapshot(
        val items: List<NotificationInfo>,
        val phase: Phase,
        val failure: LoadFailure?,
        val refreshError: String?,
        val isRefreshing: Boolean,
        val isLoadingMore: Boolean,
        val hasMore: Boolean,
        val unreadCount: Int,
        val entries: List<MessageEntry>,
    )

    private data class PreloadedSnapshot(
        val items: List<NotificationInfo>,
        val phase: Phase,
        val refreshError: String?,
        val isRefreshing: Boolean,
        val isLoadingMore: Boolean,
        val hasMore: Boolean,
        val unreadCount: Int?,
        val pendingFriendRequestCount: Int?,
        val receivedChallengeCount: Int?,
    )

    private val api = MessageCenterApi(session = session)
    private val stateLock = Any()

    val list: PagedHistoryList<NotificationInfo> = PagedHistoryList(session = session) { page ->
        val identity = session.currentIdentity
        val response = api.list(page = page)
        if (session.currentIdentity == identity) {
            activity.setUnreadCount(response.unreadCount)
        }
        PageResult(items = response.list, total = response.total.toInt())
    }

    private val _overlay = MutableStateFlow(LocalOverlay())
    val overlay: StateFlow<LocalOverlay> = _overlay.asStateFlow()

    internal val isPreloaded: Boolean
        get() = preloadedSnapshot != null

    private var loadedIdentityKey: String = ""
    private var requestedIdentityKey: String = ""
    private var loadedScopeVersion: Int = -1

    constructor(
        session: SessionStore,
        activity: ActivityStore,
        nowProvider: () -> Instant = Instant::now,
    ) : this(
        session = session,
        activity = activity,
        preloadedSnapshot = null,
        nowProvider = nowProvider,
    )

    // 展示值

    val readIds: Set<Long>
        get() = _overlay.value.readIds

    val deletedIds: Set<Long>
        get() = _overlay.value.deletedIds

    val isAllRead: Boolean
        get() = _overlay.value.isAllRead

    /** 叠加本地已读与删除：服务端结果不变，界面先反映成功的写操作。 */
    val items: List<NotificationInfo>
        get() = snapshot().items

    val phase: Phase
        get() = snapshot().phase

    val failure: LoadFailure?
        get() = snapshot().failure

    val refreshError: String?
        get() = snapshot().refreshError

    val hasMore: Boolean
        get() = snapshot().hasMore

    val entries: List<MessageEntry>
        get() = snapshot().entries

    fun isRead(item: NotificationInfo): Boolean {
        val current = _overlay.value
        return current.isAllRead || item.isRead || current.readIds.contains(item.id)
    }

    fun snapshot(
        listState: PagedHistoryList.State<NotificationInfo> = list.state.value,
        overlayState: LocalOverlay = _overlay.value,
        activityState: ActivityState = activity.state.value,
    ): Snapshot {
        val pre = preloadedSnapshot
        if (pre != null) {
            val filtered = applyOverlay(pre.items, overlayState)
            val resolvedPhase = when (pre.phase) {
                is Phase.Failed -> pre.phase
                Phase.Loading -> Phase.Loading
                Phase.Idle -> Phase.Idle
                Phase.Empty -> Phase.Empty
                Phase.Loaded -> if (filtered.isEmpty()) Phase.Empty else Phase.Loaded
            }
            val resolvedFailure = (resolvedPhase as? Phase.Failed)?.let {
                LoadFailure(category = LoadFailure.Category.BUSINESS, message = it.message)
            }
            val resolvedUnread = if (overlayState.isAllRead) {
                0
            } else {
                pre.unreadCount ?: activityState.unreadCount
            }
            val friendCount = pre.pendingFriendRequestCount ?: activityState.pendingFriendRequestCount
            val challengeCount = pre.receivedChallengeCount ?: activityState.receivedChallengeCount
            return Snapshot(
                items = filtered,
                phase = resolvedPhase,
                failure = resolvedFailure,
                refreshError = pre.refreshError,
                isRefreshing = pre.isRefreshing,
                isLoadingMore = pre.isLoadingMore,
                hasMore = pre.hasMore,
                unreadCount = maxOf(0, resolvedUnread),
                entries = MessageCenterRules.buildMessageEntries(
                    friendRequestCount = friendCount,
                    challengeCount = challengeCount,
                ),
            )
        }

        val filtered = applyOverlay(listState.items, overlayState)
        val resolvedPhase = when (val lp = listState.phase) {
            is PagedHistoryList.Phase.Failed -> Phase.Failed(lp.message)
            PagedHistoryList.Phase.Loading -> Phase.Loading
            PagedHistoryList.Phase.Idle -> {
                if (filtered.isEmpty() && listState.loadedPage > 0) Phase.Empty else Phase.Idle
            }
            PagedHistoryList.Phase.Empty,
            PagedHistoryList.Phase.Loaded,
            -> if (filtered.isEmpty() && listState.loadedPage > 0) Phase.Empty else Phase.Loaded
        }
        val resolvedFailure = (listState.phase as? PagedHistoryList.Phase.Failed)?.let {
            LoadFailure(category = LoadFailure.Category.BUSINESS, message = it.message)
        }
        return Snapshot(
            items = filtered,
            phase = resolvedPhase,
            failure = resolvedFailure,
            refreshError = listState.refreshError,
            isRefreshing = listState.isRefreshing,
            isLoadingMore = listState.isLoadingMore,
            hasMore = listState.hasMore,
            unreadCount = activityState.unreadCount,
            entries = MessageCenterRules.buildMessageEntries(
                friendRequestCount = activityState.pendingFriendRequestCount,
                challengeCount = activityState.receivedChallengeCount,
            ),
        )
    }

    // 加载

    suspend fun onAppear() {
        if (isPreloaded) return
        activity.refreshIfNeeded()
        reloadIfNeeded()
    }

    suspend fun identityChanged() {
        if (isPreloaded) return
        reset()
        onAppear()
    }

    suspend fun retry() {
        if (isPreloaded) return
        val identity = session.currentIdentity ?: return
        loadFirstPage(identityKey = identityKey(identity))
    }

    /** 下拉刷新同时重读通知首屏与活动快照，对应小程序的 `onPullDownRefresh`。 */
    suspend fun refresh() {
        if (isPreloaded) return
        val identity = session.currentIdentity ?: return
        loadFirstPage(identityKey = identityKey(identity))
        activity.refresh()
    }

    suspend fun loadMore() {
        if (isPreloaded) return
        list.loadMore()
    }

    private suspend fun reloadIfNeeded() {
        val identity = session.currentIdentity
        if (identity == null) {
            reset()
            return
        }
        val key = identityKey(identity)
        val decision = synchronized(stateLock) {
            if (loadedIdentityKey.isNotEmpty() && loadedIdentityKey != key) {
                resetLocked()
            }
            MessageCenterRules.resolveNotificationReload(
                identityKey = key,
                loadedIdentityKey = loadedIdentityKey,
                requestedIdentityKey = requestedIdentityKey,
                loadedScopeVersion = loadedScopeVersion,
                scopeVersion = activity.state.value.dirtySeq,
            )
        }
        if (decision != NotificationReloadDecision.LOAD) return
        loadFirstPage(identityKey = key)
    }

    private suspend fun loadFirstPage(identityKey: String) {
        val currentIdentity = session.currentIdentity ?: return
        if (identityKey(currentIdentity) != identityKey) return
        // 以请求开始时的失效版本为准：加载期间到达的新通知会让下一次显示再刷新。
        val scopeVersion = activity.state.value.dirtySeq
        synchronized(stateLock) {
            requestedIdentityKey = identityKey
        }
        list.refresh()
        val latestIdentity = session.currentIdentity ?: return
        if (identityKey(latestIdentity) != identityKey) return
        synchronized(stateLock) {
            // 失败时也要清掉，否则下次显示会被误判为「该身份的加载仍在进行」而不再回源。
            requestedIdentityKey = ""
            if (list.state.value.phase is PagedHistoryList.Phase.Failed) return
            loadedIdentityKey = identityKey
            loadedScopeVersion = scopeVersion
            _overlay.value = LocalOverlay()
        }
    }

    private fun reset() {
        synchronized(stateLock) {
            resetLocked()
        }
    }

    private fun resetLocked() {
        list.syncIdentity()
        loadedIdentityKey = ""
        requestedIdentityKey = ""
        loadedScopeVersion = -1
        _overlay.value = LocalOverlay()
    }

    private fun identityKey(identity: SessionIdentity): String =
        "${identity.userId}:${identity.generation}"

    private fun applyOverlay(
        raw: List<NotificationInfo>,
        overlay: LocalOverlay,
    ): List<NotificationInfo> = raw.mapNotNull { item ->
        if (overlay.deletedIds.contains(item.id)) return@mapNotNull null
        if (overlay.isAllRead || overlay.readIds.contains(item.id)) {
            item.copy(isRead = true)
        } else {
            item
        }
    }

    // 写操作

    /** 标记已读；失败时保持原状（JS 与 iOS 均只在成功后计数）。 */
    suspend fun markRead(item: NotificationInfo) {
        if (isRead(item)) return
        val identity = session.currentIdentity ?: return
        try {
            api.markRead(id = item.id)
            if (session.currentIdentity != identity) return
            synchronized(stateLock) {
                val current = _overlay.value
                _overlay.value = current.copy(readIds = current.readIds + item.id)
            }
            activity.decrementUnread()
        } catch (_: Throwable) {
            // 保持原状
        }
    }

    suspend fun markAllRead(): Boolean {
        val identity = session.currentIdentity ?: return false
        return try {
            api.markAllRead()
            if (session.currentIdentity != identity) return false
            synchronized(stateLock) {
                _overlay.value = _overlay.value.copy(isAllRead = true)
            }
            activity.setUnreadCount(0)
            true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun delete(item: NotificationInfo): Boolean {
        val identity = session.currentIdentity ?: return false
        return try {
            api.delete(id = item.id)
            if (session.currentIdentity != identity) return false
            val wasUnread = !isRead(item)
            synchronized(stateLock) {
                val current = _overlay.value
                _overlay.value = current.copy(deletedIds = current.deletedIds + item.id)
            }
            if (wasUnread) {
                activity.decrementUnread()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        /** 同步快照工厂：供 Robolectric 截图测试注入静态数据，自动跳过网络请求。 */
        fun preloaded(
            session: SessionStore,
            activity: ActivityStore,
            items: List<NotificationInfo> = emptyList(),
            phase: Phase = if (items.isEmpty()) Phase.Empty else Phase.Loaded,
            unreadCount: Int? = null,
            pendingFriendRequestCount: Int? = null,
            receivedChallengeCount: Int? = null,
            refreshError: String? = null,
            isRefreshing: Boolean = false,
            isLoadingMore: Boolean = false,
            hasMore: Boolean = false,
            now: Instant = Instant.now(),
        ): MessageCenterModel = MessageCenterModel(
            session = session,
            activity = activity,
            preloadedSnapshot = PreloadedSnapshot(
                items = items,
                phase = phase,
                refreshError = refreshError,
                isRefreshing = isRefreshing,
                isLoadingMore = isLoadingMore,
                hasMore = hasMore,
                unreadCount = unreadCount,
                pendingFriendRequestCount = pendingFriendRequestCount,
                receivedChallengeCount = receivedChallengeCount,
            ),
            nowProvider = { now },
        )
    }
}
