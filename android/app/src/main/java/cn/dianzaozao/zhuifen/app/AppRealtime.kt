package cn.dianzaozao.zhuifen.app

import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.core.platform.NetworkStatusMonitor
import cn.dianzaozao.zhuifen.core.realtime.RealtimeMessage
import cn.dianzaozao.zhuifen.core.realtime.UserRealtime
import cn.dianzaozao.zhuifen.core.realtime.WSMessageType
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.profile.MatchInviteState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** 把用户实时通道接到应用生命周期与共享活动状态，1:1 复刻 iOS `AppRealtime.swift`。 */
class AppRealtime(
    private val session: SessionStore,
    private val activity: ActivityStore,
    private val user: UserRealtime = UserRealtime(session),
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val lock = Any()
    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + dispatcher)
    private val json = ApiClient.defaultJson()

    private var connectedIdentity: SessionIdentity? = null
    private var foreground: Boolean = true
    private var online: Boolean = true
    private var networkMonitor: NetworkStatusMonitor? = null

    init {
        // 会话失效是一条带凭据的普通请求：由 SessionStore 走标准 401 / SESSION_INVALID 清理。
        user.sessionInvalidHandler = {
            scope.launch { activity.refresh() }
        }
        user.reconnectedHandler = { refreshActivity() }
        user.on(WSMessageType.notificationUpdate) { message ->
            handleNotificationUpdate(message)
        }
        user.on(WSMessageType.userDataUpdated) { message ->
            handleUserDataUpdated(message)
        }
        user.on(WSMessageType.rankInfoUpdated) { message ->
            handleRankInfoUpdated(message)
        }
        user.on(WSMessageType.matchStart) {
            refreshActivity()
        }
        user.on(WSMessageType.matchInviteState) { message ->
            handleMatchInviteState(message)
        }
    }

    /** 身份出现 → 连接；身份消失或变化 → 断开后按新身份重连。 */
    suspend fun handleIdentityChange() {
        val identity = session.currentIdentity
        if (identity == null) {
            user.disconnect()
            synchronized(lock) { connectedIdentity = null }
            return
        }
        val (alreadyConnected, shouldDisconnectOld) = synchronized(lock) {
            val sameAndOpen = connectedIdentity == identity && user.isConnected
            val needsReset = connectedIdentity != null || user.target != null
            sameAndOpen to needsReset
        }
        if (alreadyConnected) return
        if (shouldDisconnectOld) {
            user.disconnect()
        }
        synchronized(lock) { connectedIdentity = identity }
        connectIfPossible()
    }

    fun setForeground(value: Boolean) {
        val changed = synchronized(lock) {
            if (foreground == value) return
            foreground = value
            if (!value) connectedIdentity = null
            true
        }
        if (!changed) return
        user.setForeground(value)
        if (value) {
            scope.launch { connectIfPossible() }
        } else {
            // 小程序进入后台时同时断开，回到前台再重新连接。
            user.disconnect()
            // 后台收不到推送：回到前台时重新读一次，不沿用 30 秒内的旧状态。
            activity.markDirty()
        }
    }

    fun setNetworkOnline(value: Boolean) {
        val changed = synchronized(lock) {
            if (online == value) return
            online = value
            if (!value) connectedIdentity = null
            true
        }
        if (!changed) return
        user.setNetworkOnline(value)
        if (value) {
            scope.launch { connectIfPossible() }
        }
    }

    /** 根页面只调用一次；监听器由本对象强引用，界面重建不会丢回调。重复调用无效。 */
    fun startNetworkMonitoring(monitor: NetworkStatusMonitor) {
        val accepted = synchronized(lock) {
            if (networkMonitor != null) return
            networkMonitor = monitor
            true
        }
        if (!accepted) return
        monitor.onStatusChange = { isOnline ->
            setNetworkOnline(isOnline)
        }
        monitor.start()
    }

    fun stop() {
        val monitor = synchronized(lock) {
            connectedIdentity = null
            val current = networkMonitor
            networkMonitor = null
            current
        }
        monitor?.onStatusChange = null
        monitor?.stop()
        user.disconnect()
        job.cancelChildren()
    }

    private suspend fun connectIfPossible() {
        val identity = session.currentIdentity
        if (identity == null) {
            user.disconnect()
            synchronized(lock) { connectedIdentity = null }
            return
        }
        val canConnect = synchronized(lock) { foreground && online }
        if (!canConnect) return
        try {
            user.connect(authGeneration = identity.generation)
            synchronized(lock) { connectedIdentity = identity }
        } catch (_: Throwable) {
            synchronized(lock) { connectedIdentity = null }
        }
    }

    // 实时消息

    private fun handleNotificationUpdate(message: RealtimeMessage) {
        if (session.currentIdentity == null) return
        val payload = message.decodePayload<NotificationUpdatePayload>(json)
        payload?.unreadCount?.let { activity.setUnreadCount(it) }
        activity.markDirty()
        scope.launch { activity.refreshIfDirty() }
    }

    private fun handleRankInfoUpdated(message: RealtimeMessage) {
        handleUserDataUpdated(message)
    }

    private fun handleUserDataUpdated(message: RealtimeMessage) {
        if (session.currentIdentity == null) return
        val payload = message.decodePayload<UserDataUpdatedPayload>(json)
        payload?.pendingFriendRequestCount?.let { activity.setPendingFriendRequestCount(it) }
        activity.bumpUserDataRevision()
        activity.markDirty()
    }

    /** 收到开局推送时读一次；重连后也读一次，补上断线时漏掉的推送，正在出示的二维码页据此自动进入对局。 */
    private fun refreshActivity() {
        if (session.currentIdentity == null) return
        activity.markDirty()
        scope.launch { activity.refreshIfDirty() }
    }

    private fun handleMatchInviteState(message: RealtimeMessage) {
        if (session.currentIdentity == null) return
        message.decodePayload<MatchInviteState>(json)?.let(activity::publishMatchInviteState)
    }

    @Serializable
    private data class NotificationUpdatePayload(
        val unreadCount: Int? = null,
        val category: String? = null,
    )

    @Serializable
    private data class UserDataUpdatedPayload(
        val scopes: List<String>? = null,
        val pendingFriendRequestCount: Int? = null,
        val competitiveRevision: Long? = null,
    )
}
