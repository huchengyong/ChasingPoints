package cn.dianzaozao.zhuifen.features.match.start

import cn.dianzaozao.zhuifen.core.domain.ScanRematch
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.match.rules.MatchScan
import cn.dianzaozao.zhuifen.features.match.rules.MatchScanOpponent
import cn.dianzaozao.zhuifen.features.match.rules.MatchScanResult
import cn.dianzaozao.zhuifen.features.match.rules.RefereeJoin
import cn.dianzaozao.zhuifen.features.match.rules.StartMatch

/** 赛果页「再来一局」归一化后的确认页预填选项。 */
data class ScanRematchPreset(
    val gameType: Int,
    val matchMode: String,
    val visibility: String,
)

/**
 * 扫码结果到确认页的一次性内存交接；凭据（`inviteToken`、`refereeJoin.joinToken`）
 * 绝不进路由、本地存储或日志。
 */
data class ScanHandoff(
    val identity: SessionIdentity,
    val mode: ScanConfirmMode,
    val inviteToken: String? = null,
    val opponent: MatchScanOpponent? = null,
    val refereeJoin: RefereeJoin? = null,
    val vitalityGateEnabled: Boolean = false,
    val preset: ScanRematchPreset? = null,
    val rematch: ScanRematch? = null,
) {
    override fun toString(): String = "ScanHandoff(mode=${mode.rawValue}, <redacted>)"
}

/** 扫码流程的分流结果，对应 iOS `QuickScanFlow.StartResult`。 */
sealed interface QuickScanResult {
    data object Busy : QuickScanResult
    data object Login : QuickScanResult
    data object Stale : QuickScanResult
    data object Cancelled : QuickScanResult
    /** 需要轻提示；`null` 表示默认「扫码失败」。 */
    data class Error(val message: String?) : QuickScanResult
    /** 扫到对局链接：直接进入该对局。 */
    data class Spectate(val matchId: Long) : QuickScanResult
    data object Mismatch : QuickScanResult
    data class Confirm(val mode: ScanConfirmMode) : QuickScanResult
}

/**
 * 逐条对应小程序 `utils/quick-scan.js` 与 iOS `QuickScanFlow.swift`：
 * 先扫后解析，再把凭据以单次消费内存交接传给确认页。
 */
