package cn.dianzaozao.zhuifen.features.challenge

import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.ChallengeComposeTarget
import cn.dianzaozao.zhuifen.core.domain.ServerClock
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityChaseRules
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityGatePrompt
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 发起约球页面状态，对应小程序 `challengeCompose.vue` 与 iOS `ChallengeComposeModel.swift`。
 * 时间基准始终来自服务端，缺失时用本地时钟兜底。
 */
class ChallengeComposeModel(
    private val session: SessionStore,
    private val activity: ActivityStore,
    target: ChallengeComposeTarget? = null,
    private val api: ChallengeApi = ChallengeApi(session),
    private val now: () -> Instant = Instant::now,
    private val zoneIdProvider: () -> ZoneId = { AppFormat.currentZoneId },
) {
    sealed interface SubmitOutcome {
        data class Success(val challengeId: Long) : SubmitOutcome

        /** 已有待回应邀请；能拿到原约球 ID 时页面提供「查看并取消」。 */
        data class PendingConflict(val message: String, val challengeId: Long?) : SubmitOutcome
        data class VitalityBlocked(val prompt: VitalityGatePrompt) : SubmitOutcome
        data class Failure(val message: String) : SubmitOutcome

        /** 身份或页面已变化，迟到的结果不弹提示、不导航。 */
        data object Discarded : SubmitOutcome
    }

    data class UiState(
        val opponent: ChallengeComposeTarget? = null,
        val gameType: Int = 3,
        val matchMode: String = "ranked",
        val message: String = "",
        val scheduledStartAt: String = "",
        val scheduledEndAt: String = "",
        val serverTime: String = "",
        val vitalityGateEnabled: Boolean = false,
        val isSubmitting: Boolean = false,
        val validationMessage: String? = null,
    ) {
        val opponentName: String
            get() = opponent?.nickname?.trim()?.ifEmpty { "球友" } ?: "球友"

        val opponentAvatar: String
            get() = opponent?.avatar.orEmpty()

        val matchModeHint: String
            get() = ChallengeRules.matchModeHint(matchMode, vitalityGateEnabled = vitalityGateEnabled)

        val canSubmit: Boolean
            get() = !isSubmitting && (opponent?.userId ?: 0L) > 0L
    }

    private val stateLock = Any()
    private var requestToken: Int = 0
    private var submitToken: Int = 0
    private var slotInitialized: Boolean = false
    private var skipAutoLoad: Boolean = false

    private val _state = MutableStateFlow(
        UiState(
            opponent = target,
            gameType = target?.gameType ?: 3,
            matchMode = if (target?.matchMode == "practice") "practice" else "ranked",
        ),
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    val opponent: ChallengeComposeTarget? get() = _state.value.opponent
    val opponentName: String get() = _state.value.opponentName
    val opponentAvatar: String get() = _state.value.opponentAvatar
    val gameType: Int get() = _state.value.gameType
    val matchMode: String get() = _state.value.matchMode
    val message: String get() = _state.value.message
    val scheduledStartAt: String get() = _state.value.scheduledStartAt
    val scheduledEndAt: String get() = _state.value.scheduledEndAt
    val serverTime: String get() = _state.value.serverTime
    val vitalityGateEnabled: Boolean get() = _state.value.vitalityGateEnabled
    val isSubmitting: Boolean get() = _state.value.isSubmitting
    val validationMessage: String? get() = _state.value.validationMessage
    val matchModeHint: String get() = _state.value.matchModeHint
    val canSubmit: Boolean get() = _state.value.canSubmit

    val scheduledDate: String
        get() = AppFormat.dateOnly(_state.value.scheduledStartAt, zoneId = currentZoneId())

    val startHour: Int
        get() {
            val instant = AppFormat.parseDateTime(_state.value.scheduledStartAt, zoneId = currentZoneId())
                ?: return 16
            return instant.atZone(currentZoneId()).hour
        }

    val dayOptions: List<ChallengeRules.DayOption>
        get() = ChallengeRules.dayOptions(serverTime = _state.value.serverTime, zoneId = currentZoneId())

    val activeDayOffset: Int
        get() = max(
            ChallengeRules.dayOffsetOfDateTime(
                serverTime = _state.value.serverTime,
                targetDateTime = _state.value.scheduledStartAt,
                zoneId = currentZoneId(),
            ) ?: 0,
            0,
        )

    val startHourChoices: List<Int>
        get() = ChallengeRules.availableStartHours(
            serverTime = _state.value.serverTime,
            dayOffset = activeDayOffset,
            zoneId = currentZoneId(),
        )

    val endChoices: List<ChallengeRules.EndDurationOption>
        get() = ChallengeRules.endDurationOptions(
            startAt = _state.value.scheduledStartAt,
            zoneId = currentZoneId(),
        )

    val endDisplayLabel: String
        get() {
            val zoneId = currentZoneId()
            val endInstant = AppFormat.parseDateTime(_state.value.scheduledEndAt, zoneId = zoneId)
            if (endInstant != null) {
                val matched = endChoices.firstOrNull { option ->
                    val candidate = AppFormat.parseDateTime(option.endAt, zoneId = zoneId) ?: return@firstOrNull false
                    abs(Duration.between(candidate, endInstant).toMillis()) < 1_000L
                }
                if (matched != null) return matched.label
            }
            val clock = AppFormat.clock(_state.value.scheduledEndAt, zoneId = zoneId)
            return clock.ifEmpty { "17:00" }
        }

    private fun currentZoneId(): ZoneId = zoneIdProvider()

    private fun currentDurationHours(state: UiState, zoneId: ZoneId): Int {
        val start = AppFormat.parseDateTime(state.scheduledStartAt, zoneId = zoneId) ?: return 1
        val end = AppFormat.parseDateTime(state.scheduledEndAt, zoneId = zoneId) ?: return 1
        val hours = (Duration.between(start, end).seconds.toDouble() / 3600.0).roundToInt()
        return min(max(hours, 1), 24)
    }

    fun selectGameType(value: Int) {
        synchronized(stateLock) {
            _state.value = _state.value.copy(gameType = value)
        }
    }

    fun selectMatchMode(value: String) {
        synchronized(stateLock) {
            _state.value = _state.value.copy(
                matchMode = if (value == "practice") "practice" else "ranked",
            )
        }
    }

    fun updateMessage(value: String) {
        synchronized(stateLock) {
            val truncated = if (value.length > MAX_MESSAGE_LENGTH) value.take(MAX_MESSAGE_LENGTH) else value
            _state.value = _state.value.copy(
                message = truncated,
                validationMessage = null,
            )
        }
    }

    suspend fun onAppear() {
        val shouldLoad = synchronized(stateLock) {
            if (skipAutoLoad) {
                false
            } else if (session.currentIdentity == null) {
                resetForSignedOutLocked()
                false
            } else {
                true
            }
        }
        if (!shouldLoad) return
        loadServerTime()
    }

    fun chooseDay(dayOffset: Int) {
        synchronized(stateLock) {
            val zoneId = currentZoneId()
            val current = _state.value
            val date = ChallengeRules.computeScheduledDate(
                serverTime = current.serverTime,
                dayOffset = dayOffset,
                zoneId = zoneId,
            )
            val hours = ChallengeRules.availableStartHours(
                serverTime = current.serverTime,
                dayOffset = dayOffset,
                zoneId = zoneId,
            )
            val hour = hours.firstOrNull() ?: 0
            val (startAt, endAt) = ChallengeRules.buildWindow(
                localDate = date,
                startHour = hour,
                durationHours = currentDurationHours(current, zoneId),
                zoneId = zoneId,
            )
            _state.value = current.copy(
                scheduledStartAt = if (startAt.isNotEmpty()) startAt else current.scheduledStartAt,
                scheduledEndAt = if (startAt.isNotEmpty()) endAt else current.scheduledEndAt,
                validationMessage = null,
            )
        }
    }

    fun setStartHour(hour: Int) {
        synchronized(stateLock) {
            val zoneId = currentZoneId()
            val current = _state.value
            val baseDate = AppFormat.dateOnly(current.scheduledStartAt, zoneId = zoneId).ifEmpty {
                ChallengeRules.computeScheduledDate(
                    serverTime = current.serverTime,
                    dayOffset = activeDayOffset,
                    zoneId = zoneId,
                )
            }
            val (startAt, endAt) = ChallengeRules.buildWindow(
                localDate = baseDate,
                startHour = hour,
                durationHours = currentDurationHours(current, zoneId),
                zoneId = zoneId,
            )
            if (startAt.isNotEmpty()) {
                _state.value = current.copy(
                    scheduledStartAt = startAt,
                    scheduledEndAt = endAt,
                )
            }
        }
    }

    fun setEndAt(endAt: String) {
        if (endAt.isEmpty()) return
        synchronized(stateLock) {
            _state.value = _state.value.copy(scheduledEndAt = endAt)
        }
    }

    /** 更换对手只替换目标，保留已选的球种、赛制、时间与附言。 */
    fun replaceOpponent(target: ChallengeComposeTarget) {
        synchronized(stateLock) {
            _state.value = _state.value.copy(
                opponent = target,
                validationMessage = null,
            )
        }
    }

    suspend fun submit(): SubmitOutcome {
        val (identity, token, payload) = synchronized(stateLock) {
            val current = _state.value
            if (current.isSubmitting) return SubmitOutcome.Discarded
            val targetOpponent = current.opponent
            if (targetOpponent == null || targetOpponent.userId <= 0L) {
                _state.value = current.copy(validationMessage = "请先选择球友")
                return SubmitOutcome.Failure("请先选择球友")
            }
            if (current.scheduledStartAt.isEmpty() || current.scheduledEndAt.isEmpty()) {
                _state.value = current.copy(validationMessage = "时间选择无效，请重试")
                return SubmitOutcome.Failure("时间选择无效，请重试")
            }
            val currentIdentity = session.currentIdentity ?: return SubmitOutcome.Discarded
            submitToken += 1
            _state.value = current.copy(
                isSubmitting = true,
                validationMessage = null,
            )
            Triple(
                currentIdentity,
                submitToken,
                SendChallengeBody(
                    toUserId = targetOpponent.userId,
                    gameType = current.gameType,
                    matchMode = current.matchMode,
                    message = current.message,
                    scheduledStartAt = current.scheduledStartAt,
                    scheduledEndAt = current.scheduledEndAt,
                ),
            )
        }

        return try {
            val response = api.send(payload)
            val isStillCurrent = synchronized(stateLock) {
                if (!isCurrentLocked(identity, token)) {
                    false
                } else {
                    _state.value = _state.value.copy(isSubmitting = false)
                    true
                }
            }
            if (!isStillCurrent) return SubmitOutcome.Discarded

            if (!response.success) {
                VitalityChaseRules.resolveGatePrompt(
                    blockReason = response.blockReason,
                    message = response.message,
                    hasReviveCard = response.hasReviveCard,
                    availableReviveCards = response.availableReviveCards,
                    isMember = response.isMember,
                )?.let { return SubmitOutcome.VitalityBlocked(it) }
                val banTip = formatBanTip(response.banUntil)
                return SubmitOutcome.Failure("${response.message ?: "发送失败"}$banTip")
            }

            activity.markDirty()
            activity.refreshIfDirty()
            SubmitOutcome.Success(challengeId = response.challengeId)
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                synchronized(stateLock) {
                    if (isCurrentLocked(identity, token)) {
                        _state.value = _state.value.copy(isSubmitting = false)
                    }
                }
                throw error
            }
            val isStillCurrent = synchronized(stateLock) {
                if (!isCurrentLocked(identity, token)) {
                    false
                } else {
                    _state.value = _state.value.copy(isSubmitting = false)
                    true
                }
            }
            if (!isStillCurrent) return SubmitOutcome.Discarded

            val apiError = error as? ApiError
            val apiMessage = apiError?.message.orEmpty()
            val details = apiError?.decodeBody<ChallengeFailureDetails>()
            if (details != null) {
                VitalityChaseRules.resolveGatePrompt(
                    blockReason = details.blockReason,
                    message = apiMessage,
                    hasReviveCard = details.hasReviveCard,
                    availableReviveCards = details.availableReviveCards,
                    isMember = details.isMember,
                )?.let { return SubmitOutcome.VitalityBlocked(it) }
            }
            val pendingId = details?.pendingChallengeId
            if (pendingId != null && pendingId > 0L) {
                return SubmitOutcome.PendingConflict(message = apiMessage, challengeId = pendingId)
            }
            val banTip = formatBanTip(details?.banUntil)
            val base = apiMessage.ifEmpty { "发送失败" }
            SubmitOutcome.Failure("$base$banTip")
        }
    }

    private suspend fun loadServerTime() {
        val (token, identity) = synchronized(stateLock) {
            requestToken += 1
            requestToken to session.currentIdentity
        }
        try {
            val response = api.summary()
            synchronized(stateLock) {
                if (token != requestToken || session.currentIdentity != identity) return
                if (response.success) {
                    val current = _state.value
                    val nextServerTime = if (response.serverTime.isNotEmpty()) {
                        ServerClock.sync(serverTime = response.serverTime)
                        response.serverTime
                    } else {
                        current.serverTime
                    }
                    _state.value = current.copy(
                        serverTime = nextServerTime,
                        vitalityGateEnabled = response.vitalityGateEnabled == true,
                    )
                }
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
            // 保留旧基准；提交时由服务端校验兜底。
        }

        synchronized(stateLock) {
            if (token != requestToken || session.currentIdentity != identity) return
            val zoneId = currentZoneId()
            val current = _state.value
            val resolvedServerTime = current.serverTime.ifEmpty {
                ChallengeRules.localServerTime(now = now(), zoneId = zoneId)
            }
            if (!slotInitialized) {
                slotInitialized = true
                val slot = ChallengeRules.defaultSlot(serverTime = resolvedServerTime, zoneId = zoneId)
                _state.value = current.copy(
                    serverTime = resolvedServerTime,
                    scheduledStartAt = current.scheduledStartAt.ifEmpty { slot.scheduledStartAt },
                    scheduledEndAt = current.scheduledEndAt.ifEmpty { slot.scheduledEndAt },
                )
            } else if (current.serverTime.isEmpty()) {
                _state.value = current.copy(serverTime = resolvedServerTime)
            }
        }
    }

    private fun isCurrentLocked(identity: SessionIdentity, token: Int): Boolean =
        token == submitToken && session.currentIdentity == identity

    private fun resetForSignedOutLocked() {
        requestToken += 1
        submitToken += 1
        slotInitialized = false
        _state.value = UiState(
            gameType = _state.value.gameType,
            matchMode = _state.value.matchMode,
        )
    }

    private fun formatBanTip(banUntil: String?): String {
        if (banUntil.isNullOrEmpty()) return ""
        return "（${AppFormat.shortDateTime(banUntil, zoneId = currentZoneId())} 解禁）"
    }

    companion object {
        const val MAX_MESSAGE_LENGTH: Int = 200

        /** 供快照测试与预览同步注入发起约球状态，跳过自动网络请求。 */
        fun preloaded(
            session: SessionStore,
            activity: ActivityStore,
            target: ChallengeComposeTarget? = null,
            gameType: Int = target?.gameType ?: 3,
            matchMode: String = if (target?.matchMode == "practice") "practice" else "ranked",
            message: String = "",
            serverTime: String = "2026-08-25T15:20:00+08:00",
            scheduledStartAt: String = "",
            scheduledEndAt: String = "",
            vitalityGateEnabled: Boolean = false,
            validationMessage: String? = null,
            zoneId: ZoneId = AppFormat.currentZoneId,
        ): ChallengeComposeModel = ChallengeComposeModel(
            session = session,
            activity = activity,
            target = target,
            zoneIdProvider = { zoneId },
        ).apply {
            val slot = ChallengeRules.defaultSlot(serverTime = serverTime, zoneId = zoneId)
            skipAutoLoad = true
            slotInitialized = true
            _state.value = UiState(
                opponent = target,
                gameType = gameType,
                matchMode = if (matchMode == "practice") "practice" else "ranked",
                message = message.take(MAX_MESSAGE_LENGTH),
                scheduledStartAt = scheduledStartAt.ifEmpty { slot.scheduledStartAt },
                scheduledEndAt = scheduledEndAt.ifEmpty { slot.scheduledEndAt },
                serverTime = serverTime,
                vitalityGateEnabled = vitalityGateEnabled,
                validationMessage = validationMessage,
            )
        }
    }
}
