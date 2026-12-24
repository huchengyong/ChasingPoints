package cn.dianzaozao.zhuifen.app

import cn.dianzaozao.zhuifen.core.domain.ServerClock
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.profile.MatchInviteState
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

data class ActivityState(
    val currentMatch: CurrentMatchInfo? = null,
    val currentChallenge: ChallengeInfo? = null,
    val receivedChallengeCount: Int = 0,
    val challengeServerTime: String = "",
    /** 约球分区读不到时为 false：页面不得把未知当成「没有约球」。 */
    val challengeAvailable: Boolean = true,
    val unreadCount: Int = 0,
    val pendingFriendRequestCount: Int = 0,
    val latestSeasonRollover: NotificationInfo? = null,
    /** 用户数据版本：实时通道通知「战绩 / 段位等已变化」时 +1，页面据此决定是否重读。 */
    val userDataRevision: Int = 0,
    val isLoaded: Boolean = false,
    /** 每次标脏 +1；消息中心用它判断通知列表是否需要回源。 */
    val dirtySeq: Int = 0,
    val messageBadge: MessageBadge = MessageBadge.None,
)

/** 全应用共享的活动状态，按身份隔离。读取来源是聚合接口 `GET /api/user/bootstrap`。 */
class ActivityStore(
    private val session: SessionStore,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val stateLock = Any()

    private val _state = MutableStateFlow(ActivityState())
    val state: StateFlow<ActivityState> = _state.asStateFlow()

    private val _matchInviteStates = MutableSharedFlow<MatchInviteState>(extraBufferCapacity = 8)

    /** 出示的匹配码被扫 / 被放开的推送；续期会重复下发，所以用事件而不是状态。 */
    val matchInviteStates: SharedFlow<MatchInviteState> = _matchInviteStates.asSharedFlow()

    fun publishMatchInviteState(state: MatchInviteState) {
        _matchInviteStates.tryEmit(state)
    }

    private var owner: SessionIdentity? = null
    private var loadedAtMs: Long? = null
    private var isDirty: Boolean = true
    private var requestToken: Int = 0
    private var activeLoad: CompletableDeferred<Unit>? = null

    /** 消息 Tab 角标，对应 `resolveMessageBadge`。 */
    val messageBadge: MessageBadge
        get() = synchronized(stateLock) {
            val current = _state.value
            computeMessageBadge(
                signedIn = session.currentIdentity != null,
                unreadCount = current.unreadCount,
                pendingFriendRequestCount = current.pendingFriendRequestCount,
                receivedChallengeCount = current.receivedChallengeCount,
            )
        }

    /** 身份变化时清空；没有身份时保持清空状态。 */
    fun syncIdentity() {
        synchronized(stateLock) {
            syncIdentityLocked()
        }
    }

    /** 未读过、已标脏或超过 30 秒时读取；同一时刻只有一个在途读取（并发调用共用它）。 */
    suspend fun refreshIfNeeded() {
        val shouldLoad = synchronized(stateLock) {
            syncIdentityLocked()
            if (session.currentIdentity == null) return
            val expired = loadedAtMs?.let { nowMs() - it >= FRESHNESS_MS } ?: true
            !_state.value.isLoaded || isDirty || expired
        }
        if (!shouldLoad) return
        performLoad()
    }

    /** 强制读取。 */
    suspend fun refresh() {
        val canLoad = synchronized(stateLock) {
            syncIdentityLocked()
            session.currentIdentity != null
        }
        if (!canLoad) return
        performLoad()
    }

    /** 标脏后的补读：有在途读取先等它结束，仍然是脏的再读一次。 */
    suspend fun refreshIfDirty() {
        val inFlightToWait = synchronized(stateLock) {
            syncIdentityLocked()
            if (!isDirty) return
            activeLoad
        }
        inFlightToWait?.await()
        val shouldLoad = synchronized(stateLock) {
            session.currentIdentity != null && session.currentIdentity == owner && isDirty
        }
        if (!shouldLoad) return
        performLoad()
    }

    /** 写操作成功或实时通道通知后调用：标脏并递增序号；读取期间发生的标脏不会被该次响应清掉。 */
    fun markDirty() {
        synchronized(stateLock) {
            if (session.currentIdentity == null) return
            isDirty = true
            _state.value = _state.value.copy(dirtySeq = _state.value.dirtySeq + 1)
        }
    }

    fun setUnreadCount(count: Int) {
        synchronized(stateLock) {
            updateCountersLocked(unreadCount = max(0, count))
        }
    }

    fun decrementUnread() {
        synchronized(stateLock) {
            val current = _state.value.unreadCount
            if (current > 0) {
                updateCountersLocked(unreadCount = current - 1)
            }
        }
    }

    fun setPendingFriendRequestCount(count: Int) {
        synchronized(stateLock) {
            updateCountersLocked(pendingFriendRequestCount = max(0, count))
        }
    }

    fun clearLatestSeasonRollover() {
        synchronized(stateLock) {
            _state.value = _state.value.copy(latestSeasonRollover = null)
        }
    }

    fun bumpUserDataRevision() {
        synchronized(stateLock) {
            _state.value = _state.value.copy(userDataRevision = _state.value.userDataRevision + 1)
        }
    }

    private suspend fun performLoad() {
        val existing: CompletableDeferred<Unit>?
        val created: CompletableDeferred<Unit>?
        var identity: SessionIdentity? = null
        var startDirtySeq = 0
        var token = 0

        synchronized(stateLock) {
            val currentInFlight = activeLoad
            if (currentInFlight != null) {
                existing = currentInFlight
                created = null
            } else {
                val currentIdentity = session.currentIdentity ?: return
                val deferred = CompletableDeferred<Unit>()
                activeLoad = deferred
                existing = null
                created = deferred
                identity = currentIdentity
                startDirtySeq = _state.value.dirtySeq
                token = requestToken
            }
        }

        if (existing != null) {
            existing.await()
            return
        }

        val deferred = created!!
        try {
            load(identity = identity!!, token = token, startDirtySeq = startDirtySeq)
        } finally {
            synchronized(stateLock) {
                if (activeLoad === deferred) {
                    activeLoad = null
                }
            }
            deferred.complete(Unit)
        }
    }

    private suspend fun load(identity: SessionIdentity, token: Int, startDirtySeq: Int) {
        try {
            val response: ActivityBootstrapResponse = session.authorizedRequest("/api/user/bootstrap")
            synchronized(stateLock) {
                if (token != requestToken || session.currentIdentity != identity || owner != identity) {
                    return
                }
                applyLocked(response, startDirtySeq = startDirtySeq)
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
            // 整体失败（网络 / 5xx）：状态不变、保持脏，等下一次补读。
            synchronized(stateLock) {
                if (token == requestToken && session.currentIdentity == identity) {
                    isDirty = true
                }
            }
        }
    }

    /** 逐条对应小程序 `applyBootstrap` 与 iOS `ActivityStore.apply`：不可用分区保留旧值，任何分区不可用都保持脏。 */
    private fun applyLocked(response: ActivityBootstrapResponse, startDirtySeq: Int) {
        val availability = response.availability.orEmpty()
        fun available(scope: String): Boolean = availability[scope] != false

        val current = _state.value
        val nextMatch = if (available("current_match")) response.currentMatch else current.currentMatch
        val nextChallenge = if (available("current_challenge")) response.currentChallenge else current.currentChallenge
        val nextReceivedCount = if (available("challenge_received_count")) {
            max(0, response.receivedPendingChallengeCount)
        } else {
            current.receivedChallengeCount
        }
        val nextChallengeAvailable = if (CHALLENGE_SCOPES.any { availability.containsKey(it) }) {
            CHALLENGE_SCOPES.all { availability[it] != false }
        } else {
            current.challengeAvailable
        }
        val nextServerTime = if (response.serverTime.isNotEmpty()) {
            ServerClock.sync(serverTime = response.serverTime)
            response.serverTime
        } else {
            current.challengeServerTime
        }
        val nextUnreadCount = if (available("unread_count")) {
            max(0, response.unreadCount)
        } else {
            current.unreadCount
        }
        val nextPendingFriendCount = if (available("pending_friend_request_count")) {
            max(0, response.pendingFriendRequestCount)
        } else {
            current.pendingFriendRequestCount
        }
        val nextSeasonRollover = if (available("latest_season_rollover")) {
            response.latestSeasonRollover
        } else {
            current.latestSeasonRollover
        }

        val partial = REQUIRED_SCOPES.any { availability[it] == false }
        val nextBadge = computeMessageBadge(
            signedIn = session.currentIdentity != null,
            unreadCount = nextUnreadCount,
            pendingFriendRequestCount = nextPendingFriendCount,
            receivedChallengeCount = nextReceivedCount,
        )

        _state.value = current.copy(
            currentMatch = nextMatch,
            currentChallenge = nextChallenge,
            receivedChallengeCount = nextReceivedCount,
            challengeServerTime = nextServerTime,
            challengeAvailable = nextChallengeAvailable,
            unreadCount = nextUnreadCount,
            pendingFriendRequestCount = nextPendingFriendCount,
            latestSeasonRollover = nextSeasonRollover,
            isLoaded = true,
            messageBadge = nextBadge,
        )
        // 读取期间发生的新标脏不得被这份快照覆盖。
        isDirty = partial || _state.value.dirtySeq > startDirtySeq
        loadedAtMs = nowMs()
    }

    private fun updateCountersLocked(
        unreadCount: Int = _state.value.unreadCount,
        pendingFriendRequestCount: Int = _state.value.pendingFriendRequestCount,
    ) {
        val current = _state.value
        val nextBadge = computeMessageBadge(
            signedIn = session.currentIdentity != null,
            unreadCount = unreadCount,
            pendingFriendRequestCount = pendingFriendRequestCount,
            receivedChallengeCount = current.receivedChallengeCount,
        )
        _state.value = current.copy(
            unreadCount = unreadCount,
            pendingFriendRequestCount = pendingFriendRequestCount,
            messageBadge = nextBadge,
        )
    }

    private fun syncIdentityLocked() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        requestToken += 1
        activeLoad?.complete(Unit)
        activeLoad = null
        resetStateLocked()
    }

    private fun resetStateLocked() {
        _state.value = ActivityState()
        loadedAtMs = null
        isDirty = true
    }

    companion object {
        const val FRESHNESS_MS: Long = 30_000L

        private val CHALLENGE_SCOPES = listOf(
            "current_challenge",
            "challenge_received_count",
        )

        private val REQUIRED_SCOPES = listOf(
            "current_match",
            "current_challenge",
            "challenge_received_count",
            "unread_count",
            "pending_friend_request_count",
            "latest_season_rollover",
        )

        internal fun computeMessageBadge(
            signedIn: Boolean,
            unreadCount: Int,
            pendingFriendRequestCount: Int,
            receivedChallengeCount: Int,
        ): MessageBadge {
            if (!signedIn) return MessageBadge.None
            val unread = max(0, unreadCount)
            if (unread > 0) {
                return MessageBadge.Text(if (unread > 99) "99+" else unread.toString())
            }
            if (max(0, pendingFriendRequestCount) + max(0, receivedChallengeCount) > 0) {
                return MessageBadge.Dot
            }
            return MessageBadge.None
        }
    }
}