class QuickScanFlow(
    private val currentIdentity: () -> SessionIdentity? = { null },
    private val api: MatchStartApi? = null,
) {
    /** 生产入口：实例直接绑定会话，交接不会串到别的会话。 */
    constructor(
        session: SessionStore,
        api: MatchStartApi = MatchStartApi(session),
    ) : this(
        currentIdentity = { session.currentIdentity },
        api = api,
    )

    private val stateLock = Any()
    private var scanning: Boolean = false
    // 凭据只在内存里交给确认页使用一次。
    private var handoff: ScanHandoff? = null

    /** 只读查看当前暂存交接（不消费）。 */
    val currentHandoff: ScanHandoff?
        get() = synchronized(stateLock) { handoff }

    /**
     * `rematch`：赛果页「再来一局」传入上一场上下文；`scan` 由扫码页提供，测试可直接注入结果。
     */
    suspend fun start(
        rematch: ScanRematch? = null,
        scan: suspend () -> ScanOutcome,
    ): QuickScanResult {
        val identity = synchronized(stateLock) {
            if (scanning) return QuickScanResult.Busy
            val id = currentIdentity() ?: return QuickScanResult.Login
            scanning = true
            id
        }

        try {
            val outcome = scan()
            if (currentIdentity() != identity) return QuickScanResult.Stale

            return when (outcome) {
                ScanOutcome.Cancelled -> QuickScanResult.Cancelled
                ScanOutcome.Unsupported -> QuickScanResult.Error(message = ScanFailure.Unsupported.message)
                is ScanOutcome.Failure -> QuickScanResult.Error(message = outcome.failure.message)
                is ScanOutcome.Scanned -> resolve(
                    rawValue = outcome.rawValue,
                    identity = identity,
                    rematch = rematch,
                )
            }
        } finally {
            synchronized(stateLock) {
                scanning = false
            }
        }
    }

    /** 只交给扫码时的身份；取走或身份不符都会立即清掉，凭据不会滞留。 */
    fun takeHandoff(identity: SessionIdentity?): ScanHandoff? {
        val pending = synchronized(stateLock) {
            val existing = handoff
            handoff = null
            existing
        }
        if (pending == null || identity == null) return null
        return if (pending.identity == identity) pending else null
    }

    /** [takeHandoff] 别名，便于按消费语义调用。 */
    fun consumeHandoff(identity: SessionIdentity?): ScanHandoff? = takeHandoff(identity)

    /** 承接页（入口链接）兑换成功后交接凭据，不走扫码；身份已变化或凭据为空时丢弃。 */
    fun handoffResolved(
        identity: SessionIdentity?,
        inviteToken: String?,
        opponent: MatchScanOpponent,
        vitalityGateEnabled: Boolean = false,
    ): Boolean {
        if (identity == null || currentIdentity() != identity) return false
        if (inviteToken.isNullOrEmpty()) return false
        val staged = ScanHandoff(
            identity = identity,
            mode = ScanConfirmMode.START,
            inviteToken = inviteToken,
            opponent = opponent,
            refereeJoin = null,
            vitalityGateEnabled = vitalityGateEnabled,
            preset = null,
            rematch = null,
        )
        synchronized(stateLock) {
            handoff = staged
        }
        return true
    }

    /** 直接暂存完整交接对象；身份已变化时拒绝写入。 */
    fun stageHandoff(handoff: ScanHandoff): Boolean {
        if (currentIdentity() != handoff.identity) return false
        synchronized(stateLock) {
            this.handoff = handoff
        }
        return true
    }

    /** 身份变化或退出登录时调用，立即丢弃不属于当前身份的暂存交接。 */
    fun syncIdentity() {
        val active = currentIdentity()
        synchronized(stateLock) {
            val pending = handoff
            if (pending != null && pending.identity != active) {
                handoff = null
            }
        }
    }

    /** 立即清空当前暂存交接。 */
    fun clear() {
        synchronized(stateLock) {
            handoff = null
        }
    }

    private suspend fun resolve(
        rawValue: String,
        identity: SessionIdentity,
        rematch: ScanRematch?,
    ): QuickScanResult {
        val startApi = api ?: return QuickScanResult.Error(message = "匹配二维码服务暂不可用")

        val result = MatchScan.resolvePayload(
            rawValue = rawValue,
            previewMatchInvite = { startApi.previewMatchInvite(it) },
            resolveMatchInviteCode = { startApi.resolveMatchInviteCode(it) },
        )
        if (currentIdentity() != identity) return QuickScanResult.Stale

        return when (result) {
            is MatchScanResult.Error -> QuickScanResult.Error(message = result.message)
            is MatchScanResult.OpenMatch -> QuickScanResult.Spectate(matchId = result.matchId)
            is MatchScanResult.JoinReferee -> {
                synchronized(stateLock) {
                    handoff = ScanHandoff(
                        identity = identity,
                        mode = ScanConfirmMode.REFEREE,
                        inviteToken = null,
                        opponent = null,
                        refereeJoin = result.refereeJoin,
                        vitalityGateEnabled = false,
                        preset = null,
                        rematch = null,
                    )
                }
                QuickScanResult.Confirm(mode = ScanConfirmMode.REFEREE)
            }
            is MatchScanResult.StartMatch -> {
                val expectedOpponentId = rematch?.opponentId ?: 0L
                if (expectedOpponentId > 0L && result.opponent.id > 0L && result.opponent.id != expectedOpponentId) {
                    return QuickScanResult.Mismatch
                }
                synchronized(stateLock) {
                    handoff = ScanHandoff(
                        identity = identity,
                        mode = ScanConfirmMode.START,
                        inviteToken = result.inviteToken,
                        opponent = result.opponent,
                        refereeJoin = null,
                        vitalityGateEnabled = result.vitalityGateEnabled,
                        preset = rematch?.let(::buildRematchPreset),
                        rematch = rematch,
                    )
                }
                QuickScanResult.Confirm(mode = ScanConfirmMode.START)
            }
            is MatchScanResult.ResolveInviteCode,
            is MatchScanResult.PreviewMatchInvite,
            -> {
                // resolvePayload 已消费这两种解析结果；保留分支只为穷尽。
                QuickScanResult.Error(message = "匹配二维码服务暂不可用")
            }
        }
    }

    companion object {
        private fun buildRematchPreset(rematch: ScanRematch): ScanRematchPreset {
            val options = StartMatch.normalizeOptions(
                matchMode = rematch.matchMode,
                visibility = rematch.visibility,
            )
            return ScanRematchPreset(
                gameType = rematch.gameType,
                matchMode = options.matchMode,
                visibility = options.visibility,
            )
        }
    }
}
