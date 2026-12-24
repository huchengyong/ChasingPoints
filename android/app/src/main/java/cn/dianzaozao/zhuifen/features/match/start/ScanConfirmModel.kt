package cn.dianzaozao.zhuifen.features.match.start

import cn.dianzaozao.zhuifen.core.domain.GameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.domain.InMemoryGameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.domain.ScanRematch
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.match.rules.GuardedMatch
import cn.dianzaozao.zhuifen.features.match.rules.MatchInvitePreviewResponse
import cn.dianzaozao.zhuifen.features.match.rules.MatchScanOpponent
import cn.dianzaozao.zhuifen.features.match.rules.OngoingMatchGuard
import cn.dianzaozao.zhuifen.features.match.rules.RefereeJoin
import cn.dianzaozao.zhuifen.features.match.rules.StartMatch
import cn.dianzaozao.zhuifen.features.match.rules.StartMatchGuardOutcome
import cn.dianzaozao.zhuifen.features.match.rules.StartMatchOpponent
import cn.dianzaozao.zhuifen.features.match.rules.StartMatchResponse
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityGatePrompt
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 扫码确认页状态模型：开局选择球种 / 对局类型，或预览裁判码后确认执裁。
 * 1:1 复刻 `iOS/iOS/Features/Match/ScanConfirmModel.swift`。
 */
