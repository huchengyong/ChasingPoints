package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityChaseRules
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityGatePrompt

/** 归一化后的对局信息；进行中引导与跳转只读取这些字段。 */
data class GuardedMatch(
    val matchId: Long,
    val gameType: Int,
    val opponentName: String,
    val opponentAvatar: String,
    val opponentId: Long,
    val matchMode: String,
    val visibility: String,
    val challengeId: Long,
)

/** `normalizeMatchPayload` 的兜底来源：扫码对手与服务端缺失字段的默认值。 */
data class GuardedMatchFallback(
    val matchId: Long = 0L,
    val gameType: Int = 0,
    val opponentName: String = "",
    val opponentAvatar: String = "",
    val opponentId: Long = 0L,
    val matchMode: String = "",
    val visibility: String = "",
    val challengeId: Long = 0L,
)

sealed interface StartMatchGuardOutcome {
    data class Navigate(val match: GuardedMatch) : StartMatchGuardOutcome
    data class Resume(val match: GuardedMatch) : StartMatchGuardOutcome
    data class PromptSelfOngoing(val message: String, val match: GuardedMatch) : StartMatchGuardOutcome
    data class ToastOpponentOngoing(val message: String) : StartMatchGuardOutcome
    data class PromptSelfVitalityEmpty(val prompt: VitalityGatePrompt) : StartMatchGuardOutcome
    data class ToastOpponentVitalityEmpty(val message: String) : StartMatchGuardOutcome
    data class Error(val message: String) : StartMatchGuardOutcome
}

/** 逐条对应小程序 `utils/ongoing-match-guard.js` 与 iOS `OngoingMatchGuard.swift` 的开局结果分流。 */
object OngoingMatchGuard {
    fun normalizeMatchPayload(
        match: OngoingMatchRef? = null,
        fallback: GuardedMatchFallback = GuardedMatchFallback(),
    ): GuardedMatch = GuardedMatch(
        matchId = firstNonZero(match?.matchId, match?.id, fallback.matchId),
        gameType = firstNonZeroInt(match?.gameType, fallback.gameType, 3),
        opponentName = firstNonEmpty(match?.opponentName, fallback.opponentName, "对手"),
        opponentAvatar = firstNonEmpty(match?.opponentAvatar, fallback.opponentAvatar, ""),
        opponentId = firstNonZero(match?.opponentId, fallback.opponentId),
        matchMode = firstNonEmpty(match?.matchMode, fallback.matchMode, "ranked"),
        visibility = firstNonEmpty(match?.visibility, fallback.visibility, "public"),
        challengeId = firstNonZero(match?.challengeId, fallback.challengeId),
    )

    /**
     * 对应小程序 `utils/ongoing-match-guard.js` 的 `resolveQrMatchStartRoute`：
     * 二维码弹窗打开期间若监听到新的进行中对局且并非打开前已存在的同场对局，返回目标对局 ID。
     */
    fun resolveQrMatchStartMatchId(
        modalVisible: Boolean,
        currentMatchId: Long?,
        initialMatchId: Long,
    ): Long? {
        if (!modalVisible) return null
        val target = currentMatchId ?: return null
        if (target <= 0L || target == initialMatchId) return null
        return target
    }

    fun resolveStartMatchGuardAction(
        response: StartMatchResponse,
        selectedGameType: Int,
        scannedOpponent: StartMatchOpponent = StartMatchOpponent(),
    ): StartMatchGuardOutcome {
        if (response.action == "blocked") {
            val gatePrompt = VitalityChaseRules.resolveGatePrompt(
                blockReason = response.blockReason,
                message = response.message,
                hasReviveCard = response.hasReviveCard,
                availableReviveCards = response.availableReviveCards,
                isMember = response.isMember,
            )
            if (gatePrompt != null) {
                return when (gatePrompt.kind) {
                    VitalityGatePrompt.Kind.SELF_EMPTY -> StartMatchGuardOutcome.PromptSelfVitalityEmpty(gatePrompt)
                    VitalityGatePrompt.Kind.OPPONENT_EMPTY -> {
                        StartMatchGuardOutcome.ToastOpponentVitalityEmpty(message = gatePrompt.message)
                    }
                }
            }
        }

        if (!response.success) {
            return StartMatchGuardOutcome.Error(message = firstNonEmpty(response.message, "创建对局失败"))
        }

        val scannedFallback = GuardedMatchFallback(
            gameType = selectedGameType,
            opponentName = firstNonEmpty(
                scannedOpponent.nickname,
                scannedOpponent.name,
                scannedOpponent.opponentName,
                "对手",
            ),
            opponentAvatar = firstNonEmpty(
                scannedOpponent.avatar,
                scannedOpponent.opponentAvatar,
                "",
            ),
            opponentId = firstNonZero(
                scannedOpponent.userId,
                scannedOpponent.id,
                scannedOpponent.opponentId,
            ),
        )

        return when {
            response.action == "created" -> {
                val match = response.match ?: OngoingMatchRef(matchId = response.matchId)
                StartMatchGuardOutcome.Navigate(normalizeMatchPayload(match, fallback = scannedFallback))
            }
            response.action == "resume_existing" -> {
                val fallback = scannedFallback.copy(matchId = response.matchId ?: 0L)
                val match = response.ongoingMatch ?: OngoingMatchRef(matchId = response.matchId)
                StartMatchGuardOutcome.Resume(normalizeMatchPayload(match, fallback = fallback))
            }
            response.action == "blocked" && response.blockReason == "self_ongoing" -> {
                val fallback = scannedFallback.copy(matchId = response.matchId ?: 0L)
                val match = response.ongoingMatch ?: OngoingMatchRef(matchId = response.matchId)
                StartMatchGuardOutcome.PromptSelfOngoing(
                    message = firstNonEmpty(response.message, "你还有未结束的对局，请先处理"),
                    match = normalizeMatchPayload(match, fallback = fallback),
                )
            }
            response.action == "blocked" && response.blockReason == "opponent_ongoing" -> {
                StartMatchGuardOutcome.ToastOpponentOngoing(
                    message = firstNonEmpty(response.message, "对手还有未结束的对局，暂时无法开始新的 PK"),
                )
            }
            else -> StartMatchGuardOutcome.Error(message = firstNonEmpty(response.message, "创建对局失败"))
        }
    }

    private fun firstNonZero(vararg values: Long?): Long {
        for (value in values) {
            if (value != null && value != 0L) return value
        }
        return 0L
    }

    private fun firstNonZeroInt(vararg values: Int?): Int {
        for (value in values) {
            if (value != null && value != 0) return value
        }
        return 0
    }

    private fun firstNonEmpty(vararg values: String?): String {
        for (value in values) {
            if (!value.isNullOrEmpty()) return value
        }
        return ""
    }
}
