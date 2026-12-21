package cn.dianzaozao.zhuifen.features.challenge

import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.ChallengeInfo
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.domain.ServerClock
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityChaseRules
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityGatePrompt
import java.time.ZoneId
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 等待对手页状态，对应小程序 `subPages/match/challengeWaiting.vue` 与 iOS `ChallengeWaitingModel.swift`。
 * 5 秒轮询由页面 `LaunchedEffect` 驱动，睡眠函数可注入以便纯 JVM 单测无阻塞运行。
 */
class ChallengeWaitingModel(
    private val session: SessionStore,
    private val activity: ActivityStore,
    private val challengeId: Long,
    private val api: ChallengeApi = ChallengeApi(session),
    private val sleep: suspend (Long) -> Unit = { ms -> delay(ms) },
    private val zoneIdProvider: () -> ZoneId = { AppFormat.currentZoneId },
) {
    enum class Phase {
        LOADING,
        LOADED,
        FAILED,
    }

    sealed interface Prompt {
        data object CloseOwn : Prompt
        data class TypeConflict(val message: String) : Prompt
        data class ConfirmEarly(val schedule: String) : Prompt
        data object Cancel : Prompt
        data object Abandon : Prompt
        data class OngoingMatch(val message: String, val matchId: Long) : Prompt
        data class VitalityEmpty(val prompt: VitalityGatePrompt) : Prompt
    }

    sealed interface Navigation {
        data class Match(val matchId: Long) : Navigation
    }

    data class UiState(
        val phase: Phase = Phase.LOADING,
        val challenge: ChallengeInfo? = null,
        val serverTime: String = "",
        val isActing: Boolean = false,
        val prompt: Prompt? = null,
        val feedback: String? = null,
        val navigation: Navigation? = null,
    )

    private val stateLock = Any()
    private var requestToken: Int = 0
    private var isActiveFlag: Boolean = true
    private var skipAutoLoad: Boolean = false

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val phase: Phase get() = _state.value.phase
    val challenge: ChallengeInfo? get() = _state.value.challenge
    val serverTime: String get() = _state.value.serverTime
    val isActing: Boolean get() = _state.value.isActing
    val prompt: Prompt? get() = _state.value.prompt
    val feedback: String? get() = _state.value.feedback
    val navigation: Navigation? get() = _state.value.navigation

    val myUserId: Long
        get() = session.currentIdentity?.userId ?: 0L

    val opponentUserId: Long
        get() {
            val current = _state.value.challenge ?: return 0L
            return if (current.fromUserId == myUserId) current.toUserId else current.fromUserId
        }

    val gameTypeLabel: String
        get() {
            val current = _state.value.challenge ?: return "台球"
            return GameTypeCatalog.label(current.gameType)
        }

    val matchModeLabel: String
        get() = ChallengeRules.matchModeLabel(_state.value.challenge?.matchMode)

    val scheduleLabel: String
        get() = ChallengeRules.schedule(
            challenge = _state.value.challenge,
            serverTime = _state.value.serverTime,
            zoneId = zoneIdProvider(),
        )

    /** 服务端时间判断过期：后台定时任务未运行时也能把到期约球显示为「已失效」。 */
    val expiredNow: Boolean
        get() {
            val current = _state.value.challenge ?: return false
            return ChallengeRules.isExpired(
                status = current.status,
                expiresAt = current.expiresAt,
                serverTime = _state.value.serverTime,
            )
        }

    val metaHint: String
        get() {
            val current = _state.value.challenge ?: return ""
            if (expiredNow) return "已失效"
            if (current.status == 1) {
                if (isWaiting(myUserId)) {
                    return "返回或锁屏后仍会等待；暂时不打，可以退出等待"
                }
                return ChallengeRules.expiry(
                    challenge = current,
                    serverTime = _state.value.serverTime,
                    zoneId = zoneIdProvider(),
                )
            }
            if (current.status == 0) {
                return ChallengeRules.expiry(
                    challenge = current,
                    serverTime = _state.value.serverTime,
                    zoneId = zoneIdProvider(),
                )
            }
            return ""
        }

    val statusLabel: String
        get() {
            val current = _state.value.challenge ?: return ""
            return when (current.status) {
                2 -> "已拒绝"
                3 -> "已失效"
                4 -> "约球已取消"
                5 -> "本次约球已放弃"
                7 -> "已完成"
                8 -> "对局已取消"
                else -> ChallengeRules.statusLabel(current, userId = myUserId)
            }
        }

    fun isWaiting(userId: Long): Boolean =
        userId > 0L && _state.value.challenge?.waitingUserId == userId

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

    // region 读取与轮询

    /** 页面出现：先读一次，随后每 5 秒刷新；协程取消或 `stop()` 即停止。 */
    suspend fun start() {
        val shouldStart = synchronized(stateLock) {
            if (skipAutoLoad) {
                false
            } else {
                isActiveFlag = true
                true
            }
        }
        if (!shouldStart) return

        load()
        while (coroutineContext.isActive && synchronized(stateLock) { isActiveFlag }) {
            try {
                sleep(POLL_INTERVAL_MS)
            } catch (error: CancellationException) {
                return
            } catch (_: Throwable) {
                return
            }
            if (!coroutineContext.isActive || !synchronized(stateLock) { isActiveFlag }) return
            if (!synchronized(stateLock) { _state.value.isActing }) {
                load()
            }
        }
    }

    fun stop() {
        synchronized(stateLock) {
            isActiveFlag = false
        }
    }

    suspend fun identityChanged() {
        synchronized(stateLock) {
            skipAutoLoad = false
            requestToken += 1
            _state.value = UiState(phase = Phase.LOADING)
        }
        load()
    }

    suspend fun load() {
        val (token, owner) = synchronized(stateLock) {
            val currentIdentity = session.currentIdentity
            if (challengeId <= 0L || currentIdentity == null) {
                _state.value = _state.value.copy(phase = Phase.FAILED)
                return
            }
            requestToken += 1
            if (_state.value.challenge == null) {
                _state.value = _state.value.copy(phase = Phase.LOADING)
            }
            requestToken to currentIdentity
        }

        try {
            val (detail, summary) = coroutineScope {
                val detailDeferred = async { api.detail(id = challengeId) }
                val summaryDeferred = async {
                    runCatching { api.summary() }.getOrNull()
                }
                detailDeferred.await() to summaryDeferred.await()
            }

            var markDirty = false
            synchronized(stateLock) {
                if (!isCurrentLocked(token, owner)) return
                var nextState = _state.value
                if (summary != null && summary.success && summary.serverTime.isNotEmpty()) {
                    ServerClock.sync(serverTime = summary.serverTime)
                    nextState = nextState.copy(serverTime = summary.serverTime)
                }
                val item = detail.challenge
                if (detail.success && item != null) {
                    val previous = nextState.challenge
                    if (previous != null && (
                            previous.status != item.status ||
                                previous.waitingUserId != item.waitingUserId ||
                                previous.matchId != item.matchId
                            )
                    ) {
                        markDirty = true
                    }
                    // 只有已见过详情后才自动跳转：首读拿到已开局记录也按页内状态处理。
                    val nextNavigation = if (previous != null && item.status == 6 && (item.matchId ?: 0L) > 0L) {
                        Navigation.Match(item.matchId!!)
                    } else {
                        nextState.navigation
                    }
                    _state.value = nextState.copy(
                        challenge = item,
                        phase = Phase.LOADED,
                        navigation = nextNavigation,
                    )
                } else if (nextState.challenge == null) {
                    _state.value = nextState.copy(phase = Phase.FAILED)
                } else {
                    _state.value = nextState
                }
            }
            if (markDirty) {
                activity.markDirty()
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
            synchronized(stateLock) {
                if (!isCurrentLocked(token, owner)) return
                if (_state.value.challenge == null) {
                    _state.value = _state.value.copy(phase = Phase.FAILED)
                }
            }
        }
    }

    // endregion

    // region 写操作

    suspend fun accept(confirmCloseOwn: Boolean = false) {
        val owner = beginAction() ?: return
        var shouldReload = false
        try {
            val response = api.accept(
                challengeId = challengeId,
                confirmCloseOwnPending = confirmCloseOwn,
            )
            var matched = false
            var accepted = false
            synchronized(stateLock) {
                if (!isCurrentActionLocked(owner)) return
                val matchId = response.matchId
                if (matchId != null && matchId > 0L) {
                    matched = true
                    _state.value = _state.value.copy(navigation = Navigation.Match(matchId))
                } else {
                    accepted = true
                    _state.value = _state.value.copy(feedback = "已接受，双方进入后正式开局")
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
                if (!isCurrentActionLocked(owner)) return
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
                        _state.value = _state.value.copy(prompt = Prompt.CloseOwn)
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
                        shouldReload = true
                    }
                }
            }
        } finally {
            endAction()
        }
        if (shouldReload) load()
    }

    suspend fun reject() {
        val owner = beginAction() ?: return
        var shouldReload = false
        try {
            api.reject(challengeId = challengeId)
            val applied = synchronized(stateLock) {
                if (!isCurrentActionLocked(owner)) {
                    false
                } else {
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
                if (!isCurrentActionLocked(owner)) return
                val message = (error as? ApiError)?.message.orEmpty()
                _state.value = _state.value.copy(feedback = message.ifEmpty { "拒绝失败" })
                shouldReload = true
            }
        } finally {
            endAction()
        }
        if (shouldReload) load()
    }

    suspend fun cancel() {
        handleAction(request = { api.cancel(challengeId = challengeId) }, successText = "约球已取消")
    }

    suspend fun abandon() {
        handleAction(request = { api.abandon(challengeId = challengeId) }, successText = "本次约球已结束")
    }

    suspend fun leave() {
        handleAction(request = { api.leave(challengeId = challengeId) }, successText = "已退出等待，约球保留")
    }

    private suspend fun handleAction(
        request: suspend () -> ChallengeActionResponse,
        successText: String,
    ) {
        val owner = beginAction() ?: return
        var shouldReload = false
        try {
            val response = request()
            var matched = false
            var succeeded = false
            synchronized(stateLock) {
                if (!isCurrentActionLocked(owner)) return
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
                if (!isCurrentActionLocked(owner)) return
                val message = (error as? ApiError)?.message.orEmpty()
                _state.value = _state.value.copy(feedback = message.ifEmpty { "操作失败" })
                shouldReload = true
            }
        } finally {
            endAction()
        }
        if (shouldReload) load()
    }

    suspend fun enter(confirmEarly: Boolean = false) {
        val opponentWaiting = isWaiting(opponentUserId)
        val owner = beginAction() ?: return
        var shouldReload = false
        try {
            val response = api.enter(challengeId = challengeId, confirmEarly = confirmEarly)
            var markDirty = false
            synchronized(stateLock) {
                if (!isCurrentActionLocked(owner)) return
                when (response.action) {
                    "self_ongoing" -> {
                        val matchId = response.matchId
                        if (matchId != null && matchId > 0L) {
                            _state.value = _state.value.copy(
                                prompt = Prompt.OngoingMatch(
                                    message = response.message ?: "请先处理当前比赛",
                                    matchId = matchId,
                                ),
                            )
                        }
                    }
                    "match_created" -> {
                        val matchId = response.matchId
                        if (matchId != null && matchId > 0L) {
                            markDirty = true
                            _state.value = _state.value.copy(navigation = Navigation.Match(matchId))
                        }
                    }
                    "waiting" -> {
                        markDirty = true
                        _state.value = _state.value.copy(
                            feedback = if (opponentWaiting) "对方刚退出等待，你已成为等待方" else "已进入等待",
                        )
                        shouldReload = true
                    }
                    else -> shouldReload = true
                }
            }
            if (markDirty) {
                activity.markDirty()
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) throw error
            synchronized(stateLock) {
                if (!isCurrentActionLocked(owner)) return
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
                    failure?.action == "confirm_early" -> {
                        _state.value = _state.value.copy(
                            prompt = Prompt.ConfirmEarly(schedule = scheduleLabel),
                        )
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
                            feedback = "${message.ifEmpty { "进入失败" }}$banTip",
                        )
                        shouldReload = true
                    }
                }
            }
        } finally {
            endAction()
        }
        if (shouldReload) load()
    }

    // endregion

    private fun beginAction(): SessionIdentity? = synchronized(stateLock) {
        if (_state.value.isActing) return@synchronized null
        val owner = session.currentIdentity ?: return@synchronized null
        _state.value = _state.value.copy(isActing = true)
        owner
    }

    private fun endAction() {
        synchronized(stateLock) {
            _state.value = _state.value.copy(isActing = false)
        }
    }

    private fun isCurrentLocked(token: Int, owner: SessionIdentity): Boolean =
        token == requestToken && session.currentIdentity == owner

    private fun isCurrentActionLocked(owner: SessionIdentity): Boolean =
        isActiveFlag && session.currentIdentity == owner

    private fun formatBanTip(banUntil: String?): String {
        if (banUntil.isNullOrEmpty()) return ""
        return "（${AppFormat.shortDateTime(banUntil, zoneId = zoneIdProvider())} 解禁）"
    }

    companion object {
        const val POLL_INTERVAL_MS: Long = 5_000L

        /** 供快照测试与预览同步注入等待页状态，跳过后台轮询与网络请求。 */
        fun preloaded(
            session: SessionStore,
            activity: ActivityStore,
            challengeId: Long,
            challenge: ChallengeInfo? = null,
            serverTime: String = "2026-08-25T12:00:00+08:00",
            phase: Phase = if (challenge != null) Phase.LOADED else Phase.FAILED,
            zoneId: ZoneId = AppFormat.currentZoneId,
        ): ChallengeWaitingModel = ChallengeWaitingModel(
            session = session,
            activity = activity,
            challengeId = challengeId,
            zoneIdProvider = { zoneId },
        ).apply {
            skipAutoLoad = true
            _state.value = UiState(
                phase = phase,
                challenge = challenge,
                serverTime = serverTime,
            )
        }
    }
}