class ScanConfirmModel(
    private val session: SessionStore,
    handoff: ScanHandoff?,
    private val api: MatchStartApi = MatchStartApi(session),
    private val preferences: GameTypePreferenceStore = InMemoryGameTypePreferenceStore(),
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    enum class Stage {
        LOADING,
        READY,
        EXPIRED,
        ERROR,
    }

    data class SelfOngoingPrompt(
        val message: String,
        val match: GuardedMatch,
    )

    data class UiState(
        val stage: Stage = Stage.LOADING,
        val mode: ScanConfirmMode = ScanConfirmMode.START,
        val errorMessage: String = "",
        val opponent: MatchScanOpponent = MatchScanOpponent(id = 0L, nickname = "对手", avatar = ""),
        val gameType: Int = 0,
        val defaultGameType: Int = 0,
        val setAsDefault: Boolean = false,
        val modeIndex: Int = 0,
        val vitalityGateEnabled: Boolean = false,
        val submitting: Boolean = false,
        val refereePreview: RefereePreviewInfo? = null,
        val joining: Boolean = false,
        /** 需要进入的进行中对局；视图消费后调用 [consumeNavigation]。 */
        val liveMatchId: Long? = null,
        /** 需要以轻提示告知用户的结果；视图消费后调用 [consumeToast]。 */
        val toastMessage: String? = null,
        /** 自己还有未结束的对局：弹窗确认后进入该对局。 */
        val selfOngoingPrompt: SelfOngoingPrompt? = null,
        /** 自己活力值不足：弹窗引导去活力中心或切到练习模式。 */
        val selfVitalityPrompt: VitalityGatePrompt? = null,
    ) {
        val navigationTitle: String
            get() = if (mode == ScanConfirmMode.REFEREE) "确认执裁" else "确认对局"

        /** 默认球种本身不需要「设为默认」入口。 */
        val canSetDefault: Boolean
            get() = gameType > 0 && gameType != defaultGameType

        val refereeModeText: String
            get() = if (refereePreview?.matchMode == "ranked") "排位赛" else "练习赛"

        val rankedVitalityHint: String
            get() {
                val option = StartMatch.modeOptions.getOrElse(modeIndex) { StartMatch.modeOptions.first() }
                return if (option.matchMode == "ranked" && vitalityGateEnabled) {
                    "排位负场扣 1 点活力（定级赛前 10 场不扣），练习赛不限"
                } else {
                    ""
                }
            }
    }

    private val stateLock = Any()
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var pageIdentity: SessionIdentity? = null
    private var inviteToken: String = ""
    /** 由页面接到扫码流程：离开、失效或换码时交还匹配码的占用。 */
    @Volatile
    var onReleaseInvite: (String) -> Unit = {}
    private var inviteRenewedAtMs: Long = 0L
    private var refereeJoin: RefereeJoin? = null
    private var didLoadRefereePreview: Boolean = false
    /** 页面每次重新出现都会触发副作用，但交接只能取一次；否则第二次的 null 会把已填好的表单清空。 */
    private var didTakeInitialHandoff: Boolean = false
    private var skipAutoLoad: Boolean = false

    /** 重新扫码时保留原始 rematch 上下文。 */
    @Volatile
    var rematch: ScanRematch? = null
        private set

    init {
        apply(handoff)
    }

    // 便捷只读属性，便于视图与测试访问
    val stage: Stage get() = _state.value.stage
    val mode: ScanConfirmMode get() = _state.value.mode
    val errorMessage: String get() = _state.value.errorMessage
    val opponent: MatchScanOpponent get() = _state.value.opponent
    val gameType: Int get() = _state.value.gameType
    val defaultGameType: Int get() = _state.value.defaultGameType
    val setAsDefault: Boolean get() = _state.value.setAsDefault
    val modeIndex: Int get() = _state.value.modeIndex
    val vitalityGateEnabled: Boolean get() = _state.value.vitalityGateEnabled
    val submitting: Boolean get() = _state.value.submitting
    val refereePreview: RefereePreviewInfo? get() = _state.value.refereePreview
    val joining: Boolean get() = _state.value.joining
    val liveMatchId: Long? get() = _state.value.liveMatchId
    val toastMessage: String? get() = _state.value.toastMessage
    val selfOngoingPrompt: SelfOngoingPrompt? get() = _state.value.selfOngoingPrompt
    val selfVitalityPrompt: VitalityGatePrompt? get() = _state.value.selfVitalityPrompt
    val navigationTitle: String get() = _state.value.navigationTitle
    val canSetDefault: Boolean get() = _state.value.canSetDefault
    val refereeModeText: String get() = _state.value.refereeModeText
    val rankedVitalityHint: String get() = _state.value.rankedVitalityHint

    /** 确认页只加载一次裁判预览；开局模式与快照预填模型无需请求。 */
    suspend fun loadIfNeeded() {
        val shouldLoad = synchronized(stateLock) {
            if (skipAutoLoad) return
            val current = _state.value
            if (current.mode != ScanConfirmMode.REFEREE || current.stage != Stage.LOADING || didLoadRefereePreview) {
                false
            } else {
                didLoadRefereePreview = true
                true
            }
        }
        if (shouldLoad) {
            loadRefereePreview()
        }
    }

    fun selectGameType(value: Int) {
        synchronized(stateLock) {
            _state.value = _state.value.copy(
                gameType = value,
                setAsDefault = false,
            )
        }
    }

    fun toggleSetAsDefault() {
        synchronized(stateLock) {
            val current = _state.value
            if (!current.canSetDefault) return
            _state.value = current.copy(setAsDefault = !current.setAsDefault)
        }
    }

    fun selectMode(index: Int) {
        if (index !in StartMatch.modeOptions.indices) return
        synchronized(stateLock) {
            _state.value = _state.value.copy(modeIndex = index)
        }
    }

    /** 页面重新出现或身份流变化时发现身份已变化：旧凭据不再可用。 */
    fun handleIdentityChange() {
        synchronized(stateLock) {
            if (pageIdentity == null || isCurrentIdentityLocked() || _state.value.stage == Stage.EXPIRED) return
            showExpiredLocked("登录状态已变更，请重新扫码")
        }
    }

    /** 页面可见期间持续续期；从后台回来时，超过间隔会马上确认一次。 */
    suspend fun keepInviteHold() {
        while (true) {
            val wait = synchronized(stateLock) { inviteRenewedAtMs + INVITE_RENEW_INTERVAL_MS - nowMs() }
            if (wait > 0) delay(wait) else renewInvite()
        }
    }

    /** 离开页面：交还占用，在途续期的结果不再生效。 */
    fun leaveInvite() {
        synchronized(stateLock) { leaveInviteLocked() }
    }

    private fun leaveInviteLocked() {
        val token = inviteToken
        inviteToken = ""
        if (token.isNotEmpty()) onReleaseInvite(token)
    }

    private suspend fun renewInvite() {
        val token = synchronized(stateLock) {
            inviteRenewedAtMs = nowMs()
            // 开局请求本身会确认占用，期间不再续期。
            if (inviteToken.isEmpty() || _state.value.submitting || !isCurrentIdentityLocked()) return
            inviteToken
        }
        val response = try {
            api.previewMatchInvite(token)
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) throw error
            // 网络抖动不代表失去占用，等下一次续期。
            (error as? ApiError)?.decodeBody<MatchInvitePreviewResponse>(session.api.json) ?: return
        }
        synchronized(stateLock) {
            if (token != inviteToken || _state.value.submitting || !isCurrentIdentityLocked()) return
            if (response.success || response.blockReason.isNullOrEmpty()) return
            showExpiredLocked(firstNonEmpty(response.message, "匹配二维码已失效，请让对方刷新二维码"))
        }
    }

    suspend fun start() {
        val context = synchronized(stateLock) {
            val current = _state.value
            if (current.gameType <= 0 || current.submitting) return
            val identity = pageIdentity
            if (identity == null || !isCurrentIdentityLocked()) {
                showExpiredLocked("登录状态已变更，请重新扫码")
                return
            }

            val selectedGameType = current.gameType
            val option = StartMatch.modeOptions.getOrElse(current.modeIndex) { StartMatch.modeOptions.first() }
            var nextDefault = current.defaultGameType
            if (current.setAsDefault) {
                nextDefault = preferences.save(userId = identity.userId, gameType = selectedGameType)
            }
            _state.value = current.copy(
                defaultGameType = nextDefault,
                setAsDefault = false,
                submitting = true,
                errorMessage = "",
            )
            StartRequestContext(
                identity = identity,
                selectedGameType = selectedGameType,
                option = option,
                opponent = StartMatchOpponent(
                    id = current.opponent.id,
                    nickname = current.opponent.nickname,
                    avatar = current.opponent.avatar,
                ),
                token = inviteToken,
            )
        }

        try {
            val response = api.startMatch(
                StartMatch.buildPayload(
                    gameType = context.selectedGameType,
                    opponent = context.opponent,
                    matchMode = context.option.matchMode,
                    visibility = context.option.visibility,
                    inviteToken = context.token,
                ),
            )
            synchronized(stateLock) {
                // 等待期间切号或会话失效，旧账号的开局结果不再跳转。
                if (pageIdentity != context.identity || !isCurrentIdentityLocked()) return
                handleStartOutcomeLocked(
                    OngoingMatchGuard.resolveStartMatchGuardAction(
                        response = response,
                        selectedGameType = context.selectedGameType,
                        scannedOpponent = context.opponent,
                    ),
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
            synchronized(stateLock) {
                if (pageIdentity != context.identity || !isCurrentIdentityLocked()) return
                val blocked = (error as? ApiError)?.decodeBody<StartMatchResponse>(session.api.json)
                if (blocked != null && blocked.action == "blocked") {
                    handleStartOutcomeLocked(
                        OngoingMatchGuard.resolveStartMatchGuardAction(
                            response = blocked,
                            selectedGameType = context.selectedGameType,
                            scannedOpponent = context.opponent,
                        ),
                    )
                    return
                }
                _state.value = _state.value.copy(
                    errorMessage = failureMessage(error, fallback = "匹配失败，请重试"),
                )
            }
        } finally {
            synchronized(stateLock) {
                _state.value = _state.value.copy(submitting = false)
            }
        }
    }

    suspend fun join() {
        val (identity, joinTarget) = synchronized(stateLock) {
            if (_state.value.joining) return
            val id = pageIdentity
            if (id == null || !isCurrentIdentityLocked()) {
                showExpiredLocked("登录状态已变更，请重新扫码")
                return
            }
            val target = refereeJoin ?: return
            _state.value = _state.value.copy(joining = true)
            id to target
        }

        try {
            val response = api.joinMatchReferee(joinTarget)
            synchronized(stateLock) {
                if (pageIdentity != identity || !isCurrentIdentityLocked()) return
                if (!response.success) {
                    _state.value = _state.value.copy(
                        errorMessage = firstNonEmpty(response.message, "裁判码已失效，请重新扫码"),
                        stage = Stage.ERROR,
                    )
                    return
                }
                val resolvedMatchId = if ((response.matchId ?: 0L) != 0L) response.matchId else joinTarget.matchId
                _state.value = _state.value.copy(liveMatchId = resolvedMatchId)
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
            synchronized(stateLock) {
                if (pageIdentity != identity || !isCurrentIdentityLocked()) return
                _state.value = _state.value.copy(
                    errorMessage = failureMessage(error, fallback = "加入裁判失败，请重新扫码"),
                    stage = Stage.ERROR,
                )
            }
        } finally {
            synchronized(stateLock) {
                _state.value = _state.value.copy(joining = false)
            }
        }
    }

    fun confirmSelfOngoing() {
        synchronized(stateLock) {
            val prompt = _state.value.selfOngoingPrompt ?: return
            _state.value = _state.value.copy(
                selfOngoingPrompt = null,
                liveMatchId = prompt.match.matchId,
            )
        }
    }

    fun dismissSelfOngoing() {
        synchronized(stateLock) {
            _state.value = _state.value.copy(selfOngoingPrompt = null)
        }
    }

    fun dismissSelfVitality() {
        synchronized(stateLock) {
            _state.value = _state.value.copy(selfVitalityPrompt = null)
        }
    }

    fun switchToPracticeMode() {
        synchronized(stateLock) {
            val practiceIndex = StartMatch.modeOptions.indexOfFirst { it.matchMode == "practice" }
            _state.value = _state.value.copy(
                selfVitalityPrompt = null,
                modeIndex = if (practiceIndex >= 0) practiceIndex else _state.value.modeIndex,
            )
        }
    }

    fun consumeNavigation() {
        synchronized(stateLock) {
            _state.value = _state.value.copy(liveMatchId = null)
        }
    }

    fun consumeToast() {
        synchronized(stateLock) {
            _state.value = _state.value.copy(toastMessage = null)
        }
    }

    /** 页面首次出现时取一次扫码交接；重复触发直接返回 `null`，调用方不得把 `null` 当成「扫码失效」。 */
    fun takeInitialHandoff(from: QuickScanFlow, identity: SessionIdentity?): ScanHandoff? {
        synchronized(stateLock) {
            if (didTakeInitialHandoff) return null
            didTakeInitialHandoff = true
        }
        return from.takeHandoff(identity)
    }

    /** 重新扫码拿到新的交接后就地重载，避免重复压栈。 */
    fun apply(handoff: ScanHandoff?) {
        synchronized(stateLock) {
            leaveInviteLocked()
            if (handoff == null) {
                showExpiredLocked("扫码信息已失效，请重新扫码")
                return
            }

            pageIdentity = handoff.identity
            rematch = handoff.rematch
            didLoadRefereePreview = false
            skipAutoLoad = false

            if (handoff.mode == ScanConfirmMode.REFEREE) {
                refereeJoin = handoff.refereeJoin
                inviteToken = ""
                _state.value = UiState(
                    stage = Stage.LOADING,
                    mode = ScanConfirmMode.REFEREE,
                )
                return
            }

            refereeJoin = null
            inviteToken = handoff.inviteToken.orEmpty()
            inviteRenewedAtMs = nowMs()
            val resolvedOpponent = handoff.opponent ?: MatchScanOpponent(id = 0L, nickname = "对手", avatar = "")
            val defaultType = preferences.read(userId = handoff.identity.userId)
            val resolvedGameType = handoff.preset?.gameType ?: defaultType
            _state.value = UiState(
                stage = Stage.READY,
                mode = ScanConfirmMode.START,
                opponent = resolvedOpponent,
                gameType = resolvedGameType,
                defaultGameType = defaultType,
                setAsDefault = false,
                modeIndex = resolveModeIndex(handoff.preset),
                vitalityGateEnabled = handoff.vitalityGateEnabled,
            )
        }
    }

    private fun isCurrentIdentityLocked(): Boolean {
        val id = pageIdentity ?: return false
        return session.currentIdentity == id
    }

    private fun showExpiredLocked(message: String) {
        leaveInviteLocked()
        refereeJoin = null
        _state.value = _state.value.copy(
            stage = Stage.EXPIRED,
            errorMessage = message,
            vitalityGateEnabled = false,
            submitting = false,
            joining = false,
            selfOngoingPrompt = null,
            selfVitalityPrompt = null,
        )
    }

    private suspend fun loadRefereePreview() {
        val (identity, target) = synchronized(stateLock) {
            val id = pageIdentity ?: return
            val joinTarget = refereeJoin ?: return
            _state.value = _state.value.copy(stage = Stage.LOADING)
            id to joinTarget
        }

        try {
            val response = api.previewMatchReferee(target)
            synchronized(stateLock) {
                if (pageIdentity != identity || !isCurrentIdentityLocked()) return
                val preview = response.preview
                if (!response.success || preview == null) {
                    _state.value = _state.value.copy(
                        errorMessage = firstNonEmpty(response.message, "裁判码已失效，请重新扫码"),
                        stage = Stage.ERROR,
                    )
                    return
                }
                _state.value = _state.value.copy(
                    refereePreview = preview,
                    stage = Stage.READY,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
            synchronized(stateLock) {
                if (pageIdentity != identity || !isCurrentIdentityLocked()) return
                _state.value = _state.value.copy(
                    errorMessage = failureMessage(error, fallback = "裁判码已失效，请重新扫码"),
                    stage = Stage.ERROR,
                )
            }
        }
    }

    private fun handleStartOutcomeLocked(outcome: StartMatchGuardOutcome) {
        when (outcome) {
            is StartMatchGuardOutcome.Navigate -> {
                _state.value = _state.value.copy(liveMatchId = outcome.match.matchId)
            }
            is StartMatchGuardOutcome.Resume -> {
                _state.value = _state.value.copy(liveMatchId = outcome.match.matchId)
            }
            is StartMatchGuardOutcome.PromptSelfOngoing -> {
                _state.value = _state.value.copy(
                    selfOngoingPrompt = SelfOngoingPrompt(message = outcome.message, match = outcome.match),
                )
            }
            is StartMatchGuardOutcome.ToastOpponentOngoing -> {
                _state.value = _state.value.copy(toastMessage = outcome.message)
            }
            is StartMatchGuardOutcome.PromptSelfVitalityEmpty -> {
                _state.value = _state.value.copy(selfVitalityPrompt = outcome.prompt)
            }
            is StartMatchGuardOutcome.ToastOpponentVitalityEmpty -> {
                _state.value = _state.value.copy(toastMessage = outcome.message)
            }
            is StartMatchGuardOutcome.Error -> {
                _state.value = _state.value.copy(errorMessage = outcome.message)
            }
        }
    }

    private data class StartRequestContext(
        val identity: SessionIdentity,
        val selectedGameType: Int,
        val option: cn.dianzaozao.zhuifen.features.match.rules.StartMatchModeOption,
        val opponent: StartMatchOpponent,
        val token: String,
    )

    companion object {
        /** 占用 60 秒无续期会自动释放；20 秒一次，丢一两次请求也不会掉。 */
        const val INVITE_RENEW_INTERVAL_MS: Long = 20_000L

        private fun resolveModeIndex(preset: ScanRematchPreset?): Int {
            if (preset == null) return 0
            val index = StartMatch.modeOptions.indexOfFirst {
                it.matchMode == preset.matchMode && it.visibility == preset.visibility
            }
            return if (index >= 0) index else 0
        }

        /** 业务失败（HTTP 200 + success:false）沿用服务端文案；网络/服务异常用页面兜底。 */
        private fun failureMessage(error: Throwable, fallback: String): String {
            val apiError = error as? ApiError ?: return fallback
            return if (apiError.kind == ApiError.Kind.BUSINESS && apiError.message.isNotEmpty()) {
                apiError.message
            } else {
                fallback
            }
        }

        private fun firstNonEmpty(value: String?, fallback: String): String =
            if (!value.isNullOrEmpty()) value else fallback

        /** 通用同步预填工厂：供快照测试与预览使用，跳过交接消费与网络请求。 */
        fun preloaded(
            session: SessionStore,
            stage: Stage = Stage.READY,
            mode: ScanConfirmMode = ScanConfirmMode.START,
            opponent: MatchScanOpponent = MatchScanOpponent(id = 0L, nickname = "对手", avatar = ""),
            gameType: Int = 0,
            defaultGameType: Int = 0,
            setAsDefault: Boolean = false,
            modeIndex: Int = 0,
            vitalityGateEnabled: Boolean = false,
            errorMessage: String = "",
            refereePreview: RefereePreviewInfo? = null,
            submitting: Boolean = false,
            joining: Boolean = false,
            preferences: GameTypePreferenceStore = InMemoryGameTypePreferenceStore(),
        ): ScanConfirmModel = ScanConfirmModel(
            session = session,
            handoff = null,
            preferences = preferences,
        ).apply {
            pageIdentity = session.currentIdentity
            didTakeInitialHandoff = true
            didLoadRefereePreview = true
            skipAutoLoad = true
            _state.value = UiState(
                stage = stage,
                mode = mode,
                errorMessage = errorMessage,
                opponent = opponent,
                gameType = gameType,
                defaultGameType = defaultGameType,
                setAsDefault = setAsDefault,
                modeIndex = modeIndex.coerceIn(0, StartMatch.modeOptions.lastIndex),
                vitalityGateEnabled = vitalityGateEnabled,
                submitting = submitting,
                refereePreview = refereePreview,
                joining = joining,
            )
        }

        /** 同步预填开局确认页。 */
        fun preloadedStart(
            session: SessionStore,
            opponent: MatchScanOpponent,
            gameType: Int = 3,
            defaultGameType: Int = 3,
            setAsDefault: Boolean = false,
            modeIndex: Int = 0,
            vitalityGateEnabled: Boolean = false,
            errorMessage: String = "",
            submitting: Boolean = false,
        ): ScanConfirmModel = preloaded(
            session = session,
            stage = Stage.READY,
            mode = ScanConfirmMode.START,
            opponent = opponent,
            gameType = gameType,
            defaultGameType = defaultGameType,
            setAsDefault = setAsDefault,
            modeIndex = modeIndex,
            vitalityGateEnabled = vitalityGateEnabled,
            errorMessage = errorMessage,
            submitting = submitting,
        )

        /** 同步预填裁判确认页。 */
        fun preloadedReferee(
            session: SessionStore,
            preview: RefereePreviewInfo,
            joining: Boolean = false,
        ): ScanConfirmModel = preloaded(
            session = session,
            stage = Stage.READY,
            mode = ScanConfirmMode.REFEREE,
            refereePreview = preview,
            joining = joining,
        )

        /** 同步预填失效或错误态。 */
        fun preloadedExpired(
            session: SessionStore,
            message: String = "扫码信息已失效，请重新扫码",
            mode: ScanConfirmMode = ScanConfirmMode.START,
            stage: Stage = Stage.EXPIRED,
        ): ScanConfirmModel = preloaded(
            session = session,
            stage = stage,
            mode = mode,
            errorMessage = message,
        )
    }
}
