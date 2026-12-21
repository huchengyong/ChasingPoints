package cn.dianzaozao.zhuifen.features.challenge

import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.ChallengeInfo
import cn.dianzaozao.zhuifen.app.ChallengeTab
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.ChallengeComposeTarget
import cn.dianzaozao.zhuifen.core.domain.ServerClock
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityChaseRules
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityGatePrompt
import java.time.ZoneId
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 约球列表状态，对应小程序 `subPages/social/challenges.vue` 与 iOS `ChallengesModel.swift`：
 * 收到 / 进行中 / 约球记录三个分栏。
 */
class ChallengesModel(
    private val session: SessionStore,
    private val activity: ActivityStore,
    initialTab: ChallengeTab,
    private val api: ChallengeApi = ChallengeApi(session),
    private val zoneIdProvider: () -> ZoneId = { AppFormat.currentZoneId },
) {
    sealed interface Phase {
        data object Loading : Phase
        data object Loaded : Phase
        data object Empty : Phase
        data class Failed(val failure: LoadFailure) : Phase
    }

    sealed interface Prompt {
        data class Cancel(val item: ChallengeInfo) : Prompt
        data class Abandon(val item: ChallengeInfo) : Prompt
        data class CloseOwn(val item: ChallengeInfo) : Prompt
        data class TypeConflict(val message: String) : Prompt
        data class VitalityEmpty(val prompt: VitalityGatePrompt) : Prompt
    }

    sealed interface Navigation {
        data class Waiting(val challengeId: Long) : Navigation
        data class Match(val matchId: Long) : Navigation
        data class Compose(val target: ChallengeComposeTarget) : Navigation
    }

    data class UiState(
        val tab: ChallengeTab = ChallengeTab.RECEIVED,
        val activeItems: List<ChallengeInfo> = emptyList(),
        val historyItems: List<ChallengeInfo> = emptyList(),
        val nextBeforeId: Long = 0L,
        val serverTime: String = "",
        val activeLoaded: Boolean = false,
        val historyLoaded: Boolean = false,
        val activeLoading: Boolean = true,
        val historyLoading: Boolean = true,
        val isLoadingMoreHistory: Boolean = false,
        val isActing: Boolean = false,
        val activeFailure: LoadFailure? = null,
        val historyFailure: LoadFailure? = null,
        val activeRefreshError: String? = null,
        val historyRefreshError: String? = null,
        val historyLoadMoreError: String? = null,
        val prompt: Prompt? = null,
        val feedback: String? = null,
        val navigation: Navigation? = null,
    ) {
        val refreshError: String?
            get() = if (tab == ChallengeTab.HISTORY) historyRefreshError else activeRefreshError

        val emptyText: String
            get() = ChallengeRules.emptyText(tab = tab)

        val hasMoreHistory: Boolean
            get() = nextBeforeId > 0L

        fun itemsFor(myUserId: Long): List<ChallengeInfo> = when (tab) {
            ChallengeTab.RECEIVED -> activeItems.filter {
                ChallengeRules.isMineReceivedPending(it, userId = myUserId)
            }
            ChallengeTab.SENT -> activeItems.filter {
                ChallengeRules.isMineSentPending(it, userId = myUserId) || it.status == 1 || it.status == 6
            }
            ChallengeTab.HISTORY -> historyItems
        }

        fun receivedCountFor(myUserId: Long): Int =
            activeItems.count { ChallengeRules.isMineReceivedPending(it, userId = myUserId) }

        fun phaseFor(myUserId: Long): Phase {
            if (tab == ChallengeTab.HISTORY) {
                if (historyLoading && !historyLoaded) return Phase.Loading
                if (historyFailure != null && historyItems.isEmpty()) return Phase.Failed(historyFailure)
                return if (historyItems.isEmpty()) Phase.Empty else Phase.Loaded
            }
            val currentItems = itemsFor(myUserId)
            if (activeLoading && !activeLoaded) return Phase.Loading
            if (activeFailure != null && currentItems.isEmpty()) return Phase.Failed(activeFailure)
            return if (currentItems.isEmpty()) Phase.Empty else Phase.Loaded
        }
    }

    private val stateLock = Any()
    private var owner: SessionIdentity? = session.currentIdentity
    private var historyDirty: Boolean = true
    private var historyDirtySeq: Int = 0
    private var activeToken: Int = 0
    private var historyToken: Int = 0
    private var skipAutoLoad: Boolean = false

    private val _state = MutableStateFlow(UiState(tab = initialTab))
    val state: StateFlow<UiState> = _state.asStateFlow()

    val tab: ChallengeTab get() = _state.value.tab
    val activeItems: List<ChallengeInfo> get() = _state.value.activeItems
    val historyItems: List<ChallengeInfo> get() = _state.value.historyItems
    val nextBeforeId: Long get() = _state.value.nextBeforeId
    val serverTime: String get() = _state.value.serverTime
    val activeLoading: Boolean get() = _state.value.activeLoading
    val historyLoading: Boolean get() = _state.value.historyLoading
    val isLoadingMoreHistory: Boolean get() = _state.value.isLoadingMoreHistory
    val isActing: Boolean get() = _state.value.isActing
    val activeFailure: LoadFailure? get() = _state.value.activeFailure
    val historyFailure: LoadFailure? get() = _state.value.historyFailure
    val activeRefreshError: String? get() = _state.value.activeRefreshError
    val historyRefreshError: String? get() = _state.value.historyRefreshError
    val historyLoadMoreError: String? get() = _state.value.historyLoadMoreError
    val prompt: Prompt? get() = _state.value.prompt
    val feedback: String? get() = _state.value.feedback
    val navigation: Navigation? get() = _state.value.navigation

    val myUserId: Long get() = session.currentIdentity?.userId ?: 0L
    val receivedCount: Int get() = _state.value.receivedCountFor(myUserId)
    val items: List<ChallengeInfo> get() = _state.value.itemsFor(myUserId)
    val phase: Phase get() = _state.value.phaseFor(myUserId)
    val refreshError: String? get() = _state.value.refreshError
    val emptyText: String get() = _state.value.emptyText
    val hasMoreHistory: Boolean get() = _state.value.hasMoreHistory

    internal fun currentZoneId(): ZoneId = zoneIdProvider()

    fun opponent(item: ChallengeInfo): ChallengeListItemView =
        ChallengeRules.opponent(item, userId = myUserId)

    fun statusLabel(item: ChallengeInfo): String =
        ChallengeRules.statusLabel(item, userId = myUserId)

    fun isOpponentWaiting(item: ChallengeInfo): Boolean {
        val waitingId = item.waitingUserId ?: 0L
        return item.status == 1 && waitingId > 0L && waitingId != myUserId
    }

    fun setPrompt(value: Prompt?) {
        synchronized(stateLock) {
            _state.value = _state.value.copy(prompt = value)
        }
    }

    fun clearFeedback() {
        synchronized(stateLock) {
            if (_state.value.feedback != null) {
                _state.value = _state.value.copy(feedback = null)
            }
        }
    }

    fun clearNavigation() {
        synchronized(stateLock) {
            if (_state.value.navigation != null) {
                _state.value = _state.value.copy(navigation = null)
            }
        }
    }

    // region 读取

    suspend fun onAppear() {
        val shouldReload = synchronized(stateLock) {
            if (skipAutoLoad && session.currentIdentity == owner) {
                false
            } else {
                syncIdentityLocked()
                true
            }
        }
        if (!shouldReload) return
        reload()
    }

    suspend fun retry() {
        synchronized(stateLock) {
            skipAutoLoad = false
            syncIdentityLocked()
        }
        reload()
    }

    suspend fun switchTab(value: ChallengeTab) {
        val (loadHistoryNow, loadActiveNow) = synchronized(stateLock) {
            _state.value = _state.value.copy(tab = value)
            syncIdentityLocked()
            val current = _state.value
            if (value == ChallengeTab.HISTORY) {
                (!current.historyLoaded || historyDirty) to false
            } else {
                false to !current.activeLoaded
            }
        }
        if (loadHistoryNow) {
            loadHistory()
        } else if (loadActiveNow) {
            loadActive()
        }
    }

    suspend fun loadMoreHistory() {
        val (cursor, currentOwner) = synchronized(stateLock) {
            val current = _state.value
            val id = session.currentIdentity
            if (current.isLoadingMoreHistory || current.nextBeforeId <= 0L || id == null) {
                return
            }
            _state.value = current.copy(isLoadingMoreHistory = true)
            current.nextBeforeId to id
        }

        try {
            val response = api.history(beforeId = cursor)
            synchronized(stateLock) {
                val current = _state.value
                if (session.currentIdentity != currentOwner ||
                    current.nextBeforeId != cursor ||
                    current.tab != ChallengeTab.HISTORY
                ) {
                    _state.value = current.copy(isLoadingMoreHistory = false)
                    return
                }
                _state.value = current.copy(
                    historyItems = current.historyItems + response.list,
                    nextBeforeId = response.nextBeforeId ?: 0L,
                    historyLoadMoreError = null,
                    isLoadingMoreHistory = false,
                )
            }
        } catch (error: Throwable) {
            synchronized(stateLock) {
                val current = _state.value
                if (session.currentIdentity == currentOwner && !isCancellation(error)) {
                    _state.value = current.copy(
                        historyLoadMoreError = errorMessage(error),
                        isLoadingMoreHistory = false,
                    )
                } else {
                    _state.value = current.copy(isLoadingMoreHistory = false)
                }
            }
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
        }
    }

    private suspend fun reload() {
        loadActive()
        val shouldLoadHistory = synchronized(stateLock) {
            _state.value.historyLoaded || _state.value.tab == ChallengeTab.HISTORY
        }
        if (shouldLoadHistory) {
            loadHistory()
        }
    }

    private suspend fun loadActive() {
        val (token, currentOwner) = synchronized(stateLock) {
            val id = session.currentIdentity
            if (id == null) {
                _state.value = _state.value.copy(
                    activeLoading = false,
                    activeLoaded = false,
                )
                return
            }
            activeToken += 1
            if (!_state.value.activeLoaded) {
                _state.value = _state.value.copy(activeLoading = true)
            }
            activeToken to id
        }

        try {
            val pending = api.pending()
            val summary = runCatching { api.summary() }.getOrNull()
            synchronized(stateLock) {
                if (token != activeToken || session.currentIdentity != currentOwner) return
                val current = _state.value
                val nextServerTime = if (summary != null && summary.success && summary.serverTime.isNotEmpty()) {
                    ServerClock.sync(serverTime = summary.serverTime)
                    summary.serverTime
                } else {
                    current.serverTime
                }
                _state.value = current.copy(
                    activeItems = pending.list,
                    serverTime = nextServerTime,
                    activeLoaded = true,
                    activeFailure = null,
                    activeRefreshError = null,
                    activeLoading = false,
                )
            }
        } catch (error: Throwable) {
            synchronized(stateLock) {
                if (token == activeToken && session.currentIdentity == currentOwner) {
                    val current = _state.value
                    if (isCancellation(error)) {
                        _state.value = current.copy(activeLoading = false)
                    } else if (current.activeLoaded) {
                        _state.value = current.copy(
                            activeLoading = false,
                            activeRefreshError = errorMessage(error),
                        )
                    } else {
                        _state.value = current.copy(
                            activeLoading = false,
                            activeFailure = LoadFailure(error),
                        )
                    }
                }
            }
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
        }
    }

    private suspend fun loadHistory() {
        val (token, currentOwner, startDirtySeq) = synchronized(stateLock) {
            val id = session.currentIdentity
            if (id == null) {
                _state.value = _state.value.copy(
                    historyLoading = false,
                    historyLoaded = false,
                )
                return
            }
            historyToken += 1
            val currentSeq = historyDirtySeq
            if (!_state.value.historyLoaded) {
                _state.value = _state.value.copy(historyLoading = true)
            }
            Triple(historyToken, id, currentSeq)
        }

        var shouldReload = false
        try {
            val response = api.history()
            synchronized(stateLock) {
                if (token != historyToken || session.currentIdentity != currentOwner) return
                historyDirty = historyDirtySeq > startDirtySeq
                _state.value = _state.value.copy(
                    historyItems = response.list,
                    nextBeforeId = response.nextBeforeId ?: 0L,
                    historyLoaded = true,
                    historyFailure = null,
                    historyRefreshError = null,
                    historyLoadMoreError = null,
                    historyLoading = false,
                )
                if (historyDirty && historyDirtySeq > startDirtySeq && _state.value.tab == ChallengeTab.HISTORY) {
                    shouldReload = true
                }
            }
        } catch (error: Throwable) {
            synchronized(stateLock) {
                if (token == historyToken && session.currentIdentity == currentOwner) {
                    val current = _state.value
                    if (isCancellation(error)) {
                        _state.value = current.copy(historyLoading = false)
                    } else if (current.historyLoaded) {
                        _state.value = current.copy(
                            historyLoading = false,
                            historyRefreshError = errorMessage(error),
                        )
                    } else {
                        _state.value = current.copy(
                            historyLoading = false,
                            historyFailure = LoadFailure(error),
                        )
                    }
                }
            }
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
        }
        if (shouldReload) {
            loadHistory()
        }
    }

    // endregion

    // region 写操作

    suspend fun accept(item: ChallengeInfo, confirmCloseOwn: Boolean = false) {
        val currentOwner = beginAction() ?: return
        var shouldReload = false
        try {
            val response = api.accept(
                challengeId = item.id,
                confirmCloseOwnPending = confirmCloseOwn,
            )
            var matched = false
            var accepted = false
            synchronized(stateLock) {
                if (session.currentIdentity != currentOwner) return
                markHistoryDirtyLocked()
                val matchId = response.matchId
                if (matchId != null && matchId > 0L) {
                    matched = true
                    _state.value = _state.value.copy(navigation = Navigation.Match(matchId))
                } else {
                    accepted = true
                    val targetId = if (response.challengeId > 0L) response.challengeId else item.id
                    _state.value = _state.value.copy(
                        feedback = if (confirmCloseOwn) "已接受" else "已接受，双方进入后正式开局",
                        navigation = Navigation.Waiting(targetId),
                    )
                }
            }
            if (matched) {
                activity.markDirty()
                return
            }
            if (accepted) {
                activity.markDirty()
                shouldReload = true
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) throw error
            synchronized(stateLock) {
                if (session.currentIdentity != currentOwner) return
                val apiError = error as? ApiError
                val message = apiError?.message.orEmpty()
                val failure = apiError?.decodeBody<ChallengeFailureDetails>()
                val gatePrompt = VitalityChaseRules.resolveGatePrompt(
                    blockReason = failure?.blockReason,
                    message = message,
                    hasReviveCard = failure?.hasReviveCard,
                    availableReviveCards = failure?.availableReviveCards,
                    isMember = failure?.isMember,
                )
                when {
                    failure?.needConfirmCloseOwn == true -> {
                        _state.value = _state.value.copy(prompt = Prompt.CloseOwn(item))
                    }
                    failure?.typeConflict == true -> {
                        _state.value = _state.value.copy(prompt = Prompt.TypeConflict(message = message))
                    }
                    gatePrompt != null -> {
                        _state.value = if (gatePrompt.kind == VitalityGatePrompt.Kind.SELF_EMPTY) {
                            _state.value.copy(prompt = Prompt.VitalityEmpty(gatePrompt))
                        } else {
                            _state.value.copy(feedback = gatePrompt.message)
                        }
                    }
                    else -> {
                        val banTip = formatBanTip(failure?.banUntil)
                        _state.value = _state.value.copy(
                            feedback = "${message.ifEmpty { "接受失败" }}$banTip",
                        )
                    }
                }
            }
        } finally {
            endAction()
        }
        if (shouldReload) reload()
    }

    suspend fun reject(item: ChallengeInfo) {
        val currentOwner = beginAction() ?: return
        var shouldReload = false
        try {
            api.reject(challengeId = item.id)
            val applied = synchronized(stateLock) {
                if (session.currentIdentity != currentOwner) {
                    false
                } else {
                    markHistoryDirtyLocked()
                    _state.value = _state.value.copy(feedback = "已拒绝")
                    true
                }
            }
            if (applied) {
                activity.markDirty()
                shouldReload = true
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) throw error
            synchronized(stateLock) {
                if (session.currentIdentity != currentOwner) return
                val message = (error as? ApiError)?.message.orEmpty()
                _state.value = _state.value.copy(feedback = message.ifEmpty { "操作失败" })
            }
        } finally {
            endAction()
        }
        if (shouldReload) reload()
    }

    suspend fun cancel(item: ChallengeInfo) {
        handleAction(request = { api.cancel(challengeId = item.id) }, successText = "约球已取消")
    }

    suspend fun abandon(item: ChallengeInfo) {
        handleAction(request = { api.abandon(challengeId = item.id) }, successText = "本次约球已结束")
    }

    private suspend fun handleAction(
        request: suspend () -> ChallengeActionResponse,
        successText: String,
    ) {
        val currentOwner = beginAction() ?: return
        var shouldReload = false
        try {
            val response = request()
            var matched = false
            var succeeded = false
            synchronized(stateLock) {
                if (session.currentIdentity != currentOwner) return
                markHistoryDirtyLocked()
                val matchId = response.matchId
                if (matchId != null && matchId > 0L) {
                    matched = true
                    _state.value = _state.value.copy(navigation = Navigation.Match(matchId))
                } else {
                    succeeded = true
                    _state.value = _state.value.copy(feedback = successText)
                }
            }
            if (matched) {
                activity.markDirty()
                return
            }
            if (succeeded) {
                activity.markDirty()
                shouldReload = true
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) throw error
            synchronized(stateLock) {
                if (session.currentIdentity != currentOwner) return
                val message = (error as? ApiError)?.message.orEmpty()
                _state.value = _state.value.copy(feedback = message.ifEmpty { "操作失败" })
            }
        } finally {
            endAction()
        }
        if (shouldReload) reload()
    }

    // endregion

    // region 导航

    fun openWaiting(item: ChallengeInfo) {
        synchronized(stateLock) {
            _state.value = _state.value.copy(navigation = Navigation.Waiting(item.id))
        }
    }

    fun openMatch(item: ChallengeInfo) {
        val matchId = item.matchId ?: return
        if (matchId <= 0L) return
        synchronized(stateLock) {
            _state.value = _state.value.copy(navigation = Navigation.Match(matchId))
        }
    }

    fun openDetail(item: ChallengeInfo) {
        if (item.status == 1 || item.status == 6) {
            openWaiting(item)
        }
    }

    fun rematch(item: ChallengeInfo) {
        val opponent = opponent(item)
        synchronized(stateLock) {
            _state.value = _state.value.copy(
                navigation = Navigation.Compose(
                    ChallengeComposeTarget(
                        userId = opponent.opponentId,
                        nickname = opponent.nickname,
                        avatar = opponent.avatar,
                        gameType = item.gameType,
                        matchMode = if (item.matchMode == "practice") "practice" else "ranked",
                    ),
                ),
            )
        }
    }

    // endregion

    private fun beginAction(): SessionIdentity? = synchronized(stateLock) {
        if (_state.value.isActing) return@synchronized null
        val current = session.currentIdentity ?: return@synchronized null
        _state.value = _state.value.copy(isActing = true)
        current
    }

    private fun endAction() {
        synchronized(stateLock) {
            _state.value = _state.value.copy(isActing = false)
        }
    }

    private fun markHistoryDirtyLocked() {
        historyDirty = true
        historyDirtySeq += 1
    }

    private fun errorMessage(error: Throwable): String {
        val message = (error as? ApiError)?.message.orEmpty()
        return message.ifEmpty { "加载失败" }
    }

    private fun isCancellation(error: Throwable): Boolean {
        if (error is ApiError && error.kind == ApiError.Kind.CANCELED) return true
        return error is CancellationException
    }

    private fun formatBanTip(banUntil: String?): String {
        if (banUntil.isNullOrEmpty()) return ""
        return "（${AppFormat.shortDateTime(banUntil, zoneId = zoneIdProvider())} 解禁）"
    }

    private fun syncIdentityLocked() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        skipAutoLoad = false
        activeToken += 1
        historyToken += 1
        historyDirty = true
        historyDirtySeq = 0
        _state.value = UiState(tab = _state.value.tab)
    }

    companion object {
        /** 供快照测试与预览同步注入约球三分栏状态，跳过自动网络请求。 */
        fun preloaded(
            session: SessionStore,
            activity: ActivityStore,
            initialTab: ChallengeTab = ChallengeTab.RECEIVED,
            activeItems: List<ChallengeInfo> = emptyList(),
            historyItems: List<ChallengeInfo> = emptyList(),
            nextBeforeId: Long = 0L,
            serverTime: String = "2026-08-25T12:00:00+08:00",
            activeFailure: LoadFailure? = null,
            historyFailure: LoadFailure? = null,
            activeRefreshError: String? = null,
            historyRefreshError: String? = null,
            historyLoadMoreError: String? = null,
            zoneId: ZoneId = AppFormat.currentZoneId,
        ): ChallengesModel = ChallengesModel(
            session = session,
            activity = activity,
            initialTab = initialTab,
            zoneIdProvider = { zoneId },
        ).apply {
            owner = session.currentIdentity
            skipAutoLoad = true
            historyDirty = false
            _state.value = UiState(
                tab = initialTab,
                activeItems = activeItems,
                historyItems = historyItems,
                nextBeforeId = nextBeforeId,
                serverTime = serverTime,
                activeLoaded = true,
                historyLoaded = true,
                activeLoading = false,
                historyLoading = false,
                activeFailure = activeFailure,
                historyFailure = historyFailure,
                activeRefreshError = activeRefreshError,
                historyRefreshError = historyRefreshError,
                historyLoadMoreError = historyLoadMoreError,
            )
        }
    }
}
